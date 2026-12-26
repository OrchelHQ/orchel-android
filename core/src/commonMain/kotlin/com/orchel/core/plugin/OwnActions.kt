package com.orchel.core.plugin

import com.orchel.core.plugin.DeviceEvents.Needs
import com.orchel.core.plugin.DeviceEvents.Rule
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/**
 * An app's own device action (native-reach) as a row of the device's one event table: its entry of the
 * project manifest's `deviceEvents`, read by this one parser on both platforms, so a screen raising it
 * is judged and run as one raising the base's. The entry comes from the app's own binary, generated
 * from the action's contract; anything that is not one refuses the app's catalog at install.
 */
object OwnActions {
    private val ENTRY = setOf("plugin", "required", "context", "writes", "private")
    private val SCALARS = setOf("string", "number", "integer")

    /** The [entry] (JSON text) of the own action [name] (`app.<name>`) as the table's row; throws [IllegalArgumentException] naming what does not fit. */
    fun parse(name: String, entry: String): DeviceEvents.Event {
        require(DeviceEvents.isOwn(name)) { "$name is not an own action's name (app.<name>)" }
        val doc = try {
            Json.parseToJsonElement(entry)
        } catch (_: SerializationException) {
            null
        } as? JsonObject
        requireNotNull(doc) { "$name is not a JSON object" }
        require(ENTRY.containsAll(doc.keys)) { "$name has unknown members ${doc.keys - ENTRY}" }
        require(doc["plugin"].text(name) == name) { "$name names another plugin than itself" }
        val context = doc["context"].members(name).mapValues { (key, rule) -> ruleOf("$name.$key", rule) }
        require(context.filterValues { it == Rule.DeviceTarget }.size <= 1) { "$name writes under more than one target" }
        val writes = doc["writes"].members(name).mapValues { (child, type) -> type.text("$name.$child") }
        require(writes.isEmpty() || writes["status"] == "string") { "$name writes no status" }
        require(SCALARS.containsAll(writes.values)) { "$name writes a type that is none of $SCALARS" }
        val required = doc["required"].names(name)
        require(context.keys.containsAll(required)) { "$name asks for ${required - context.keys}, which it does not take" }
        val private = doc["private"]?.let { requireNotNull((it as? JsonPrimitive)?.takeUnless(JsonPrimitive::isString)?.booleanOrNull) { "$name.private is not true or false" } } ?: false
        return DeviceEvents.Event(name, Needs.One(PluginName(name)), required, context = context, writes = writes, private = private)
    }

    /** A context key's rule: of the manifest's, those an own action may use (never a URL, a pattern or a device id). */
    private fun ruleOf(at: String, rule: JsonElement): Rule {
        if (rule is JsonPrimitive) {
            return when (val kind = rule.text(at)) {
                "userPath" -> Rule.UserPath
                "boundPath" -> Rule.BoundPath()
                "boundNumberPath" -> Rule.BoundPath(number = true)
                "position" -> Rule.Position
                "deviceTarget" -> Rule.DeviceTarget
                else -> throw IllegalArgumentException("$at has a rule an own action does not take: $kind")
            }
        }
        val (kind, value) = requireNotNull((rule as? JsonObject)?.entries?.singleOrNull()) { "$at has no single rule" }
        return when (kind) {
            "enum" -> Rule.OneOf(value.names(at).also { require(it.isNotEmpty()) { "$at has no values" } })
            "integer" -> {
                val bounds = (value as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeUnless(JsonPrimitive::isString)?.longOrNull }
                require(bounds?.size == 2 && value.size == 2 && bounds[0] <= bounds[1]) { "$at has no range" }
                Rule.Integer(bounds[0], bounds[1])
            }
            "text" -> Rule.Text(requireNotNull((value as? JsonPrimitive)?.takeUnless(JsonPrimitive::isString)?.intOrNull?.takeIf { it > 0 }) { "$at has no length" })
            else -> throw IllegalArgumentException("$at has a rule an own action does not take: $kind")
        }
    }

    private fun JsonElement?.text(at: String): String = requireNotNull((this as? JsonPrimitive)?.takeIf { it.isString }?.content) { "$at is not text" }

    private fun JsonElement?.members(at: String): Map<String, JsonElement> = if (this == null) emptyMap() else requireNotNull(this as? JsonObject) { "$at is not an object" }

    private fun JsonElement?.names(at: String): List<String> = if (this == null) emptyList() else requireNotNull(this as? JsonArray) { "$at is not a list" }.map { it.text(at) }
}
