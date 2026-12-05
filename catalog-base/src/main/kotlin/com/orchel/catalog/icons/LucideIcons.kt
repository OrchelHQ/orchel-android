package com.orchel.catalog.icons

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import com.orchel.catalog.LocalCatalogPack
import com.orchel.core.pack.ResolvedPack
import java.util.concurrent.ConcurrentHashMap

/**
 * The catalog's 120 icon names drawn in Lucide (core-components), for a pack whose `icons` is
 * `lucide`: outline glyphs on a 24 box, stroked with round caps and joins and no fill, compiled in
 * ([LucideGlyphs], generated) and never fetched. The stroke follows the drawn size, so a glyph never
 * reads heavier than its label (the design brief, 4.10): [strokeAt] gives the width in dp, and the
 * vector draws it at that width whatever box it is scaled into. The vectors are black; a component
 * tints them with its content colour, as it does Material Symbols.
 */
object LucideIcons {
    private val built = ConcurrentHashMap<String, ImageVector>()

    /** Every name, in the catalog's order. */
    val names: Set<String> get() = LucideGlyphs.GLYPHS.keys

    /** The Lucide glyph [name] draws (`settings`, `circle-user-round`), or null outside the catalog. */
    fun glyphOf(name: String): String? = LucideGlyphs.GLYPHS[name]

    /**
     * The stroke width in dp at [size]: the first step whose size is at least [size], else the last
     * step (1.5 at 16, 1.75 at 20, 2 at 24, 2.25 at 32).
     */
    fun strokeAt(size: Dp): Float {
        val steps = LucideGlyphs.STROKE
        if (!size.isSpecified) return steps.first { it.first >= DEFAULT_SIZE.value }.second
        return (steps.firstOrNull { size.value <= it.first } ?: steps.last()).second
    }

    /**
     * The vector for [name] drawn at [size], or null for a name outside the catalog. [filled] fills
     * the closed glyphs a selection fills (a rated star, a liked heart); Lucide has no filled set, so
     * any other glyph is drawn as it is.
     */
    fun get(name: String, size: Dp = DEFAULT_SIZE, filled: Boolean = false): ImageVector? {
        if (name !in LucideGlyphs.GLYPHS) return null
        val width = strokeAt(size)
        val fill = filled && name in FILLABLE
        // Keyed by the drawn size too: the vector's stroke is `width * 24 / size`, so two sizes on one
        // stroke step are two vectors (a key without the size drew whichever came first).
        return built.getOrPut("$name/$width/${size.value}/$fill") { vector(name, width, size, fill) }
    }

    /** [width] dp in the 24 box when it is drawn [size] square: `width * 24 / size`. */
    private fun vector(name: String, width: Float, size: Dp, fill: Boolean): ImageVector {
        val drawn = if (size.isSpecified && size.value > 0f) size.value else DEFAULT_SIZE.value
        val box = LucideGlyphs.VIEWPORT
        val builder = ImageVector.Builder(name = "lucide:$name", defaultWidth = DEFAULT_SIZE, defaultHeight = DEFAULT_SIZE, viewportWidth = box, viewportHeight = box, autoMirror = name in MIRRORED)
        for (path in checkNotNull(LucideGlyphs.paths(name))) {
            builder.addPath(
                pathData = path,
                fill = if (fill) SolidColor(Color.Black) else null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = width * box / drawn,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return builder.build()
    }

    private val DEFAULT_SIZE = 24.dp

    /** Closed glyphs that read as their filled form when selected, as Material Symbols' filled variants do. */
    private val FILLABLE = setOf("star", "starHalf", "favorite", "bookmark", "flag")

    /** Directional icons that flip in a right-to-left layout, as [OrchelIcons]'s do. */
    private val MIRRORED = setOf("arrowBack", "arrowForward", "chevronLeft", "chevronRight", "send", "openInNew", "logout", "login", "viewList")
}

/**
 * Catalog icon [name] in the current pack's icon set (core-components): Lucide drawn for [size] in a
 * pack whose `icons` is `lucide`, else the Material Symbol ([OrchelIcons]). Null outside the catalog.
 */
@Composable
@ReadOnlyComposable
fun catalogIcon(name: String, size: Dp = Dp.Unspecified, filled: Boolean = false): ImageVector? =
    iconIn(LocalCatalogPack.current.resolved.icons, name, size, filled)

/** [name] in the icon set [set] (a resolved pack's `icons`), at [size]. */
fun iconIn(set: String, name: String, size: Dp = Dp.Unspecified, filled: Boolean = false): ImageVector? =
    if (set == ResolvedPack.ICONS_LUCIDE) LucideIcons.get(name, if (size.isSpecified) size else 24.dp, filled) else OrchelIcons.get(name, filled)
