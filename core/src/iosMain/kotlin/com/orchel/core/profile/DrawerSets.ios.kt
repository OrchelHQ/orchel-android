package com.orchel.core.profile

// The iOS SDK's SwiftUI drawers: Orchel's own and Liquid Glass; never Material (liquid-glass-pack, D6),
// held to the catalog's iOS floors (Apple's 44 pt).
internal actual val COMPILED_DRAWER_SETS: Set<String> = setOf("orchel", "liquid-glass")

internal actual val BaseProfile.RecipeContract.compiledFloors: Map<String, Int> get() = iosFloors

internal actual val BaseProfile.RecipeContract.compiledInteractiveFloor: Int get() = iosInteractiveFloor
