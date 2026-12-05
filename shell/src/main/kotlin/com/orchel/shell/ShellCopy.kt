package com.orchel.shell

import com.orchel.core.action.SheetWords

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
    val fallback: (code: String) -> String = { "Showing the installed screen; nothing could be loaded ($it)." },
    /** A route above the root that could not be loaded, transiently. */
    val routeFailure: (route: String, code: String) -> String = { _, code -> "Could not open this right now ($code)." },
    /** A route above the root that cannot be shown: its handle or its definition was refused. */
    val routeUnsupported: (route: String, code: String) -> String = { _, code -> "This cannot be shown ($code)." },
    val retry: String = "Retry",
    val back: String = "Back",
    val undo: String = "Undo",
    val dismiss: String = "Dismiss",
    val acknowledge: String = "OK",
    val undoUnavailable: String = "That change can no longer be undone.",
    val notMade: String = "The change was not made.",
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
)
