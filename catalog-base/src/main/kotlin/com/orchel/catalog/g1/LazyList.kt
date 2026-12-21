package com.orchel.catalog.g1

import androidx.a2ui.compose.runtime.A2uiComponentReference
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.runtime.A2uiComponentState
import androidx.a2ui.compose.runtime.observeA2uiComponentState
import androidx.a2ui.compose.ui.catalog.A2uiBasicCatalogV1
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import com.orchel.catalog.orchel.Draw

/*
 * lazy-list: a long List draws only the rows in view (T1, 14 December 2026: a List of 1,000 rows
 * filled a 192 MB heap, 5,000 ran out of memory, because every row was composed up front).
 *
 * A List does not scroll itself: it lies in the surface's scroll (or a Scaffold body's, a sheet's), so
 * the whole surface scrolls as one, at twice the font scale too ([PackListDrawer]). A `LazyColumn`
 * there would be a second vertical scroller measured with an open height, which Compose refuses, and
 * bounding it would split the surface's scroll in two. So a long list is windowed in place instead,
 * as SwiftUI's `LazyVStack` is inside a `ScrollView`: it is laid out at its full length, every row it
 * has not composed counted at the height measured for it before or, never measured, the mean of those
 * measured, and only the rows within a window of the part on screen are composed, keyed by the child's
 * id and data path. The part on screen is what of the list the window and its clipping ancestors (the
 * surface's scroll) show, read after each placement; the window reaches one screen beyond it on each
 * side, so a scroll of up to a screen a frame finds its rows composed. A row that leaves the window is
 * disposed; its height is kept.
 *
 * A short list ([LIST_EAGER_MOST] items or fewer) is drawn whole, as every list was, so intrinsic
 * measurements, a stretching row's height and a screen reader's rows past the screen keep working
 * where the cost is small. The iOS SDK draws by the same rule.
 */

/** The most items a List draws whole; past it only the rows in view are composed (lazy-list). The iOS SDK holds the same number. */
const val LIST_EAGER_MOST = 40

/**
 * A long vertical List's rows (lazy-list), as [ColumnLayout] draws a list's (no `edges`, no stretched
 * justify): spaced by [gap], placed across by [align] (`stretch` fills a flexible row's width), a
 * grouped or inset list's rows told their place ([segments]), a Divider between two rows starting at
 * their keyline; only the rows in view composed.
 */
@Composable
fun LazyColumnLayout(
    scope: A2uiComponentScope,
    children: List<A2uiComponentReference>,
    gap: Dp,
    align: A2uiBasicCatalogV1.Column.Align,
    modifier: Modifier,
    segments: ListVariant? = null,
    stretchFlexibleOnly: Boolean = Defaults.listStretchFlexibleOnly,
) {
    val stretch = align == A2uiBasicCatalogV1.Column.Align.Stretch
    val horizontal = when (align) {
        A2uiBasicCatalogV1.Column.Align.Center -> Alignment.CenterHorizontally
        A2uiBasicCatalogV1.Column.Align.End -> Alignment.End
        A2uiBasicCatalogV1.Column.Align.Start, A2uiBasicCatalogV1.Column.Align.Stretch -> Alignment.Start
    }
    val lead = LocalSurfaceLead.current
    val viewport = LocalSurfaceViewport.current
    val sized = if (viewport.isSpecified) Modifier.heightIn(min = viewport) else Modifier
    val outer = (if (stretch) modifier.fillMaxWidth() else modifier).then(sized)
    WindowedItems(children, vertical = true, gap, outer, cross = { size, space, direction -> horizontal.align(size, space, direction) }) { index ->
        val state = scope.observeA2uiComponentState(children[index])
        val keyline = if (state.typeName() == "Divider") {
            dividerKeyline(scope, children.getOrNull(index - 1)?.let { scope.observeA2uiComponentState(it) }, children.getOrNull(index + 1)?.let { scope.observeA2uiComponentState(it) })
        } else {
            null
        }
        val segment = segments?.let { ListSegment(index, children.size, it) }
        CompositionLocalProvider(LocalSurfaceLead provides (lead && index == 0), LocalDividerInset provides keyline, LocalSurfaceViewport provides Dp.Unspecified, LocalListSegment provides segment, LocalBodyTop provides null) {
            Draw(state, if (stretch) Modifier.stretched(StretchAxis.Width, stretchFlexibleOnly) else Modifier)
        }
    }
}

/**
 * A long horizontal List's items (lazy-list), as [RowLayout] draws a list's (no stretched justify),
 * in the list's own horizontal scroll: spaced by [gap], placed across by [align]; `stretch` makes the
 * row as tall as the tallest item composed and fills a flexible item's height. Only the items in view
 * are composed.
 */
