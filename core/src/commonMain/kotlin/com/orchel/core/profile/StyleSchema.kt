package com.orchel.core.profile

import com.orchel.core.platform.CoreLock
import com.orchel.core.platform.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.math.floor

/**
 * A `style` or a `look` against the catalog's own definition (style-vocabulary, base@14): the
 * `$defs` entries a property of kind `style` reaches, compiled in from the synced catalog as it wrote
 * them ([BaseCatalogRules.STYLE_DEFS]), so the device judges a style by the platform's one definition
 * as `orchel_contracts.style_names.style_value_problem` does. It reads the subset of JSON Schema those
 * definitions use (`scripts/generate-profile-rules.py` refuses a definition that uses another keyword):
 * `$ref`, `oneOf`, `anyOf`, `type`, `const`, `enum`, `pattern`, the string, number and array bounds,
 * `properties`, `additionalProperties` (`false`, or census-batch-5's schema for a map's values),
 * `propertyNames` (census-batch-5), `required`, `items` and (census-batch-1, a dash only beside one
 * width) `if` with `then` and `else`. A keyword it does not read
 * refuses the value: it never passes what it cannot judge. A number past [MOST] is refused whatever the
 * definition says, since no platform's layout holds one.
 */
internal object StyleSchema {
    private val defs: JsonObject by lazy { Json.parseToJsonElement(BaseCatalogRules.STYLE_DEFS).jsonObject }

    private val patterns = HashMap<String, Regex>()
    private val patternsLock = CoreLock()

    /** Whether the catalog defines [def]. */
    fun has(def: String): Boolean = defs[def] is JsonObject

    /** Whether [value] is a value of the definition [def]; false for a definition the catalog lacks. */
    fun accepts(def: String, value: JsonElement): Boolean {
        val schema = defs[def] as? JsonObject ?: return false
        return valid(schema, value, 0)
    }

    private fun valid(schema: JsonObject, value: JsonElement, depth: Int): Boolean {
        if (depth > MAX_DEPTH) return false
        for ((keyword, rule) in schema) {
            val holds = when (keyword) {
                "description", "title", "then", "else" -> true
                // A value that holds `if` must hold `then`, one that does not `else` (each absent, nothing more).
                "if" -> {
                    val branch = if ((rule as? JsonObject)?.let { valid(it, value, depth + 1) } == true) schema["then"] else schema["else"]
                    (branch as? JsonObject)?.let { valid(it, value, depth + 1) } ?: true
                }
                "\$ref" -> ref(rule)?.let { valid(it, value, depth + 1) } ?: false
                "oneOf" -> (rule as? JsonArray)?.count { branch -> (branch as? JsonObject)?.let { valid(it, value, depth + 1) } == true } == 1
                "anyOf" -> (rule as? JsonArray)?.any { branch -> (branch as? JsonObject)?.let { valid(it, value, depth + 1) } == true } == true
                "type" -> typed(rule.string(), value)
                "const" -> value == rule
                "enum" -> (rule as? JsonArray)?.contains(value) == true
                "pattern" -> value.string()?.let { text -> rule.string()?.let { regex(it).containsMatchIn(text) } } ?: true
                "minLength" -> value.string()?.let { it.length >= rule.number()!! } ?: true
                "maxLength" -> value.string()?.let { it.length <= rule.number()!! } ?: true
                "minimum" -> value.number()?.let { it >= rule.number()!! } ?: true
                "maximum" -> value.number()?.let { it <= rule.number()!! } ?: true
                "exclusiveMinimum" -> value.number()?.let { it > rule.number()!! } ?: true
                "exclusiveMaximum" -> value.number()?.let { it < rule.number()!! } ?: true
                "minItems" -> (value as? JsonArray)?.let { it.size >= rule.number()!! } ?: true
                "maxItems" -> (value as? JsonArray)?.let { it.size <= rule.number()!! } ?: true
                "items" -> (value as? JsonArray)?.all { item -> (rule as? JsonObject)?.let { valid(it, item, depth + 1) } == true } ?: true
                "required" -> (value as? JsonObject)?.let { obj -> (rule as JsonArray).all { it.string() in obj } } ?: true
                "properties" -> (value as? JsonObject)?.let { obj ->
                    val props = rule as JsonObject
                    obj.all { (key, member) -> props[key]?.let { valid(it as JsonObject, member, depth + 1) } ?: true }
                } ?: true
                "additionalProperties" -> (value as? JsonObject)?.let { obj ->
                    val named = schema["properties"] as? JsonObject
                    val others = obj.filterKeys { named?.containsKey(it) != true }
                    when (rule) {
                        // A closed definition: `false`, every key one of `properties`.
                        is JsonPrimitive -> rule.booleanOrNull == false && others.isEmpty() || rule.booleanOrNull == true
                        // census-batch-5: a map (a look's `tones`): every other key's value holds the schema.
                        is JsonObject -> others.values.all { valid(rule, it, depth + 1) }
                        else -> false
                    }
                } ?: true
                // census-batch-5: every key of an object holds the schema, as a string (a map's keys: the tones' names).
                "propertyNames" -> (value as? JsonObject)?.let { obj -> obj.keys.all { key -> (rule as? JsonObject)?.let { valid(it, JsonPrimitive(key), depth + 1) } == true } } ?: true
                else -> false
            }
            if (!holds) return false
        }
        return true
    }

    private fun ref(rule: JsonElement): JsonObject? = rule.string()?.takeIf { it.startsWith(DEFS) }?.let { defs[it.removePrefix(DEFS)] as? JsonObject }

    private fun typed(type: String?, value: JsonElement): Boolean = when (type) {
        "object" -> value is JsonObject
        "array" -> value is JsonArray
        "string" -> value is JsonPrimitive && value.isString
        "boolean" -> value is JsonPrimitive && !value.isString && value !is JsonNull && value.booleanOrNull != null
        "number" -> value.number()?.let { it in -MOST..MOST } == true
        "integer" -> value.number()?.let { it == floor(it) && it in -MOST..MOST } == true
        else -> false
    }

    private fun regex(source: String): Regex = patternsLock.withLock { patterns.getOrPut(source) { Regex(source) } }

    private fun JsonElement.string(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonElement.number(): Double? = (this as? JsonPrimitive)?.takeIf { !it.isString && it !is JsonNull && it.booleanOrNull == null }?.doubleOrNull

    /** The most a style's number may be, either way: far past any screen, and inside what every layout engine counts in (`STYLE_MOST` in `style_names.py`). */
    const val MOST = 1_000_000.0

    private const val DEFS = "#/\$defs/"

    /** Deeper than any definition nests; a cycle of `$ref`s ends here, refused. */
    private const val MAX_DEPTH = 32
}
