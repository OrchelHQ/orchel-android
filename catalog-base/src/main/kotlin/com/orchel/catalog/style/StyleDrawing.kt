package com.orchel.catalog.style

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.orchel.catalog.PartGradient
import com.orchel.catalog.PartGradientStop
import com.orchel.catalog.PartLook
import com.orchel.catalog.PartShadowLayer
import com.orchel.catalog.reportLooks
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/*
 * census-batch-1: a designed box part drawn as the Canvas draws it, the same for every style and every
 * look's box part: one shape (its one radius or four corners) for its shadows, fill, edge and clip;
 * each shadow layer in order, a drop shadow outside the shape only and an inner shadow inside it; a
 * dashed edge laid out per side and per corner arc as the Canvas lays it out; and the part's look
 * reported to the render map.
 */

/**
 * Blur as the Canvas draws it. open-pencil draws a layer's blur `B` (Figma's and CSS's blur, the value
 * the design states) as a Gaussian of σ = 0.43 × B, measured on Figma's own exports
 * (`@open-pencil/scene-graph/blur`, `blurSigma`; Figma's SVG export writes B / 2, which is wider). Android
 * takes a blur *radius* `r` (`BlurMaskFilter`, and Compose's `Shadow.radius`, which is that filter) and
 * turns it into σ = 0.57735 × r + 0.5 (hwui's `Blur::convertRadiusToSigma`, Skia's legacy conversion).
 * So each layer is drawn with r = (0.43 × B − 0.5) / 0.57735, which gives exactly the Canvas's σ:
 * passing the design's blur as Compose's radius would draw σ = 0.58 B + 0.5, a falloff a third wider
 * (a 24 dp blur 14.4 dp of σ against the Canvas's 10.3). Below B ≈ 1.16 (σ < 0.5) Android cannot blur
 * less than σ 0.5, so it draws σ 0.5, under a pixel at density 2 and up.
 */
internal object ShadowBlur {
    const val SIGMA_PER_BLUR = 0.43f
    private const val SIGMA_PER_RADIUS = 0.57735f
    private const val SIGMA_FLOOR = 0.5f
    private const val MIN_RADIUS = 0.001f

    /** The Gaussian's σ in px for a blur of [blurPx] px, as the Canvas draws it. */
    fun sigma(blurPx: Float): Float = max(0f, blurPx) * SIGMA_PER_BLUR

    /** The `BlurMaskFilter` radius that draws [sigma]; 0 for no blur. */
    fun maskRadius(sigma: Float): Float = if (sigma <= 0f) 0f else max((sigma - SIGMA_FLOOR) / SIGMA_PER_RADIUS, MIN_RADIUS)

    /** How far past the shape a Gaussian of [sigma] leaves ink: where the kernel ends (3 σ), and a pixel more. */
    fun reach(sigma: Float): Float = if (sigma > 0f) ceil(3f * sigma) + 1f else 0f
}

/** [shape]'s outline at [size] as a rounded rectangle (a rectangle has corners of 0). */
private fun roundRectOf(shape: Shape, size: Size, layoutDirection: LayoutDirection, density: Density): RoundRect =
    when (val outline = shape.createOutline(size, layoutDirection, density)) {
        is Outline.Rounded -> outline.roundRect
        is Outline.Rectangle -> RoundRect(outline.rect)
        is Outline.Generic -> RoundRect(outline.path.getBounds())
    }

private fun CacheDrawScope.roundRectOf(shape: Shape): RoundRect = roundRectOf(shape, size, layoutDirection, this)

/**
 * [rr] grown by [spread] px (shrunk when negative), each corner by as much and never below 0, as the
 * Canvas grows a shape for a shadow's spread (`makeRRectWithSpread`); a shape with no rounded corner
 * stays square. Null when nothing is left.
 */
