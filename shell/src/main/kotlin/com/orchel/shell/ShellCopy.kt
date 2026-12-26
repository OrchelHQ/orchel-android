package com.orchel.shell

import com.orchel.core.action.SheetWords
import com.orchel.core.shell.SendingWords
import com.orchel.core.transport.FailureCode

/**
 * Every string the shell's native chrome shows (generic-shell, decision 7): the host's copy, passed
 * in, so the SDK draws the status line, retry, back, the undo bar and the notices but never speaks
 * for an app. An action's own words are its declaration's; these defaults are neutral. Codes are approved, value-free codes.
 */
data class ShellCopy(
    val sessionRequired: String = "Sign in to continue.",
    val loading: String = "Loading…",
    val refreshing: String = "Refreshing…",
    val failure: (code: String) -> String = { "Could not load right now ($it)." },
    val unsupported: (code: String) -> String = { "This content is not supported by this version ($it)." },
    /** A route above the root that could not be loaded, transiently. */
    val routeFailure: (route: String, code: String) -> String = { _, code -> "Could not open this right now ($code)." },
    /** A route above the root that cannot be shown: its handle or its definition was refused. */
    val routeUnsupported: (route: String, code: String) -> String = { _, code -> "This cannot be shown ($code)." },
    /**
     * A screen that needs data in an app with no backend (`NO_BACKEND`): nothing about the screen or this
     * version is at fault, and trying again brings nothing.
     */
    val noBackend: String = "This needs data, and the app has no server to get it from (NO_BACKEND).",
    /**
     * A screen that is off for now (screen-availability): a live screen the environment stopped, drawn in
     * its place as a centred page (unavailable-state), this title over the [unavailable] line, with
     * [back] where the stack has an entry under it. Neither says why: nothing the person does brings it back.
     */
    val unavailableTitle: String = "Not available right now",
    /** The supporting line under [unavailableTitle]. */
    val unavailable: String = "This screen is paused for the moment. Check back soon.",
    val retry: String = "Retry",
    val back: String = "Back",
    val undo: String = "Undo",
    val dismiss: String = "Dismiss",
    val acknowledge: String = "OK",
    val undoUnavailable: String = "That change can no longer be undone.",
    val notMade: String = "The change was not made.",
    /** While the files of a press are on their way (app-files), beside [sendingAmount] and [cancel]. */
    val sending: String = SendingWords.SENDING,
    /** How far they have got: "3.2" and "12 MB", as the phone writes them. */
    val sendingAmount: (sent: String, total: String) -> String = SendingWords::amount,
    /** The files of a press did not go and its action has no words for why; what was picked is still there. */
    val notSent: String = SendingWords.NOT_SENT,
    /** The same for want of a connection: pressing again goes on where it stopped. */
    val notSentConnection: String = SendingWords.NOT_SENT_CONNECTION,
    /** A required argument was left empty and the action declares no words for it; nothing was sent. */
    val incomplete: String = "Something this needs is missing. Nothing was sent.",
    /** The bar while a consequential action's details are being read. */
    val preparing: String = "Getting the details…",
    val cancel: String = "Cancel",
    /** Above the sheet's rows when a stale or expired ticket was replaced: the person has to confirm again. */
    val sheetChanged: String = "These details may have changed. Check them and confirm again.",
    /** A confirm got no answer: it may or may not have happened, so this never says it failed. */
    val outcomeUnknown: String = "There is no answer yet. This may or may not have gone through.",
    val checkAgain: String = "Check again",
    /** The sheet before an account is deleted (backend-sign-in). */
    val deleteAccount: String = "Delete your account?",
    val deleteAccountWhat: String = "This deletes",
    val deleteAccountAll: String = "Your account and what it holds",
    val deleteAccountConfirm: String = "Delete",
    /** Under a sheet's title when its owner check failed or was cancelled (device-capabilities). */
    val notConfirmed: String = SheetWords.NOT_CONFIRMED,
    /** Under a sheet's title when the device has no screen lock, so the action cannot be confirmed here (`AUTHENTICATION_UNAVAILABLE`). */
    val authenticationUnavailable: String = SheetWords.AUTHENTICATION_UNAVAILABLE,
    /** The nearby-device list's title (device-capabilities, Bluetooth). */
    val pickDevice: String = "Choose a device",
    /** A nearby device that advertises no name. */
    val unnamedDevice: String = "Unnamed device",
    /** Over the app when the installed version is below its environment's minimum (store-release). */
    val updateRequired: String = "Update required",
    val updateRequiredWhy: String = "This version can no longer be used. Update the app to continue.",
    val update: String = "Update",
    /**
     * A screen this version cannot draw (native-components, D5): the release names components a newer
     * store release carries. Drawn in its place as a centred page, this title over [screenUpdate], with
     * [update] opening the app's store page. Never a fault and never an empty hole.
     */
    val screenUpdateTitle: String = "Update the app to use this",
    /** The supporting line under [screenUpdateTitle]. */
    val screenUpdate: String = "This screen needs a newer version of the app.",
)

/** What a screen that cannot be shown says: at the root, or above it as [route]. */
internal fun ShellCopy.unsupportedLine(code: String, route: String? = null): String = when {
    code == FailureCode.NO_BACKEND.name -> noBackend
    route != null -> routeUnsupported(route, code)
    else -> unsupported(code)
}
