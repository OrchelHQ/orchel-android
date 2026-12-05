package com.orchel.core.plugin

import com.orchel.core.action.ActionQueue
import com.orchel.core.action.SheetCheck
import com.orchel.core.state.StateEngine
import com.orchel.core.state.Write
import com.orchel.core.state.WriteResult
import com.orchel.core.state.Writer
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The device events of a shell's surfaces, run (device-capabilities): the core decides everything a
 * plugin does not. A request is checked again against the table and the surface's own scope, its typed
 * path is read as the person left it, the plugin runs on the shell's [scope] with no lock held, and what
 * it answers is written under the event's target as `sdk`, one unit: `status` always, the other children
 * only on `ok`. A plugin that throws is `failed`; one missing at run time is `unavailable`. One device
 * event at a time per stack entry: a second while one runs is ignored. No value is logged or counted.
 */
class DeviceRequests(
    private val plugins: ShellPlugins,
    private val scope: CoroutineScope,
    private val engine: StateEngine,
    /** What was written at a path of an entry's scope, for the renderer; the shell drops it for an entry no longer on screen. */
    private val hydrate: (entry: String, path: String, value: JsonElement) -> Unit,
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
        val request = requestOf(event, context, typed) ?: return false
        val into = (context["into"] as? JsonPrimitive)?.content
        running += entry
        scope.launch {
            val result = try {
                answer(plugin, request)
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

    /** [context] with each typed path replaced by what is typed there (`textPath` becomes `text`), or null when nothing is left to do. */
    private fun requestOf(event: DeviceEvents.Event, context: JsonObject, typed: (String) -> String?): PluginRequest? {
        val out = linkedMapOf<String, JsonElement>()
        for ((key, value) in context) {
            if (event.context[key] != DeviceEvents.Rule.UserPath) {
                out[key] = value
                continue
            }
            val text = typed((value as JsonPrimitive).content) ?: continue
            out[key.removeSuffix("Path")] = JsonPrimitive(text)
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
        for (write in written) hydrate(entry, write.pointer, write.value)
    }

    private companion object {
        const val STATUS = "status"
    }
}
