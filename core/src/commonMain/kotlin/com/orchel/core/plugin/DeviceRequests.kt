package com.orchel.core.plugin

import com.orchel.core.action.ActionQueue
import com.orchel.core.action.SheetCheck
import com.orchel.core.files.FileNames
import com.orchel.core.files.StoredFile
import com.orchel.core.files.pathOf
import com.orchel.core.state.StateEngine
import com.orchel.core.state.Write
import com.orchel.core.state.WriteResult
import com.orchel.core.state.Writer
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The device events of a shell's surfaces, run (device-capabilities): the core decides everything a
 * plugin does not. A request is checked again against the table and the surface's own scope, its typed
 * path is read as the person left it, the plugin runs on the shell's [scope] with no lock held, and what
 * it answers is written under the event's target as `sdk`, one unit: `status` always, the other children
 * only on `ok`. A plugin that throws is `failed`; one missing at run time is `unavailable`. One device
 * event at a time per stack entry: a second while one runs is ignored. No value is logged or counted.
 *
 * An app's own action (native-reach) runs the same way, as the plugin its event is named after; one that
 * answers a child its contract does not write, or a value of another type, is `failed`, and only the
 * status is written.
 *
 * `device.open` is given the file, not its address (app-files): [openStored] reads it as a picture's is
 * read, from the phone's private copy when there is one, and the plugin gets that copy with its name and
 * type. A value that is no stored file, one that is gone and one that could not be had are all `failed`.
 */
