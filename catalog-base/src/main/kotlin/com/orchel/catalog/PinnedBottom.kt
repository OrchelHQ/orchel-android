package com.orchel.catalog

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * How much of a host's content area the surfaces in it keep pinned at its foot
 * (device-fixes-from-a-customer-run, U22): a `Scaffold`'s bottom, its compact navigation bar and the
 * clearance it keeps from the system bars, in pixels from the foot of the slot it fills. A host draws
 * what it lays over the surfaces at their foot (the shell's action bar) above this, so a notice never
 * covers a pinned Save button. Each `Scaffold` reports under its own key while it is composed; the
 * most any of them keeps is [pixels], 0 when none does.
 */
class PinnedBottom {
    private val reports = mutableStateMapOf<Any, Int>()

    /** The most any composed `Scaffold` keeps pinned, in pixels; read in composition, it redraws on a change. */
    val pixels: Int get() = reports.values.maxOrNull() ?: 0

    fun report(key: Any, pixels: Int) {
        if (reports[key] != pixels) reports[key] = pixels
    }

    fun forget(key: Any) {
        reports.remove(key)
    }
}

/** The host's [PinnedBottom]; null where no host asks. */
val LocalPinnedBottom = staticCompositionLocalOf<PinnedBottom?> { null }