private fun grown(rr: RoundRect, spread: Float): RoundRect? {
    val left = rr.left - spread
    val top = rr.top - spread
    val right = rr.right + spread
    val bottom = rr.bottom + spread
    if (right - left <= 0f || bottom - top <= 0f) return null
    val rounded = listOf(rr.topLeftCornerRadius, rr.topRightCornerRadius, rr.bottomRightCornerRadius, rr.bottomLeftCornerRadius).any { it.x > 0f || it.y > 0f }
    fun c(r: CornerRadius) = if (!rounded) CornerRadius.Zero else CornerRadius(max(0f, r.x + spread), max(0f, r.y + spread))
    return RoundRect(left, top, right, bottom, c(rr.topLeftCornerRadius), c(rr.topRightCornerRadius), c(rr.bottomRightCornerRadius), c(rr.bottomLeftCornerRadius))
}

private fun pathOf(rr: RoundRect): Path = Path().apply { addRoundRect(rr) }

/** One drop layer ready to draw: its blurred mask at integer pixels, or its sharp shape. */
private class DropLayer(val mask: Bitmap?, val x: Float, val y: Float, val sharp: Path?, val paint: android.graphics.Paint)

/** One inner layer ready to draw: its blurred mask over the part's box. */
private class InnerLayer(val mask: Bitmap, val paint: android.graphics.Paint)

private fun tint(color: Color) = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { this.color = color.toArgb() }

private fun blurPaint(sigma: Float) = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
    color = android.graphics.Color.BLACK
    val radius = ShadowBlur.maskRadius(sigma)
    if (radius > 0f) maskFilter = BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL)
}

/** The mask of [path] blurred by [sigma], drawn into an `ALPHA_8` bitmap of [w] x [h] px at [dx], [dy]: drawn in software, so it holds on every API level. */
private fun maskOf(path: Path, sigma: Float, w: Int, h: Int, dx: Float, dy: Float): Bitmap? {
    if (w <= 0 || h <= 0 || w.toLong() * h > MAX_MASK_PIXELS) return null
    ShadowMasks.built.incrementAndGet()
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
    val canvas = android.graphics.Canvas(bitmap)
    canvas.translate(dx, dy)
    canvas.drawPath(path.asAndroidPath(), blurPaint(sigma))
    return bitmap
}

/** A mask no larger than a 4K screen's pixels: anything larger is not a part's shadow. */
private const val MAX_MASK_PIXELS = 4096L * 4096L

private fun DrawScope.dropLayer(rr: RoundRect, layer: ShadowLayerSpec): DropLayer? {
    val shape = grown(rr, layer.spread.dp.toPx()) ?: return null
    val x = layer.x.dp.toPx()
    val y = layer.y.dp.toPx()
    val sigma = ShadowBlur.sigma(layer.blur.dp.toPx())
    if (sigma <= 0f) return DropLayer(null, x, y, pathOf(shape), tint(layer.color))
    val reach = ShadowBlur.reach(sigma)
    val originX = floor(shape.left + x - reach)
    val originY = floor(shape.top + y - reach)
    val w = ceil(shape.right + x + reach - originX).toInt()
    val h = ceil(shape.bottom + y + reach - originY).toInt()
    val mask = maskOf(pathOf(shape), sigma, w, h, x - originX, y - originY) ?: return null
    return DropLayer(mask, originX, originY, null, tint(layer.color))
}

private fun DrawScope.innerLayer(rr: RoundRect, layer: ShadowLayerSpec): InnerLayer? {
    val spread = layer.spread.dp.toPx()
    val x = layer.x.dp.toPx()
    val y = layer.y.dp.toPx()
    val sigma = ShadowBlur.sigma(layer.blur.dp.toPx())
    val far = ShadowBlur.reach(sigma) + abs(x) + abs(y) + abs(spread) + 1f
    // Everything outside the shape, moved by the offset and grown into it by the spread (the shape shrunk by it).
    val area = Path().apply {
        fillType = PathFillType.EvenOdd
        addRect(Rect(-far, -far, size.width + far, size.height + far))
        grown(rr, -spread)?.let { addRoundRect(it.translate(Offset(x, y))) }
    }
    val mask = maskOf(area, sigma, ceil(size.width).toInt(), ceil(size.height).toInt(), 0f, 0f) ?: return null
    return InnerLayer(mask, tint(layer.color))
}

private fun RoundRect.translate(by: Offset) = RoundRect(left + by.x, top + by.y, right + by.x, bottom + by.y, topLeftCornerRadius, topRightCornerRadius, bottomRightCornerRadius, bottomLeftCornerRadius)

