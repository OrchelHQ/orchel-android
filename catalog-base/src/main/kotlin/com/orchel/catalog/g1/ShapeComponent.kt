package com.orchel.catalog.g1

import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.runtime.A2uiProperty
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.orchel.catalog.PartGradient
import com.orchel.catalog.PartGradientStop
import com.orchel.catalog.PartLook
import com.orchel.catalog.PartPath
import com.orchel.catalog.reportLooks
import com.orchel.catalog.style.GradientSpec
import com.orchel.catalog.style.StyleLength
import com.orchel.catalog.style.StyleNamesInEffect
import com.orchel.catalog.style.StyleReader
import com.orchel.catalog.style.aspectFollow
import com.orchel.catalog.style.boxSize
import com.orchel.catalog.style.currentStyleNames
import com.orchel.catalog.style.gradient
import com.orchel.catalog.style.sourceOf
import com.orchel.catalog.style.styleObject
import kotlin.math.min

/*
 * census-batch-3: `Shape`, a free drawing as vector paths, the same under every drawer set (it has no
 * pack look: its colours are the system's names). `box` is the drawing's own coordinate space; each
 * path's `d` is SVG path data in it (absolute `M L C Q Z`, written by code), parsed with the parser
 * the icon drawers use. The drawing scales uniformly into its laid-out box (contain, centred), stroke
 * widths with it. With no `label` it is decoration, hidden from accessibility; with one it reads as an
 * image of that name. It is never interactive.
 */

/** A path's stroke, in the drawing's own units: [dash] alternates dash and gap lengths. */
@Immutable
class ShapeStroke(val color: Color, val source: String, val width: Float, val cap: StrokeCap, val join: StrokeJoin, val dash: List<Float>?)

/** One path of a Shape, ready to draw: its outline, its fill (a colour, or a [gradient] over the drawing's box), its [stroke] and its [opacity]. */
@Immutable
class ShapePath(val path: Path, val evenOdd: Boolean, val fill: Color?, val fillSource: String?, val gradient: GradientSpec?, val stroke: ShapeStroke?, val opacity: Float)

/** A Shape's drawing: its own space ([width] x [height]) and its [paths] in drawing order. */
@Immutable
class ShapeDrawing(val width: Float, val height: Float, val paths: List<ShapePath>) {
    companion object {
        /**
         * The drawing [box] (`[width, height]`) and [paths] write, colours resolved by [names]; null when
         * the box is not two positive numbers. A path whose data does not parse is left out; a fill or
         * stroke whose colour resolves to nothing is absent, never a fallback colour.
         */
        fun of(box: Any?, paths: Any?, names: StyleNamesInEffect): ShapeDrawing? {
            val size = (box as? List<*>)?.map { StyleReader.number(it) }?.takeIf { it.size == 2 } ?: return null
            val w = size[0]?.takeIf { it > 0f && it.isFinite() } ?: return null
            val h = size[1]?.takeIf { it > 0f && it.isFinite() } ?: return null
            val drawn = (paths as? List<*>).orEmpty().mapNotNull { raw ->
                val spec = raw as? Map<*, *> ?: return@mapNotNull null
                val d = spec["d"] as? String ?: return@mapNotNull null
                val evenOdd = spec["fillRule"] == "evenodd"
                val path = runCatching { PathParser().parsePathString(d).toPath() }.getOrNull() ?: return@mapNotNull null
                path.fillType = if (evenOdd) PathFillType.EvenOdd else PathFillType.NonZero
                val stroke = (spec["stroke"] as? Map<*, *>)?.let { s ->
                    val colour = names.colour(s["color"]) ?: return@let null
                    val width = StyleReader.number(s["width"])?.takeIf { it > 0f } ?: return@let null
                    val cap = when (s["cap"]) {
                        "round" -> StrokeCap.Round
                        "square" -> StrokeCap.Square
                        else -> StrokeCap.Butt
                    }
                    val join = when (s["join"]) {
                        "round" -> StrokeJoin.Round
                        "bevel" -> StrokeJoin.Bevel
                        else -> StrokeJoin.Miter
                    }
                    val dash = (s["dash"] as? List<*>)?.mapNotNull(StyleReader::number)?.takeIf { it.isNotEmpty() && it.all { v -> v >= 0f } && it.any { v -> v > 0f } }
                    ShapeStroke(colour, sourceOf(s["color"]), width, cap, join, dash)
                }
                ShapePath(
                    path = path,
                    evenOdd = evenOdd,
                    fill = names.colour(spec["fill"]),
                    fillSource = spec["fill"]?.let(::sourceOf),
                    gradient = names.gradient(spec["fill"]),
                    stroke = stroke,
                    opacity = StyleReader.number(spec["opacity"])?.coerceIn(0f, 1f) ?: 1f,
                )
            }
            return ShapeDrawing(w, h, drawn)
        }
    }
}

