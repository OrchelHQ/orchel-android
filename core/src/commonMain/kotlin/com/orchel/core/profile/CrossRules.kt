package com.orchel.core.profile

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The rules across a component's properties and its place (catalog-range; seam note 2), read from the
 * manifest's `catalog.rules` table ([BaseProfile.crossRules]), never written per component. Mirrors
 * `findings` in `orchel_contracts/component_rules.py`, rule for rule, for a whole surface (the device
 * only ever validates surfaces, so `rootHas` always holds):
 * - `exactlyOne`: exactly one of the properties is present (`PROPERTY_ONE_OF`);
 * - `together`: all of the properties or none (`PROPERTY_PAIR`);
 * - `if` with `then`: when every property of `if` matches, every property of `then` must (`PROPERTY_DEPENDS`);
 * - `onlyIn`: the component sits only in the named `Component.property` slots (`SLOT_PLACEMENT`);
 * - `if` with `rootHas`: the surface's root is a Scaffold holding the named slots (`SLOT_PLACEMENT`);
 * - (style-vocabulary) `if` with `excludes`: none of the properties is present (`PROPERTY_EXCLUDES`);
 * - (style-vocabulary) `if` with `noDescendant`: nothing the component holds, however deep, is one of
 *   the types (`PROPERTY_DEPENDS`);
 * - (t3-gaps) `part` with `is` and `holding`: the component the property names is one of `is`, and one
 *   of a type `holding` lists holds exactly one child of the types listed (`LEADING_PART`);
 * - (style-vocabulary) `atLeastOne` is judged with the component's shape ([EnvelopeValidator]), where a
 *   missing required property is, so it never breaks here.
 *
 * A key of `if` or `then` may be a dotted path into an object property (`style.runs`), and a match
 * `{"literal": true}` ([BaseProfile.Match]).
 */
internal object CrossRules {
    /** The first rule [components] (by id, in document order) break, or null. */
    fun finding(components: Map<String, JsonObject>, rules: List<BaseProfile.CrossRule> = BaseProfile.crossRules): Finding? {
        if (rules.isEmpty()) return null
        val root = components[BaseProfile.ROOT_COMPONENT_ID]
        val slots by lazy { slots(components.values) }
        for ((id, component) in components) {
            val name = (component["component"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
            for (rule in rules) {
                if (rule.component != name) continue
                val broken = when (rule) {
                    is BaseProfile.CrossRule.ExactlyOne -> rule.properties.count { it in component } != 1
                    is BaseProfile.CrossRule.Together -> rule.properties.count { it in component }.let { it != 0 && it != rule.properties.size }
                    is BaseProfile.CrossRule.Depends ->
                        all(rule.condition, component) && !all(rule.then, component)
                    is BaseProfile.CrossRule.OnlyIn -> slots[id].orEmpty().let { it.isEmpty() || !rule.slots.containsAll(it) }
                    is BaseProfile.CrossRule.RootHas -> all(rule.condition, component) &&
                        (root == null || (root["component"] as? JsonPrimitive)?.content != BaseProfile.SCAFFOLD || rule.slots.any { it !in root })
                    is BaseProfile.CrossRule.AtLeastOne -> false
                    is BaseProfile.CrossRule.Excludes -> all(rule.condition, component) && rule.excluded.any { it in component }
                    is BaseProfile.CrossRule.NoDescendant -> all(rule.condition, component) && holdsAny(id, components, rule.types)
                    is BaseProfile.CrossRule.Part -> partBroken(component, rule, components)
                }
                if (broken) return codeOf(rule)
            }
        }
        return null
    }

    /** The finding code of a broken [rule]. */
    fun codeOf(rule: BaseProfile.CrossRule): Finding = when (rule) {
        is BaseProfile.CrossRule.ExactlyOne -> Finding.PROPERTY_ONE_OF
        is BaseProfile.CrossRule.Together -> Finding.PROPERTY_PAIR
        is BaseProfile.CrossRule.Depends -> Finding.PROPERTY_DEPENDS
        is BaseProfile.CrossRule.OnlyIn, is BaseProfile.CrossRule.RootHas -> Finding.SLOT_PLACEMENT
        is BaseProfile.CrossRule.AtLeastOne -> Finding.MESSAGE_SCHEMA
        is BaseProfile.CrossRule.Excludes -> Finding.PROPERTY_EXCLUDES
        is BaseProfile.CrossRule.NoDescendant -> Finding.PROPERTY_DEPENDS
        is BaseProfile.CrossRule.Part -> Finding.LEADING_PART
    }

    /**
     * Whether [component]'s part [rule] names breaks it: the part is not one of its types, or is a type
     * the rule says what it holds and does not hold exactly one child of those types. A part that is
     * not a literal id, or names no component, is left to the shape and graph stages. Mirrors
     * `_part_problem`.
     */
    private fun partBroken(component: JsonObject, rule: BaseProfile.CrossRule.Part, components: Map<String, JsonObject>): Boolean {
        val id = (component[rule.part] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return false
        val held = components[id] ?: return false
        val kind = (held["component"] as? JsonPrimitive)?.content
        if (kind !in rule.kinds) return true
        val inner = rule.holding[kind] ?: return false
        val children = CatalogRefs.refs(held).mapNotNull { components[it.id] }
        return children.size != 1 || (children.single()["component"] as? JsonPrimitive)?.content !in inner
    }

    /**
     * Whether anything [start] holds, however deep, through every reference the catalog's kinds name
     * ([CatalogRefs.refs], a list's template included), is of one of [types]. Each component once, so a
     * cycle (the graph stage's to refuse) ends. Mirrors `_held_types`.
     */
    private fun holdsAny(start: String, components: Map<String, JsonObject>, types: Set<String>): Boolean {
        val seen = mutableSetOf(start)
        val stack = ArrayDeque(listOf(start))
        while (stack.isNotEmpty()) {
            val held = components[stack.removeLast()] ?: continue
            for (ref in CatalogRefs.refs(held)) {
                if (!seen.add(ref.id)) continue
                val child = components[ref.id] ?: continue
                if ((child["component"] as? JsonPrimitive)?.content in types) return true
                stack.addLast(ref.id)
            }
        }
        return false
    }

    private fun all(conditions: Map<String, BaseProfile.Match>, component: JsonObject): Boolean =
        conditions.all { (key, match) -> match.matches(component, key) }

    /** Every id, with the `Component.property` slots it is named from. */
    private fun slots(components: Collection<JsonObject>): Map<String, Set<String>> {
        val out = mutableMapOf<String, MutableSet<String>>()
        for (component in components) {
            val type = (component["component"] as? JsonPrimitive)?.content ?: continue
            for (ref in CatalogRefs.refs(component)) out.getOrPut(ref.id) { mutableSetOf() } += "$type.${ref.slot.substringBefore('.')}"
        }
        return out
    }
}
