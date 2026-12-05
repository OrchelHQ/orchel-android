package com.orchel.core.profile

/**
 * What a pack is judged against on this platform (liquid-glass-pack): each binary holds a pack to its
 * own drawers and its own floors, so an iOS pack is judged by iOS's rules and Android's are unchanged.
 */

/**
 * The drawer sets this platform's binary compiles: `material` and `orchel` on the JVM target Android
 * consumes, `orchel` and `liquid-glass` on iOS. A pack naming another set is refused with
 * `PACK_DRAWERS`. Read through [BaseProfile.drawerSets].
 */
internal expect val COMPILED_DRAWER_SETS: Set<String>

/**
 * The floors of [BaseProfile.RecipeContract]'s floored parts this platform's binary is held to: the
 * catalog's Android column on the JVM (48 dp), its iOS column on iOS (44 pt). A pack's target and
 * recipes under them are refused with `PACK_FLOOR`.
 */
internal expect val BaseProfile.RecipeContract.compiledFloors: Map<String, Int>

/** The contract's least interactive size on this platform: Android's on the JVM, iOS's on iOS. */
internal expect val BaseProfile.RecipeContract.compiledInteractiveFloor: Int