@Composable
fun LazyRowLayout(
    scope: A2uiComponentScope,
    children: List<A2uiComponentReference>,
    gap: Dp,
    align: A2uiBasicCatalogV1.Row.Align,
    modifier: Modifier,
    stretchFlexibleOnly: Boolean = Defaults.listStretchFlexibleOnly,
) {
    val stretch = align == A2uiBasicCatalogV1.Row.Align.Stretch
    val vertical = when (align) {
        A2uiBasicCatalogV1.Row.Align.Center -> Alignment.CenterVertically
        A2uiBasicCatalogV1.Row.Align.End -> Alignment.Bottom
        A2uiBasicCatalogV1.Row.Align.Start, A2uiBasicCatalogV1.Row.Align.Stretch -> Alignment.Top
    }
    NoGutter {
        WindowedItems(children, vertical = false, gap, modifier, cross = { size, space, _ -> vertical.align(size, space) }, stretchCross = stretch) { index ->
            val state = scope.observeA2uiComponentState(children[index])
            Draw(state, if (stretch) Modifier.stretched(StretchAxis.Height, stretchFlexibleOnly) else Modifier)
        }
    }
}

/** The type of the component a state holds, once it is ready. */
internal fun A2uiComponentState?.typeName(): String? = (this as? A2uiComponentState.Success)?.component?.type

/**
 * The windowed layout under [LazyColumnLayout] and [LazyRowLayout]: [children] along the main axis
 * ([vertical] or not), [gap] apart, each placed across by [cross]; with [stretchCross], every item
 * composed is measured at the largest least cross size among them. An item that draws nothing takes
 * no room and no gap, as in a Column.
 */
@Composable
private fun WindowedItems(
    children: List<A2uiComponentReference>,
    vertical: Boolean,
    gap: Dp,
    modifier: Modifier,
    cross: (size: Int, space: Int, direction: LayoutDirection) -> Int,
    stretchCross: Boolean = false,
    item: @Composable (index: Int) -> Unit,
) {
    val state = remember { WindowState() }
    val screen = LocalWindowInfo.current.containerSize.let { if (vertical) it.height else it.width }
    val rtl = !vertical && LocalLayoutDirection.current == LayoutDirection.Rtl
    SubcomposeLayout(
        modifier
            .then(LastSizeIntrinsics(state))
            .onGloballyPositioned { coordinates ->
                // What of the list the window and its clipping ancestors show, in the list's own coordinates.
                val shown = coordinates.boundsInWindow()
                val origin = coordinates.positionInWindow()
                val start = if (vertical) shown.top - origin.y else shown.left - origin.x
                val end = if (vertical) shown.bottom - origin.y else shown.right - origin.x
                // A right-to-left row starts at its right edge.
                val next = if (rtl) (coordinates.size.width - end).toInt()..(coordinates.size.width - start).toInt() else start.toInt()..end.toInt()
                if (next != state.shown) state.shown = next
            },
    ) { constraints ->
        val gapPx = gap.roundToPx()
        val margin = screen.coerceAtLeast(1)
        // Before the first placement the list is taken to start at the top of the window.
        val shown = state.shown ?: 0..screen
        val from = shown.first - margin
        val to = shown.last + margin
        val crossMax = if (vertical) constraints.maxWidth else constraints.maxHeight
        val itemConstraints = if (vertical) Constraints(maxWidth = crossMax) else Constraints(maxHeight = crossMax)
        val sizes = state
        var position = 0
        var placedAny = false
        val placed = ArrayList<Pair<Int, Placeable>>()
        val composed = ArrayList<Pair<Int, List<Measurable>>>()
        for (index in children.indices) {
            val reference = children[index]
            val key = reference
            val known = sizes[key]
            val start = if (placedAny) position + gapPx else position
            val estimate = known ?: state.mean()
            val visible = start <= to && start + maxOf(estimate, 0) >= from
            if (!visible) {
                if (estimate >= 0) {
                    position = start + estimate
                    placedAny = true
                }
                continue
            }
            val measurables = subcompose(key) { item(index) }
            if (measurables.isEmpty()) {
                sizes[key] = ABSENT
                continue
            }
            composed += index to measurables
            if (stretchCross) {
                // Measured below, once the tallest least height of the composed items is known.
                position = start + (known ?: estimate).coerceAtLeast(0)
                placedAny = true
                continue
            }
            var extent = 0
            for (measurable in measurables) {
                val placeable = measurable.measure(itemConstraints)
                placed += index to placeable
                extent = maxOf(extent, if (vertical) placeable.height else placeable.width)
            }
            sizes[key] = extent
            position = start + extent
            placedAny = true
        }
        if (stretchCross) {
            // A stretching row is as tall as its tallest item in view (the eager row's `tallestChildHeight`).
            val tallest = composed.maxOfOrNull { (_, measurables) ->
                measurables.maxOf { runCatching { it.minIntrinsicHeight(Constraints.Infinity) }.getOrDefault(0) }
            } ?: 0
            val height = tallest.coerceIn(constraints.minHeight, constraints.maxHeight)
            val fixed = Constraints(minHeight = 0, maxHeight = height)
            placed.clear()
            for ((index, measurables) in composed) {
                var extent = 0
                for (measurable in measurables) {
                    val placeable = measurable.measure(fixed)
                    placed += index to placeable
                    extent = maxOf(extent, placeable.width)
                }
                val reference = children[index]
                sizes[reference] = extent
            }
            // The positions again, with the widths just measured.
            position = 0
            placedAny = false
            for (reference in children) {
                val size = sizes[reference] ?: state.mean()
                if (size < 0) continue
                position = (if (placedAny) position + gapPx else position) + size
                placedAny = true
            }
        }
        val crossSize = placed.maxOfOrNull { (_, p) -> if (vertical) p.width else p.height } ?: 0
        state.crossMost = maxOf(state.crossMost, crossSize)
        val crossMin = if (vertical) constraints.minWidth else constraints.minHeight
        val crossExtent = maxOf(state.crossMost, crossMin).coerceAtMost(crossMax)
        val mainMin = if (vertical) constraints.minHeight else constraints.minWidth
        val mainMax = if (vertical) constraints.maxHeight else constraints.maxWidth
        val mainExtent = position.coerceIn(mainMin, mainMax)
        val width = if (vertical) crossExtent else mainExtent
        val height = if (vertical) mainExtent else crossExtent
        state.lastWidth = if (vertical) crossExtent else position
        state.lastHeight = if (vertical) position else crossExtent
        // Where each composed item starts: every item before it at its measured or estimated size.
        val starts = HashMap<Int, Int>(placed.size)
        if (placed.isNotEmpty()) {
            val wanted = placed.mapTo(HashSet()) { it.first }
            var at = 0
            var any = false
            for (index in children.indices) {
                val reference = children[index]
                val size = sizes[reference] ?: state.mean()
                if (size < 0) continue
                val start = if (any) at + gapPx else at
                if (index in wanted) starts[index] = start
                at = start + size
                any = true
                if (starts.size == wanted.size) break
            }
        }
        layout(width, height) {
            for ((index, placeable) in placed) {
                val main = starts[index] ?: 0
                val across = cross(if (vertical) placeable.width else placeable.height, crossExtent, layoutDirection)
                if (vertical) placeable.place(across, main) else placeable.placeRelative(main, across)
            }
        }
    }
}

