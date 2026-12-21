package com.orchel.catalog.style

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A small pressable part's touch area grown to [size] across toward its end alone, where a pressable
 * part before it sits closer than the platform's 48 dp (a Banner's dismiss after its action): Compose
 * grows a small node's touch area evenly round it, so the two would overlap and accessibility hands the
 * one before less than 48 dp (the audit's touch target finding). Its drawn box and its place in the
 * layout are unchanged (decision 33): [outer] goes before the part's click, [inner] after it, and the
 * node between them is [size] wide from the drawn box's start, overhanging its end.
 */
internal class TouchReach(private val size: Dp = 48.dp) {
    private var drawn = 0

    /** Before the click: the part laid out at its drawn width, the grown node overhanging toward the end. */
    val outer: Modifier = Modifier.layout { measurable, constraints ->
        val grown = size.roundToPx()
        val wider = if (constraints.hasBoundedWidth) constraints.copy(maxWidth = maxOf(constraints.maxWidth, grown)) else constraints
        val placeable = measurable.measure(wider)
        val width = drawn.coerceIn(constraints.minWidth, constraints.maxWidth)
        layout(width, placeable.height) { placeable.placeRelative(0, 0) }
    }

    /** After the click: the drawn part at the grown node's start. */
    val inner: Modifier = Modifier.layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minWidth = 0))
        drawn = placeable.width
        val width = maxOf(placeable.width, size.roundToPx()).coerceAtMost(if (constraints.hasBoundedWidth) constraints.maxWidth else Constraints.Infinity)
        layout(width, placeable.height) { placeable.placeRelative(0, 0) }
    }
}
