package com.orchel.catalog.g1

import androidx.a2ui.compose.runtime.A2uiComponentReference
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.runtime.observeA2uiComponentState
import androidx.a2ui.compose.ui.catalog.A2uiBasicCatalogV1
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.a2ui.compose.runtime.A2uiComponentState
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.LocalCatalogPack
import com.orchel.catalog.CatalogPack
import androidx.compose.runtime.key
import androidx.compose.runtime.compositionLocalOf
import androidx.a2ui.compose.runtime.A2uiProperty
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import com.orchel.catalog.orchel.Draw

/*
 * The Row and Column layout both packs share (foundation only): the Orchel pack draws every Row and
 * Column with it, and Material's Row and Column draw with it when a child is a filling Spacer, which
 * AndroidX's Material A2UI layouts cannot weigh. A child's `weight`, a filling spacer, or a
 * stretched justify shares the free space ([layoutWeight]).
 */

fun horizontalArrangement(justify: A2uiBasicCatalogV1.Row.Justify, gap: Dp): Arrangement.Horizontal = when (justify) {
    A2uiBasicCatalogV1.Row.Justify.Start, A2uiBasicCatalogV1.Row.Justify.Stretch -> Arrangement.spacedBy(gap, Alignment.Start)
    A2uiBasicCatalogV1.Row.Justify.Center -> Arrangement.spacedBy(gap, Alignment.CenterHorizontally)
    A2uiBasicCatalogV1.Row.Justify.End -> Arrangement.spacedBy(gap, Alignment.End)
    A2uiBasicCatalogV1.Row.Justify.SpaceAround -> Arrangement.SpaceAround
    A2uiBasicCatalogV1.Row.Justify.SpaceBetween -> Arrangement.SpaceBetween
    A2uiBasicCatalogV1.Row.Justify.SpaceEvenly -> Arrangement.SpaceEvenly
}

fun verticalArrangement(justify: A2uiBasicCatalogV1.Column.Justify, gap: Dp): Arrangement.Vertical = when (justify) {
    A2uiBasicCatalogV1.Column.Justify.Start, A2uiBasicCatalogV1.Column.Justify.Stretch -> Arrangement.spacedBy(gap, Alignment.Top)
    A2uiBasicCatalogV1.Column.Justify.Center -> Arrangement.spacedBy(gap, Alignment.CenterVertically)
    A2uiBasicCatalogV1.Column.Justify.End -> Arrangement.spacedBy(gap, Alignment.Bottom)
    A2uiBasicCatalogV1.Column.Justify.SpaceAround -> Arrangement.SpaceAround
    A2uiBasicCatalogV1.Column.Justify.SpaceBetween -> Arrangement.SpaceBetween
    A2uiBasicCatalogV1.Column.Justify.SpaceEvenly -> Arrangement.SpaceEvenly
}

/**
 * `Row.align` (catalog-range): Orchel's own, the catalog's values with `baseline`, which AndroidX's
 * `A2uiBasicCatalogV1.Row.AlignProperty` refuses (its enum has four, so the processor failed the
 * whole surface). Both packs' Row register this in its place ([properties]) and read it: `baseline`
 * is drawn as a start-aligned row whose children sit on their first text baseline ([Baseline]); a
 * per-size map was resolved by the renderer before the value got here.
 */
object RowAlign {
    const val BASELINE = "baseline"

    val Property = A2uiProperty.stringEnum(
        "align",
        A2uiBasicCatalogV1.Row.Align.entries.map { it.value } + BASELINE,
        false,
        "Where the children sit across the row: start, center, end, stretch, or on their first text baseline.",
    )

    /** [declared] with AndroidX's `align` replaced by Orchel's. */
    fun properties(declared: List<A2uiProperty<*>>): List<A2uiProperty<*>> = declared.filterNot { it.key == Property.key } + Property

    /** The typed alignment for [wire]: `baseline` is a start row (its baseline is [Baseline]); absent or unknown, AndroidX's default. */
    fun of(wire: String?): A2uiBasicCatalogV1.Row.Align =
        A2uiBasicCatalogV1.Row.Align.entries.firstOrNull { it.value == wire } ?: if (wire == BASELINE) A2uiBasicCatalogV1.Row.Align.Start else Defaults.rowAlign

