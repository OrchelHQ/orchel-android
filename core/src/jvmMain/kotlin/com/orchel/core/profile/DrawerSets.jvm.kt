package com.orchel.core.profile

// The JVM target is Android's: Compose's Material drawers and Orchel's own (style-packs, decision 1),
// held to the catalog's Android floors.
internal actual val COMPILED_DRAWER_SETS: Set<String> = setOf("material", "orchel")

internal actual val BaseProfile.RecipeContract.compiledFloors: Map<String, Int> get() = floors

internal actual val BaseProfile.RecipeContract.compiledInteractiveFloor: Int get() = interactiveFloor