/** [drawing] into the scope's box: scaled uniformly to fit (contain) and centred, each path's fill then its stroke, a path's opacity over both as one. */
fun DrawScope.drawShape(drawing: ShapeDrawing) {
    val scale = min(size.width / drawing.width, size.height / drawing.height)
    if (!(scale > 0f) || !scale.isFinite()) return
    val box = Size(drawing.width, drawing.height)
    withTransform({
        translate((size.width - drawing.width * scale) / 2f, (size.height - drawing.height * scale) / 2f)
        scale(scale, scale, androidx.compose.ui.geometry.Offset.Zero)
    }) {
        for (p in drawing.paths) {
            val fill: Brush? = p.gradient?.brush(box) ?: p.fill?.let(::SolidColor)
            val stroke = p.stroke
            if (fill == null && stroke == null || p.opacity <= 0f) continue
            val layered = p.opacity < 1f && fill != null && stroke != null
            fun both(alpha: Float) {
                if (fill != null) drawPath(p.path, fill, alpha)
                if (stroke != null) {
                    drawPath(p.path, stroke.color, alpha, Stroke(stroke.width, cap = stroke.cap, join = stroke.join, pathEffect = stroke.dash?.let(::dashes)))
                }
            }
            if (layered) {
                // One opacity over the fill and the stroke together, so the stroke's inner half does not show the fill through it twice.
                drawIntoCanvas { canvas ->
                    val reach = (stroke?.width ?: 0f) * MITER_REACH
                    canvas.saveLayer(p.path.getBounds().let { Rect(it.left - reach, it.top - reach, it.right + reach, it.bottom + reach) }, Paint().apply { alpha = p.opacity })
                    both(1f)
                    canvas.restore()
                }
            } else {
                both(p.opacity)
            }
        }
    }
}

/** A miter join reaches at most the miter limit (4, SVG's and Compose's default) times half the width past the outline. */
private const val MITER_REACH = 2f

/** `[dash, gap, …]` as a path effect; an odd list repeats itself, as SVG reads one. */
private fun dashes(lengths: List<Float>): PathEffect =
    PathEffect.dashPathEffect((if (lengths.size % 2 == 0) lengths else lengths + lengths).toFloatArray())

/** `Shape` (part `drawing`): see the file's note. */
internal object ShapeComponent : A2uiComponent {
    override val name = "Shape"
    override val description = "A free drawing as vector paths, scaled to fit its box; decoration unless it has a label."
    override val properties: List<A2uiProperty<*>> get() = listOf(Box, Paths, Label, Weight)

    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val box = runCatching { if (properties.contains(Box)) properties.get(Box) else null }.getOrNull()
        val paths = runCatching { if (properties.contains(Paths)) properties.get(Paths) else null }.getOrNull()
        val label = (if (properties.contains(Label)) properties.get(Label) else null)?.takeIf { it.isNotBlank() }
        DrawnShape(box, paths, label, properties.styleObject(), modifier.testTag(g1Tag(name)))
    }

    val Box = A2uiProperty.any("box", true, "The drawing's own coordinate space: [width, height].")
    val Paths = A2uiProperty.any("paths", true, "The paths in drawing order: SVG path data in the box's space, a fill, a fill rule, a stroke and an opacity.")
    val Label = A2uiProperty.string("label", false, "What the drawing shows, read as an image; absent, it is decoration.")
}

/**
 * A Shape as every drawer set draws it: [box] and [paths] as written, in a layout box from its [style]
 * (`width`, `height`, `grow`, `alignSelf`, `aspect`, `opacity`): an axis that hugs follows the other by
 * the drawing's own proportions (or `aspect`), and with neither set it is the drawing's box in dp.
 */
@Composable
fun DrawnShape(box: Any?, paths: Any?, label: String?, style: Map<*, *>?, modifier: Modifier = Modifier) {
    val names = currentStyleNames()
    val drawing = remember(box, paths, names) { ShapeDrawing.of(box, paths, names) }
    val named = modifier.semantics {
        if (label == null) {
            hideFromAccessibility()
        } else {
            contentDescription = label
            role = Role.Image
        }
    }
    if (drawing == null) return Spacer(named)
    val width = StyleReader.length(style?.get("width"))
    val height = StyleReader.length(style?.get("height"))
    val aspect = StyleReader.aspect(style?.get("aspect")) ?: (drawing.width / drawing.height)
    val opacity = StyleReader.number(style?.get("opacity"))?.coerceIn(0f, 1f) ?: 1f
    val sized = if (width == null && height == null) {
        named.ownSize().size(drawing.width.dp, drawing.height.dp)
    } else {
        named.boxSize(width, height, 0f, 0f).aspectFollow(aspect, width, height)
    }
    Spacer(
        sized
            .reportLooks { listOf(shapeLook(drawing, opacity)) }
            .then(if (opacity < 1f) Modifier.alpha(opacity) else Modifier)
            .drawBehind { drawShape(drawing) },
    )
}

private fun shapeLook(drawing: ShapeDrawing, opacity: Float): PartLook = PartLook(
    part = "drawing",
    opacity = opacity.takeIf { it < 1f },
    paths = drawing.paths.map { p ->
        PartPath(
            fill = p.fill,
            fillSource = p.fillSource?.takeIf { p.fill != null },
            gradient = p.gradient?.let { g -> PartGradient(g.radial, g.stops.map { PartGradientStop(it.color, it.at, it.source) }, g.from.x to g.from.y, g.to.x to g.to.y) },
            evenOdd = p.evenOdd,
            stroke = p.stroke?.color,
            strokeSource = p.stroke?.source,
            strokeWidth = p.stroke?.width,
            cap = p.stroke?.cap?.let { if (it == StrokeCap.Round) "round" else if (it == StrokeCap.Square) "square" else "butt" },
            join = p.stroke?.join?.let { if (it == StrokeJoin.Round) "round" else if (it == StrokeJoin.Bevel) "bevel" else "miter" },
            dash = p.stroke?.dash,
            opacity = p.opacity,
        )
    },
)
