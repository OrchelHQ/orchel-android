package com.orchel.core.icons

import com.orchel.core.profile.BaseProfile
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Every icon a template's components name (bundle-icons), read from the catalog's rules: each
 * property whose rule is an icon (`$defs.IconName`), in a component or inside its object lists and
 * objects (a ListItem's swipe actions, a NavigationBar's items, a ChoicePicker's options), as the
 * platform's `orchel_contracts.icons.icon_values` walks them. Icon names are never bound to data, so
 * every one is a literal here.
 */
object IconValues {
    /** Each icon name in [components] with its pointer segments from the template (`components/<i>/<property>/…`). */
    fun of(components: List<JsonObject>): List<Pair<String, List<String>>> = buildList {
        components.forEachIndexed { position, component ->
            val type = (component["component"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return@forEachIndexed
            val rule = BaseProfile.components[type] ?: return@forEachIndexed
            walk(component, rule.properties, listOf("components", position.toString()), this)
        }
    }

    private fun walk(value: JsonObject, fields: Map<String, BaseProfile.PropertyRule>, at: List<String>, out: MutableList<Pair<String, List<String>>>) {
        for ((key, rule) in fields) {
            val held = value[key] ?: continue
            val here = at + key
            when (rule) {
                BaseProfile.PropertyRule.Icon -> (held as? JsonPrimitive)?.takeIf { it.isString }?.let { out += it.content to here }
                is BaseProfile.PropertyRule.ObjectList -> (held as? JsonArray)?.forEachIndexed { i, item ->
                    (item as? JsonObject)?.let { walk(it, rule.fields, here + i.toString(), out) }
                }
                is BaseProfile.PropertyRule.Object -> (held as? JsonObject)?.let { walk(it, rule.fields, here, out) }
                else -> Unit
            }
        }
    }
}