/**
 * How many shadow masks this process has blurred (shadows-one-drawer). Read by tests to hold that a
 * part redrawn or recomposed with nothing that changes its shadow's pixels blurs none: the drawer
 * keeps its masks across recompositions, keyed on the spec, the shape, the size, the density and the
 * layout direction ([dropShadows], [innerShadows]).
 */
object ShadowMasks {
    val built = AtomicInteger(0)
}

/**
 * [shadow]'s drop layers behind the part, in order (the first under the rest), each outside [shape]
 * only: under the part nothing is drawn, so a translucent fill does not show its own shadow (the
 * Canvas's default). A level (a Material pack's elevation) is the platform's shadow at that level.
 * The blurred masks are kept by the node across recompositions and redraws until the spec, the shape,
 * the size, the density or the layout direction changes (shadows-one-drawer): a slider thumb dragged
 * or a list scrolled blurs nothing again.
 */
fun Modifier.dropShadows(shadow: ShadowSpec, shape: Shape): Modifier {
    shadow.level?.let { level -> return if (level > 0f) this.shadow(level.dp, shape, clip = false) else this }
    val layers = shadow.layers.filter { !it.inner }
    if (layers.isEmpty()) return this
    return this then ShadowsElement(layers, shape, inner = false)
}

/** [shadow]'s inner layers over the fill and under the edge and the content, in order, each inside [shape]; its masks kept as [dropShadows] keeps them. */
fun Modifier.innerShadows(shadow: ShadowSpec, shape: Shape): Modifier {
    val layers = shadow.layers.filter { it.inner }
    if (layers.isEmpty()) return this
    return this then ShadowsElement(layers, shape, inner = true)
}

/** The drop ([inner] false) or inner layers of one part's shadow in its [shape]: equal values are the same element, so a recomposition leaves the node and its masks alone. */
private data class ShadowsElement(val layers: List<ShadowLayerSpec>, val shape: Shape, val inner: Boolean) : ModifierNodeElement<ShadowsNode>() {
    override fun create() = ShadowsNode(layers, shape, inner)

    override fun update(node: ShadowsNode) = node.update(layers, shape, inner)

    override fun InspectorInfo.inspectableProperties() {
        name = if (inner) "innerShadows" else "dropShadows"
        properties["layers"] = layers
        properties["shape"] = shape
    }
}

/** What the masks were blurred for: the part's size in px, the density and font scale, and the layout direction. */
private data class ShadowKey(val size: Size, val density: Float, val fontScale: Float, val layoutDirection: LayoutDirection)

/** Draws its layers behind the part's content from masks it blurs once per [ShadowKey] and keeps until its layers, shape or key change. */
private class ShadowsNode(private var layers: List<ShadowLayerSpec>, private var shape: Shape, private var inner: Boolean) : Modifier.Node(), DrawModifierNode {
    private var key: ShadowKey? = null
    private var clip: Path? = null
    private var drops: List<DropLayer> = emptyList()
    private var insides: List<InnerLayer> = emptyList()

    fun update(layers: List<ShadowLayerSpec>, shape: Shape, inner: Boolean) {
        this.layers = layers
        this.shape = shape
        this.inner = inner
        forget()
        invalidateDraw()
    }

    override fun onDetach() = forget()

    private fun forget() {
        key = null
        clip = null
        drops = emptyList()
        insides = emptyList()
    }

    private fun ContentDrawScope.prepare() {
        val now = ShadowKey(size, density, fontScale, layoutDirection)
        if (now == key) return
        val rr = roundRectOf(shape, size, layoutDirection, this)
        clip = pathOf(rr)
        if (inner) insides = layers.mapNotNull { innerLayer(rr, it) } else drops = layers.mapNotNull { dropLayer(rr, it) }
        key = now
    }

