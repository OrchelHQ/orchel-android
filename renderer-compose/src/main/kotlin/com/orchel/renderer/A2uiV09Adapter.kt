package com.orchel.renderer

import androidx.a2ui.model.protocol.A2uiUpdateDataModelMessage
import com.orchel.core.expr.Expressions
import com.orchel.core.expr.toPlain
import com.orchel.core.profile.BaseProfile
import com.orchel.core.profile.BaseProfile.PropertyRule
import com.orchel.core.protocol.A2ui
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * The device's v0.9 adapter (a2ui-1-0): Orchel stores, serves, signs and validates A2UI 1.0, but the
 * AndroidX library the SDK draws through (`1.0.0-alpha03`, the library's version, not the wire's;
 * still `A2uiProtocolConstants.PROTOCOL_VERSION = "v0.9"`, read 16 December 2026) parses only the
 * v0.9 wire. Each message the validator accepted is converted here immediately before
 * the AndroidX processor, and nowhere else. **Deleted the day AndroidX ships a 1.0 renderer**: the
 * renderer then hands it the validated messages as they are.
 *
 * The conversion is decided by key, which 1.0 makes safe (a plain object may not carry an `@` key),
 * by the seam's table (`openspec/changes/a2ui-1-0/specs/a2ui-wire/spec.md` in the platform):
 * - a message's `version` `1.0` becomes `v0.9`;
 * - a binding `{"@path": p}` becomes `{"path": p}`, and an options binding (catalog-gaps)
 *   `{"@path": p, "label": l, "value": v}` becomes `{"items": {"path": p}, "label": l, "value": v}`;
 * - a call `{"@call": n, "args": {…}}` becomes `{"call": n, "args": {…}, "returnType": t}`, with `t`
 *   what the property it stands in asks for, else the catalog's `returnType` for `n`
 *   ([BaseProfile.functionReturnTypes]); `n` is its typed name ([Expressions.typedName]) where the two differ;
 * - a component's `@accessibility` and `@checks` become `accessibility` and `checks`, its `@metadata`
 *   is dropped, and a `@catalogId` equal to the surface's is dropped;
 * - an `updateDataModel` whose `value` is null (1.0's delete) omits `value` (v0.9's delete).
 *
 * A local action's arguments (the `args` of an action's `functionCall`) stay as written: the engine
 * hands them to the renderer unresolved and the host evaluates them with core's 1.0 evaluator, so a
 * binding in them must keep its 1.0 form. Data (an `updateDataModel`'s `value`) is never rewritten.
 *
 * What v0.9 cannot say is refused by the validator before anything gets here (`@index`, an escaped
 * `@@` key, another `@catalogId`, a `createSurface` with `components`, `dataModel` or `metadata`, the
 * function-call messages); meeting one here is a bug, so it throws rather than guess.
 */
internal object A2uiV09Adapter {
    /** The wire token the AndroidX processor reads. */
    const val V09 = "v0.9"

    private val forms = setOf("createSurface", "updateComponents", "updateDataModel", "deleteSurface")

    /** [message], a validated 1.0 message of a surface in catalog [catalogId], as v0.9. */
    fun message(message: JsonObject, catalogId: String = BaseProfile.catalogId): JsonObject {
        val form = message.keys.singleOrNull { it in forms }
        require(form != null && message.keys.all { it == "version" || it == form }) { "a2ui-1-0: no v0.9 form for message ${message.keys}" }
        require(message["version"] == null || message["version"] == JsonPrimitive(BaseProfile.PROTOCOL)) { "a2ui-1-0: not a ${BaseProfile.PROTOCOL} message" }
        val body = message.getValue(form) as JsonObject
        val converted = when (form) {
            "createSurface" -> {
                require(body.keys.all { it in setOf("surfaceId", "catalogId", "sendDataModel") }) { "a2ui-1-0: createSurface carries ${body.keys}" }
                body
            }
            "updateComponents" -> JsonObject(
                body.mapValues { (key, value) -> if (key == "components") JsonArray((value as JsonArray).map { component(it as JsonObject, catalogId) }) else value },
            )
            // 1.0 deletes with an explicit null; v0.9 by leaving `value` out. The value is data, never rewritten.
            "updateDataModel" -> if (body["value"] is JsonNull) JsonObject(body - "value") else body
            else -> body
        }
        return JsonObject(message + mapOf("version" to JsonPrimitive(V09), form to converted))
    }

    /**
     * A data-model write the device makes itself (a hydrated value, a draft, a computed path) as the
     * AndroidX message: a JSON null, 1.0's delete, is v0.9's omitted value, which the processor's
     * message holds as a null [A2uiUpdateDataModelMessage.value].
     */
    fun dataModelUpdate(surfaceId: String, path: String, value: JsonElement): A2uiUpdateDataModelMessage =
        A2uiUpdateDataModelMessage(surfaceId = surfaceId, path = path, value = value.takeUnless { it is JsonNull }?.toPlain())

    private fun component(component: JsonObject, catalogId: String): JsonObject = JsonObject(
        buildMap {
            val rules = (component["component"] as? JsonPrimitive)?.content?.let(BaseProfile.components::get)?.properties.orEmpty()
            for ((key, value) in component) {
                when (key) {
                    A2ui.ACCESSIBILITY -> put("accessibility", value(value))
                    A2ui.CHECKS -> put("checks", value(value))
                    A2ui.METADATA -> Unit
                    A2ui.CATALOG_ID -> require(value == JsonPrimitive(catalogId)) { "a2ui-1-0: a component in another catalog has no v0.9 form" }
                    else -> {
                        require(!key.startsWith("@")) { "a2ui-1-0: no v0.9 form for component key $key" }
                        put(key, value(value, rules[key]))
                    }
                }
            }
        },
    )

    /**
     * A dynamic value, at any depth: bindings and calls converted, anything else kept with its contents
     * converted, except a local action's (`functionCall`) arguments, kept as written. [rule] is the
     * catalog's rule for the property the value stands in, where it has one: it says what a call there answers.
     */
    fun value(value: JsonElement, rule: PropertyRule? = null): JsonElement = when (value) {
        is JsonArray -> JsonArray(value.map { value(it, rule) })
        is JsonObject -> when {
            A2ui.PATH in value && value.size > 1 && (value.keys - A2ui.PATH).all { it in BaseProfile.leafBindingKeys } -> JsonObject(
                // catalog-gaps: a leaf binding (an options binding, a calendar's date list). Its list is a
                // binding the engine resolves and keeps current; the leaves it names stay literal beside it.
                mapOf("items" to JsonObject(mapOf("path" to value.getValue(A2ui.PATH)))) + (value - A2ui.PATH),
            )
            A2ui.PATH in value -> {
                require(value.size == 1) { "a2ui-1-0: a binding carries ${value.keys}" }
                JsonObject(mapOf("path" to value.getValue(A2ui.PATH)))
            }
            A2ui.CALL in value -> call(value, convertArgs = true, asked = askedType(rule))
            else -> JsonObject(
                value.mapValues { (key, inner) ->
                    require(!key.startsWith("@")) { "a2ui-1-0: no v0.9 form for key $key" }
                    if (key == "functionCall" && A2ui.isCall(inner)) call(inner as JsonObject, convertArgs = false) else value(inner, inside(rule, key))
                },
            )
        }
        else -> value
    }

    /** The type a call must answer where [rule] stands, or null where the catalog takes no call. */
    private fun askedType(rule: PropertyRule?): String? = when (rule) {
        is PropertyRule.BindableText -> "string"
        is PropertyRule.DynamicBoolean -> "boolean"
        else -> null
    }

    /** The rule of [key] in an object where [rule] stands: a member's own, else the same rule (a size map's entries are ordinary values). */
    private fun inside(rule: PropertyRule?, key: String): PropertyRule? = when (rule) {
        is PropertyRule.ObjectList -> rule.fields[key]
        is PropertyRule.Object -> rule.fields[key]
        else -> rule
    }

    private fun call(call: JsonObject, convertArgs: Boolean, asked: String? = null): JsonObject {
        require(call.keys.all { it == A2ui.CALL || it == "args" }) { "a2ui-1-0: a call carries ${call.keys}" }
        val name = A2ui.callName(call)
        val declared = returnTypeOf(call)
        requireNotNull(declared) { "a2ui-1-0: the catalog declares no function $name" }
        val returnType = asked ?: declared
        // A function asked for another type than the catalog declares goes by its typed engine name (native-reach).
        val typed = name != null && BaseProfile.functionReturnTypes[name] != returnType
        return JsonObject(
            buildMap {
                put("call", JsonPrimitive(if (typed) Expressions.typedName(checkNotNull(name), returnType) else name))
                call["args"]?.let { put("args", if (convertArgs) value(it) else it) }
                put("returnType", JsonPrimitive(returnType))
            },
        )
    }

    /**
     * What a call answers, for v0.9's `returnType`: the catalog's own, or, for a function the catalog
     * types `any` (`if`), the one type its branches answer. v0.9 takes a call where a string, a
     * boolean or a number stands only when the call says it returns that, so an `if` typed `any` was
     * refused on the device in a `Text.text` the gate accepts, and the whole screen with it. So where
     * the property says what it takes ([askedType]), that is the type, whatever the branches are (a
     * path's is not known here, and two may differ); elsewhere, branches of no known type or of two
     * types leave `any`. The arguments are read as written, sealed or not.
     */
    private fun returnTypeOf(call: JsonObject): String? {
        val declared = A2ui.callName(call)?.let(BaseProfile.functionReturnTypes::get) ?: return null
        if (declared != ANY) return declared
        // The renderer seals a call's arguments before this adapter sees it ([Expressions.seal]).
        val written = call["args"] as? JsonObject ?: return declared
        val sealed = (written[Expressions.SEALED_ARGS] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val args = sealed?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() } ?: written
        val known = listOfNotNull(args["then"], args["else"]).mapNotNull(::typeOf).distinct()
        return known.singleOrNull() ?: declared
    }

    private fun typeOf(value: JsonElement): String? = when {
        value is JsonPrimitive && value.isString -> "string"
        value is JsonPrimitive && value.booleanOrNull != null -> "boolean"
        value is JsonPrimitive && value.doubleOrNull != null -> "number"
        value is JsonObject && A2ui.CALL in value -> returnTypeOf(value)?.takeUnless { it == ANY }
        else -> null
    }

    private const val ANY = "any"
}
