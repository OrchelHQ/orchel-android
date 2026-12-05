package com.orchel.core.expr

import com.orchel.core.profile.BaseProfile
import com.orchel.core.state.SizeClass
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Per-size maps (window-size): a sizeable property may take `{"compact": 2, "expanded": 4}`, keys a
 * non-empty subset of the three size classes and nothing else, each value of the property's ordinary
 * type. The device resolves it against `/window/width` before the value reaches the component, and
 * again when the width class changes. A map is a static table, not a call: it does not count against
 * the expression bounds, and the values inside it are checked as the property's ordinary values.
 *
 * Only the properties the catalog marks `orchel_sizeable` (a component's `metadata.extensions`, a2ui-1-0) take one ([sizeable]): the base's marks, and
 * an app's own components' `visible` and `weight`; a map anywhere else is `SIZE_MAP_UNSUPPORTED`, the
 * code the platform's shared finding registry holds.
 */
object SizeMaps {
    private val keys: Set<String> = SizeClass.entries.map { it.wire }.toSet()

    /**
     * Whether `component.property` takes a size map: the base catalog's `orchel_sizeable` marks, as
     * the manifest's `sizeable` generates them into the profile rules (`columns`, `spacing`,
     * `direction`, `justify`, `align`, and every component's `weight` and `visible`), and an installed
     * catalog's own components' `weight` and `visible` (base-refresh), which the platform marks too.
     */
    fun sizeable(component: String, property: String): Boolean = "$component.$property" in BaseProfile.sizeableDestinations

    /** Whether [value] is shaped as a size map: an object whose keys are a non-empty subset of the size classes. */
    fun isMap(value: JsonElement?): Boolean = value is JsonObject && value.isNotEmpty() && value.keys.all { it in keys }

    /**
     * The entry of [map] for [width]; a missing size takes the nearest declared one, the smaller on a
     * tie: medium falls back to compact, then expanded; compact to medium, then expanded; expanded to
     * medium, then compact.
     */
    fun resolve(map: JsonObject, width: SizeClass): JsonElement? {
        val order = when (width) {
            SizeClass.COMPACT -> listOf(SizeClass.COMPACT, SizeClass.MEDIUM, SizeClass.EXPANDED)
            SizeClass.MEDIUM -> listOf(SizeClass.MEDIUM, SizeClass.COMPACT, SizeClass.EXPANDED)
            SizeClass.EXPANDED -> listOf(SizeClass.EXPANDED, SizeClass.MEDIUM, SizeClass.COMPACT)
        }
        return order.firstNotNullOfOrNull { map[it.wire] }
    }

    /** [value] resolved for [width] when it is a size map, else as it is. */
    fun resolveValue(value: JsonElement, width: SizeClass): JsonElement =
        if (isMap(value)) resolve(value as JsonObject, width) ?: value else value

    /** Whether any sizeable property of [component] holds a map. */
    fun hasMap(component: JsonObject): Boolean {
        val type = (component["component"] as? JsonPrimitive)?.content ?: return false
        return component.any { (key, value) -> sizeable(type, key) && isMap(value) }
    }

    /** [component] with each sizeable property's map resolved for [width]; the same object when it has none. */
    fun resolveComponent(component: JsonObject, width: SizeClass): JsonObject {
        if (!hasMap(component)) return component
        val type = (component["component"] as? JsonPrimitive)?.content ?: return component
        return JsonObject(component.mapValues { (key, value) -> if (sizeable(type, key)) resolveValue(value, width) else value })
    }
}
