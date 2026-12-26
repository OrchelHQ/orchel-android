package com.orchel.catalog.orchel

import androidx.compose.ui.draw.clip

import androidx.compose.foundation.shape.RoundedCornerShape

import androidx.compose.foundation.border

import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentReference
import androidx.a2ui.compose.runtime.A2uiProperty
import com.orchel.catalog.g1.Bleed
import com.orchel.catalog.g1.StackSpacing
import com.orchel.catalog.g1.StackStep
import com.orchel.catalog.g1.ContainerLook
import com.orchel.catalog.g1.RowAlign
import com.orchel.catalog.g1.StackPaddingProperty
import com.orchel.catalog.g1.ToneProperty
import com.orchel.catalog.g1.bleedPadding
import com.orchel.catalog.g1.stackGap
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.catalog.A2uiBasicCatalogV1
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.unit.dp
import com.orchel.catalog.g1.ListLook
import com.orchel.catalog.g1.LocalGutter
import com.orchel.catalog.g1.LocalSurfaceScroll
import com.orchel.catalog.g1.NoGutter
import com.orchel.catalog.g1.pullGesture
import com.orchel.catalog.recipe
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.orchel.catalog.LocalOrchelTextAlign
import com.orchel.catalog.g1.ColumnLayout
import com.orchel.catalog.g1.Defaults
import com.orchel.catalog.g1.LIST_EAGER_MOST
import com.orchel.catalog.g1.LazyColumnLayout
import com.orchel.catalog.g1.LazyRowLayout
import com.orchel.catalog.g1.ListContract
import com.orchel.catalog.g1.RowLayout
import com.orchel.catalog.g1.columnTextAlign
import com.orchel.catalog.g1.horizontalArrangement
import com.orchel.catalog.g1.verticalArrangement
import com.orchel.catalog.style.StackAxis
import com.orchel.catalog.style.StyleProperties
import com.orchel.catalog.style.StyledStack
import com.orchel.catalog.style.styleObject

/**
 * Both packs' `Row` (parts `container`, `children`): a foundation Row, children spaced by the
 * recipe's gap for the row's `spacing` (design-foundations; `small` when absent); a child's `weight`,
 * a filling Spacer or a stretched justify shares the free width ([RowLayout]). AndroidX's typed Row
 * has no `spacing`, so it is declared here ([StackSpacing.properties]) and read around the typed
 * content, as `visible` is around every component. Its `align` is Orchel's own ([RowAlign]), since
 * AndroidX's enum has no `baseline` (catalog-range): a baseline row sits its children on their first
 * text baseline. `tone` and `padding` (catalog-range) are the shared [ContainerLook].
 */
internal object PackRow : A2uiBasicCatalogV1.Row {
    override val properties: List<A2uiProperty<*>>
        get() = StyleProperties.optionalChildren(RowAlign.properties(StackSpacing.properties(super.properties))) + ToneProperty + StackPaddingProperty

