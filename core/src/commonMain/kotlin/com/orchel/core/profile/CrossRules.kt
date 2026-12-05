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
 * - `if` with `rootHas`: the surface's root is a Scaffold holding the named slots (`SLOT_PLACEMENT`).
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
