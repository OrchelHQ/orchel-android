package com.orchel.catalog.icons

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.orchel.core.icons.IconBox
import com.orchel.core.icons.IconDrawing
import com.orchel.core.icons.IconPath
import com.orchel.core.icons.ReleaseIcons
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min

/**
 * A release's icons as Compose draws them (sdk-icons-from-data; icon packs, the twenty-ninth
 * decision): every icon is the release's own path data, parsed once with Compose's [PathParser] and
 * kept by name for the life of the release, and drawn as a [Painter] the component tints with its
 * content colour. Nothing is compiled in and nothing falls back: a name the release does not carry
 * draws nothing. [icon] looks up a name a template writes; [role] a role a component draws itself
 * (close, check, the chevrons, star …, the icon library's `sets.json` `roles`).
 */
class IconBook private constructor(val icons: ReleaseIcons) {
    private val parsed = ConcurrentHashMap<String, List<Shape>>()
    private val painters = ConcurrentHashMap<String, IconPainter>()

    /** The painter of [name] as a template writes it, its [filled] partner where the release has one; null when the release does not carry it. */
    fun icon(name: String, filled: Boolean = false, density: Float = 1f): Painter? =
        icons.icon(name)?.let { painter("i:$name", it, filled, fillOpen = false, density) }

    /**
     * The painter of [role]; [filled] draws its filled partner where the release has one, else (with
     * [fillOpen], a rated star on a stroked set) its own paths filled as well as stroked.
     */
    fun role(role: String, filled: Boolean = false, fillOpen: Boolean = false, density: Float = 1f): Painter? =
        icons.role(role)?.let { painter("r:$role", it, filled, fillOpen, density) }

    private fun painter(key: String, drawing: IconDrawing, filled: Boolean, fillOpen: Boolean, density: Float): IconPainter {
        val partner = filled && drawing.filled != null
        val form = if (partner) "$key/filled" else key
        val shapes = parsed.getOrPut(form) { shapes(if (partner) checkNotNull(drawing.filled) else drawing.paths) }
        val fill = filled && !partner && fillOpen
        return painters.getOrPut("$form/$fill/$density") { IconPainter(icons, drawing, icons.boxOf(drawing), shapes, fill, density) }
    }

    /** One path of a drawing, parsed: what it says and the [Path] Compose draws. */
    internal class Shape(val spec: IconPath, val path: Path)

    private fun shapes(paths: List<IconPath>): List<Shape> = paths.map { spec ->
        // The release's check reads every path to its end; one this parser still will not take draws nothing.
        val path = runCatching { PathParser().parsePathString(spec.d).toPath() }.getOrElse { Path() }
        path.fillType = if (spec.evenOdd) PathFillType.EvenOdd else PathFillType.NonZero
        Shape(spec, path)
    }

    companion object {
        private val books = WeakHashMap<ReleaseIcons, IconBook>()

        /** The one book of [icons], so a release's parsed paths are shared by every surface that draws it. */
        fun of(icons: ReleaseIcons): IconBook = synchronized(books) { books.getOrPut(icons) { IconBook(icons) } }

        /** The size an icon is laid out at when nothing sizes it, as Material's `Icon` takes. */
        val DEFAULT_SIZE: Dp = 24.dp
    }
}

/**
 * One drawing fitted into the size it is given, its box scaled evenly and centred: fills and strokes
 * as written (fill rule, width, cap, join, dash), each stroke's width by the release's stroke rule
 * for the size it was given (the drawn size less the half pixel layout may round it up by), flipped
 * in a right-to-left layout when the drawing is marked `mirror`, and black, so the component's tint
 * gives it its colour.
 */
