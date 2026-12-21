package com.orchel.catalog.style

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ParentDataModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import com.orchel.catalog.g1.ExactData
import com.orchel.catalog.g1.ExactSize
import com.orchel.catalog.g1.exact
import com.orchel.catalog.g1.exactOrMeasured
import com.orchel.catalog.g1.ownData
import kotlin.math.roundToInt

/*
 * The looked controls' own columns, rows and boxes in exact px (the proof gate, 18 December 2026): the
 * Compose Column, Row and Box a look's parts were stacked in rounded each part to a whole px on its own,
 * so a control drawn at a fractional density (2.625) came out up to a dp taller than the Canvas drew it
 * and moved every part below it. These are auto layout ([AutoLayout]) under the names the looks used:
 * each part placed at the exact px of the parts before it and the control's size reported exact, so a
 * screen of controls stacks as the Canvas stacked it.
 */

/** A column of [content] [gap] dp apart (or spread by [justify]), aligned across by [align]: [AutoLayout] down. */
@Composable
internal fun ExactColumn(modifier: Modifier = Modifier, gap: Float = 0f, align: CrossAlign = CrossAlign.START, justify: Justify = Justify.START, padding: Edges = Edges.ZERO, content: @Composable () -> Unit) {
    val box = remember(gap, align, justify, padding) { BoxSpec(gap = gap, align = align, justify = justify, padding = padding) }
    AutoLayout(StackAxis.COLUMN, box, modifier, content = content)
}

/** A row of [content] [gap] dp apart (or spread by [justify]), aligned across by [align]: [AutoLayout] along. */
@Composable
internal fun ExactRow(modifier: Modifier = Modifier, gap: Float = 0f, align: CrossAlign = CrossAlign.START, justify: Justify = Justify.START, padding: Edges = Edges.ZERO, content: @Composable () -> Unit) {
    val box = remember(gap, align, justify, padding) { BoxSpec(gap = gap, align = align, justify = justify, padding = padding) }
    AutoLayout(StackAxis.ROW, box, modifier, content = content)
}

/** [content] stacked, placed across by [justify] and down by [align] inside [padding]: [AutoLayout]'s stack. */
@Composable
internal fun ExactBox(modifier: Modifier = Modifier, justify: Justify = Justify.START, align: CrossAlign = CrossAlign.START, padding: Edges = Edges.ZERO, content: @Composable () -> Unit) {
    val box = remember(justify, align, padding) { BoxSpec(justify = justify, align = align, padding = padding) }
    AutoLayout(StackAxis.STACK, box, modifier, content = content)
}

/** [ExactBox] centred both ways. */
@Composable
internal fun ExactCentred(modifier: Modifier = Modifier, padding: Edges = Edges.ZERO, content: @Composable () -> Unit) =
    ExactBox(modifier, Justify.CENTER, CrossAlign.CENTER, padding, content)

/** A Compose arrangement's gap, for a look that wrote `Arrangement.spacedBy`. */
internal fun Arrangement.HorizontalOrVertical.gapDp(): Float = spacing.value

/** A Compose alignment across a column, as auto layout's. */
internal fun Alignment.Horizontal.cross(): CrossAlign = when (this) {
    Alignment.CenterHorizontally -> CrossAlign.CENTER
    Alignment.End -> CrossAlign.END
    else -> CrossAlign.START
}

/** A Compose alignment across a row, as auto layout's. */
internal fun Alignment.Vertical.cross(): CrossAlign = when (this) {
    Alignment.CenterVertically -> CrossAlign.CENTER
    Alignment.Bottom -> CrossAlign.END
    else -> CrossAlign.START
}

/**
 * Padding in exact px: [Modifier.padding] for a part a line of parts places at its exact position. The
 * content is placed at its start's exact px rounded once, and the node is the content's exact size and
 * the padding's, rounded once and reported exact ([com.orchel.catalog.g1.ExactSize]).
 */
internal fun Modifier.exactPadding(top: Float = 0f, right: Float = 0f, bottom: Float = 0f, left: Float = 0f): Modifier =
    if (top == 0f && right == 0f && bottom == 0f && left == 0f) this else this then ExactPaddingElement(Edges(top, right, bottom, left))

internal fun Modifier.exactPadding(edges: Edges): Modifier = exactPadding(edges.top, edges.right, edges.bottom, edges.left)

internal fun Modifier.exactPadding(horizontal: Float = 0f, vertical: Float = 0f): Modifier = exactPadding(vertical, horizontal, vertical, horizontal)

internal fun Modifier.exactPadding(all: Float): Modifier = exactPadding(all, all, all, all)

/** Dp for [exactPadding]. */
internal val Dp.f: Float get() = value

private data class ExactPaddingElement(val edges: Edges) : ModifierNodeElement<ExactPaddingNode>() {
    override fun create() = ExactPaddingNode(edges)
    override fun update(node: ExactPaddingNode) { node.edges = edges }
    override fun InspectorInfo.inspectableProperties() {
        name = "exactPadding"
        properties["edges"] = edges
    }
}

private class ExactPaddingNode(var edges: Edges) : Modifier.Node(), LayoutModifierNode, ParentDataModifierNode {
    val size = ExactSize()

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val start = edges.left * density
        val top = edges.top * density
        val across = start + edges.right * density
        val down = top + edges.bottom * density
        val h = across.roundToInt()
        val v = down.roundToInt()
        val placeable = measurable.measure(constraints.offset(-h, -v))
        val w = measurable.exact(placeable.width, width = true) + across
        val hh = measurable.exact(placeable.height, width = false) + down
        val width = constrainW(constraints, w.roundToInt())
        val height = constrainH(constraints, hh.roundToInt())
        size.width = exactOrMeasured(width, w)
        size.height = exactOrMeasured(height, hh)
        return layout(width, height) { placeable.placeRelative(start.roundToInt(), top.roundToInt()) }
    }

    override fun Density.modifyParentData(parentData: Any?): Any = ExactData(parentData.ownData(), size)
}

private fun Constraints.offset(horizontal: Int, vertical: Int): Constraints = Constraints(
    (minWidth + horizontal).coerceAtLeast(0),
    if (maxWidth == Constraints.Infinity) maxWidth else (maxWidth + horizontal).coerceAtLeast(0),
    (minHeight + vertical).coerceAtLeast(0),
    if (maxHeight == Constraints.Infinity) maxHeight else (maxHeight + vertical).coerceAtLeast(0),
).let { if (it.minWidth > it.maxWidth || it.minHeight > it.maxHeight) Constraints(minOf(it.minWidth, it.maxWidth), it.maxWidth, minOf(it.minHeight, it.maxHeight), it.maxHeight) else it }

private fun constrainW(c: Constraints, w: Int) = w.coerceIn(c.minWidth, c.maxWidth)

private fun constrainH(c: Constraints, h: Int) = h.coerceIn(c.minHeight, c.maxHeight)
