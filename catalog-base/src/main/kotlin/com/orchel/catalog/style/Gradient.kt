package com.orchel.catalog.style

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.RadialGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TileMode
import kotlin.math.hypot

/*
 * census-batch-3: a gradient is a fill. Wherever the vocabulary takes a `fill` colour (a styled layout
 * part, a look's box part and its state partners, a Shape's path) it also takes
 * `{gradient: "linear" | "radial", stops: [{color, at, opacity?}], from: [x, y], to: [x, y]}`: stops
 * of system colours at ascending positions, `from` and `to` as fractions of the part's own box (they
 * may pass it). Linear runs from `from` to `to`; radial is a circle centred on `from` whose radius
 * reaches `to`. Past the ends the end colours hold. The fill is clipped to the part's shape as a plain
 * colour is, and the render map reports its stops and points.
 */

/** One stop: its [color] (its `opacity` already in its alpha) [at] 0–1 along the gradient; [source] is the colour's name, else `property`. */
@Immutable
data class GradientStop(val color: Color, val at: Float, val source: String = PROPERTY)

/** A gradient fill: [radial] or linear, its [stops] in order, [from] and [to] as fractions of the part's box. */
@Immutable
data class GradientSpec(val radial: Boolean, val stops: List<GradientStop>, val from: Offset, val to: Offset) {
    /**
     * The shader over a box of [size] px (or, for a Shape's path, the drawing's own box); null where it
     * has no length (`from` on `to`), which draws the last stop's colour: everything is past the end.
     */
    fun shader(size: Size): Shader? {
        val a = Offset(from.x * size.width, from.y * size.height)
        val b = Offset(to.x * size.width, to.y * size.height)
        val length = hypot(b.x - a.x, b.y - a.y)
        if (!(length > MIN_LENGTH) || !length.isFinite()) return null
        val drawn = canvasStops(stops)
        val colors = drawn.map { it.color }
        val at = drawn.map { it.at.coerceIn(0f, 1f) }
        return if (radial) RadialGradientShader(a, length, colors, at, TileMode.Clamp) else LinearGradientShader(a, b, colors, at, TileMode.Clamp)
    }

    /** The brush that fills a part of any size: equal specs are equal brushes, so a recomposition redraws nothing. */
    fun brush(): Brush = GradientBrush(this)

    /** The brush over a fixed box of [size] (a Shape's drawing space, whatever is being drawn into). */
    fun brush(size: Size): Brush = shader(size)?.let { ShaderBrush(it) } ?: SolidColor(stops.last().color)

    private companion object {
        const val MIN_LENGTH = 0.0001f
    }
}

/**
 * decoration-fallback: [stops] as the platform must be given them to draw what the canvas draws. The
 * canvas mixes a colour and its opacity apart; the platform mixes them multiplied together, which is
 * another colour between two stops of different opacities. Between such a pair, and only there, the
 * colours the canvas would draw are written as stops of their own; the rest are as they were.
 */
internal fun canvasStops(stops: List<GradientStop>): List<GradientStop> {
    if (stops.zipWithNext().none { (a, b) -> fades(a, b) }) return stops
    return buildList {
        add(stops.first())
        for ((a, b) in stops.zipWithNext()) {
            if (fades(a, b)) {
                for (i in 1 until FADE_STEPS) {
                    val t = i / FADE_STEPS.toFloat()
                    fun mix(from: Float, to: Float) = from + (to - from) * t
                    val colour = Color(mix(a.color.red, b.color.red), mix(a.color.green, b.color.green), mix(a.color.blue, b.color.blue), mix(a.color.alpha, b.color.alpha))
                    add(GradientStop(colour, mix(a.at, b.at)))
                }
            }
            add(b)
        }
    }
}

private fun fades(a: GradientStop, b: GradientStop): Boolean = a.color.alpha != b.color.alpha && b.at > a.at

/** Steps between two stops that fade: mixed between them, at most 255 / (4 x 16 x 16), a quarter of a level, from the canvas. */
private const val FADE_STEPS = 16

private data class GradientBrush(val spec: GradientSpec) : ShaderBrush() {
    override fun createShader(size: Size): Shader =
        spec.shader(size) ?: spec.stops.last().color.let { LinearGradientShader(Offset.Zero, Offset(1f, 0f), listOf(it, it), null, TileMode.Clamp) }
}

/**
 * How a fill is painted and where it came from: [source] is the colour's name, else `property`; a
 * [gradient] fill paints that in place of the plain colour beside it (which is then its first stop's,
 * so a part asking only "is there a fill" needs no second question).
 */
@Immutable
data class FillPaint(val source: String, val gradient: GradientSpec? = null)

/** A plain colour's paint from its [source]. */
fun plainFill(source: String?): FillPaint? = source?.let { FillPaint(it) }

/** The gradient [value] writes, its stops' colours resolved by these names; null for a plain colour, or when a stop's colour resolves to nothing. */
fun StyleNamesInEffect.gradient(value: Any?): GradientSpec? {
    val map = value as? Map<*, *> ?: return null
    val radial = when (map["gradient"]) {
        "linear" -> false
        "radial" -> true
        else -> return null
    }
    val stops = (map["stops"] as? List<*>).orEmpty().map { raw ->
        val stop = raw as? Map<*, *> ?: return null
        val colour = colour(stop["color"]) ?: return null
        val at = StyleReader.number(stop["at"]) ?: return null
        val opacity = StyleReader.number(stop["opacity"])?.coerceIn(0f, 1f) ?: 1f
        GradientStop(if (opacity < 1f) colour.copy(alpha = colour.alpha * opacity) else colour, at, sourceOf(stop["color"]))
    }
    if (stops.size < 2) return null
    val from = point(map["from"]) ?: return null
    val to = point(map["to"]) ?: return null
    return GradientSpec(radial, stops, from, to)
}

private fun point(value: Any?): Offset? {
    val list = (value as? List<*>)?.map { StyleReader.number(it) ?: return null }?.takeIf { it.size == 2 } ?: return null
    return Offset(list[0], list[1])
}

/** A written `fill`'s paint: its source and, for a gradient, the gradient. */
fun StyleReader.fillPaint(value: Any): FillPaint = FillPaint(sourceOf(value), names.gradient(value))
