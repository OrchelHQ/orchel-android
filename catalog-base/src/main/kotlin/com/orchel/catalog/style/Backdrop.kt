package com.orchel.catalog.style

import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil
import kotlin.math.roundToInt

/*
 * census-batch-8, item 5: `backdrop` on a container (a background blur, glass): what lies behind the box,
 * inside its shape, blurred by a Gaussian whose standard deviation is 0.43 times `blur` (as the Canvas
 * draws it), then `tint`, then the box's fill, edge and content. Android blurs with RenderEffect from
 * API 31 and below that draws `tint` alone over what is behind (the contract's one stated difference).
 *
 * What lies behind a box is what its stack drew before it: a stacking Row, Column or Box ([StyledChildren]
 * on the stack axis) records each child before a backdrop child into a layer of its own ([backdropSource])
 * and hands the backdrop child those layers ([LocalBackdrop]), which it draws blurred at their places.
 * Nothing records the box itself, so nothing draws into itself. A box over its parent's own fill alone
 * (no stack under it) blurs nothing but that flat fill, which a blur leaves as it is: the tint is drawn.
 */

/** A container's `backdrop`: the Canvas's blur radius in dp and the tint drawn over the blurred backdrop. */
@Immutable
data class BackdropSpec(val blur: Float, val tint: Color?, val tintSource: String?)

/** The layers drawn behind a backdrop child in its stack (its children before [upTo]), each at its place in the window. */
class BackdropLayers internal constructor(internal val entries: LinkedHashMap<Int, Entry> = LinkedHashMap(), internal val upTo: Int = Int.MAX_VALUE) {
    internal class Entry(var layer: GraphicsLayer?, var at: Offset)

    /** The layers of the children before [index]. */
    internal fun below(index: Int) = BackdropLayers(entries, index)
}

/** The layers behind the backdrop child composed here; null where nothing stacks under it. */
val LocalBackdrop = compositionLocalOf<BackdropLayers?> { null }

/** Records this child's drawing into a layer of [layers] (as [index]) and draws it, for a backdrop child above it to blur. */
internal fun Modifier.backdropSource(layers: BackdropLayers, index: Int): Modifier {
    val entry = layers.entries.getOrPut(index) { BackdropLayers.Entry(null, Offset.Zero) }
    return onGloballyPositioned { entry.at = it.positionInRoot() }.drawWithCache {
        val layer = obtainGraphicsLayer().also { entry.layer = it }
        onDrawWithContent {
            layer.record { this@onDrawWithContent.drawContent() }
            drawLayer(layer)
        }
    }
}

/** The widest blur drawn, as a shadow's: past it the layer round the box would outgrow what a GPU holds, and nothing behind it can be told apart. */
private const val MOST_BLUR_DP = 200f

/** The Canvas's blur radius in dp as Android's blur radius in px: sigma = 0.43 × blur, radius = (sigma − 0.5) ÷ 0.57735 (Skia's conversion). */
private fun blurRadiusPx(blurDp: Float, density: Float): Float = ((0.43f * blurDp * density - 0.5f) / 0.57735f).coerceAtLeast(0.01f)

/** [spec] drawn behind the box in [shape]: the layers behind it blurred (API 31 on, where any stack under it), then the tint. */
internal fun Modifier.backdrop(spec: BackdropSpec, shape: Shape, behind: BackdropLayers?): Modifier {
    var here = Offset.Zero
    return onGloballyPositioned { here = it.positionInRoot() }.drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val clip = androidx.compose.ui.graphics.Path().apply { addOutline(outline) }
        val blurs = behind != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val blurLayer = if (blurs) obtainGraphicsLayer() else null
        val blur = spec.blur.coerceIn(0f, MOST_BLUR_DP)
        val sigma = 0.43f * blur * density
        // What lies just past the box's edge blurs into it too: three standard deviations round it.
        val pad = ceil(3f * sigma).toInt()
        onDrawBehind {
            clipPath(clip) {
                if (blurLayer != null && behind != null) {
                    val radius = blurRadiusPx(blur, density)
                    blurLayer.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                    blurLayer.topLeft = IntOffset(-pad, -pad)
                    blurLayer.record(IntSize(size.width.roundToInt() + 2 * pad, size.height.roundToInt() + 2 * pad)) {
                        for ((index, entry) in behind.entries) {
                            if (index >= behind.upTo) continue
                            val layer = entry.layer ?: continue
                            translate(entry.at.x - here.x + pad, entry.at.y - here.y + pad) { drawLayer(layer) }
                        }
                    }
                    drawLayer(blurLayer)
                }
                spec.tint?.let { drawOutline(outline, it) }
            }
        }
    }
}
