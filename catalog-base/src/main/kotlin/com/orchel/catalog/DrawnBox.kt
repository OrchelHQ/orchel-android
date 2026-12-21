package com.orchel.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics

/**
 * Where a control laid out in a touch target larger than what it draws is drawn (renderer-parity,
 * "the same box"): its node's bounds are the touch target (48 dp round a 40 dp icon button, a 32 dp
 * chip), and [Key] on the same node holds the drawn element's box, so a ruler compares the drawn box
 * with the Studio preview's drawn box and the touch box with its touch target. A semantics property of
 * Orchel's own: no layout, nothing a screen reader hears.
 */
fun interface DrawnBox {
    /** The drawn element's box in the root's coordinates, unclipped, in px; null before it is placed. */
    fun rectInRoot(): Rect?

    companion object {
        /** The drawn box of the node that carries it, when the node's bounds are its touch target. */
        val Key = SemanticsPropertyKey<DrawnBox>("OrchelDrawn", mergePolicy = { parent, _ -> parent })
    }
}

/** A [DrawnBox] filled by the drawn element's placement ([drawnHere]); [rememberDrawnBox] keeps one per control. */
class PlacedDrawnBox internal constructor() : DrawnBox {
    internal var coordinates: LayoutCoordinates? = null

    override fun rectInRoot(): Rect? = coordinates?.takeIf { it.isAttached }?.let { Rect(it.positionInRoot(), it.size.let { s -> androidx.compose.ui.geometry.Size(s.width.toFloat(), s.height.toFloat()) }) }
}

@Composable
fun rememberDrawnBox(): PlacedDrawnBox = remember { PlacedDrawnBox() }

/** On the control's node (whose bounds are its touch target): announces [box] as what it draws ([DrawnBox.Key]). */
fun Modifier.drawnAt(box: DrawnBox): Modifier = semantics { this[DrawnBox.Key] = box }

/** On the element the control draws, inside its touch target: where [box] is. */
fun Modifier.drawnHere(box: PlacedDrawnBox): Modifier = onPlaced { box.coordinates = it }
