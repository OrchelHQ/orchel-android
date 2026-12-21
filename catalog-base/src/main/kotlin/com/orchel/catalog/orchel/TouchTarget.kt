package com.orchel.catalog.orchel

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.SemanticsModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.takeOrElse
import com.orchel.catalog.DrawnBox
import com.orchel.catalog.PartStyle

/**
 * The pack's touch target (`sys.size.target`) round a control drawn smaller than it: the layout takes
 * at least [target] on each side, the control drawn centred in it, so its 40 dp visual still answers
 * and announces a 48 dp target. The `orchel` drawers' own modifier, from the pack, not Material's.
 * Its node's bounds are the target, and it tells where the control is drawn inside them
 * ([DrawnBox.Key], renderer-parity's "the same box").
 */
fun Modifier.touchTarget(target: Dp): Modifier = this then TouchTargetElement(target)

/**
 * A field's height from its part (renderer-parity, the contract's honoured `height` and `minHeight`):
 * at least the recipe's `height`, its drawn height (its `minHeight` where it has none), growing round
 * larger text; and where `minHeight` is taller than that, the target round it ([touchTarget]), the part
 * drawn centred in it, as the Studio's preview keeps the same room round it.
 */
fun Modifier.partHeight(style: PartStyle): Modifier {
    val drawn = style.height
    val floor = style.minHeight
    val target = if (drawn.isSpecified && floor.isSpecified && floor > drawn) touchTarget(floor) else this
    return target.heightIn(min = drawn.takeOrElse { floor })
}

private data class TouchTargetElement(val target: Dp) : ModifierNodeElement<TouchTargetNode>() {
    override fun create() = TouchTargetNode(target)
    override fun update(node: TouchTargetNode) { node.target = target }
    override fun InspectorInfo.inspectableProperties() {
        name = "touchTarget"
        properties["target"] = target
    }
}

private class TouchTargetNode(var target: Dp) : Modifier.Node(), LayoutModifierNode, LayoutAwareModifierNode, SemanticsModifierNode, DrawnBox {
    private var offset = IntOffset.Zero
    private var drawn = IntSize.Zero
    private var frame: LayoutCoordinates? = null

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        val side = target.roundToPx()
        val width = maxOf(placeable.width, side)
        val height = maxOf(placeable.height, side)
        offset = IntOffset((width - placeable.width) / 2, (height - placeable.height) / 2)
        drawn = IntSize(placeable.width, placeable.height)
        return layout(width, height) { placeable.place(offset) }
    }

    override fun onPlaced(coordinates: LayoutCoordinates) { frame = coordinates }

    override fun SemanticsPropertyReceiver.applySemantics() { this[DrawnBox.Key] = this@TouchTargetNode }

    override fun rectInRoot(): Rect? {
        val coordinates = frame?.takeIf { isAttached && it.isAttached } ?: return null
        // The coordinates are the target's when they are larger than what is drawn, else the drawn element's own.
        val inner = coordinates.size == drawn
        val origin = coordinates.positionInRoot() + if (inner) Offset.Zero else Offset(offset.x.toFloat(), offset.y.toFloat())
        return Rect(origin, Size(drawn.width.toFloat(), drawn.height.toFloat()))
    }
}