    override fun ContentDrawScope.draw() {
        prepare()
        val path = clip
        if (path != null) {
            if (inner) {
                clipPath(path) {
                    drawIntoCanvas { canvas -> for (layer in insides) canvas.nativeCanvas.drawBitmap(layer.mask, 0f, 0f, layer.paint) }
                }
            } else {
                clipPath(path, ClipOp.Difference) {
                    drawIntoCanvas { canvas ->
                        val native = canvas.nativeCanvas
                        for (layer in drops) {
                            if (layer.mask != null) {
                                native.drawBitmap(layer.mask, layer.x, layer.y, layer.paint)
                            } else if (layer.sharp != null) {
                                native.save()
                                native.translate(layer.x, layer.y)
                                native.drawPath(layer.sharp.asAndroidPath(), layer.paint)
                                native.restore()
                            }
                        }
                    }
                }
            }
        }
        drawContent()
    }
}

/** The most times a dash pattern repeats along one side or arc before it draws solid (open-pencil's `MAX_DASH_REPEATS`). */
private const val MAX_DASH_REPEATS = 10_000

/**
 * Where the dashes of `[dash, gap]` fall along a [length] (census-batch-1), as open-pencil lays them
 * out on a side or a corner arc (Figma 126; `fittedDashPattern` and `sideDashSpans` in
 * `core/src/canvas/strokes/sides.ts`): the length holds a whole number of periods, rounded to the
 * nearest and at least one, the pattern stretched to fit, starting half a dash before the start, so
 * each end holds half a dash and the layout is symmetric. Spans as (start, end) along the length; a
 * pattern too fine to count is one solid span.
 */
internal fun dashSpans(length: Float, dash: Float, gap: Float): List<Pair<Float, Float>> {
    val period = dash + gap
    if (!(length > 0f)) return emptyList()
    if (!(period > 0f)) return listOf(0f to length)
    val repeats = max(1, kotlin.math.round(length / period).toInt())
    val scale = length / (repeats * period)
    if (repeats > MAX_DASH_REPEATS || !(scale > 0f) || !scale.isFinite()) return listOf(0f to length)
    val intervals = floatArrayOf(dash * scale, gap * scale)
    val spans = ArrayList<Pair<Float, Float>>(repeats + 1)
    var position = -intervals[0] / 2f
    var index = 0
    while (position < length) {
        val size = intervals[index % 2]
        val from = max(0f, position)
        val to = kotlin.math.min(length, position + size)
        if (index % 2 == 0 && to > from) spans += from to to
        position += size
        index++
    }
    return spans
}

/**
 * A dashed edge of one [width] inside [rr] (census-batch-1), laid out as open-pencil draws an inside
 * stroke's dashes: each straight side between its corners, and each rounded corner's arc (measured on
 * the shape's edge), is dashed on its own by [dashSpans]. A side's dashes are bands `width` deep along
 * it; an arc's dashes are arcs of the stroke's centre line, `width` wide, cut flat through the
 * corner's centre; where a corner's radius is under the width, each dash is the ring clipped to a wedge
 * from the corner's centre. The caller clips to the shape.
 */