    /** AndroidX's own waits for the children, which a styled part need not have ([StyleProperties.childrenReady]). */
    @Composable
    override fun A2uiComponentScope.isReady(properties: A2uiComponentProperties): Boolean = with(StyleProperties) { childrenReady(properties) }

    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        // sdk-style: a styled Row is auto layout's box and nothing of the pack's (no spacing, padding, tone, wrap or stretch).
        properties.styleObject()?.let { style ->
            val children = properties.bindChildReferences(StyleProperties.Children).orEmpty()
            return StyledStack(children, style, StackAxis.ROW, modifier.a2uiAccessibility(properties.bind(A2uiBasicCatalogV1.Row.AccessibilityProperty), clickable = false))
        }
        val children = properties.bindChildReferences(StyleProperties.Children) ?: return
        val justify = properties.get(A2uiBasicCatalogV1.Row.JustifyProperty) ?: Defaults.rowJustify
        val written = properties.get(RowAlign.Property)
        val align = RowAlign.of(written)
        val accessibility = properties.bind(A2uiBasicCatalogV1.Row.AccessibilityProperty)
        val look = ContainerLook.of(properties, Defaults.rowPadding)
        CompositionLocalProvider(StackSpacing.Local provides (StackStep.of(properties.get(StackSpacing.Property)) ?: Defaults.rowSpacing), RowAlign.Baseline provides (written == RowAlign.BASELINE)) {
            val row = modifier.then(look.modifier("Row"))
            look.Content { TypedContent(children, justify, align, accessibility, row) }
        }
    }

    @Composable
    override fun A2uiComponentScope.TypedContent(
        children: List<A2uiComponentReference>,
        justify: A2uiBasicCatalogV1.Row.Justify,
        align: A2uiBasicCatalogV1.Row.Align,
        accessibility: A2uiBasicCatalogV1.AccessibilityAttributes?,
        modifier: Modifier,
    ) {
        val gap = stackGap("Row", StackSpacing.Local.current)
        val baseline = RowAlign.Baseline.current
        CompositionLocalProvider(LocalOrchelTextAlign provides TextAlign.Start, RowAlign.Baseline provides false) {
            RowLayout(this, children, horizontalArrangement(justify, gap), align, justify == A2uiBasicCatalogV1.Row.Justify.Stretch, modifier.a2uiAccessibility(accessibility, clickable = false), baseline)
        }
    }
}

/**
 * Both packs' `Column` (parts `container`, `children`): a foundation Column, children spaced by the
 * recipe's gap for the column's `spacing` (`medium` when absent); a child's `weight`, a filling
 * Spacer or a stretched justify shares the free height ([ColumnLayout]). `tone` and `padding`
 * (catalog-range) are the shared [ContainerLook].
 */
internal object PackColumn : A2uiBasicCatalogV1.Column {
    override val properties: List<A2uiProperty<*>> get() = StyleProperties.optionalChildren(StackSpacing.properties(super.properties)) + ToneProperty + StackPaddingProperty

    /** AndroidX's own waits for the children, which a styled part need not have ([StyleProperties.childrenReady]). */
    @Composable
    override fun A2uiComponentScope.isReady(properties: A2uiComponentProperties): Boolean = with(StyleProperties) { childrenReady(properties) }

    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        // sdk-style: a styled Column is auto layout's box and nothing of the pack's.
        properties.styleObject()?.let { style ->
            val children = properties.bindChildReferences(StyleProperties.Children).orEmpty()
            return StyledStack(children, style, StackAxis.COLUMN, modifier.a2uiAccessibility(properties.bind(A2uiBasicCatalogV1.Column.AccessibilityProperty), clickable = false))
        }
        val children = properties.bindChildReferences(StyleProperties.Children) ?: return
        val justify = properties.get(A2uiBasicCatalogV1.Column.JustifyProperty) ?: Defaults.columnJustify
        val align = properties.get(A2uiBasicCatalogV1.Column.AlignProperty) ?: Defaults.columnAlign
        val accessibility = properties.bind(A2uiBasicCatalogV1.Column.AccessibilityProperty)
        val look = ContainerLook.of(properties, Defaults.columnPadding)
        CompositionLocalProvider(StackSpacing.Local provides (StackStep.of(properties.get(StackSpacing.Property)) ?: Defaults.columnSpacing)) {
            val column = modifier.then(look.modifier("Column"))
            look.Content { TypedContent(children, justify, align, accessibility, column) }
        }
    }

    @Composable
    override fun A2uiComponentScope.TypedContent(
        children: List<A2uiComponentReference>,
        justify: A2uiBasicCatalogV1.Column.Justify,
        align: A2uiBasicCatalogV1.Column.Align,
        accessibility: A2uiBasicCatalogV1.AccessibilityAttributes?,
        modifier: Modifier,
    ) {
        val gap = stackGap("Column", StackSpacing.Local.current)
        CompositionLocalProvider(LocalOrchelTextAlign provides columnTextAlign(align)) {
            ColumnLayout(this, children, verticalArrangement(justify, gap), align, justify == A2uiBasicCatalogV1.Column.Justify.Stretch, modifier.a2uiAccessibility(accessibility, clickable = false))
        }
    }
}

