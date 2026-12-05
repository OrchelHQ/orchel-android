package com.orchel.catalog.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import java.util.concurrent.ConcurrentHashMap

/** One catalog icon's Material Symbol: the symbol drawn and its two path data strings. */
internal class Symbol(val symbol: String, val outlined: String, val filled: String)

/**
 * The catalog's 120 icon names (`$defs.IconName`) as vectors compiled into the app, one set for
 * every pack (catalog-base-components, section Icons): Material Symbols, outlined, weight 400, in a
 * 24 dp box, each with a filled variant (a selected navigation item, a filled rating star). Nothing
 * is fetched at run time. The vectors are black; a component tints them with its content colour.
 * `favoriteOff` and `starOff` draw the unfilled `favorite` and `star` in both variants.
 */
object OrchelIcons {
    private val built = ConcurrentHashMap<String, ImageVector>()

    /** Every name, in the catalog's order. */
    val names: Set<String> get() = SYMBOLS.keys

    /** The vector for [name], or null for a name outside the catalog. */
    fun get(name: String, filled: Boolean = false): ImageVector? {
        val symbol = SYMBOLS[name] ?: return null
        val key = if (filled) "$name/filled" else name
        return built.getOrPut(key) { vector(name, if (filled) symbol.filled else symbol.outlined) }
    }

    // Material Symbols draw in a 960 unit box whose origin sits at its bottom left (viewBox 0 -960).
    private fun vector(name: String, path: String): ImageVector =
        ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 960f, viewportHeight = 960f, autoMirror = name in MIRRORED)
            .addGroup(translationY = 960f)
            .addPath(pathData = addPathNodes(path), fill = SolidColor(Color.Black))
            .clearGroup()
            .build()

    /** Directional icons that flip in a right-to-left layout. */
    private val MIRRORED = setOf("arrowBack", "arrowForward", "chevronLeft", "chevronRight", "send", "openInNew", "logout", "login", "viewList")
}
