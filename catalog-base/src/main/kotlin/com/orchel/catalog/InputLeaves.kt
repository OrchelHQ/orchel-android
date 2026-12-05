package com.orchel.catalog

import androidx.compose.runtime.staticCompositionLocalOf
import com.orchel.core.profile.ValueType

/**
 * The type the surface's scope declares at an input's absolute path (catalog-gaps): what decides
 * whether a single choice (`ChoicePicker` with `variant: "mutuallyExclusive"`, `Calendar` with
 * `selection: "single"`) writes one string or a list. It follows the declared leaf, never the value
 * the data model holds now. The host that owns the scopes provides it; without one every choice
 * writes a list, as before.
 */
fun interface InputLeaves {
    /** The declared [ValueType] at [path] (a string leaf, or a list of strings), or null when none is known. */
    fun valueType(path: String): ValueType?

    companion object {
        val NONE = InputLeaves { null }
    }
}

/** The leaves of the surface being drawn. */
val LocalInputLeaves = staticCompositionLocalOf { InputLeaves.NONE }