class DeviceRequests(
    private val plugins: ShellPlugins,
    private val scope: CoroutineScope,
    private val engine: StateEngine,
    /** The stored file a record's value names, on this phone; an app with no files of its own has none. */
    private val openStored: suspend (value: String?) -> StoredFile = { StoredFile.NotAFile },
    /** What was written of an entry's scope, by path, for the renderer; the shell drops it for an entry no longer on screen. */
    private val hydrate: (entry: String, written: Map<String, JsonElement>) -> Unit,
) {
    private val running = mutableSetOf<String>()

    /** Whether a device event of [entry] is running now. */
    fun busy(entry: String): Boolean = entry in running

    /**
     * Runs device event [name] raised on stack entry [entry] with [context] as the template wrote it;
     * [typed] reads the text the person typed at a path of that entry's scope (null for none). False
     * when nothing was started: another event, a context the scope does not take, or one already running.
     */
    fun run(entry: String, name: String, context: JsonObject, typed: (path: String) -> String?): Boolean {
        val event = DeviceEvents.table[name] ?: return false
        val state = engine.snapshot.value.surfaces[entry] ?: return false
        if (DeviceEvents.contextFinding(name, context, state.schema.schema) != null) return false
        if (entry in running) return false
        val plugin = DeviceEvents.pluginFor(name, context) ?: return false
        val request = requestOf(event, context, typed) { path -> state.read(path) } ?: return false
        // A value that is no number to call, address or place never reaches the plugin (base-reach).
        val sound = DeviceValues.hold(request)
        val into = (context["into"] as? JsonPrimitive)?.content
        running += entry
        scope.launch {
            val result = try {
                when {
                    !sound -> PluginResult(PluginStatus.FAILED)
                    name == DeviceEvents.OPEN -> open(plugin, request)
                    else -> answer(plugin, request).let { if (!plugin.own || DeviceEvents.mayAnswer(name, it)) it else PluginResult(PluginStatus.FAILED) }
                }
            } finally {
                running -= entry
            }
            if (into != null) write(entry, event, into, result)
        }
        return true
    }

    /**
     * The person pressed confirm on [actions]' open sheet, which asks the owner check: the check runs
     * with the sheet's title as its reason, and only a pass confirms that sheet. A failed or cancelled
     * check leaves the sheet open saying so, and one the device cannot run (no screen lock, no plugin)
     * leaves it open unable to confirm. Nothing starts while a check runs.
     */
    fun check(actions: ActionQueue) {
        val checking = actions.startCheck() ?: return
        scope.launch {
            val outcome = when (authenticate(checking.title)) {
                PluginStatus.OK -> null
                PluginStatus.UNAVAILABLE -> SheetCheck.UNAVAILABLE
                else -> SheetCheck.NOT_CONFIRMED
            }
            actions.checked(checking, outcome)
        }
    }

    /** The owner check a sheet asks before it confirms, with the sheet's title as the [reason] the OS shows. */
    suspend fun authenticate(reason: String): PluginStatus =
        answer(PluginName.BIOMETRICS, PluginRequest(PluginRequest.AUTHENTICATE, JsonObject(mapOf("reason" to JsonPrimitive(reason))))).status

    /** The file is fetched only for a plugin that is there to show it, and its address goes no further. */
    private suspend fun open(plugin: PluginName, request: PluginRequest): PluginResult {
        if (plugin !in plugins.installed) return PluginResult(PluginStatus.UNAVAILABLE)
        val value = (request.context[FILE] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val stored = openStored(value) as? StoredFile.Ready ?: return PluginResult(PluginStatus.FAILED)
        // The types a file field takes, and no other: the type picks which app is given the file.
        if (FileNames.extensionOf(stored.contentType) == null) return PluginResult(PluginStatus.FAILED)
        return answer(plugin, PluginRequest(request.event, JsonObject(request.context - FILE), OpenedFile(pathOf(stored.file), stored.name, stored.contentType)))
    }

    private suspend fun answer(plugin: PluginName, request: PluginRequest): PluginResult {
        val installed = plugins.installed[plugin] ?: return PluginResult(PluginStatus.UNAVAILABLE)
        return try {
            installed.run(request)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            PluginResult(PluginStatus.FAILED)
        }
    }

    /**
     * [context] with each path replaced by what is there (`textPath` becomes `text`), a row's by its
     * position, or null when nothing is left to do.
     */
    private fun requestOf(event: DeviceEvents.Event, context: JsonObject, typed: (String) -> String?, bound: (String) -> JsonElement?): PluginRequest? {
        val position = (context[DeviceEvents.POSITION] as? JsonPrimitive)?.content
        val out = linkedMapOf<String, JsonElement>()
        for ((key, value) in context) {
            when (event.context[key]) {
                DeviceEvents.Rule.Position -> Unit
                // native-reach: an own action's handler is given values only, never where they go.
                DeviceEvents.Rule.DeviceTarget -> if (!DeviceEvents.isOwn(event.name)) out[key] = value
                DeviceEvents.Rule.UserPath -> typed((value as JsonPrimitive).content)?.let { out[key.removeSuffix("Path")] = JsonPrimitive(it) }
                is DeviceEvents.Rule.BoundPath -> {
                    val path = (value as JsonPrimitive).content
                    val at = if ('*' in path) path.replace("*", position?.takeIf { it.toIntOrNull() != null } ?: return null) else path
                    (bound(at) as? JsonPrimitive)?.takeIf { it !is JsonNull }?.let { out[key.removeSuffix("Path")] = it }
                }
                else -> out[key] = value
            }
        }
        // Share with nothing typed and nothing else to share opens no sheet.
        if (event.oneOf.isNotEmpty() && event.oneOf.none { it.removeSuffix("Path") in out }) return null
        return PluginRequest(event.name, JsonObject(out))
    }

    private fun write(entry: String, event: DeviceEvents.Event, into: String, result: PluginResult) {
        val status = Write(Writer.SDK, "$into/$STATUS", JsonPrimitive(result.status.wire))
        val values = if (result.status == PluginStatus.OK) {
            result.values.filterKeys { it != STATUS && it in event.writes }.map { (child, value) -> Write(Writer.SDK, "$into/$child", value) }
        } else {
            emptyList()
        }
        val target = StateEngine.Target.Surface(entry)
        var written = values + status
        // A value the target's schema refuses is the plugin's failure, not the person's: only the status is written then.
        if (engine.write(target, written) !is WriteResult.Committed) {
            written = listOf(Write(Writer.SDK, "$into/$STATUS", JsonPrimitive(PluginStatus.FAILED.wire)))
            if (engine.write(target, written) !is WriteResult.Committed) return
        }
        hydrate(entry, written.associate { it.pointer to it.value })
    }

    private companion object {
        const val STATUS = "status"

        /** What `filePath` becomes once it is read. */
        const val FILE = "file"
    }
}
