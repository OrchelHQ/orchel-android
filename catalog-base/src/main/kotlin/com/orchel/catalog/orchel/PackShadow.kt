package com.orchel.catalog.orchel

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.orchel.catalog.OrchelElevationToken
import com.orchel.catalog.OrchelShadowLayer

/**
 * The `orchel` drawers' shadow for an elevation role (design-foundations; brief 4.7): each of the
 * role's layers in the order the pack lists them, its x and y offset, its blur, its spread (the shape
 * grown or shrunk by it on every side) and its colour with its alpha. Nothing for `level0`. A pack on
 * these drawers whose model is a level (`tonal`) draws Compose's own shadow at that level.
 *
 * The blur is the CSS one, twice the Gaussian's sigma; Android's shadow layer takes a radius whose
 * sigma is `radius × 0.57735 + 0.5`, so the radius is converted to give the same sigma.
 */
fun Modifier.packShadow(elevation: OrchelElevationToken, shape: Shape): Modifier {
    val level = elevation.level
    if (level != null) return if (level > 0.dp) shadow(level, shape, clip = false) else this // layout: level 0 casts nothing
    if (elevation.layers.isEmpty()) return this // layout: level0 has no shadow
    val layers = elevation.layers
    return drawBehind {
        for (layer in layers) drawLayer(layer, shape)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLayer(layer: OrchelShadowLayer, shape: Shape) {
    val spread = layer.spread.toPx()
    val grown = Size((size.width + 2 * spread).coerceAtLeast(0f), (size.height + 2 * spread).coerceAtLeast(0f))
    if (grown.isEmpty()) return
    val outline = shape.createOutline(grown, layoutDirection, this)
    val sigma = layer.blur.toPx() / 2f
    val radius = ((sigma - 0.5f) / 0.57735f).coerceAtLeast(0.01f)
    translate(left = -spread, top = -spread) {
        drawIntoCanvas { canvas ->
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                // The shape itself is not painted, only its shadow: the surface is drawn over it.
                color = android.graphics.Color.TRANSPARENT
                setShadowLayer(radius, layer.x.toPx(), layer.y.toPx(), layer.color.toArgb())
            }
            val path = Path().apply { addOutline(outline) }.asAndroidPath()
            canvas.nativeCanvas.drawPath(path, paint)
        }
    }
}