    /** Whether the Row being drawn aligns its children by baseline; provided around its typed content, read once. */
    val Baseline = compositionLocalOf { false }
}

/** The line alignment a Column gives the text drawn in it ([com.orchel.catalog.LocalOrchelTextAlign]). */
fun columnTextAlign(align: A2uiBasicCatalogV1.Column.Align): TextAlign = when (align) {
    A2uiBasicCatalogV1.Column.Align.Center -> TextAlign.Center
    A2uiBasicCatalogV1.Column.Align.End -> TextAlign.End
    A2uiBasicCatalogV1.Column.Align.Start, A2uiBasicCatalogV1.Column.Align.Stretch -> TextAlign.Start
}

/**
 * Children in a row; a child's `weight`, a filling spacer, or a stretched justify shares the free
 * width. A row's children are side by side, so none of them may bleed: they draw with no gutter
 * ([NoGutter], design-foundations).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun RowLayout(
    scope: A2uiComponentScope,
    children: List<A2uiComponentReference>,
    arrangement: Arrangement.Horizontal,
    align: A2uiBasicCatalogV1.Row.Align,
    stretchJustify: Boolean,
    modifier: Modifier,
    baseline: Boolean = false,
    stretchFlexibleOnly: Boolean = Defaults.rowStretchFlexibleOnly,
) {
    val stretch = align == A2uiBasicCatalogV1.Row.Align.Stretch && !baseline
    val vertical = when (align) {
        A2uiBasicCatalogV1.Row.Align.Center -> Alignment.CenterVertically
        A2uiBasicCatalogV1.Row.Align.End -> Alignment.Bottom
        A2uiBasicCatalogV1.Row.Align.Start, A2uiBasicCatalogV1.Row.Align.Stretch -> Alignment.Top
    }
    NoGutter {
        val states = children.map { scope.observeA2uiComponentState(it) }
        val weighted = states.any { it.layoutWeight(stretchJustify, inRow = true) != null }
        if (!stretch && !weighted) {
            // Nothing shares the free width, so a row that no longer fits (2x text, a narrow window)
            // wraps whole children onto the next line at the same gap, never breaking a word (brief 3.5).
            FlowRow(
                modifier,
                horizontalArrangement = arrangement,
                verticalArrangement = Arrangement.spacedBy(arrangement.spacing),
                itemVerticalAlignment = vertical,
            ) {
                // `baseline` (catalog-range): each child sits on its first text baseline; a child with none sits on its bottom edge.
                val onBaseline = if (baseline) Modifier.alignByBaseline() else Modifier
                children.forEachIndexed { index, reference ->
                    key(reference.id, reference.baseDataPath) {
                        // A vertical Divider may be as tall as its line, which only the flow row knows (LocalRowLineHeight).
                        val line = if (states[index].type() == "Divider") Modifier.fillMaxRowHeight() else Modifier
                        CompositionLocalProvider(LocalRowLineHeight provides line) { Stacked(states, index, arrangement.spacing) { Draw(states[index], onBaseline.then(it)) } }
                    }
                }
            }
            return@NoGutter
        }
        // A stretching row is as tall as its tallest child, its height open or not, and fills only its
        // flexible children's height (the renderer contract's `rowStretch`, [stretched]).
        Row(if (stretch) modifier.tallestChildHeight() else modifier, horizontalArrangement = arrangement, verticalAlignment = vertical) {
            val onBaseline = if (baseline) Modifier.alignByBaseline() else Modifier
            children.forEachIndexed { index, reference ->
                key(reference.id, reference.baseDataPath) {
                    val state = states[index]
                    val weight = state.layoutWeight(stretchJustify, inRow = true)
                    val weighted = if (weight != null) Modifier.weight(weight) else Modifier
                    Stacked(states, index, arrangement.spacing) {
                        if (stretch) Draw(state, weighted.then(it).stretched(StretchAxis.Height, stretchFlexibleOnly))
                        else Draw(state, onBaseline.then(weighted).then(it))
                    }
                }
            }
        }
    }
}

/**
 * Children in a column; a child's `weight`, a filling spacer, or a stretched justify shares the free
 * height. `align: stretch` fills a flexible child's width; one with its own width keeps it ([stretched]). A column spans its parent's width, so the gutter passes through to its children
 * (design-foundations): what bleeds in it (a horizontal List, Tabs, a full-width Divider, a ListItem
 * under Material's drawers) bleeds, a ListItem under the `orchel` drawers sits on the gutter as a
 * cell, and only its first child can be the surface's lead
 * (a hero image). A Divider between two list rows starts at the rows' text keyline ([dividerKeyline]).
 */
