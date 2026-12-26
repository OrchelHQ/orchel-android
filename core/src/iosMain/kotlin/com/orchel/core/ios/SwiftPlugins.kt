package com.orchel.core.ios

import com.orchel.core.plugin.DevicePlugin
import com.orchel.core.plugin.PluginName
import com.orchel.core.plugin.PluginResult
import com.orchel.core.plugin.PluginStatus
import com.orchel.core.plugin.ShellPlugins
import kotlin.concurrent.AtomicInt
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Swift's [ShellPlugin]s as the core's [ShellPlugins] (device-capabilities): each request goes to Swift
 * as JSON text and its one answer comes back the same way. A name the core does not know, or a second
 * plugin of one name, is ignored; an answer that is not a result is `failed`.
 */
internal object SwiftPlugins {
    private val json = Json { ignoreUnknownKeys = false }

    fun of(plugins: List<ShellPlugin>): ShellPlugins {
        val installed = linkedMapOf<PluginName, DevicePlugin>()
        for (plugin in plugins) {
            val name = PluginName.of(plugin.name) ?: continue
            if (name !in installed) installed[name] = adapter(plugin)
        }
        return ShellPlugins(installed)
    }

    private fun adapter(plugin: ShellPlugin) = DevicePlugin { request ->
        val text = JsonObject(
            buildMap {
                put("event", JsonPrimitive(request.event))
                put("context", request.context)
                request.file?.let { put("file", JsonObject(mapOf("path" to it.path, "name" to it.name, "contentType" to it.contentType).mapValues { (_, text) -> JsonPrimitive(text) })) }
            },
        ).toString()
        suspendCancellableCoroutine { waiting ->
            val answered = AtomicInt(0)
            plugin.run(text) { answer ->
                // Swift calls once; a second call, or one after the shell went, changes nothing.
                if (answered.compareAndSet(0, 1) && waiting.isActive) waiting.resume(result(answer))
            }
        }
    }

    /** [text] as a result: `{"status": <wire>, "values": {<child>: <scalar>}}`, values optional; anything else is `failed`. */
    internal fun result(text: String): PluginResult {
        val parsed = try {
            json.parseToJsonElement(text) as? JsonObject
        } catch (_: SerializationException) {
            null
        } ?: return PluginResult(PluginStatus.FAILED)
        if (!setOf("status", "values").containsAll(parsed.keys)) return PluginResult(PluginStatus.FAILED)
        val wire = (parsed["status"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val status = PluginStatus.entries.firstOrNull { it.wire == wire } ?: return PluginResult(PluginStatus.FAILED)
        val values = when (val v = parsed["values"]) {
            null -> emptyMap()
            is JsonObject -> v.mapValues { (_, value) -> (value as? JsonPrimitive)?.takeIf { it !is JsonNull } ?: return PluginResult(PluginStatus.FAILED) }
            else -> return PluginResult(PluginStatus.FAILED)
        }
        return PluginResult(status, values)
    }
}
