package com.orchel.core.account

import com.orchel.core.platform.fillSecureRandom
import com.orchel.core.platform.Base64Standard
import com.orchel.core.transport.FailureCode
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.StateFlow
import com.orchel.core.platform.CoreLock
import com.orchel.core.platform.withLock

/**
 * Whom the shell is open for, from one sign-in to its end: a person, or nobody yet ([subject] null).
 * Two of them are never the same one, even for one account, so what was asked for the one before is
 * known by its reference and dropped. Nothing here proves anything: a request takes its credential from
 * the app's [PeopleSource] when it is made.
 *
 * [ref] is made on the phone and names this sign-in in every definition composed for it, whose
 * [nextSequence] rises: a definition of another sign-in, or an older one, is refused. Neither is sent.
 */
class Person(subject: String?, val ref: String = newRef()) {
    /** The account's opaque id; null for nobody. A guest made silently takes nobody's place, once. */
    @Volatile
    var subject: String? = subject
        private set

    private val lock = CoreLock()
    private var sequence = 0

    /** The number of the next definition composed for this sign-in. */
    fun nextSequence(): Int = lock.withLock { ++sequence }

    /** Nobody becomes the guest [subject] that was made for them: the same sign-in goes on. */
    internal fun become(subject: String) {
        check(this.subject == null) { "somebody is signed in" }
        this.subject = subject
    }

    override fun toString(): String = "Person($ref)"

    companion object {
        private fun newRef(): String {
            val bytes = ByteArray(18).also(::fillSecureRandom)
            return "sr_" + Base64Standard.encode(bytes).replace('+', '-').replace('/', '_')
        }
    }
}

/**
 * Where an app's people come from, in one shape (device-composes): who is signed in, which the shell
 * follows, and the credential of every request to the app's backend, which the transport asks for. The
 * shell and the transport are given the same one. Three are made: the app's own accounts
 * ([AccountSession]), the same with a guest made silently for an app that has no sign-in screen
 * ([SilentGuests]), and a test person of a development runtime
 * ([com.orchel.core.development.DevelopmentPeople]), which no store build has a reason to construct.
 */
interface PeopleSource {
    /** The one address its credentials are for. */
    val origin: AccountOrigin

    /** Who is signed in, as it changes. */
    val state: StateFlow<AccountState>

    /** The accounts whose requests a screen may make (sign in, sign out, delete); null when there are none. */
    val accounts: AccountSession?

    /** Whether nobody becomes a guest by itself when a request needs somebody. Asked each time: a release may change it. */
    val silent: Boolean get() = false

    /** Who is signed in, once what the device keeps has been read. Makes no request. */
    suspend fun known(): AccountState

    /** A credential for [subject], renewed first when it is about to expire; for nobody (null), whoever the source makes of them. */
    suspend fun access(subject: String?): Access

    /** Another credential for [subject] after the app's backend refused [refused]. */
    suspend fun renewed(subject: String, refused: Credential): Access

    suspend fun signOut()
}

/**
 * The accounts of an app that has no sign-in screen (device-composes): the first request that needs
 * somebody makes one guest, kept as any sign-in is, so a restart finds the same one. However many
 * screens ask at once, one guest is made. A person who signs in by the app's account events takes over
 * as in any app, and after a sign-out the next request makes another guest.
 *
 * Whether an app has a sign-in screen is its release's to say ([signInScreen]), and a release may add one
 * or take it away: while it has one this is [accounts] alone, and nobody is made a guest by itself. So a
 * host gives its shell this for any app with accounts, and says nothing about which kind it is.
 */
class SilentGuests(
    override val accounts: AccountSession,
    /** Where a guest is made: longer than the screen that asked, so one that is left makes no guest nobody holds. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    /** Whether the release in use opens on a sign-in screen for nobody ([com.orchel.core.bundle.BundleManager.hasSignInScreen]). */
    private val signInScreen: () -> Boolean = { false },
) : PeopleSource {
    override val origin: AccountOrigin get() = accounts.origin
    override val state: StateFlow<AccountState> get() = accounts.state
    override val silent: Boolean get() = !signInScreen()

    private val lock = CoreLock()
    private var making: Deferred<AccountAnswer<AccountState.Present>>? = null

    override suspend fun known(): AccountState = accounts.known()

    override suspend fun access(subject: String?): Access {
        if (subject != null || !silent) return accounts.access(subject)
        guest(accounts.known())?.let { return accounts.access(it) }
        val running = lock.withLock {
            making?.takeIf { !it.isCompleted } ?: scope.async(start = CoroutineStart.LAZY) {
                // One made while this waited its turn is taken as it is.
                (accounts.known() as? AccountState.Present)?.let { AccountAnswer.Ok(it) } ?: accounts.signInAsGuest()
            }.also { making = it }
        }
        running.start()
        return when (val made = running.await()) {
            is AccountAnswer.Ok -> guest(made.value)?.let { accounts.access(it) } ?: Access.SignedOut
            is AccountAnswer.Refused -> when (made.code) {
                AccountCode.NETWORK -> Access.Unavailable(FailureCode.NETWORK)
                // Overtaken by a sign-in or a sign-out, or an app whose accounts take no guest.
                AccountCode.SESSION_REQUIRED, AccountCode.METHOD_OFF, AccountCode.SIGN_IN_OFF -> Access.SignedOut
                else -> Access.Unavailable(FailureCode.SERVER_ERROR)
            }
        }
    }

    /** Only a guest takes nobody's place: a request made for nobody is never sent as a person who has signed in since. */
    private fun guest(state: AccountState): String? = (state as? AccountState.Present)?.takeIf { it.guest }?.subject

    override suspend fun renewed(subject: String, refused: Credential): Access = accounts.renewed(subject, refused)

    override suspend fun signOut() = accounts.signOut()
}
