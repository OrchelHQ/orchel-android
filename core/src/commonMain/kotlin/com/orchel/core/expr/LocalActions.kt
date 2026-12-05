package com.orchel.core.expr

import com.orchel.core.protocol.A2ui
import com.orchel.core.state.ScopeState
import com.orchel.core.state.StatePaths
import com.orchel.core.state.Write
import com.orchel.core.state.Writer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * Local actions (expressions-and-local-actions; FR-T-05): `set`, `toggle`, `append` and `remove`,
 * a component's A2UI 1.0 `functionCall` (`{"@call": name, "args": {…}}`, no `returnType`; a2ui-1-0)
 * naming one declared path. Each becomes writes through the
 * state engine as the person (`user`), checked by the scope like any other write; positions in
 * a list are written again by the SDK. None makes a request.
 */
object LocalActions {
    val names: Set<String> = setOf("set", "toggle", "append", "remove")

    private val shapes: Map<String, Set<String>> = mapOf(
        "set" to setOf("path", "value"),
        "toggle" to setOf("path"),
        "append" to setOf("path", "value"),
        "remove" to setOf("path", "position"),
    )

    /** The argument names the local action [name] takes, or null for another name. */
    fun arguments(name: String): Set<String>? = shapes[name]

    /** The static check of a `functionCall`: null to accept, or the refusal code. */
    fun check(call: JsonElement?): String? {
        val obj = call as? JsonObject ?: return Expressions.FUNCTION_ARGS
        if (obj.keys.any { it !in setOf(A2ui.CALL, "args") }) return Expressions.FUNCTION_ARGS
        val name = (obj[A2ui.CALL] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return Expressions.FUNCTION_ARGS
        val shape = shapes[name] ?: return Expressions.FUNCTION_UNKNOWN
        val args = obj["args"] as? JsonObject ?: return Expressions.FUNCTION_ARGS
        if (args.keys != shape) return Expressions.FUNCTION_ARGS
        if (path(obj)?.let(absolute::matches) != true) return Expressions.FUNCTION_ARGS
        for (key in listOf("value", "position")) {
            val expression = args[key] ?: continue
            if (key == "value" && Expressions.isLiteralObject(expression)) continue
            Expressions.check(expression)?.let { return it }
        }
        return null
    }

    private val absolute = Regex("^(/[A-Za-z0-9_-]+)+$")

    fun name(call: JsonObject): String? = A2ui.callName(call)

    /** The literal path a local action names. */
    fun path(call: JsonObject): String? =
        ((call["args"] as? JsonObject)?.get("path") as? JsonPrimitive)?.takeIf { it.isString }?.content

    /**
     * The value [call] leaves at its path, given the [current] value there and the surface's data
     * [model] its value expressions read; null when it cannot apply (a toggle of a non-boolean, an
     * append to a non-list). A list it changes has every object item's `position` written again.
     */
    fun apply(call: JsonObject, current: JsonElement?, model: JsonElement): JsonElement? {
        val args = call["args"] as? JsonObject ?: return null
        fun value(key: String): JsonElement {
            val expression = args[key] ?: return JsonNull
            return if (Expressions.isLiteralObject(expression)) expression else Expressions.evaluate(expression, model)
        }
        val existing = current?.takeUnless { it is JsonNull }
        return when (name(call)) {
            "set" -> value("value")
            "toggle" -> when {
                existing == null -> JsonPrimitive(true)
                existing is JsonPrimitive && !existing.isString && existing.booleanOrNull != null -> JsonPrimitive(!existing.booleanOrNull!!)
                else -> null
            }
            "append" -> {
                val list = existing?.let { it as? JsonArray ?: return null } ?: JsonArray(emptyList())
                positioned(list + value("value"))
            }
            "remove" -> {
                val list = existing as? JsonArray ?: return existing
                val position = (value("position") as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull ?: return null
                val index = position.toInt().takeIf { it.toDouble() == position && it in list.indices } ?: return list
                positioned(list.filterIndexed { i, _ -> i != index })
            }
            else -> null
        }
    }

    private fun positioned(items: List<JsonElement>) = JsonArray(
        items.mapIndexed { i, item -> if (item is JsonObject) JsonObject(item + ("position" to JsonPrimitive(i))) else item },
    )

    /**
     * The writes that leave [value] at [pointer] in [state]: the person's members as `user`, and in
     * a list each member the SDK writes (a handle's `position`) written again by the SDK. A member
     * the scope does not declare is left to the scope's own check.
     */
    fun writes(state: ScopeState, pointer: String, value: JsonElement): List<Write> {
        if (value !is JsonArray) return listOf(Write(Writer.USER, pointer, value))
        val itemNode = StatePaths.nodeAt(state.schema.schema, "$pointer/*")
        val sdkMembers = (itemNode?.get("properties") as? JsonObject)
            ?.filterValues { (it as? JsonObject)?.let(StatePaths::writerOf) == Writer.SDK }?.keys.orEmpty()
        val items = value.map { item -> if (item is JsonObject) JsonObject(item - sdkMembers) else item }
        return buildList {
            add(Write(Writer.USER, pointer, JsonArray(items)))
            value.forEachIndexed { i, item ->
                for (member in sdkMembers) (item as? JsonObject)?.get(member)?.let { add(Write(Writer.SDK, "$pointer/$i/$member", it)) }
            }
        }
    }
}
