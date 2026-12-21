package com.orchel.catalog.g1

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ParentDataModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density

/*
 * `align: stretch` as CSS and A2UI mean it (renderer-parity, the renderer contract's
 * `Behaviours.*Stretch`, `flexibleOnly`): a stretched Column fills only a flexible child's width, and
 * a stretched Row only a flexible child's height; a child whose drawer or pack part gives it a size of
 * its own (a fab, an icon button, an avatar, a Skeleton circle, a ring, a compact stepper) keeps it,
 * placed at the start of the cross axis, as `align-self: stretch` yields to a definite size in CSS.
 *
 * A drawer says so with [ownSize] on the modifier its root takes. The stretching container gives each
 * child [stretched], which reads that declaration from the child's parent data and gives a flexible
 * child the full cross size and one with its own size the room to keep it.
 */

/**
 * Declares that the part drawn on this node has its own [width] and/or [height] (from its pack part or
 * its drawer), so a stretching Row or Column leaves that axis at its own size ([stretched]). Put it
 * on the modifier the drawer's root takes; it changes nothing else.
 */
fun Modifier.ownSize(width: Boolean = true, height: Boolean = true): Modifier =
    if (!width && !height) this else this then OwnSizeElement(width, height)

/** What [ownSize] declared on a child, merged over any inner declaration; [fills] keeps a [FillsRoom] under it. */
internal data class OwnSize(val width: Boolean, val height: Boolean, val fills: Boolean = false)

/** one-layout-engine: a part that fills the width it is given (`fillRoom`), said to the styled region holding it. */
internal object FillsRoom

/** Whether a child's parent data says it fills its room, under an [ownSize] or not. */
internal fun Any?.fillsRoom(): Boolean = ownData().let { it === FillsRoom || (it as? OwnSize)?.fills == true }

private data class OwnSizeElement(val width: Boolean, val height: Boolean) : ModifierNodeElement<OwnSizeNode>() {
    override fun create() = OwnSizeNode(width, height)
    override fun update(node: OwnSizeNode) {
        node.width = width
        node.height = height
    }
    override fun InspectorInfo.inspectableProperties() {
        name = "ownSize"
        properties["width"] = width
        properties["height"] = height
    }
}

private class OwnSizeNode(var width: Boolean, var height: Boolean) : Modifier.Node(), ParentDataModifierNode {
    override fun Density.modifyParentData(parentData: Any?): Any {
        val inner = parentData.ownData() as? OwnSize
        return keepExact(parentData, OwnSize(width || inner?.width == true, height || inner?.height == true, parentData.fillsRoom()))!!
    }
}

/** The cross axis [stretched] stretches: a Column's width, or a Row's height. */
enum class StretchAxis { Width, Height }

/**
 * One child of a stretching Row or Column, on the modifier its drawer's root takes: under the
 * contract's `flexibleOnly` ([flexibleOnly]), a child that declared its own size on [axis] ([ownSize],
 * on a modifier inside this one) is measured at its own size and placed at the start of the cross
 * axis; any other is given the whole bounded cross size, as `fillMaxWidth` or `fillMaxHeight` would.
 * A modifier, not a wrapping layout, so a child that draws nothing (a hidden reveal) leaves no node
 * for the container's spacing to count.
 */
internal fun Modifier.stretched(axis: StretchAxis, flexibleOnly: Boolean): Modifier = this then StretchElement(axis, flexibleOnly)

private data class StretchElement(val axis: StretchAxis, val flexibleOnly: Boolean) : ModifierNodeElement<StretchNode>() {
    override fun create() = StretchNode(axis, flexibleOnly)
    override fun update(node: StretchNode) {
        node.axis = axis
        node.flexibleOnly = flexibleOnly
    }
    override fun InspectorInfo.inspectableProperties() {
        name = "stretched"
        properties["axis"] = axis
        properties["flexibleOnly"] = flexibleOnly
    }
}

private class StretchNode(var axis: StretchAxis, var flexibleOnly: Boolean) : Modifier.Node(), LayoutModifierNode {
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val own = (measurable.parentData.ownData() as? OwnSize)?.takeIf { flexibleOnly }
        val child = when {
            axis == StretchAxis.Width && own?.width != true && constraints.hasBoundedWidth -> constraints.copy(minWidth = constraints.maxWidth)
            axis == StretchAxis.Height && own?.height != true && constraints.hasBoundedHeight -> constraints.copy(minHeight = constraints.maxHeight)
            else -> constraints
        }
        val placeable = measurable.measure(child)
        return layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
    }
}

/**
 * A stretching Row whose own height is open (in a scroll, a wrap-height Card) as tall as its tallest
 * child, so that its flexible children have a height to fill and a Column among them has room for its
 * `justify` (renderer-parity): `height(IntrinsicSize.Min)`, which CSS's flexbox does without asking.
 * A child that cannot answer an intrinsic measurement (a lazy or `BoxWithConstraints` layout, a
 * pager) leaves the row as it was, its children at their own heights, rather than failing the screen.
 * A bounded height is left to the row's parent.
 */
internal fun Modifier.tallestChildHeight(): Modifier = layout { measurable, constraints ->
    val height = if (constraints.hasFixedHeight) null else {
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else Constraints.Infinity
        try {
            measurable.minIntrinsicHeight(width).coerceIn(constraints.minHeight, constraints.maxHeight)
        } catch (refused: IllegalStateException) {
            null
        }
    }
    val placeable = measurable.measure(if (height == null) constraints else constraints.copy(minHeight = height, maxHeight = height))
    layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
}
