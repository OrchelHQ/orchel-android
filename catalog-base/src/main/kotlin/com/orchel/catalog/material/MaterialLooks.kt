package com.orchel.catalog.material

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.orchel.catalog.DrawnLooks
import com.orchel.catalog.PartLook
import com.orchel.catalog.PartStyle
import com.orchel.catalog.paddingSources
import com.orchel.catalog.ref
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.textLook
import com.orchel.catalog.with

/*
 * The looks of what a Material drawer hands Material (parity-by-map): the recipe's values where the
 * drawer passes them, and Material's own where it passes none, named by the Material role or size
 * behind them (`platform.material.cornerExtraLarge`), as the Card and the Button report theirs.
 */

/** A shape's largest corner in dp, as Material declares it (a sheet's top corners, a drawer's trailing ones); null when it has no corners. */
@Composable
internal fun Shape.largestCorner(): Dp? {
    val shape = this as? CornerBasedShape ?: return null
    val density = LocalDensity.current
    val unit = Size(1000f, 1000f)
    val px = listOf(shape.topStart, shape.topEnd, shape.bottomEnd, shape.bottomStart).maxOf { it.toPx(unit, density) }
    return with(density) { px.toDp() }
}

/** Material's name for a corner of [corner] (its shape scale), or `cornerFull` for a pill. */
internal fun materialCorner(corner: Dp): String = when {
    corner >= 500.dp -> "platform.material.cornerFull" // layout: Material's shape-scale bounds, to name a corner
    corner <= 0.5.dp -> "platform.material.cornerNone" // layout: Material's shape-scale bounds, to name a corner
    corner <= 4.5.dp -> "platform.material.cornerExtraSmall" // layout: Material's shape-scale bounds, to name a corner
    corner <= 8.5.dp -> "platform.material.cornerSmall" // layout: Material's shape-scale bounds, to name a corner
    corner <= 12.5.dp -> "platform.material.cornerMedium" // layout: Material's shape-scale bounds, to name a corner
    corner <= 16.5.dp -> "platform.material.cornerLarge" // layout: Material's shape-scale bounds, to name a corner
    corner <= 20.5.dp -> "platform.material.cornerLargeIncreased" // layout: Material's shape-scale bounds, to name a corner
    corner <= 28.5.dp -> "platform.material.cornerExtraLarge" // layout: Material's shape-scale bounds, to name a corner
    else -> "platform.material.cornerExtraLargeIncreased"
}

/**
 * A panel Material draws as [part] (a dialog, a sheet, a menu, a snackbar, a drawer): [style]'s fill
 * and border as the drawer hands them over ([fill] when it hands another, from [fillSource]), the
 * corner of [shape] (a Material default, named by its size, unless it is [style]'s own), Material's
 * [elevation] from [elevationSource], and [padding] (top, end, bottom, start) from [paddings].
 */
@Composable
internal fun materialPanelLook(
    part: String,
    style: PartStyle,
    shape: Shape,
    fill: Color = style.background,
    fillSource: String? = style.ref("background"),
    elevation: Dp? = null,
    elevationSource: String? = null,
    padding: List<Dp>? = null,
    paddings: Map<String, String> = style.paddingSources(),
): PartLook {
    val own = shape == style.shape
    val corner = if (own) null else shape.largestCorner()
    val base = style.surfaceLook(part, fill = fill, fillSource = fillSource, shadowed = false)
    return base.with(
        PartLook(
            part,
            radius = corner?.let { if (it >= 500.dp) DrawnLooks.MATERIAL_CORNER_FULL else it }, // layout: a pill and no shadow, as Material reports them
            elevation = elevation?.takeIf { it > 0.dp }, // layout: a pill and no shadow, as Material reports them
            padding = padding,
            source = buildMap {
                if (corner != null) put("radius", materialCorner(corner))
                if (elevation != null && elevation > 0.dp) elevationSource?.let { put("shadow", it) } // layout: a pill and no shadow, as Material reports them
                if (padding != null) putAll(paddings)
            },
        ),
    )
}

/** Text Material draws in [font] (a Material type role, from [fontSource]) in [style]'s ink, as [part]. */
internal fun PartStyle.materialTextLook(part: String, font: TextStyle, fontSource: String, ink: Color = content, inkSource: String? = ref("content")): PartLook =
    textLook(part, ink = ink, inkSource = inkSource, font = font, fontSource = fontSource)
