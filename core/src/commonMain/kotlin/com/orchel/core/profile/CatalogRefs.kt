package com.orchel.core.profile

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * What a component refers to, by the kinds of its properties (catalog-base-components): the ids of
 * the components it draws and the actions it can dispatch. The graph walk, the unknown-child and
 * budget checks, list templates, the action checks and the state stage all read these, so a Modal's
 * trigger, a Tab's child or a Menu item's action counts as a Card's child or a Button's action does.
 * Mirrors `component_refs` in `orchel_contracts/catalog.py`.
 */
object CatalogRefs {
    /**
     * A referenced component [id], the list path its template repeats over (null outside a template),
     * and the [slot] it sits in: the property, or `property.field` for an objectList item's field.
     */
    data class Ref(val id: String, val listPath: String?, val slot: String)

    /**
     * Every id [component] refers to, in property order: each `componentId` and `childList` property
     * and each `componentId` field of an `objectList` item. A component of an unknown type refers
     * through `child` and `children` only (it is refused by its shape anyway).
     */
    fun refs(component: JsonObject): List<Ref> = buildList {
        val rules = BaseProfile.components[component.str("component")]?.properties
        for ((key, value) in component) {
            if (key == "id" || key == "component") continue
            val rule = rules?.get(key) ?: when (key) {
                "child" -> BaseProfile.PropertyRule.ComponentId
                "children" -> BaseProfile.PropertyRule.ChildList
                else -> null
            }
            when (rule) {
                BaseProfile.PropertyRule.ComponentId -> value.str()?.let { add(Ref(it, null, key)) }
                BaseProfile.PropertyRule.ChildList -> when (value) {
                    is JsonArray -> value.forEach { child -> child.str()?.let { add(Ref(it, null, key)) } }
                    is JsonObject -> value["componentId"].str()?.let { add(Ref(it, value["path"].str(), key)) }
                    else -> Unit
                }
                is BaseProfile.PropertyRule.ObjectList -> {
                    val idFields = rule.fields.filterValues { it == BaseProfile.PropertyRule.ComponentId }.keys
                    for (item in value as? JsonArray ?: continue) {
                        val entry = item as? JsonObject ?: continue
                        for (field in idFields) entry[field].str()?.let { add(Ref(it, null, "$key.$field")) }
                    }
                }
                else -> Unit
            }
        }
    }

    /** Every component a definition's [messages] declare, in order. */
    fun components(messages: List<JsonObject>): List<JsonObject> = messages.flatMap { message ->
        ((message["updateComponents"] as? JsonObject)?.get("components") as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
    }

    /** The ids alone, as the graph walk reads them. */
    fun children(component: JsonObject): List<String> = refs(component).map { it.id }

    /** The ids in [component]'s `childList` properties, fixed or a template's: what it lays out in order, not a `List.empty` or a Modal's trigger. */
    fun listed(component: JsonObject): List<String> {
        val rules = BaseProfile.components[component.str("component")]?.properties.orEmpty()
        return rules.filterValues { it == BaseProfile.PropertyRule.ChildList }.keys.flatMap { key ->
            when (val value = component[key]) {
                is JsonArray -> value.mapNotNull { it.str() }
                is JsonObject -> listOfNotNull(value["componentId"].str())
                else -> emptyList()
            }
        }
    }

    /**
     * Every action [component] can dispatch, with where it sits: each `action` property, each `action`
     * field of an `objectList` item (a Menu's or a NavigationBar's items), and (catalog-range) each one
     * inside an `object` property's fields (a ListItem's swipe actions).
     */
    fun actions(component: JsonObject): List<JsonElement> = buildList {
        val rules = BaseProfile.components[component.str("component")]?.properties
        fun visit(rule: BaseProfile.PropertyRule?, value: JsonElement) {
            when (rule) {
                BaseProfile.PropertyRule.Action -> add(value)
                is BaseProfile.PropertyRule.ObjectList -> for (item in value as? JsonArray ?: return) {
                    val entry = item as? JsonObject ?: continue
                    for ((field, member) in entry) visit(rule.fields[field], member)
                }
                is BaseProfile.PropertyRule.Object -> for ((field, member) in value as? JsonObject ?: return) visit(rule.fields[field], member)
                else -> Unit
            }
        }
        for ((key, value) in component) {
            if (key == "id" || key == "component") continue
            visit(rules?.get(key) ?: if (key == "action") BaseProfile.PropertyRule.Action else null, value)
        }
    }

    private fun JsonObject.str(key: String): String? = this[key].str()

    private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
}
