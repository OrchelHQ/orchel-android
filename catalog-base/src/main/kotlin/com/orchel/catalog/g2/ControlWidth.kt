package com.orchel.catalog.g2

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints

/**
 * The whole width the parent gives a control row (a `Switch`: its label, then its track); where the
 * parent gives no bound, as a horizontal `List` or a sideways scroll does, the row's own width, its
 * words on one line (switch-in-scroll). A row whose label takes `weight(1f)` would otherwise get no
 * width for it and break the label a letter a line.
 */
fun Modifier.fillMaxWidthOrHug(): Modifier = layout { measurable, constraints ->
    val bound = if (constraints.hasBoundedWidth) {
        constraints.copy(minWidth = constraints.maxWidth)
    } else {
        val own = measurable.maxIntrinsicWidth(if (constraints.hasBoundedHeight) constraints.maxHeight else Constraints.Infinity)
        constraints.copy(minWidth = own, maxWidth = own)
    }
    val placeable = measurable.measure(bound)
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}