/** An item composed that drew nothing: no room and no gap. */
private const val ABSENT = -1

/** What a windowed list keeps between passes: each item's measured main-axis size by key, and the part on screen. */
private class WindowState {
    private val sizes = HashMap<A2uiComponentReference, Int>()
    private var total = 0L
    private var counted = 0

    /** The part of the list on screen, along its main axis from its start; null before its first placement. */
    var shown: IntRange? by mutableStateOf(null)
    var crossMost = 0
    var lastWidth = 0
    var lastHeight = 0

    operator fun get(key: A2uiComponentReference): Int? = sizes[key]

    operator fun set(key: A2uiComponentReference, size: Int) {
        val old = sizes.put(key, size)
        if (old != null && old >= 0) {
            total -= old
            counted--
        }
        if (size >= 0) {
            total += size
            counted++
        }
    }

    /** The mean measured size of the items drawn so far: what an item never composed is counted at. */
    fun mean(): Int = if (counted == 0) DEFAULT_ESTIMATE else (total / counted).toInt()
}

/** What an item is counted at before any has been measured: none composed yet, so nothing depends on it for long. */
private const val DEFAULT_ESTIMATE = 0

/**
 * A windowed list answers an intrinsic measurement (which a `SubcomposeLayout` refuses) with its last
 * measured size, so a parent that asks one (a row of `IntrinsicSize.Min`) lays it out rather than
 * failing the screen.
 */
private data class LastSizeIntrinsics(private val state: WindowState) : ModifierNodeElement<LastSizeIntrinsicsNode>() {
    override fun create() = LastSizeIntrinsicsNode(state)
    override fun update(node: LastSizeIntrinsicsNode) {
        node.state = state
    }
}

private class LastSizeIntrinsicsNode(var state: WindowState) : Modifier.Node(), LayoutModifierNode {
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = state.lastWidth
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = state.lastWidth
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = state.lastHeight
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = state.lastHeight
}
