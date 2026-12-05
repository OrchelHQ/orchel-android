package com.orchel.core.plugin

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * One native capability (device-capabilities; FR-K-13), by its wire name. An app adds the ones it uses
 * to its own host, one Android module or iOS Swift package target each, so its build declares only their
 * permissions; the build advertises what it installed and never what the person granted.
 */
enum class PluginName(val wire: String) {
    BIOMETRICS("biometrics"),
    BLUETOOTH("bluetooth"),
    CAMERA("camera"),
    LOCATION("location"),
    NOTIFICATIONS("notifications"),
    PHOTOS("photos"),
    SHARE("share"),
    ;

    companion object {
        fun of(wire: String?): PluginName? = entries.firstOrNull { it.wire == wire }
    }
}

/** How a plugin's run ended; written as `status` under the event's target. A refusal is a status, never an error screen. */
enum class PluginStatus(val wire: String) {
    OK("ok"),
    DENIED("denied"),
    CANCELLED("cancelled"),
    UNAVAILABLE("unavailable"),
    FAILED("failed"),
}

/**
 * What a plugin is asked to do: a `device.*` event, or [AUTHENTICATE] for the owner check at a
 * confirmation sheet, with its validated [context]. A `userPath` key is replaced by the text the
 * person typed there (`textPath` arrives as `text`), so a plugin never reads the scope.
 */
data class PluginRequest(
    val event: String,
    val context: JsonObject,
) {
    companion object {
        /** The owner check a sheet asks before it confirms (`confirmation.authenticate`); its context is `{"reason": <the sheet's title>}`. */
        const val AUTHENTICATE = "confirmation.authenticate"
    }
}

/** What a plugin answers: its [status], and on [PluginStatus.OK] the scalar [values] the event writes, by child name. */
data class PluginResult(val status: PluginStatus, val values: Map<String, JsonPrimitive> = emptyMap()) {
    override fun toString(): String = "PluginResult(status=$status, values=${values.keys})"
}

/** One installed capability: a request in, a status and scalar leaves out. It may throw; the core counts that as `failed`. */
fun interface DevicePlugin {
    suspend fun run(request: PluginRequest): PluginResult
}

/** The plugins a host installed, given to the shell as [com.orchel.core.shell.ShellAccounts] is. */
class ShellPlugins(val installed: Map<PluginName, DevicePlugin> = emptyMap())