@Composable
fun ColumnLayout(
    scope: A2uiComponentScope,
    children: List<A2uiComponentReference>,
    arrangement: Arrangement.Vertical,
    align: A2uiBasicCatalogV1.Column.Align,
    stretchJustify: Boolean,
    modifier: Modifier,
    segments: ListVariant? = null,
    stretchFlexibleOnly: Boolean = Defaults.columnStretchFlexibleOnly,
    edges: Boolean = true,
) {
    val stretch = align == A2uiBasicCatalogV1.Column.Align.Stretch
    val horizontal = when (align) {
        A2uiBasicCatalogV1.Column.Align.Center -> Alignment.CenterHorizontally
        A2uiBasicCatalogV1.Column.Align.End -> Alignment.End
        A2uiBasicCatalogV1.Column.Align.Start, A2uiBasicCatalogV1.Column.Align.Stretch -> Alignment.Start
    }
    val lead = LocalSurfaceLead.current
    // A scrolling surface's root Column is at least the viewport's height, so `justify` has room to work.
    val viewport = LocalSurfaceViewport.current
    val sized = if (viewport.isSpecified) Modifier.heightIn(min = viewport) else Modifier
    // The body's top Column (catalog-reach): its direct children may bleed to the edges, the first to the top too.
    val bodyTop = if (edges) LocalBodyTop.current else null
    val gutter = LocalGutter.current
    Column((if (stretch) modifier.fillMaxWidth() else modifier).then(sized), verticalArrangement = arrangement, horizontalAlignment = horizontal) {
        val states = children.map { scope.observeA2uiComponentState(it) }
        children.forEachIndexed { index, reference ->
            key(reference.id, reference.baseDataPath) {
                val state = states[index]
                val weight = state.layoutWeight(stretchJustify)
                val weighted = if (weight != null) Modifier.weight(weight) else Modifier
                val keyline = if (state.type() == "Divider") dividerKeyline(scope, states.getOrNull(index - 1), states.getOrNull(index + 1)) else null
                // A grouped or inset List's rows (catalog-range) are told their place in the group.
                val segment = segments?.let { ListSegment(index, children.size, it) }
                val reach = bodyTop?.let { if (index == 0) EdgeBleed(gutter, it.above, it.safe) else EdgeBleed(gutter, 0.dp, 0.dp) }
                CompositionLocalProvider(LocalSurfaceLead provides (lead && index == 0), LocalDividerInset provides keyline, LocalSurfaceViewport provides Dp.Unspecified, LocalListSegment provides segment, LocalBodyTop provides null) {
                    // A stretching column fills only its flexible children's width (the renderer contract's
                    // `columnStretch`): a child with its own width keeps it, at the start ([stretched]).
                    Draw(state, (if (stretch) weighted.stretched(StretchAxis.Width, stretchFlexibleOnly) else weighted).edgeBleedMark(reach))
                }
            }
        }
    }
}

private fun A2uiComponentState?.type(): String? = (this as? A2uiComponentState.Success)?.component?.type

/**
 * Where a Divider between [before] and [after] starts (brief section 5, rule 5): between two list
 * rows, at their text keyline, the gutter plus, under the `orchel` drawers on the gutter, the row's
 * cell inset (`sys.layout.inset.container`; inside a container a row has none), the
 * leading element and `sys.layout.row.gap` when the rows lead with one; anywhere else null, a
 * full-width rule.
 */
@Composable
internal fun dividerKeyline(scope: A2uiComponentScope, before: A2uiComponentState?, after: A2uiComponentState?): Dp? {
    if (before.type() != "ListItem" || after.type() != "ListItem") return null
    val tokens = LocalOrchelTokens.current
    val gutter = LocalGutter.current
    // Under the `orchel` drawers a row is a cell on the gutter with its own inset, so its text starts
    // past both; under Material's a row bleeds and its text starts on the gutter (design-foundations).
    val material = LocalCatalogPack.current.drawers == CatalogPack.MATERIAL_DRAWERS
    // Inside a padded Card or Box there is no gutter and an `orchel` row has no inset of its own: its text
    // starts at the row's own start, past the leading element (catalog-reach fix 3; it sat 12 dp further in).
    val inset = if (material || gutter <= 0.dp) gutter else gutter + tokens.layout.inset.container
    val leading = (before as A2uiComponentState.Success).component.properties.get(ListItemContract.Leading) ?: return inset
    val leadingType = scope.observeA2uiComponentState(leading).type()
    val size = if (leadingType == "Avatar") tokens.size.avatar.medium else tokens.size.icon.large
    return inset + size + tokens.layout.row.gap
}

