package com.orchel.catalog.testing

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp

/** Every node of the semantics tree, in reading order; [merged] is what an accessibility service reads. */
fun ComposeTestRule.allNodes(merged: Boolean): List<SemanticsNode> {
    val out = mutableListOf<SemanticsNode>()
    fun walk(n: SemanticsNode) {
        out += n
        n.children.forEach(::walk)
    }
    walk(onRoot(useUnmergedTree = !merged).fetchSemanticsNode())
    return out
}

/** Whether the touch bounds (what a finger can hit, including any minimum-target expansion) are at least [floorDp] square. */
fun ComposeTestRule.meetsTarget(node: SemanticsNode, floorDp: Int): Boolean {
    val minPx = with(density) { floorDp.dp.toPx() }
    val bounds = node.touchBoundsInRoot
    return bounds.width >= minPx - 0.5f && bounds.height >= minPx - 0.5f
}

/** The touch bounds, for a failure's message. */
fun SemanticsNode.targetSize(): String = "${touchBoundsInRoot.width} x ${touchBoundsInRoot.height} px"

/**
 * Visibly cut text: lines cut vertically, ellipsized, or wider than the node. `hasVisualOverflow`
 * is not used: text in a row is laid out against the full width, so it reports width overflow
 * for single lines that fit. A line is measured by its width, not its right edge, since a
 * centred or end-aligned line is placed within the width it was laid out against; a pixel or two
 * of slack absorbs that placement's rounding to whole pixels (896 px drawn in a 895 px node).
 */
fun TextLayoutResult.isClipped(): Boolean =
    didOverflowHeight || (0 until lineCount).any { isLineEllipsized(it) || getLineRight(it) - getLineLeft(it) > size.width + 2f }

/** Whether [this] node holds text that [isClipped]. */
fun SemanticsNode.hasClippedText(): Boolean {
    val results = mutableListOf<TextLayoutResult>()
    config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
    return results.firstOrNull()?.isClipped() == true
}
