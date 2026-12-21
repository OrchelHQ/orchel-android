package com.orchel.catalog.orchel

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.orchel.catalog.OrchelElevationToken
import com.orchel.catalog.style.ShadowLayerSpec
import com.orchel.catalog.style.ShadowSpec
import com.orchel.catalog.style.dropShadows

/**
 * The `orchel` drawers' shadow for an elevation role (design-foundations; brief 4.7), drawn by the one
 * shadow drawer every designed part uses (shadows-one-drawer; [dropShadows]): each of the role's
 * layers in the order the pack lists them, its blur the Canvas's (σ = 0.43 × blur), outside [shape]
 * only, so `sys.elevation.level2` draws the same pixels on a pack Card as on a styled Box. Nothing for
 * `level0`. A pack on these drawers whose model is a level (`tonal`) draws Compose's elevation shadow
 * at that level, the platform's own.
 *
 * [upward] turns every layer's y offset over, for a part pinned to the bottom of the screen, whose
 * shadow falls on what scrolls under it.
 */
fun Modifier.packShadow(elevation: OrchelElevationToken, shape: Shape, upward: Boolean = false): Modifier {
    val level = elevation.level
    if (level != null) return if (level > 0.dp) shadow(level, shape, clip = false) else this // layout: level 0 casts nothing
    if (elevation.layers.isEmpty()) return this // layout: level0 has no shadow
    return dropShadows(elevation.shadowSpec(upward), shape)
}

/**
 * The role's layers as the shadow drawer takes them: every layer a drop layer (a pack's elevation has
 * no inner layer; the pack validator refuses one), its y turned over when [upward].
 */
internal fun OrchelElevationToken.shadowSpec(upward: Boolean = false): ShadowSpec = ShadowSpec(
    layers.map { ShadowLayerSpec(inner = false, x = it.x.value, y = if (upward) -it.y.value else it.y.value, blur = it.blur.value, spread = it.spread.value, color = it.color) },
)
