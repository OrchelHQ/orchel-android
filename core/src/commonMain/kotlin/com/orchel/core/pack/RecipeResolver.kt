package com.orchel.core.pack

import com.orchel.core.profile.BaseProfile

/**
 * Reads a pack's recipes in the documented order, later wins: `base`, then `states` in `stateOrder`,
 * then the variant's `parts`, then the variant's `states` in `stateOrder`. A state outside the order
 * has no effect, and a variant the recipe lacks is the recipe without one. Pure and unmemoised; the
 * Compose layer in `catalog-base` remembers each answer per recipe, variant and state set.
 */
class RecipeResolver(private val pack: ResolvedPack) {

    fun resolve(component: String, variant: String? = null, states: Set<String> = emptySet()): ResolvedRecipe {
        val contract = BaseProfile.recipeContracts[component]
        val recipe = pack.recipes[component] ?: return ResolvedRecipe(emptyMap(), contract?.parts?.keys.orEmpty())
        val order = recipe.stateOrder ?: contract?.states.orEmpty()
        val merged = LinkedHashMap<String, MutableMap<String, String>>()
        fun apply(layer: PackParts?) {
            for ((part, style) in layer.orEmpty()) merged.getOrPut(part) { LinkedHashMap() }.putAll(style)
        }
        apply(recipe.base)
        for (state in order) if (state in states) apply(recipe.states[state])
        val entry = variant?.let { recipe.variants?.get(it) }
        if (entry != null) {
            apply(entry.parts)
            for (state in order) if (state in states) apply(entry.states?.get(state))
        }
        return ResolvedRecipe(merged, contract?.parts?.keys.orEmpty())
    }
}

/** One recipe with its variant and states applied: each part's properties, as token names. */
class ResolvedRecipe internal constructor(
    private val parts: Map<String, Map<String, String>>,
    private val contractParts: Set<String>,
) {
    /**
     * The properties of [name], each naming a token or `none`. A part named `<part><Detail>` applies
     * over its part: the part's whole result, then the detail's. Empty for a part the recipe doesn't
     * hold, so a detail a variant lacks is just its part.
     */
    fun part(name: String): Map<String, String> {
        val own = parts[name].orEmpty()
        val parent = PackValidator.parentPart(name, contractParts)
        if (parent == null || parent == name) return own
        return parts[parent].orEmpty() + own
    }

    /** Whether the recipe holds the part [name] itself, such as the detail `labelSmBold` (type-step-styles). */
    fun holds(name: String): Boolean = name in parts

    /** The properties the recipe writes on [name] itself, without its parent part's (renderer-parity's honoured-pairs check). */
    fun own(name: String): Set<String> = parts[name]?.keys.orEmpty()

    /**
     * [name] read on several axes (core-components): the part, then each of `<name><detail>` in turn,
     * later wins, so `part("container", "Small", "BrandFilled")` is `container` ⊕ `containerSmall` ⊕
     * `containerBrandFilled`. A detail the recipe lacks adds nothing; an empty detail is skipped.
     */
    fun part(name: String, details: List<String>): Map<String, String> {
        var merged = part(name)
        for (detail in details) {
            if (detail.isEmpty()) continue
            val own = parts[name + detail] ?: continue
            merged = merged + own
        }
        return merged
    }
}
