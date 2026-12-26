package com.orchel.core.shell

import com.orchel.core.account.AccountAnswer
import com.orchel.core.account.AccountCode
import com.orchel.core.account.AccountRequest
import com.orchel.core.account.AccountSession
import com.orchel.core.account.AccountState
import com.orchel.core.account.ProviderSignIn
import com.orchel.core.diagnostics.AppEvent
import com.orchel.core.diagnostics.DiagnosticsSink
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * What a surface can show of the account: whether one request is being made, why the last did not go
 * through, who is signed in, as what, for how many more seconds the service would refuse another code, and
 * which providers' sheets this device has to show.
 */
data class AccountView(
    val busy: Boolean = false,
    val code: AccountCode? = null,
    val signedIn: Boolean = false,
    val guest: Boolean = false,
    val waitSeconds: Int = 0,
    /** The native sheet for deleting the account is open. */
    val confirmingDelete: Boolean = false,
    /** Whether a screen may offer Google's sheet, and Apple's: they never change while the shell runs. */
    val google: Boolean = false,
    val apple: Boolean = false,
)

/**
 * Runs the built-in account requests, one at a time; only signing out overtakes another. Typed values arrive as arguments, go to the
 * account routes and are kept nowhere; only the closed [AccountCode] of a refusal is kept or counted.
 * Who is signed in changes through [AccountSession.state], which the shell follows.
 */
class AccountRequests(
    private val session: AccountSession,
    /** The Google sheet, from the optional `account-google` module; null where the app has none. */
    private val google: ProviderSignIn?,
    /** Apple's sheet, from the iOS SDK's `OrchelAccountApple` library; null where the app has none, and on Android. */
    private val apple: ProviderSignIn?,
    private val scope: CoroutineScope,
    private val diagnostics: DiagnosticsSink,
) {
    private val _view = MutableStateFlow(AccountView(google = google != null, apple = apple != null))
    val view: StateFlow<AccountView> = _view.asStateFlow()

    private var waiting: Job? = null

    /** Whether the person asked for their sign-in to end, by a request that was not refused; until somebody is signed in. */
    var leaving = false
        private set

    /** The newest request; an older one's answer is not shown. */
    private var made = 0

    /** [typed] reads what the person typed at a path, when the request is made. */
    fun run(request: AccountRequest, typed: (path: String) -> String?) {
        if (_view.value.busy && request != AccountRequest.SignOut) return
        when (request) {
            AccountRequest.Delete -> _view.update { it.copy(confirmingDelete = true, code = null) }
            is AccountRequest.RequestCode -> {
                val email = typed(request.emailPath) ?: return incomplete()
                make {
                    val answer = session.requestCode(email)
                    when {
                        answer is AccountAnswer.Ok -> wait(AccountSession.CODE_WAIT_SECONDS)
                        answer is AccountAnswer.Refused && answer.code == AccountCode.TOO_MANY -> wait(answer.retryAfterSeconds ?: AccountSession.CODE_WAIT_SECONDS)
                    }
                    answer
                }
            }
            is AccountRequest.SignInWithCode -> {
                val email = typed(request.emailPath) ?: return incomplete()
                val code = typed(request.codePath) ?: return incomplete()
                make { session.signInWithCode(email, code) }
            }
            AccountRequest.SignInWithGoogle -> make { session.signInWithGoogle(google) }
            AccountRequest.SignInWithApple -> make { session.signInWithApple(apple) }
            AccountRequest.SignInAsGuest -> make { session.signInAsGuest() }
            AccountRequest.SignOut -> leave { session.signOut(); AccountAnswer.Ok(Unit) }
            AccountRequest.SignOutEverywhere -> leave { session.signOutEverywhere() }
        }
    }

    /** The person approved the sheet. */
    fun confirmDelete() {
        if (!_view.value.confirmingDelete || _view.value.busy) return
        leave { session.delete() }
    }

    fun cancelDelete() {
        if (!_view.value.busy) _view.update { it.copy(confirmingDelete = false) }
    }

    /** Who is signed in now; a change of it ends what was said before it. */
    fun signedIn(state: AccountState) {
        val present = state as? AccountState.Present
        if (present != null) leaving = false
        _view.update { it.copy(signedIn = present != null, guest = present?.guest == true, code = null, confirmingDelete = false) }
    }

    private fun incomplete() = refused(AccountAnswer.Refused(AccountCode.REQUEST_INVALID))

    private fun leave(request: suspend () -> AccountAnswer<*>) {
        leaving = true
        make { request().also { if (it is AccountAnswer.Refused) leaving = false } }
    }

    private fun make(request: suspend () -> AccountAnswer<*>) {
        val mine = ++made
        _view.update { it.copy(busy = true, code = null) }
        scope.launch {
            val answer = request()
            if (mine != made) return@launch
            _view.update { it.copy(busy = false, confirmingDelete = false) }
            if (answer is AccountAnswer.Refused) refused(answer)
        }
    }

    private fun refused(answer: AccountAnswer.Refused) {
        // Closing the provider's sheet is the person's choice, not a failure.
        if (answer.code == AccountCode.PROVIDER_CANCELLED) return
        diagnostics.emit(AppEvent.ACCOUNT_REFUSED, code = answer.code.name)
        _view.update { it.copy(code = answer.code) }
    }

    private fun wait(seconds: Int) {
        waiting?.cancel()
        _view.update { it.copy(waitSeconds = seconds) }
        waiting = scope.launch {
            while (_view.value.waitSeconds > 0) {
                delay(1.seconds)
                _view.update { it.copy(waitSeconds = it.waitSeconds - 1) }
            }
        }
    }
}
