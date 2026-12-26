package com.orchel.core.profile

import com.orchel.core.media.MediaSource
import com.orchel.core.pack.PackRecipe
import com.orchel.core.profile.BaseProfile.PropertyRule as R
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * An app's own catalog rules as JSON ([FORMAT]): the same [CatalogRules] the catalog compiler writes as
 * Kotlin for an Android host, for a host that can't compile Kotlin (iOS), handed to [BaseProfile.install]
 * the same way, once, before anything reads the catalog. The document mirrors the interface field by
 * field; a property rule is an object whose `kind` names its [R] case (`bindableText`, `enum`,
 * `dynamicNumber`, `input`, ...) and whose other members are that case's fields. Every component also
 * takes `weight` and `visible`, as the compiler gives every component, unless the document says otherwise.
 *
 * The document comes from the app's own binary, never the network; it is still read as a unit, bounded
 * by [MAX_CHARS], and refused whole on the first thing that doesn't fit.
 */
object CatalogRulesJson {
    const val FORMAT = "orchel.catalog-rules/1"
    const val MAX_CHARS = 1_048_576

    /** The rules read, or why the document was refused (null when read). */
    class Parsed internal constructor(val rules: CatalogRules?, val detail: String?)

    private val json = Json { ignoreUnknownKeys = false }

    fun parse(text: String): Parsed = try {
        require(text.length <= MAX_CHARS) { "the document is over $MAX_CHARS characters" }
        Parsed(read(Json.parseToJsonElement(text).obj("the document")), null)
    } catch (e: IllegalArgumentException) {
        Parsed(null, e.message ?: "the document is not $FORMAT")
    } catch (e: kotlinx.serialization.SerializationException) {
        Parsed(null, e.message ?: "the document is not JSON")
    }

    private class Read(
        override val catalogId: String,
        override val components: Map<String, BaseProfile.ComponentRule>,
        override val recipeContracts: Map<String, BaseProfile.RecipeContract>,
        override val twoWay: List<BaseProfile.TwoWayInput>,
        override val privateText: Set<String>,
        override val defaultRecipes: Map<String, PackRecipe>,
        override val mediaOrigins: List<String>?,
        override val linkOrigins: List<String>?,
        override val actions: Map<String, String>,
        override val functions: Map<String, String>,
    ) : CatalogRules

    private fun read(doc: JsonObject): CatalogRules {
        require(doc.string("format") == FORMAT) { "format must be $FORMAT" }
        val catalogId = doc.string("catalogId")
        require(catalogId.isNotBlank()) { "catalogId is empty" }
        val components = doc.obj("components").mapValuesOrdered { name, value -> component(name, value.obj(name)) }
        val contracts = doc.optObj("recipeContracts").mapValuesOrdered { name, value -> contract(name, value.obj(name)) }
        val twoWay = doc.optArray("twoWay").map { element ->
            val entry = element.obj("twoWay")
            BaseProfile.TwoWayInput(
                component = entry.string("component"),
                property = entry.string("property"),
                valueType = valueType(entry.string("valueType")),
                stringWhen = entry.optStringMap("stringWhen"),
            )
        }
        val privateText = doc.optArray("privateText").map { it.text("privateText") }.toSet()
        val recipes = doc.optObj("defaultRecipes").mapValuesOrdered { _, value -> json.decodeFromJsonElement(PackRecipe.serializer(), value) }
        for (input in twoWay) {
            val rule = components[input.component]?.properties?.get(input.property)
            require(rule is R.InputBinding) { "twoWay ${input.component}.${input.property} is not an input of the catalog" }
        }
        for (name in contracts.keys + recipes.keys) require(name in components) { "$name has a recipe but is not a component" }
        return Read(
            catalogId = catalogId,
            components = components,
            recipeContracts = contracts,
            twoWay = twoWay,
            privateText = privateText,
            defaultRecipes = recipes,
            mediaOrigins = doc.optStringList("mediaOrigins"),
            linkOrigins = doc.optStringList("linkOrigins"),
            // native-reach: each entry as the manifest holds it, read by the one parser at install.
            actions = doc.optObj("actions").mapValuesOrdered { name, value -> value.obj(name).toString() },
            functions = doc.optObj("functions").mapValuesOrdered { name, value -> value.obj(name).toString() },
        )
    }

    private fun component(name: String, doc: JsonObject): BaseProfile.ComponentRule {
        val properties = LinkedHashMap(doc.obj("properties").mapValuesOrdered { key, value -> rule("$name.$key", value.obj("$name.$key")) })
        properties.getOrPut("weight") { R.Weight }
        properties.getOrPut("visible") { R.DynamicBoolean(allowCall = true) }
        val required = doc.optArray("required").map { it.text("$name.required") }.toSet()
        val unknown = required - properties.keys
        require(unknown.isEmpty()) { "$name requires $unknown, which it does not take" }
        return BaseProfile.ComponentRule(properties, required)
    }

    private fun contract(name: String, doc: JsonObject): BaseProfile.RecipeContract {
        val floors = doc.optObj("floors").mapValuesOrdered { part, value -> value.int("$name.floors.$part") }
        val interactiveFloor = doc["interactiveFloor"]?.int("$name.interactiveFloor") ?: 0
        return BaseProfile.RecipeContract(
            parts = doc.obj("parts").mapValuesOrdered { part, value -> value.flag("$name.parts.$part") },
            states = doc.optArray("states").map { it.text("$name.states") },
            variants = doc.optArray("variants").map { it.text("$name.variants") }.toSet(),
            floors = floors,
            interactiveFloor = interactiveFloor,
            // iOS's own floors (44 pt where Android's are 48); rules written before them hold iOS to Android's.
            iosFloors = if (doc["iosFloors"] == null) floors
            else doc.optObj("iosFloors").mapValuesOrdered { part, value -> value.int("$name.iosFloors.$part") },
            iosInteractiveFloor = doc["iosInteractiveFloor"]?.int("$name.iosInteractiveFloor") ?: interactiveFloor,
        )
    }