/**
 * Both packs' `List` (parts `container`, `items`): the items in a column (or a scrolling row), laid
 * out in the surface's own scroll, so the whole surface scrolls at twice the font scale. Up to
 * [LIST_EAGER_MOST] items every one is composed; past it only the rows in view (lazy-list,
 * [LazyColumnLayout] and [LazyRowLayout]), drawn as the whole list would draw them. The `empty` part
 * is the contract's ([ListContract]).
 *
 * A vertical list bleeds as its rows do (rows touch at `none` and are divided). A horizontal list
 * bleeds through the gutter and scrolls under the screen's edge, its first item on the gutter
 * (design-foundations).
 *
 * catalog-range: a `grouped` or `inset` list draws no bleed: its rows sit in the list's box as one
 * group, the `ListItem` recipe's edge once round it in the variant's `items` radius, each row told its
 * place ([LocalListSegment]) so the pack draws it as a segment of the group, divided from the one above
 * by a single hairline; `inset` stands in by the `container`'s `paddingX` beyond the gutter in
 * effect (the page margin). `refresh` is drawn by each pack round the items ([Refreshing]).
 */
internal abstract class PackListDrawer : ListContract() {
    @Composable
    override fun A2uiComponentScope.Draw(
        children: List<A2uiComponentReference>,
        direction: A2uiBasicCatalogV1.List.Direction,
        align: A2uiBasicCatalogV1.List.Align,
        accessibility: A2uiBasicCatalogV1.AccessibilityAttributes?,
        look: ListLook,
        modifier: Modifier,
    ) {
        val horizontal = direction == A2uiBasicCatalogV1.List.Direction.Horizontal
        val step = StackSpacing.Local.current
        val gap = stackGap("List", step, if (horizontal) "containerHorizontal" else "container")
        // The list's own semantics sit inside a horizontal list's bleed, so its bounds are the scroller's, edge to edge.
        fun listed(outer: Modifier) = outer.a2uiAccessibility(accessibility, clickable = false)
            .semantics { collectionInfo = if (horizontal) CollectionInfo(1, children.size) else CollectionInfo(children.size, 1) }
        val scope = this
        // lazy-list: past LIST_EAGER_MOST items only the rows in view are composed.
        val lazy = children.size > LIST_EAGER_MOST
        if (horizontal) {
            val rowAlign = when (align) {
                A2uiBasicCatalogV1.List.Align.Center -> A2uiBasicCatalogV1.Row.Align.Center
                A2uiBasicCatalogV1.List.Align.End -> A2uiBasicCatalogV1.Row.Align.End
                A2uiBasicCatalogV1.List.Align.Stretch -> A2uiBasicCatalogV1.Row.Align.Stretch
                A2uiBasicCatalogV1.List.Align.Start -> A2uiBasicCatalogV1.Row.Align.Start
            }
            Refreshing(look, modifier) { refreshed ->
                Bleed { bleed, gutter ->
                    val scrolled = listed(refreshed.then(bleed)).horizontalScroll(rememberScrollState()).bleedPadding(gutter)
                    if (lazy) LazyRowLayout(scope, children, gap, rowAlign, scrolled)
                    else RowLayout(scope, children, Arrangement.spacedBy(gap), rowAlign, stretchJustify = false, scrolled, stretchFlexibleOnly = Defaults.listStretchFlexibleOnly)
                }
            }
        } else {
            val columnAlign = when (align) {
                A2uiBasicCatalogV1.List.Align.Center -> A2uiBasicCatalogV1.Column.Align.Center
                A2uiBasicCatalogV1.List.Align.End -> A2uiBasicCatalogV1.Column.Align.End
                A2uiBasicCatalogV1.List.Align.Stretch -> A2uiBasicCatalogV1.Column.Align.Stretch
                A2uiBasicCatalogV1.List.Align.Start -> A2uiBasicCatalogV1.Column.Align.Start
            }
            val variant = look.variant
            if (!variant.segmented) {
                Refreshing(look, modifier) { refreshed ->
                    if (lazy) LazyColumnLayout(scope, children, gap, columnAlign, listed(refreshed))
                    else ColumnLayout(scope, children, Arrangement.spacedBy(gap), columnAlign, stretchJustify = false, listed(refreshed), stretchFlexibleOnly = Defaults.listStretchFlexibleOnly, edges = false)
                }
                return
            }
            val recipe = recipe("List", variant.wire)
            val inset = (recipe.part("container").paddingX - LocalGutter.current).coerceAtLeast(0.dp) // layout: the page margin beyond the gutter already in effect, never negative
            // One bordered group (catalog-range): the `ListItem` recipe's container edge once round the whole
            // group, in the `List` variant's `items` radius, the rows touching inside it with a single
            // hairline divider between them (each row draws the one above it, OrchelListItem); the rows draw
            // no edge of their own, so no cell shows a doubled edge.
            val edge = recipe("ListItem").part("container")
            val shape = RoundedCornerShape(recipe.part("items").corner)
            val outline = if (edge.hasBorder) Modifier.clip(shape).border(edge.borderWidth, edge.border, shape) else Modifier.clip(shape)
            NoGutter {
                Refreshing(look, modifier) { refreshed ->
                    // The rows apart by the variant's `items` gap (0 in the shipped packs: the rows touch).
                    val grouped = listed(refreshed).padding(horizontal = inset).then(outline)
                    if (lazy) LazyColumnLayout(scope, children, recipe.part("items").gap, columnAlign, grouped, segments = variant)
                    else ColumnLayout(scope, children, Arrangement.spacedBy(recipe.part("items").gap), columnAlign, stretchJustify = false, grouped, segments = variant, stretchFlexibleOnly = Defaults.listStretchFlexibleOnly, edges = false)
                }
            }
        }
    }