internal class IconPainter(
    private val icons: ReleaseIcons,
    private val drawing: IconDrawing,
    private val box: IconBox,
    private val shapes: List<IconBook.Shape>,
    private val fillOpen: Boolean,
    density: Float,
) : Painter() {
    private var alpha = 1f
    private var filter: ColorFilter? = null

    override val intrinsicSize: Size = run {
        val side = IconBook.DEFAULT_SIZE.value * density
        val wide = box.width >= box.height
        if (wide) Size(side, (side * box.height / box.width).toFloat()) else Size((side * box.width / box.height).toFloat(), side)
    }

    override fun applyAlpha(alpha: Float): Boolean {
        this.alpha = alpha
        return true
    }

    override fun applyColorFilter(colorFilter: ColorFilter?): Boolean {
        filter = colorFilter
        return true
    }

    override fun DrawScope.onDraw() {
        if (size.width <= 0f || size.height <= 0f) return
        val factor = min(size.width / box.width.toFloat(), size.height / box.height.toFloat())
        // The box's width as drawn, in dp: what a stroke's width is scaled into the box's units by.
        val drawnDp = box.width * factor / density
        // The size the stroke steps are read at: half a pixel less, the most Compose's rounding of a
        // size to whole pixels adds (20 dp at 2.625 is laid out on 53 pixels, 20.19 dp), so an icon
        // takes the step of the size it was given, as iOS and the Studio's canvas do.
        val stepDp = max(drawnDp - 0.5 / density, 0.0)
        val left = (size.width - box.width.toFloat() * factor) / 2f
        val top = (size.height - box.height.toFloat() * factor) / 2f
        val flip = drawing.mirrored && layoutDirection == LayoutDirection.Rtl
        scale(if (flip) -1f else 1f, 1f, pivot = center) {
            translate(left, top) {
                scale(factor, factor, pivot = Offset.Zero) {
                    translate(-box.minX.toFloat(), -box.minY.toFloat()) {
                        for (shape in shapes) draw(shape, drawnDp, stepDp)
                    }
                }
            }
        }
    }

    private fun DrawScope.draw(shape: IconBook.Shape, drawnDp: Double, stepDp: Double) {
        val spec = shape.spec
        if (!spec.stroked || fillOpen) drawPath(shape.path, Color.Black, alpha = alpha, style = Fill, colorFilter = filter)
        if (!spec.stroked) return
        // The stroke rule's width in dp, read at [stepDp] (a set with no steps scales its strokes with
        // the icon, so it reads the drawn size), in the box's units at the size as drawn.
        val dp = icons.strokeWidth(spec, drawing, if (icons.strokeSteps.isEmpty()) drawnDp else stepDp) ?: return
        val width = dp * box.width / drawnDp
        val stroke = Stroke(
            width = width.toFloat(),
            cap = when (spec.cap) { IconPath.ROUND -> StrokeCap.Round; IconPath.SQUARE -> StrokeCap.Square; else -> StrokeCap.Butt },
            join = when (spec.join) { IconPath.ROUND -> StrokeJoin.Round; IconPath.BEVEL -> StrokeJoin.Bevel; else -> StrokeJoin.Miter },
            pathEffect = spec.dash?.takeIf { it.size >= 2 }?.let { dash -> PathEffect.dashPathEffect(FloatArray(dash.size) { dash[it].toFloat() }) },
        )
        drawPath(shape.path, Color.Black, alpha = alpha, style = stroke, colorFilter = filter)
    }
}

/**
 * The release's icons the components under this draw with (sdk-icons-from-data): the surface's
 * release, provided by the renderer, or a test's fixture release. Null draws no icon.
 */
val LocalIconBook = staticCompositionLocalOf<IconBook?> { null }

/** The key prefix that marks a role ([iconRole]) where a helper takes an icon by name. */
private const val ROLE = "@"

/**
 * [name] as a role a component draws itself (`close`, `check`, `chevronRight`, a role of the icon
 * library's `sets.json`), for the drawing helpers that take an icon by name: [catalogIcon] then reads
 * the release's `roles` entry. A template's icon names cannot hold `@`, so the two never meet.
 */
fun iconRole(name: String): String = ROLE + name

/** [key]'s name: a role's ([iconRole]) without its mark, a template's icon as it is. */
fun iconKeyName(key: String): String = key.removePrefix(ROLE)

/** Whether [key] names a role ([iconRole]) rather than a template's icon. */
fun isRole(key: String): Boolean = key.startsWith(ROLE)

/**
 * [key] in the surface's release (sdk-icons-from-data): a template's icon name, or a role made with
 * [iconRole]; [filled] draws the drawing's filled partner where the release has one (a selected
 * navigation item), else its line form. [size] is kept for the call sites' layout and does not
 * change the drawing: the painter reads the size it is drawn at. Null when the release does not
 * carry it, or there is no release.
 */
@Composable
@ReadOnlyComposable
@Suppress("UNUSED_PARAMETER")
fun catalogIcon(key: String, size: Dp = Dp.Unspecified, filled: Boolean = false): Painter? =
    iconIn(LocalIconBook.current, key, filled, LocalDensity.current)

/**
 * Role [name] in the surface's release, for a component that fills a closed glyph when it is on (a
 * rated star): its filled partner where the release has one, else with [fillOpen] its own paths
 * filled as well as stroked.
 */
@Composable
@ReadOnlyComposable
fun roleIcon(name: String, filled: Boolean = false, fillOpen: Boolean = false): Painter? =
    LocalIconBook.current?.role(name, filled, fillOpen, LocalDensity.current.density)

/** [key] (a template's icon name, or an [iconRole]) in [book], at [density]. */
fun iconIn(book: IconBook?, key: String, filled: Boolean = false, density: Density): Painter? {
    book ?: return null
    return if (isRole(key)) book.role(key.removePrefix(ROLE), filled, density = density.density) else book.icon(key, filled, density.density)
}

/** This painter, or one that draws nothing where the release carries no such icon (no fallback). */
fun Painter?.orBlank(): Painter = this ?: Blank

private object Blank : Painter() {
    override val intrinsicSize: Size = Size.Unspecified

    override fun DrawScope.onDraw() = Unit
}