private fun DrawScope.dashedEdge(rr: RoundRect, width: Float, dash: Float, gap: Float, color: Color) {
    val tl = rr.topLeftCornerRadius.x
    val tr = rr.topRightCornerRadius.x
    val br = rr.bottomRightCornerRadius.x
    val bl = rr.bottomLeftCornerRadius.x
    val l = rr.left
    val t = rr.top
    val r = rr.right
    val b = rr.bottom
    for ((s, e) in dashSpans(r - l - tl - tr, dash, gap)) drawRect(color, Offset(l + tl + s, t), Size(e - s, width))
    for ((s, e) in dashSpans(r - l - bl - br, dash, gap)) drawRect(color, Offset(l + bl + s, b - width), Size(e - s, width))
    for ((s, e) in dashSpans(b - t - tl - bl, dash, gap)) drawRect(color, Offset(l, t + tl + s), Size(width, e - s))
    for ((s, e) in dashSpans(b - t - tr - br, dash, gap)) drawRect(color, Offset(r - width, t + tr + s), Size(width, e - s))
    val ring = if (listOf(tl, tr, br, bl).any { it in 0.0001f..width }) {
        Path().apply {
            fillType = PathFillType.EvenOdd
            addRoundRect(rr)
            if (rr.width > 2 * width && rr.height > 2 * width) addRoundRect(inset(rr, width))
        }
    } else null
    fun corner(radius: Float, cx: Float, cy: Float, startAngle: Float) {
        if (radius <= 0f) return
        val arc = (Math.PI.toFloat() / 2f) * radius
        val spans = dashSpans(arc, dash, gap)
        if (radius >= width) {
            val line = radius - width / 2f
            for ((s, e) in spans) {
                drawArc(color, startAngle + s / arc * 90f, (e - s) / arc * 90f, false, Offset(cx - line, cy - line), Size(2 * line, 2 * line), style = Stroke(width = width, cap = StrokeCap.Butt))
            }
        } else if (ring != null) {
            // Far enough that a chord across a wedge clears the corner's whole box.
            val far = 2f * (radius + width) + 2f
            val wedges = Path()
            for ((s, e) in spans) {
                val from = startAngle + s / arc * 90f
                val to = startAngle + e / arc * 90f
                val steps = max(1, ceil((to - from) / 30f).toInt())
                wedges.moveTo(cx, cy)
                for (step in 0..steps) {
                    val angle = Math.toRadians((from + (to - from) * step / steps).toDouble())
                    wedges.lineTo(cx + far * kotlin.math.cos(angle).toFloat(), cy + far * kotlin.math.sin(angle).toFloat())
                }
                wedges.close()
            }
            val box = Path().apply {
                addRect(
                    when (startAngle) {
                        180f -> Rect(l, t, l + radius, t + radius)
                        270f -> Rect(r - radius, t, r, t + radius)
                        0f -> Rect(r - radius, b - radius, r, b)
                        else -> Rect(l, b - radius, l + radius, b)
                    },
                )
            }
            clipPath(box) { clipPath(wedges) { drawPath(ring, color) } }
        }
    }
    corner(tl, l + tl, t + tl, 180f)
    corner(tr, r - tr, t + tr, 270f)
    corner(br, r - br, b - br, 0f)
    corner(bl, l + bl, b - bl, 90f)
}

private fun inset(rr: RoundRect, by: Float): RoundRect {
    fun c(r: CornerRadius) = CornerRadius(max(0f, r.x - by), max(0f, r.y - by))
    return RoundRect(rr.left + by, rr.top + by, rr.right - by, rr.bottom - by, c(rr.topLeftCornerRadius), c(rr.topRightCornerRadius), c(rr.bottomRightCornerRadius), c(rr.bottomLeftCornerRadius))
}

/**
 * [border] drawn inside the part over the fill, clipped to [shape], the one drawer every style and look
 * edge goes through: one width all round is the ring between the outline and the outline set in by it
 * (its corners set in as much); four widths are a straight band per side; a `dash` (census-batch-1)
 * is laid out per side and per corner arc as the Canvas lays it out ([dashedEdge]).
 */
fun Modifier.insideBorder(border: BorderSpec, shape: Shape): Modifier = drawWithCache {
    val rr = roundRectOf(shape)
    val outline = pathOf(rr)
    val w = border.widths
    val top = w.top.dp.toPx()
    val right = w.right.dp.toPx()
    val bottom = w.bottom.dp.toPx()
    val left = w.left.dp.toPx()
    val even = top == right && right == bottom && bottom == left
    val dash = border.dash
    val rounded = listOf(rr.topLeftCornerRadius, rr.topRightCornerRadius, rr.bottomRightCornerRadius, rr.bottomLeftCornerRadius).any { it.x > 0f }
    when {
        even && top > 0f && dash != null -> {
            val on = dash.first.dp.toPx()
            val off = dash.second.dp.toPx()
            onDrawBehind { clipPath(outline) { dashedEdge(rr, top, on, off, border.color) } }
        }
        even && top > 0f && rounded -> {
            val ring = Path().apply {
                fillType = PathFillType.EvenOdd
                addRoundRect(rr)
                if (rr.width > 2 * top && rr.height > 2 * top) addRoundRect(inset(rr, top))
            }
            onDrawBehind { clipPath(outline) { drawPath(ring, border.color) } }
        }
        else -> onDrawBehind {
            clipPath(outline) {
                if (top > 0f) drawRect(border.color, Offset(rr.left, rr.top), Size(rr.width, top))
                if (bottom > 0f) drawRect(border.color, Offset(rr.left, rr.bottom - bottom), Size(rr.width, bottom))
                if (left > 0f) drawRect(border.color, Offset(rr.left, rr.top), Size(left, rr.height))
                if (right > 0f) drawRect(border.color, Offset(rr.right - right, rr.top), Size(right, rr.height))
            }
        }
    }
}