/**
 * An avatar group (design-foundations, brief 5): consecutive Avatars in a Row, and a count Badge that
 * ends them, overlap by a quarter of their size; each one after the first takes [LocalAvatarRing], a
 * ring in the surface's colour, so the overlap reads. [content] gets the modifier that pulls it over
 * the one before, through the row's [gap].
 */
@Composable
private fun Stacked(states: List<A2uiComponentState>, index: Int, gap: Dp, content: @Composable (Modifier) -> Unit) {
    val type = states[index].type()
    val stacked = index > 0 && states[index - 1].type() == "Avatar" && (type == "Avatar" || type == "Badge")
    if (!stacked) return content(Modifier)
    CompositionLocalProvider(LocalAvatarRing provides (type == "Avatar")) { content(Modifier.overlapBefore(gap)) }
}

/**
 * In a row that wraps, what makes a Divider drawn here as tall as its line (`FlowRowScope.fillMaxRowHeight`),
 * the row's height being known only once every child of the line is measured; nothing elsewhere.
 * [verticalDividerHeight] applies it for every drawer set.
 */
private val LocalRowLineHeight = androidx.compose.runtime.staticCompositionLocalOf<Modifier> { Modifier }

/**
 * The height of a vertical Divider's line, for every drawer set (material-drawer-fixes,
 * orchel-divider-height). Each draws the line on a canvas (Material's `VerticalDivider`, Compose
 * Unstyled's separator): a `Spacer` that draws at the height its constraints fix and is 0 high when
 * they only bound it. Its own `fillMaxHeight` fixes nothing in a row of open height (a scrolling
 * surface, a wrapping row's line), and a minimum outside it only reserves room round a line of no
 * height, so a box was laid out and nothing drawn. Here the line fills a row of bounded height, and
 * in a row that wraps (no child weighted) it is as tall as its line ([LocalRowLineHeight]). In a row
 * whose children share its width (a `weight`, a filling spacer, a stretched justify) or stretch, and
 * whose height is open, it is [min], the recipe's `lineVertical.minHeight` (nothing when the recipe
 * sets none): that row cannot give a child its height without intrinsics.
 */
@Composable
internal fun Modifier.verticalDividerHeight(min: Dp): Modifier = then(LocalRowLineHeight.current).definiteHeight(min)

/** A fixed height for what is measured here: a bounded height filled, as `fillMaxHeight` would; an open one at least [min]. */
private fun Modifier.definiteHeight(min: Dp): Modifier = layout { measurable, constraints ->
    val least = if (min.isSpecified) min.roundToPx() else 0
    val height = if (constraints.hasBoundedHeight) constraints.maxHeight else maxOf(constraints.minHeight, least)
    val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
    layout(placeable.width, height) { placeable.place(0, 0) }
}

/** Whether the Avatar drawn here overlaps the one before it in a group, so it draws its `ring`. */
val LocalAvatarRing = androidx.compose.runtime.compositionLocalOf { false }

/** Pulls a component back over its predecessor by [gap] and a quarter of its own height, without changing its size. */
private fun Modifier.overlapBefore(gap: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val shift = (gap.roundToPx() + placeable.height / 4).coerceAtMost(placeable.width)
    layout(placeable.width - shift, placeable.height) { placeable.placeRelative(-shift, 0) }
}

/** In an avatar group ([LocalAvatarRing]), the `ring` part round the avatar: its border, outside the frame. */
@Composable
fun Modifier.avatarRing(ring: com.orchel.catalog.PartStyle): Modifier {
    if (!LocalAvatarRing.current || !(ring.borderWidth > androidx.compose.ui.unit.Dp(0f))) return this
    return drawBehind { drawCircle(ring.border, radius = size.minDimension / 2 + ring.borderWidth.toPx()) }
}
