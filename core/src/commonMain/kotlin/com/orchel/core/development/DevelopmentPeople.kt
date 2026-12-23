package com.orchel.core.development

import com.orchel.core.account.Access
import com.orchel.core.account.AccountOrigin
import com.orchel.core.account.AccountSession
import com.orchel.core.account.AccountState
import com.orchel.core.account.Credential
import com.orchel.core.account.PeopleSource
import com.orchel.core.platform.CoreLock
import com.orchel.core.platform.withLock
import com.orchel.core.transport.FailureCode
import com.orchel.core.transport.HttpCall
import com.orchel.core.transport.HttpExchange
import com.orchel.core.transport.HttpOutcome
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Marks what exists for development builds only. A host that ships opts into none of it. */
@RequiresOptIn("For a development build against a runtime on the same computer; never in an app that ships.", RequiresOptIn.Level.ERROR)
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.CLASS, AnnotationTarget.CONSTRUCTOR, AnnotationTarget.FUNCTION)
annotation class DevelopmentOnly

/**
 * **Development only.** Signs in a named test person of a development runtime, with no sign-in service
 * and no proof of who is asking: `POST /dev/sessions:open` of the app's backend, which only a runtime
 * started for development has. It is a [PeopleSource] as the app's accounts are, so a development host
 * gives it to the shell and the transport in their place.
 *
 * It cannot work in an app that ships: it refuses, when constructed, any origin that is not this
 * computer (a loopback name, which a device reaches through `adb reverse` or the simulator's own
 * network), and Kotlin code has to opt into [DevelopmentOnly] to name it. Nothing it holds is kept: a
 * restart signs in again.
 */
@DevelopmentOnly
class DevelopmentPeople(
    origin: String,
    private val exchange: HttpExchange,
    private val now: () -> Duration = { START.elapsedNow() },
) : PeopleSource {
    override val origin: AccountOrigin = AccountOrigin.of(origin, local = true)
        .also { require(it.loopback) { "a development runtime is on this computer" } }
    override val accounts: AccountSession? get() = null

    private class Held(val subject: String, val credential: Credential, val until: Duration)

    private val _state = MutableStateFlow<AccountState>(AccountState.SignedOut)
    override val state: StateFlow<AccountState> = _state.asStateFlow()

    private val lock = CoreLock()
    private val opening = Mutex()
    private var held: Held? = null
    private var number = 0

    /** [subject], a test person of the runtime's own data, is signed in from now on; their credential is asked for when a request needs it. */
    fun signIn(subject: String) = lock.withLock {
        held = null
        _state.value = AccountState.Present(subject, guest = false, number = ++number)
    }

    override suspend fun known(): AccountState = _state.value

    override suspend fun access(subject: String?): Access = open(subject, null)

    override suspend fun renewed(subject: String, refused: Credential): Access = open(subject, refused)

    override suspend fun signOut() = lock.withLock {
        held = null
        _state.value = AccountState.SignedOut
    }

    private suspend fun open(subject: String?, refused: Credential?): Access = opening.withLock {
        if (subject == null || !isSignedIn(subject)) return Access.SignedOut
        lock.withLock { held }?.let {
            if (it.subject == subject && it.credential !== refused && it.until > now()) return Access.Granted(it.credential, subject)
        }
        val body = buildJsonObject { put("subject", subject) }.toString().encodeToByteArray()
        val call = HttpCall("POST", "${origin.originText}/dev/sessions:open", mapOf("Content-Type" to "application/json"), body, DEADLINE_MS, MOST_BYTES)
        val answered = when (val outcome = exchange.exchange(call)) {
            is HttpOutcome.Failed -> return Access.Unavailable(outcome.code)
            is HttpOutcome.Answered -> outcome
        }
        // A person the runtime's data does not have, or a runtime that has no such route.
        if (answered.status in 400..499) return Access.Unavailable(FailureCode.SIGN_IN_REQUIRED)
        val opened = answered.takeIf { it.status in 200..299 && it.body.size < MOST_BYTES }?.let(::read) ?: return Access.Unavailable(FailureCode.SERVER_ERROR)
        lock.withLock {
            if (!isSignedIn(subject)) return Access.SignedOut
            held = Held(subject, opened.first, now() + opened.second.seconds)
        }
        return Access.Granted(opened.first, subject)
    }

    private fun isSignedIn(subject: String) = (_state.value as? AccountState.Present)?.subject == subject

    private fun read(answered: HttpOutcome.Answered): Pair<Credential, Int>? = try {
        val opened = json.decodeFromString(Opened.serializer(), answered.body.decodeToString())
        Credential(opened.credential) to opened.expiresInSeconds
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    @Serializable
    private class Opened(val credential: String, val expiresInSeconds: Int)

    private companion object {
        val START = TimeSource.Monotonic.markNow()
        val json = Json { ignoreUnknownKeys = true }
        const val DEADLINE_MS = 20_000L
        const val MOST_BYTES = 4_096
    }
}
