package com.orchel.catalog.style

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ParentDataModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.orchel.catalog.g1.ExactSize
import com.orchel.catalog.g1.exact
import com.orchel.catalog.g1.exactOrMeasured
import com.orchel.catalog.g1.keepExact
import com.orchel.catalog.g1.ownData
import com.orchel.catalog.g1.ownSize
import com.orchel.catalog.g1.reportsExact
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * sdk-style: auto layout's box model for a styled Row, Column, Box and List, a looked control's box and
 * a drawer's own rows and columns. Sizes are border-box (the padding inside); a child keeps its own size
 * unless it says `grow` or `fill`. one-layout-engine: laid out by the canvas's own engine ([RegionLayout]),
 * so the device draws what the canvas drew.
 */

/** How the children are arranged: along a row, down a column, or stacked on top of each other. */
enum class StackAxis { ROW, COLUMN, STACK }

/**
 * A child's place in an [AutoLayout]: its [grow] (its own padding and a share of the free main space
 * when the box's own main size is known) and whether it fills the box's inner width or height.
 */
fun Modifier.autoChild(box: ChildBox): Modifier = if (box === ChildBox.NONE) this else this then AutoChildElement(box)

private data class AutoChildElement(val box: ChildBox) : ModifierNodeElement<AutoChildNode>() {
    override fun create() = AutoChildNode(box)
    override fun update(node: AutoChildNode) { node.box = box }
    override fun InspectorInfo.inspectableProperties() { name = "autoChild" }
    override fun equals(other: Any?): Boolean = other is AutoChildElement && other.box.grow == box.grow && other.box.fillWidth == box.fillWidth &&
        other.box.fillHeight == box.fillHeight && other.box.maxWidth == box.maxWidth && other.box.maxHeight == box.maxHeight && other.box.alignSelf == box.alignSelf && other.box.padding == box.padding && other.box.fixedWidth == box.fixedWidth &&
        other.box.minWidth == box.minWidth && other.box.minHeight == box.minHeight
    override fun hashCode(): Int = (box.grow?.hashCode() ?: 0) * 31 + box.fillWidth.hashCode() * 7 + box.fillHeight.hashCode() + (box.maxWidth?.hashCode() ?: 0) * 13 + (box.maxHeight?.hashCode() ?: 0) * 17 +
        (box.alignSelf?.hashCode() ?: 0) * 19
}

private class AutoChildNode(var box: ChildBox) : Modifier.Node(), ParentDataModifierNode {
    override fun Density.modifyParentData(parentData: Any?): Any = keepExact(parentData, box)!!
}

/**
 * The box's own decoration ([designedBox], census-batch-1), outside to inside: its shadow (the app's
 * own or the pack's level, drop layers outside the shape and inner layers inside it), its fill in its
 * shape (one radius or four corners), its border drawn inside over the fill and clipped to the shape,
 * and with `clip` its content clipped to it; its look reported to the render map as [part]. Its size
 * and padding are the [AutoLayout]'s. A fixed or hugging axis is declared the part's own ([ownSize])
 * so a pack's stretching Row or Column leaves it; a `fill` axis is the parent's.
 */
fun Modifier.styledBox(box: BoxSpec, part: String? = "container", behind: BackdropLayers? = null): Modifier =
    ownSize(width = box.width != StyleLength.Fill, height = box.height != StyleLength.Fill)
        .designedBox(part, box.radius, box.fill, box.fillSource, box.border, box.shadow, box.clip, box.backdrop, behind)

/**
 * Auto layout over [content]'s children: [axis], the box's size ([BoxSpec.width], `height`, min
 * sizes), its padding, its `gap` (between children; unused by a stack), `justify` and `align`. Each
 * child says its [autoChild] place; one without it hugs. Every edge is rounded once from the region's
 * exact px and the box reports its own size exact ([com.orchel.catalog.g1.ExactSize]): at a fractional
 * density nothing drifts down a column or along a row (the proof gate).
 */
@Composable
fun AutoLayout(axis: StackAxis, box: BoxSpec, modifier: Modifier = Modifier, node: RegionNode? = null, content: @Composable () -> Unit) {
    // [node]: the node its styled region made for it; else it is a region of its own (a drawer's row or column).
    RegionLayout(node ?: remember { RegionNode("box") }, axis, box, modifier, content)
}