/** [border] inside a box of [radius] on every corner. */
fun Modifier.insideBorder(border: BorderSpec, radius: Float): Modifier = insideBorder(border, Corners.of(radius).shape())

/**
 * A designed box part, outside to inside: its drop shadows, its fill in its shape, its inner shadows,
 * its edge, and with [clip] its content clipped to the shape; its look ([PartLook]) reported to the
 * render map as [part] (`container`, or a look's part by its anatomy name; null for a part reported by
 * another drawing of it) while looks are reported.
 */
fun Modifier.designedBox(
    part: String?,
    corners: Corners,
    fill: Color?,
    fillSource: FillPaint?,
    border: BorderSpec?,
    shadow: ShadowSpec?,
    clip: Boolean = false,
    backdrop: BackdropSpec? = null,
    behind: BackdropLayers? = null,
): Modifier {
    val shape = corners.shape()
    var m = if (part == null) this else reportLooks { listOfNotNull(partLookOf(part, corners, fill, fillSource, border, shadow)) }
    if (shadow != null && !shadow.none) m = m.dropShadows(shadow, shape)
    // census-batch-8: what lies behind blurred and tinted, under the fill.
    if (backdrop != null) m = m.backdrop(backdrop, shape, behind)
    // census-batch-3: a gradient fill in the same shape, so it is clipped to the part's corners as a colour is.
    if (fill != null) m = fillSource?.gradient?.let { m.background(it.brush(), shape) } ?: m.background(fill, shape)
    if (shadow != null && !shadow.none) m = m.innerShadows(shadow, shape)
    if (border != null) m = m.insideBorder(border, shape)
    if (clip) m = m.clip(shape)
    return m
}

/**
 * The look a designed box part reports (census-batch-1, the render map's `Look`): its fill, its radius
 * (one number, or four corners as declared), its edge with its dash, and its shadow (its layers, or the
 * platform's `elevation`), each with its source: the name the style gave, else `property`. Null when
 * the part draws nothing.
 */
fun partLookOf(part: String, corners: Corners, fill: Color?, fillSource: FillPaint?, border: BorderSpec?, shadow: ShadowSpec?): PartLook? {
    val shadowed = shadow?.takeIf { !it.none }
    if (fill == null && border == null && shadowed == null && corners.square) return null
    val edged = border?.takeIf { b -> b.widths.let { it.top > 0f || it.right > 0f || it.bottom > 0f || it.left > 0f } }
    val w = edged?.widths
    return PartLook(
        part = part,
        fill = fill,
        gradient = fillSource?.gradient?.takeIf { fill != null }?.let { g ->
            PartGradient(g.radial, g.stops.map { PartGradientStop(it.color, it.at, it.source) }, g.from.x to g.from.y, g.to.x to g.to.y)
        },
        borderWidth = w?.let { maxOf(it.top, it.right, it.bottom, it.left).dp },
        borderColor = edged?.color,
        borderDash = edged?.dash?.let { listOf(it.first.dp, it.second.dp) },
        borderWidths = w?.takeIf { !(it.top == it.right && it.right == it.bottom && it.bottom == it.left) }?.let { listOf(it.top.dp, it.right.dp, it.bottom.dp, it.left.dp) },
        radius = if (corners.uniform && !corners.square) corners.topLeft.dp else null,
        corners = if (!corners.uniform) corners.list.map { it.dp } else null,
        elevation = shadowed?.level?.dp,
        layers = shadowed?.takeIf { it.level == null }?.layers?.map { PartShadowLayer(it.inner, it.x.dp, it.y.dp, it.blur.dp, it.spread.dp, it.color) },
        source = buildMap {
            if (fill != null) put("fill", fillSource?.source ?: PROPERTY)
            if (edged != null) {
                put("border.width", PROPERTY)
                put("border.colour", edged.colorSource)
                if (edged.dash != null) put("border.dash", PROPERTY)
            }
            if (!corners.square) put("radius", PROPERTY)
            if (shadowed != null) put("shadow", shadowed.source ?: PROPERTY)
        },
    )
}
