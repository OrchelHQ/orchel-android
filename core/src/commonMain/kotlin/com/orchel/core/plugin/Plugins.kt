package com.orchel.core.plugin

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * One native capability (device-capabilities; FR-K-13), by its wire name. An app adds the ones it uses
 * to its own host, one Android module or iOS Swift package target each, so its build declares only their
 * permissions; the build advertises what it installed and never what the person granted. An app's own
 * device action (native-reach) is one more, named as its event is (`app.<name>`): it comes with the
 * app's catalog and is matched by its contract's digest, so it is never advertised as a plugin.
 */
data class PluginName(val wire: String) {
    /** Whether this is an app's own action's ([DeviceEvents.isOwn]). */
    val own: Boolean get() = DeviceEvents.isOwn(wire)

    override fun toString(): String = wire

    companion object {
        val BIOMETRICS = PluginName("biometrics")
        val BLUETOOTH = PluginName("bluetooth")
        val CAMERA = PluginName("camera")
        val FILES = PluginName("files")
        val HANDOFF = PluginName("handoff")
        val HAPTICS = PluginName("haptics")
        val LOCATION = PluginName("location")
        val NOTIFICATIONS = PluginName("notifications")
        val PHOTOS = PluginName("photos")
        val REVIEW = PluginName("review")
        val SCANNER = PluginName("scanner")
        val SHARE = PluginName("share")

        /** The base profile's plugins, in the contract's sorted order. */
        val base: Set<PluginName> = linkedSetOf(
            BIOMETRICS, BLUETOOTH, CAMERA, FILES, HANDOFF, HAPTICS, LOCATION, NOTIFICATIONS, PHOTOS, REVIEW, SCANNER, SHARE,
        )

        /** The base plugin or the own action's of the name [wire]; null for any other. */
        fun of(wire: String?): PluginName? = base.firstOrNull { it.wire == wire } ?: wire?.let(::PluginName)?.takeIf { it.own }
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
 * confirmation sheet, with its validated [context]. A `userPath` or `boundPath` key is replaced by the
 * value there (`textPath` arrives as `text`, a row's `position` is gone), so a plugin never reads the
 * scope; a number to call, an address and a coordinate were checked for their kind ([DeviceValues]).
 * `device.open` names no path and no address of the file: it is [file], already on the phone (app-files).
 */
data class PluginRequest(
    val event: String,
    val context: JsonObject,
    val file: OpenedFile? = null,
) {
    /** No value of it is printed. */
    override fun toString(): String = "PluginRequest(event=$event, keys=${context.keys})"

    companion object {
        /** The owner check a sheet asks before it confirms (`confirmation.authenticate`); its context is `{"reason": <the sheet's title>}`. */
        const val AUTHENTICATE = "confirmation.authenticate"
    }
}

/**
 * The file `device.open` shows (app-files): the phone's own private copy at [path], which the plugin
 * reads and never changes, moves or keeps, the [name] it was sent under and its [contentType] as the
 * backend found it. The copy goes when its person signs out.
 */
data class OpenedFile(val path: String, val name: String, val contentType: String) {
    override fun toString(): String = "OpenedFile"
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
