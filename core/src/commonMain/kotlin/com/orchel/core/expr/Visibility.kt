package com.orchel.core.expr

import com.orchel.core.profile.BaseProfile
import com.orchel.core.protocol.A2ui
import com.orchel.core.profile.CatalogRefs
import com.orchel.core.state.SizeClass
import com.orchel.core.state.WindowSize
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * What `visible` decides over a definition and a data model, as the renderer draws it
 * (conditional-display): the same evaluator, and only `true` shows.
 *
 * A hidden field keeps its value in the scope, and the value does not leave while the field is
 * hidden, so an action reads [inputPaths] when it is invoked. Nothing here writes anything.
 */
object Visibility {
    /** Absolute paths two-way inputs bind: those with an input drawn, and those whose every input is hidden. */
    data class InputPaths(val shown: Set<String>, val hidden: Set<String>)

    /**
     * Whether a component with this `visible` value shows: absent, or evaluating to exactly `true`. A
     * per-size map (window-size) is resolved first against the width class the surface lays out at,
     * its pane's `/window/pane` or else `/window/width` (canonical-layouts; compact where it holds
     * neither), then evaluated as the value it resolves to.
     */
    fun shows(visible: JsonElement?, data: JsonElement, item: JsonElement? = null): Boolean {
        visible ?: return true
        val resolved = SizeMaps.resolveValue(visible, WindowSize.layoutWidthIn(data) ?: SizeClass.COMPACT)
        val value = Expressions.evaluate(resolved, data, item) as? JsonPrimitive ?: return false
        return !value.isString && value.booleanOrNull == true
    }

    /**
     * Walks the definition's [components] from `root` over [data], each list template per item, with
     * the items' own conditions. An input under a hidden ancestor is hidden; so is one in the template
     * of a list with no items, which draws nothing. A path no reachable input binds is in neither set.
     */
    fun inputPaths(components: List<JsonObject>, data: JsonElement): InputPaths {
        val byId = components.associateBy { (it["id"] as? JsonPrimitive)?.content }
        val shown = mutableSetOf<String>()
        val hidden = mutableSetOf<String>()

        fun visit(id: String, item: JsonElement?, drawn: Boolean, depth: Int) {
            val component = byId[id] ?: return
            if (depth > BaseProfile.Budgets.GRAPH_DEPTH) return
            val here = drawn && shows(component[BaseProfile.VISIBLE], data, item)
            val type = (component["component"] as? JsonPrimitive)?.content
            for ((key, value) in component) {
                if ("$type.$key" !in BaseProfile.TwoWay.destinations) continue
                val path = A2ui.path(value)
                if (path?.startsWith("/") == true) (if (here) shown else hidden) += path
            }
            for (ref in CatalogRefs.refs(component)) {
                val list = ref.listPath
                if (list == null) {
                    visit(ref.id, item, here, depth + 1)
                    continue
                }
                val items = Expressions.pointer(data, list) as? JsonArray
                if (items.isNullOrEmpty()) visit(ref.id, null, false, depth + 1)
                else items.forEach { visit(ref.id, it, here, depth + 1) }
            }
        }
        visit(BaseProfile.ROOT_COMPONENT_ID, null, true, 1)
        return InputPaths(shown, hidden - shown)
    }
}
