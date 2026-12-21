package com.orchel.catalog.g1

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ParentDataModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * Exact px (the proof gate, 18 December 2026). At a density whose px are fractional (2.625 at 420 dpi)
 * Compose rounds every size it measures to a whole px on its own: a 44 dp row of 115.5 px is drawn 116,
 * a 1 dp rule of 2.625 px is drawn 3, and down a column of such parts the half px add up, where the
 * Canvas places each part at its exact position (the styled fixtures drifted up to 3.6 dp on the
 * emulator). A layout that knows the size it meant in exact px reports it ([ExactSize], through its
 * parent data, [reportsExact]); a layout that places children in a line places each at the rounded sum
 * of the exact sizes before it ([exactMain]), so every part's edge is within half a px of the Canvas's
 * however long the column. A size is rounded once, where it is placed; nothing drawn changes size by
 * more than the half px its own rounding gives. At a whole-px density (3) every value is whole and
 * nothing moves.
 */

/** The size a layout meant, in exact px, before Compose rounded it; NaN where it did not say. Written when the layout is measured. */
class ExactSize {
    var width = Float.NaN
    var height = Float.NaN
}

/** A child's parent data with the [size] it reported beside the parent data it carries ([inner]). */
class ExactData internal constructor(val inner: Any?, val size: ExactSize)

/** For a parent data node: [mine] as the child's parent data, keeping the exact size reported below it. */
fun keepExact(below: Any?, mine: Any?): Any? = if (below is ExactData) ExactData(mine, below.size) else mine

/** A child's own parent data, without the exact size it carries. */
fun Any?.ownData(): Any? = if (this is ExactData) inner else this

/**
 * [measured] px of a child on one axis ([width] or its height), as the exact px it reported, where
 * that rounds to what was measured (a modifier outside it that changed its size leaves the measured).
 * Read after the child is measured.
 */
fun Measurable.exact(measured: Int, width: Boolean): Float {
    val size = (parentData as? ExactData)?.size ?: return measured.toFloat()
    val value = if (width) size.width else size.height
    return if (value.isFinite() && abs(value - measured) <= ROUNDING) value else measured.toFloat()
}

/** [measured] for a layout's own size, as [wanted] exact px where that is what it rounds to. */
fun exactOrMeasured(measured: Int, wanted: Float): Float = if (wanted.isFinite() && abs(wanted - measured) <= ROUNDING) wanted else measured.toFloat()

/** Half a px and a little for float error: how far a rounded size is from the exact one. */
private const val ROUNDING = 0.51f

/** Reports [size] to the parent laying this node out (a layout that writes it when measured). */
fun Modifier.reportsExact(size: ExactSize): Modifier = this then ReportsExactElement(size)

private class ReportsExactElement(val size: ExactSize) : ModifierNodeElement<ReportsExactNode>() {
    override fun create() = ReportsExactNode(size)
    override fun update(node: ReportsExactNode) { node.size = size }
    override fun InspectorInfo.inspectableProperties() { name = "reportsExact" }
    override fun equals(other: Any?): Boolean = other is ReportsExactElement && other.size === size
    override fun hashCode(): Int = System.identityHashCode(size)
}

private class ReportsExactNode(var size: ExactSize) : Modifier.Node(), ParentDataModifierNode {
    override fun Density.modifyParentData(parentData: Any?): Any = ExactData(parentData.ownData(), size)
}

/**
 * A fixed size in dp ([width], [height]; null leaves that axis to the content), rounded to px for the
 * node and reported exact to the parent ([reportsExact]): `Modifier.size` for a part a line of parts
 * places at its exact position.
 */
fun Modifier.exactSize(width: Float? = null, height: Float? = null): Modifier =
    if (width == null && height == null) this else this then ExactSizeElement(width, height)

/** [exactSize] on the height alone. */
fun Modifier.exactHeight(height: Float): Modifier = exactSize(height = height)

/** [exactSize] on the width alone. */
fun Modifier.exactWidth(width: Float): Modifier = exactSize(width = width)

private data class ExactSizeElement(val width: Float?, val height: Float?) : ModifierNodeElement<ExactSizeNode>() {
    override fun create() = ExactSizeNode(width, height)
    override fun update(node: ExactSizeNode) {
        node.width = width
        node.height = height
    }
    override fun InspectorInfo.inspectableProperties() {
        name = "exactSize"
        properties["width"] = width
        properties["height"] = height
    }
}

private class ExactSizeNode(var width: Float?, var height: Float?) : Modifier.Node(), LayoutModifierNode, ParentDataModifierNode {
    val size = ExactSize()

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val w = width?.let { (it * density).roundToInt().coerceIn(constraints.minWidth, constraints.maxWidth) }
        val h = height?.let { (it * density).roundToInt().coerceIn(constraints.minHeight, constraints.maxHeight) }
        val placeable = measurable.measure(
            Constraints(w ?: constraints.minWidth, w ?: constraints.maxWidth, h ?: constraints.minHeight, h ?: constraints.maxHeight),
        )
        size.width = width?.let { exactOrMeasured(placeable.width, it * density) } ?: measurable.exact(placeable.width, width = true)
        size.height = height?.let { exactOrMeasured(placeable.height, it * density) } ?: measurable.exact(placeable.height, width = false)
        return layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
    }

    // Its own lengths are its intrinsics where it has them (one-layout-engine asks a part by them).
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int =
        width?.let { (it * density).roundToInt() } ?: measurable.minIntrinsicWidth(heightPx() ?: height)
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int =
        width?.let { (it * density).roundToInt() } ?: measurable.maxIntrinsicWidth(heightPx() ?: height)
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int): Int =
        height?.let { (it * density).roundToInt() } ?: measurable.minIntrinsicHeight(widthPx() ?: width)
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int): Int =
        height?.let { (it * density).roundToInt() } ?: measurable.maxIntrinsicHeight(widthPx() ?: width)
    private fun IntrinsicMeasureScope.heightPx() = height?.let { (it * density).roundToInt() }
    private fun IntrinsicMeasureScope.widthPx() = width?.let { (it * density).roundToInt() }

    override fun Density.modifyParentData(parentData: Any?): Any = ExactData(parentData.ownData(), size)
}

/**
 * Copies the exact size of the node it is on into [into] when it is measured: with [reportsExact] of the
 * same [into] on a wrapper that hugs it (a Box from elsewhere that does not read parent data), the
 * wrapper's parent reads the wrapped part's exact size.
 */
fun Modifier.feedsExact(into: ExactSize): Modifier = this then FeedsExactElement(into)

private class FeedsExactElement(val into: ExactSize) : ModifierNodeElement<FeedsExactNode>() {
    override fun create() = FeedsExactNode(into)
    override fun update(node: FeedsExactNode) { node.into = into }
    override fun InspectorInfo.inspectableProperties() { name = "feedsExact" }
    override fun equals(other: Any?): Boolean = other is FeedsExactElement && other.into === into
    override fun hashCode(): Int = System.identityHashCode(into)
}

private class FeedsExactNode(var into: ExactSize) : Modifier.Node(), LayoutModifierNode {
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        into.width = measurable.exact(placeable.width, width = true)
        into.height = measurable.exact(placeable.height, width = false)
        return layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
    }
}
