package com.orchel.catalog.orchel

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp

/**
 * The pack's touch target (`sys.size.target`) round a control drawn smaller than it: the layout takes
 * at least [target] on each side, the control drawn centred in it, so its 40 dp visual still answers
 * and announces a 48 dp target. The `orchel` drawers' own modifier, from the pack, not Material's.
 */
fun Modifier.touchTarget(target: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val side = target.roundToPx()
    val width = maxOf(placeable.width, side)
    val height = maxOf(placeable.height, side)
    layout(width, height) {
        placeable.place((width - placeable.width) / 2, (height - placeable.height) / 2)
    }
}
