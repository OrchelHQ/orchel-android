package com.orchel.core.profile

import kotlinx.serialization.json.JsonObject

/**
 * How much a screen draws when its components are named from more than one place (sdk-hardening). Two
 * places may name one component (a list's row that is also a sheet's trigger), and it is drawn in each;
 * what the repeats add is held to one download, so a small definition cannot unfold into one no phone
 * can draw. A screen that names each component once is never bounded by it, however large it is.
 */
internal object DrawnSize {
    /** The most the components drawn again may add, in characters of their definitions. */
    val MOST: Long get() = BaseProfile.Budgets.BUNDLE_BYTES.toLong()

    /** Counts, over one walk of [components], what the ones it meets again add. */
    class Repeats(private val components: Map<String, JsonObject>) {
        private val sizes = HashMap<String, Int>()
        private var added = 0L

        /** Whether [id], met again, takes the repeats past [MOST]. */
        fun pastBound(id: String): Boolean {
            added += sizes.getOrPut(id) { components.getValue(id).toString().length }
            return added > MOST
        }
    }

    /** The characters [components] come to as drawn from the root, each place counted; at most [Long.MAX_VALUE]. A cycle ends where it closes. */
    fun of(components: List<JsonObject>): Long {
        val byId = components.associateBy { it.id() }
        val done = HashMap<String, Long>()
        val open = HashSet<String>()
        fun drawn(id: String, depth: Int): Long {
            done[id]?.let { return it }
            val component = byId[id] ?: return 0
            if (depth > BaseProfile.Budgets.GRAPH_DEPTH || !open.add(id)) return 0
            var total = component.toString().length.toLong()
            for (ref in CatalogRefs.refs(component)) {
                val more = drawn(ref.id, depth + 1)
                total = if (total > Long.MAX_VALUE - more) Long.MAX_VALUE else total + more
            }
            open -= id
            done[id] = total
            return total
        }
        return drawn(BaseProfile.ROOT_COMPONENT_ID, 1)
    }

    private fun JsonObject.id(): String? = (this["id"] as? kotlinx.serialization.json.JsonPrimitive)?.content
}