    private fun rule(at: String, doc: JsonObject): R = when (val kind = doc.string("kind")) {
        "enum" -> R.Enum(doc.array("values").map { it.text("$at.values") }.toSet().also { require(it.isNotEmpty()) { "$at has no values" } })
        "bindableText" -> R.BindableText(doc.getValue("maxLength").int("$at.maxLength"), doc.optFlag("allowCall"), minLength = doc["minLength"]?.int("$at.minLength") ?: 0)
        "literalString" -> R.LiteralString(
            minLength = doc["minLength"]?.int("$at.minLength") ?: 0,
            maxLength = doc.getValue("maxLength").int("$at.maxLength"),
            pattern = doc["pattern"]?.takeUnless { it is JsonNull }?.text("$at.pattern"),
        )
        "number" -> R.Number(doc.optDouble("minimum"), doc.optDouble("maximum"), doc.optFlag("integer"))
        "dynamicNumber" -> R.DynamicNumber(doc.optDouble("minimum"), doc.optDouble("maximum"), doc.optFlag("integer"))
        "flag" -> R.Flag
        "dynamicBoolean" -> R.DynamicBoolean(doc.optFlag("allowCall"))
        "childList" -> R.ChildList
        "componentId" -> R.ComponentId
        "action" -> R.Action
        "input" -> R.InputBinding(
            valueType = valueType(doc.string("valueType")),
            readOnlyWhen = doc["readOnlyWhen"]?.takeUnless { it is JsonNull }?.text("$at.readOnlyWhen"),
            stringWhen = doc.optStringMap("stringWhen"),
        )
        "mediaUrl" -> R.MediaUrl(
            sources = doc.array("sources").map { source ->
                val wire = source.text("$at.sources")
                requireNotNull(MediaSource.entries.firstOrNull { it.wire == wire }) { "$at names an unknown media source $wire" }
            }.toSet(),
            allowBinding = doc.optFlag("allowBinding"),
        )
        "icon" -> R.Icon
        "objectList" -> R.ObjectList(
            fields = doc.obj("fields").mapValuesOrdered { key, value -> rule("$at.$key", value.obj("$at.$key")) },
            required = doc.optArray("required").map { it.text("$at.required") }.toSet(),
            minItems = doc["minItems"]?.int("$at.minItems") ?: 0,
            maxItems = doc.getValue("maxItems").int("$at.maxItems"),
            allowBinding = doc.optFlag("allowBinding"),
        )
        "listBinding" -> R.ListBinding(doc.string("item"), doc.optArray("leaves").map { it.text("$at.leaves") })
        "weight" -> R.Weight
        else -> throw IllegalArgumentException("$at has an unknown kind $kind")
    }

    private fun valueType(wire: String) = requireNotNull(ValueType.of(wire)) { "unknown value type $wire" }

    // Reading -------------------------------------------------------------------------------------

    private fun <T> JsonObject.mapValuesOrdered(transform: (String, JsonElement) -> T): Map<String, T> =
        entries.associateTo(LinkedHashMap()) { (key, value) -> key to transform(key, value) }

    private fun JsonElement.obj(at: String): JsonObject = this as? JsonObject ?: throw IllegalArgumentException("$at must be an object")
    private fun JsonElement.text(at: String): String =
        (this as? JsonPrimitive)?.takeIf { it.isString }?.content ?: throw IllegalArgumentException("$at must be a string")
    private fun JsonElement.int(at: String): Int = (this as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
        ?: throw IllegalArgumentException("$at must be an integer")
    private fun JsonElement.flag(at: String): Boolean = (this as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull
        ?: throw IllegalArgumentException("$at must be true or false")

    private fun JsonObject.string(key: String): String = (this[key] ?: throw IllegalArgumentException("$key is missing")).text(key)
    private fun JsonObject.obj(key: String): JsonObject = (this[key] ?: throw IllegalArgumentException("$key is missing")).obj(key)
    private fun JsonObject.array(key: String): JsonArray = this[key] as? JsonArray ?: throw IllegalArgumentException("$key must be an array")
    private fun JsonObject.optObj(key: String): JsonObject = this[key]?.takeUnless { it is JsonNull }?.obj(key) ?: JsonObject(emptyMap())
    private fun JsonObject.optArray(key: String): JsonArray = this[key]?.takeUnless { it is JsonNull }?.let { it as? JsonArray ?: throw IllegalArgumentException("$key must be an array") } ?: JsonArray(emptyList())
    private fun JsonObject.optFlag(key: String): Boolean = this[key]?.flag(key) ?: false
    private fun JsonObject.optDouble(key: String): Double? = this[key]?.takeUnless { it is JsonNull }?.let {
        (it as? JsonPrimitive)?.takeUnless { p -> p.isString }?.doubleOrNull ?: throw IllegalArgumentException("$key must be a number")
    }
    private fun JsonObject.optStringList(key: String): List<String>? = this[key]?.takeUnless { it is JsonNull }?.jsonArray?.map { it.text(key) }
    private fun JsonObject.optStringMap(key: String): Map<String, String>? =
        this[key]?.takeUnless { it is JsonNull }?.jsonObject?.mapValuesOrdered { k, v -> v.text("$key.$k") }
}