    /** [content] with the list's pull to refresh round it: the pull gesture, its custom action and the pack's indicator. Without a refresh, [content] alone. */
    @Composable
    abstract fun Refreshing(look: ListLook, modifier: Modifier, content: @Composable (Modifier) -> Unit)
}

/**
 * The `orchel` drawers' List: [PackListDrawer] with its pull to refresh drawn from the recipe: the
 * shared pull gesture over a row's height (`ListItem`'s `container` `minHeight`), and the pack's
 * ring (the `ProgressIndicator` recipe's `trackRing` size and `indicatorRing` stroke) in the `List`
 * recipe's `refresh` colour at the list's top centre, filling as the pull comes and turning while the
 * action waits.
 */
internal object PackList : PackListDrawer() {
    @Composable
    override fun Refreshing(look: ListLook, modifier: Modifier, content: @Composable (Modifier) -> Unit) {
        val refresh = look.refresh ?: return content(modifier)
        val threshold = with(LocalDensity.current) { recipe("ListItem").part("container").minHeight.toPx() }
        val color = recipe("List").part("refresh").content
        val ring = recipe("ProgressIndicator").part("trackRing")
        Box(modifier.pullGesture(look.pull, LocalSurfaceScroll.current, threshold, enabled = !refresh.refreshing, onRefresh = refresh.refresh).semantics { customActions = refresh.customActions }) {
            content(Modifier)
            if (refresh.refreshing) {
                Box(Modifier.align(Alignment.TopCenter)) { com.orchel.catalog.orchel.g3.OrchelBusyRing(color, ring.height) }
            } else if (refresh.pull > 0f) {
                val stroke = recipe("ProgressIndicator", null, setOf("indeterminate")).part("indicatorRing").borderWidth
                Canvas(Modifier.align(Alignment.TopCenter).size(ring.width, ring.height)) {
                    val width = stroke.toPx()
                    drawArc(color, -90f, 360f * refresh.pull.coerceAtMost(1f), useCenter = false, topLeft = Offset(width / 2, width / 2), size = Size(size.width - width, size.height - width), style = Stroke(width, cap = StrokeCap.Round))
                }
            }
        }
    }
}
