package com.orchel.catalog

import androidx.annotation.FontRes
import com.orchel.core.profile.BaseProfile
import java.util.concurrent.ConcurrentHashMap

/**
 * The fonts a host compiles into its own binary (font-set). A pack naming a registered family draws
 * it, so a client's brand font takes one store build and every later choice of it is a hot pack.
 * Register at startup, before the first surface: a pack reads its fonts once, when it first draws.
 *
 * A project's own fonts (project-fonts) need no registration: the host plugin ships the app's `fonts/`
 * in the store build and [ProjectFonts] reads them. They come before a registration of the same name,
 * so the device draws the file the Studio shows.
 */
object OrchelFonts {
    private val registered = ConcurrentHashMap<String, Int>()

    /**
     * Makes the compiled font [resId] the family a pack calls [family]. A variable font follows the
     * pack's weights through its `wght` axis; a static one draws as it is at every weight.
     *
     * @return false, and nothing changes, when [family] is a family the SDK carries: those always
     * draw the carried file.
     */
    fun register(family: String, @FontRes resId: Int): Boolean {
        if (family in BaseProfile.carriedFamilies) return false
        registered[family] = resId
        return true
    }

    internal fun resourceOf(family: String): Int? = registered[family]

    /** The family [resId] was registered as, for a ruler naming what drew ([DrawnLooks.familyName]). */
    internal fun familyOf(@FontRes resId: Int): String? = registered.entries.firstOrNull { it.value == resId }?.key
}
