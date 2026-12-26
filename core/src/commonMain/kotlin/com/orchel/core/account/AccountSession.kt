package com.orchel.core.account

import com.orchel.core.transport.FailureCode
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.orchel.core.platform.CoreLock
import com.orchel.core.platform.withLock
import com.orchel.core.platform.IoDispatcher

/**
 * Who is signed in on this device (backend-sign-in): the device token, kept by [keeping], and the
 * fifteen-minute credential it renews, in memory only. The credential is renewed when a request wants
 * one within [RENEW_BEFORE] of its end and once after the trust zone refuses it; however many requests
 * ask, one renewal is made and all take its answer. A refused renewal forgets the token and is signed
 * out; one that nothing answered forgets nothing.
 *
 * [generation] moves with every sign-in and sign-out, so a renewal that answers after either is
 * dropped; [attempt] with every sign-in asked for, so only the newest one signs anybody in, and the
 * token an overtaken one brought is ended at the service.
 */
class AccountSession(
    private val routes: AccountRoutes,
    private val keeping: AccountKeeping,
    /** The clock credentials expire on; a device gives one that counts through sleep. */
    private val now: () -> Duration = { MONOTONIC_START.elapsedNow() },
    /** Where renewals and goodbyes run: longer than the request that asked. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val io: CoroutineDispatcher = IoDispatcher,
) : PeopleSource {
    override val origin: AccountOrigin get() = routes.origin
    override val accounts: AccountSession get() = this

    private val _state = MutableStateFlow<AccountState>(AccountState.Unknown)
    override val state: StateFlow<AccountState> = _state.asStateFlow()

    private class Held(val token: DeviceToken, val subject: String, val guest: Boolean)
    private class Live(val credential: Credential, val until: Duration)

    private val lock = CoreLock()
    private var held: Held? = null
    private var live: Live? = null
    private var renewal: Deferred<Renewed>? = null
    private var generation = 0
    private var attempt = 0

    /** The keeping is called one call at a time, and never for a generation that has passed. */
    private val keepingMutex = Mutex()
    private val restored: Deferred<Unit> = scope.async(start = CoroutineStart.LAZY) { restore() }

    /** Reads what the device keeps, once; every other call waits for it. */
    fun start() {
        restored.start()
    }

    /** The state once it is known. */
    override suspend fun known(): AccountState {
        restored.await()
        return state.first { it != AccountState.Unknown }
    }

    private suspend fun restore() {
        val kept = keepingMutex.withLock { withContext(io) { keeping.read() } }
        lock.withLock {
            if (generation != 0) return
            if (kept == null) _state.value = AccountState.SignedOut else adopt(Held(kept.deviceToken, kept.subject, kept.guest), null)
        }
    }

    // -- credentials ------------------------------------------------------------------------------

    override suspend fun access(subject: String?): Access {
        restored.await()
        if (subject == null) return Access.SignedOut
        val (current, fresh) = lock.withLock {
            val held = held
            if (held == null || held.subject != subject) return Access.SignedOut
            val live = live
            live to (live != null && live.until - now() > RENEW_BEFORE)
        }
        if (current != null && fresh) return Access.Granted(current.credential, subject)
        val renewed = granted(subject, renew())
        // Not renewed, but not expired either: the trust zone decides.
        if (renewed is Access.Unavailable && current != null && current.until > now()) return Access.Granted(current.credential, subject)
        return renewed
    }

    override suspend fun renewed(subject: String, refused: Credential): Access {
        restored.await()
        lock.withLock {
            if (held?.subject != subject) return Access.SignedOut
            // Another request has renewed it since this one was sent.
            live?.let { if (it.credential !== refused && it.until > now()) return Access.Granted(it.credential, subject) }
        }
        return granted(subject, renew(refused))
    }

    private sealed interface Renewed {
        class Ok(val generation: Int, val credential: Credential) : Renewed
        class Unavailable(val code: FailureCode) : Renewed
        data object Ended : Renewed
    }

    private fun granted(subject: String, renewed: Renewed): Access = when (renewed) {
        is Renewed.Unavailable -> Access.Unavailable(renewed.code)
        Renewed.Ended -> Access.SignedOut
        is Renewed.Ok -> lock.withLock {
            if (renewed.generation == generation && held?.subject == subject) Access.Granted(renewed.credential, subject) else Access.SignedOut
        }
    }

    /**
     * The renewal in flight, or a new one; it runs in [scope], so a caller that gives up stops nobody
     * else's. Without [refused] a credential that became fresh meanwhile is taken as it is.
     */
    private suspend fun renew(refused: Credential? = null): Renewed {
        val running = lock.withLock {
            val held = held ?: return Renewed.Ended
            live?.let { if (it.credential !== refused && it.until - now() > RENEW_BEFORE) return Renewed.Ok(generation, it.credential) }
            // One whose callers all gave up may be left here, done.
            renewal?.takeIf { !it.isCompleted } ?: scope.async(start = CoroutineStart.LAZY) { renewOnce(held, generation) }.also { renewal = it }
        }
        running.start()
        return try {
            running.await()
        } finally {
            if (running.isCompleted) lock.withLock { if (renewal === running) renewal = null }
        }
    }

    private suspend fun renewOnce(of: Held, gen: Int): Renewed {
        val answer = try {
            routes.renew(of.token)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            AccountAnswer.Refused(AccountCode.SERVICE_FAILED)
        }
        val result = lock.withLock {
            if (gen != generation) return Renewed.Ended
            renewal = null
            when (answer) {
                is AccountAnswer.Ok -> {
                    if (answer.value.subject != of.subject) return Renewed.Unavailable(FailureCode.MALFORMED)
                    live = Live(answer.value.credential, now() + answer.value.expiresInSeconds.seconds)
                    return Renewed.Ok(gen, answer.value.credential)
                }
                is AccountAnswer.Refused -> when {
                    answer.status == 401 -> forget()
                    answer.code == AccountCode.NETWORK -> return Renewed.Unavailable(FailureCode.NETWORK)
                    else -> return Renewed.Unavailable(FailureCode.SERVER_ERROR)
                }
            }
        }
        settle(result)
        return Renewed.Ended
    }

    // -- signing in -------------------------------------------------------------------------------

    suspend fun methods(): AccountAnswer<AccountMethods> = routes.methods()

    suspend fun requestCode(email: String): AccountAnswer<Unit> {
        val address = email.trim()
        if (address.isEmpty() || address.length > ADDRESS_LENGTH || '@' !in address) return AccountAnswer.Refused(AccountCode.REQUEST_INVALID)
        return routes.requestCode(address)
    }

    suspend fun signInWithCode(email: String, code: String): AccountAnswer<AccountState.Present> {
        val address = email.trim()
        val typed = code.filterNot { it.isWhitespace() }
        if (address.isEmpty() || address.length > ADDRESS_LENGTH || typed.isEmpty() || typed.length > CODE_LENGTH) {
            return AccountAnswer.Refused(AccountCode.REQUEST_INVALID)
        }
        return signIn { routes.verifyCode(address, typed) }
    }

    suspend fun signInAsGuest(): AccountAnswer<AccountState.Present> = signIn { routes.guest() }

    suspend fun signInWithGoogle(provider: ProviderSignIn?): AccountAnswer<AccountState.Present> =
        signInThrough(provider) { answer, nonce -> routes.google(answer.idToken, nonce) }

    suspend fun signInWithApple(provider: ProviderSignIn?): AccountAnswer<AccountState.Present> =
        signInThrough(provider) { answer, nonce ->
            // The service takes no sign-in of Apple's it could not revoke, so none is sent without its code.
            val code = answer.authorizationCode ?: return@signInThrough AccountAnswer.Refused(AccountCode.PROVIDER_UNAVAILABLE)
            routes.apple(answer.idToken, nonce, code)
        }

    /** Through [provider]'s own sheet, with a nonce of the service's own; [send] gives the service what the sheet answered. */
    private suspend fun signInThrough(
        provider: ProviderSignIn?,
        send: suspend (ProviderAnswer.Token, nonce: String) -> AccountAnswer<SignedIn>,
    ): AccountAnswer<AccountState.Present> {
        if (provider == null) return AccountAnswer.Refused(AccountCode.PROVIDER_UNAVAILABLE)
        return signIn {
            val challenge = when (val asked = routes.challenge()) {
                is AccountAnswer.Refused -> return@signIn asked
                is AccountAnswer.Ok -> asked.value
            }
            when (val answer = provider.signIn(challenge.nonce)) {
                ProviderAnswer.Cancelled -> AccountAnswer.Refused(AccountCode.PROVIDER_CANCELLED)
                ProviderAnswer.Unavailable -> AccountAnswer.Refused(AccountCode.PROVIDER_UNAVAILABLE)
                is ProviderAnswer.Token -> send(answer, challenge.nonce)
            }
        }
    }

    private suspend fun signIn(ask: suspend () -> AccountAnswer<SignedIn>): AccountAnswer<AccountState.Present> {
        restored.await()
        val mine = lock.withLock { ++attempt }
        val signedIn = when (val answer = ask()) {
            is AccountAnswer.Refused -> return answer
            is AccountAnswer.Ok -> answer.value
        }
        val next = Held(signedIn.deviceToken, signedIn.issued.subject, signedIn.guest)
        var before: Held? = null
        val adopted = lock.withLock {
            if (mine != attempt) return@withLock null
            before = held
            generation++
            adopt(next, Live(signedIn.issued.credential, now() + signedIn.issued.expiresInSeconds.seconds))
        }
        if (adopted == null) {
            // Overtaken by a sign-out or another sign-in: nobody may be left signed in by it.
            leave(next.token)
            return AccountAnswer.Refused(AccountCode.SESSION_REQUIRED)
        }
        before?.let { if (it.token != next.token) leave(it.token) }
        settle(adopted.number)
        return AccountAnswer.Ok(adopted)
    }

    // -- leaving ----------------------------------------------------------------------------------

    /** Signs out here at once, and tells the service without waiting for it. */
    override suspend fun signOut() {
        restored.await()
        val (token, gen) = lock.withLock { held?.token to forget() }
        token?.let(::leave)
        settle(gen)
    }

    /** Ends every sign-in of this person, so it has to reach the service: refused or unanswered, nobody is signed out. */
    suspend fun signOutEverywhere(): AccountAnswer<Unit> = end { token -> routes.signOut(token, everywhere = true) }

    /** Asks for the account to be deleted; signed out here once the service has taken it. */
    suspend fun delete(): AccountAnswer<Boolean> = end { token -> routes.delete(token) }

    private suspend fun <T> end(ask: suspend (DeviceToken) -> AccountAnswer<T>): AccountAnswer<T> {
        restored.await()
        val (token, gen) = lock.withLock { held?.token to generation }
        if (token == null) return AccountAnswer.Refused(AccountCode.SESSION_REQUIRED)
        val answer = ask(token)
        if (answer is AccountAnswer.Refused && answer.status != 401) return answer
        val ended = lock.withLock { if (gen == generation) forget() else null }
        if (ended != null) settle(ended)
        return answer
    }

    /** Best effort: a device that is offline leaves a token nobody holds, which the service ends by its age. */
    private fun leave(token: DeviceToken) {
        scope.launch { routes.signOut(token, everywhere = false) }
    }

    // -- under the lock ---------------------------------------------------------------------------

    private fun adopt(next: Held, credential: Live?): AccountState.Present {
        held = next
        live = credential
        renewal = null
        return AccountState.Present(next.subject, next.guest, generation).also { _state.value = it }
    }

    private fun forget(): Int {
        attempt++
        generation++
        held = null
        live = null
        renewal = null
        _state.value = AccountState.SignedOut
        return generation
    }

    /** Brings what is kept to [gen]'s sign-in, or to none, unless a later one has come. */
    private suspend fun settle(gen: Int) = withContext(NonCancellable) {
        keepingMutex.withLock {
            val (current, held) = lock.withLock { (generation == gen) to held }
            if (!current) return@withLock
            withContext(io) {
                if (held == null) keeping.clear() else keeping.write(KeptAccount(held.token, held.subject, held.guest))
            }
        }
    }

    companion object {
        // A monotonic origin for [now]: only differences between its readings matter.
        private val MONOTONIC_START = TimeSource.Monotonic.markNow()
        /** How long before its end a credential is renewed by the next request. */
        val RENEW_BEFORE: Duration = 60.seconds
        /** The service sends one address one code in this long. */
        const val CODE_WAIT_SECONDS = 30
        private const val ADDRESS_LENGTH = 320
        private const val CODE_LENGTH = 64
    }
}
