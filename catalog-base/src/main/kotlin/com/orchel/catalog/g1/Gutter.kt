package com.orchel.catalog.g1

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.currentWidthClass
import com.orchel.core.state.SizeClass

/*
 * The layout grammar's gutter (design-foundations, brief section 4), shared by both drawer sets.
 *
 * 1. The surface owns the gutter: its content is inset by [screenGutter] once, by the Scaffold's body or,
 *    with no Scaffold, by the surface root ([GutterInset]), which provides it as [LocalGutter].
 * 2. A component that bleeds (ListItem, a horizontal List, Tabs, Carousel, Table, a full-width Divider,
 *    a leading hero Image) extends through [LocalGutter] on both sides ([bleed]) and re-applies it
 *    inside, so its background, press highlight or scroll reaches the edge while its content stays on
 *    the keyline. Inside it the gutter is spent: it provides 0 to what it draws.
 * 3. A container (Card, a Row's or Grid's cell, Box, sheet, dialog, menu, popover) has no gutter to
 *    bleed through: it provides 0 ([NoGutter]), and its own inset rules.
 */

/**
 * How far the content where this is read sits from the edge it may bleed to: the surface's gutter
 * under the surface root or a Scaffold's body and down through Columns and vertical Lists; 0 inside
 * a container, a Row, a Grid, an overlay or a component that has already bled.
 */
val LocalGutter = compositionLocalOf { 0.dp }

/**
 * Whether the component drawn here is the first thing at the top of its surface (through first
 * children of Columns from the surface root): a header Image there is a hero and bleeds.
 */
val LocalSurfaceLead = compositionLocalOf { false }

/**
 * The height a scrolling surface's root Column takes at least (design-foundations): the viewport's,
 * less the space above the content, so the Column's `justify` places its children in the screen and
 * longer content still scrolls. Unspecified everywhere else; the root Column takes it and provides
 * Unspecified to its children.
 */
val LocalSurfaceViewport = compositionLocalOf { Dp.Unspecified }

/**
 * Where a Divider drawn here starts, from its bleeding edge: 0 for a full-width rule; between list
 * rows, the rows' text keyline (the gutter, the leading element and `sys.layout.row.gap`).
 */
val LocalDividerInset = compositionLocalOf<Dp?> { null }

/** The surface's gutter at the width class in effect: `sys.layout.gutter` at compact, `gutterWide` at medium and expanded. */
@Composable
fun screenGutter(): Dp {
    val layout = LocalOrchelTokens.current.layout
    return if (currentWidthClass() == SizeClass.COMPACT) layout.gutter else layout.gutterWide
}

/**
 * The most a single-column body takes, gutters included: unbounded at compact, `sys.layout.contentWidth`
 * plus the two gutters at medium and expanded (brief 4.5: a phone layout is never simply stretched).
 */
@Composable
fun bodyMaxWidth(): Dp {
    if (currentWidthClass() == SizeClass.COMPACT) return Dp.Infinity
    return LocalOrchelTokens.current.layout.contentWidth + screenGutter() * 2
}

/** [content] inset by [gutter] at both sides, with the gutter provided to what may bleed through it. */
@Composable
fun GutterInset(gutter: Dp = screenGutter(), content: @Composable (Modifier) -> Unit) {
    CompositionLocalProvider(LocalGutter provides gutter, LocalSurfaceLead provides true) {
        content(Modifier.padding(horizontal = gutter))
    }
}

/** [content] where there is no gutter to bleed through: a container's inside. */
@Composable
fun NoGutter(content: @Composable () -> Unit) {
    if (LocalGutter.current == 0.dp && !LocalSurfaceLead.current && LocalBodyTop.current == null) content()
    else CompositionLocalProvider(LocalGutter provides 0.dp, LocalSurfaceLead provides false, LocalBodyTop provides null, content = content)
}

/**
 * The top of a surface's body (catalog-reach `bleed: edges`): set where the body's content starts, by the
 * surface root and by a Scaffold's body when it has no `top`, and read by the top Column there, which
 * marks each of its direct children ([edgeBleedMark]). [above] is the room above the content to the
 * surface's top edge (behind the status bar), [safe] the part of it the status bar or a cutout covers.
 * Null everywhere else, a container's inside included ([NoGutter]).
 */
class BodyTop(val above: Dp, val safe: Dp)

/** See [BodyTop]. */
val LocalBodyTop = compositionLocalOf<BodyTop?> { null }

/**
 * The status-bar clearance a root Scaffold with no `top` takes inside its body rather than above itself
 * (catalog-reach), so the body's first child can reach the top edge behind the status bar while its
 * content starts below it; 0 where the surface clears the status bar above the Scaffold.
 */
val LocalScaffoldTopClear = compositionLocalOf { 0.dp }

/**
 * How far a `bleed: edges` surface reaches (catalog-reach): [sides] past both sides (the gutter it sits
 * on) and [top] above it to the surface's top edge when it is the body's first child (0 otherwise);
 * its content stays [sides] in and [safe] down, out of the status bar.
 */
class EdgeBleed(val sides: Dp, val top: Dp, val safe: Dp)

/** A direct child's mark from the body's top Column: it may bleed to [bleed]. */
private class EdgeBleedMark(val bleed: EdgeBleed) : Modifier.Element

/**
 * The mark the body's top Column puts on the modifier of its direct child, the only place
 * `bleed: edges` holds; a modifier is handed to that child alone, so nothing deeper sees it.
 */
fun Modifier.edgeBleedMark(bleed: EdgeBleed?): Modifier = if (bleed == null) this else then(EdgeBleedMark(bleed))

/** The [EdgeBleed] this modifier was marked with, or null: `bleed: edges` here draws as `none`. */
fun Modifier.edgeBleed(): EdgeBleed? = foldIn<EdgeBleed?>(null) { found, element -> found ?: (element as? EdgeBleedMark)?.bleed }

/**
 * Extends this surface by [bleed]: [EdgeBleed.sides] beyond both sides and [EdgeBleed.top] above it,
 * without changing where its siblings go, so its fill reaches the window's edges (behind the status
 * bar at the top). The content is put back with [edgeBleedPadding].
 */
fun Modifier.reachEdges(bleed: EdgeBleed): Modifier = layout { measurable, constraints ->
    val extra = (bleed.sides * 2).roundToPx()
    val up = bleed.top.roundToPx()
    val widened = constraints.copy(
        minWidth = if (constraints.hasBoundedWidth) constraints.minWidth + extra else constraints.minWidth,
        maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + extra else constraints.maxWidth,
        minHeight = if (constraints.hasBoundedHeight) constraints.minHeight + up else constraints.minHeight,
        maxHeight = if (constraints.hasBoundedHeight) constraints.maxHeight + up else constraints.maxHeight,
    )
    val placeable = measurable.measure(widened)
    val width = (placeable.width - extra).coerceAtLeast(0)
    val height = (placeable.height - up).coerceAtLeast(0)
    layout(width, height) { placeable.place(-extra / 2, -up) }
}

/** The content of a surface that reaches [bleed]'s edges, back on the page margin and out of the status bar. */
fun Modifier.edgeBleedPadding(bleed: EdgeBleed): Modifier = padding(start = bleed.sides, end = bleed.sides, top = bleed.safe)

/**
 * Extends this component by [gutter] beyond both sides of the space its parent gives it, without
 * changing the size the parent sees, so it reaches the edge the gutter was taken from. The component
 * re-applies [gutter] inside ([bleedPadding]) for its content.
 */
fun Modifier.bleed(gutter: Dp): Modifier = if (gutter <= 0.dp) this else layout { measurable, constraints ->
    val extra = (gutter * 2).roundToPx()
    val widened = if (constraints.hasBoundedWidth) {
        constraints.copy(minWidth = constraints.minWidth + extra, maxWidth = constraints.maxWidth + extra)
    } else {
        constraints
    }
    val placeable = measurable.measure(widened)
    val width = (placeable.width - extra).coerceAtLeast(0)
    layout(width, placeable.height) { placeable.place(-extra / 2, 0) }
}

/** The gutter a bleeding component re-applies inside. */
fun Modifier.bleedPadding(gutter: Dp): Modifier = if (gutter <= 0.dp) this else padding(horizontal = gutter)

/**
 * [content] bled through the gutter in effect: [content] gets the modifier that widens it ([bleed])
 * and the gutter it must re-apply inside, and draws with no gutter of its own below it.
 */
@Composable
fun Bleed(content: @Composable (bleed: Modifier, gutter: Dp) -> Unit) {
    val gutter = LocalGutter.current
    CompositionLocalProvider(LocalGutter provides 0.dp, LocalSurfaceLead provides false, LocalBodyTop provides null) {
        content(Modifier.bleed(gutter), gutter)
    }
}

/** The start inset a Divider draws with, in this layout direction's terms; see [LocalDividerInset]. */
@Composable
fun dividerStart(): Dp = LocalDividerInset.current ?: 0.dp

/** Whether the layout runs right to left, for drawers that offset by hand. */
@Composable
fun rtl(): Boolean = LocalLayoutDirection.current == LayoutDirection.Rtl

/**
 * A hero (brief 4.2): a header image that is the first thing at the top of its surface spans the
 * full width, through the gutter; anywhere else it sits on the gutter like any content.
 */
@Composable
fun heroBleed(header: Boolean): Modifier =
    if (header && LocalSurfaceLead.current) Modifier.bleed(LocalGutter.current) else Modifier

/**
 * The gutter the component being drawn bled through ([Bleeding]), which it re-applies inside: a tab
 * list's or carousel's scroll padding, a table's first column, an app bar's inset. 0 when it did not
 * bleed (inside a container).
 */
val LocalBled = compositionLocalOf { 0.dp }

/**
 * A component that bleeds as a whole (Tabs, Carousel, Table, TopAppBar): [content] gets [modifier]
 * widened through the gutter in effect, draws with [LocalBled] holding that gutter and no gutter of
 * its own; a part that is content again (a tab's panel) restores it with [Ungutter].
 */
@Composable
fun Bleeding(modifier: Modifier, content: @Composable (Modifier) -> Unit) {
    val gutter = LocalGutter.current
    CompositionLocalProvider(LocalGutter provides 0.dp, LocalBled provides gutter, LocalSurfaceLead provides false, LocalBodyTop provides null) {
        content(modifier.bleed(gutter))
    }
}

/** [content] back on the gutter a bleeding component spanned: padded by it, with it to bleed through again. */
@Composable
fun Ungutter(modifier: Modifier = Modifier, content: @Composable (Modifier) -> Unit) {
    val bled = LocalBled.current
    CompositionLocalProvider(LocalGutter provides bled, LocalBled provides 0.dp) { content(modifier.bleedPadding(bled)) }
}

/** A text style's line height in dp at this density and font scale; 0 when unspecified. */
@Composable
fun androidx.compose.ui.text.TextStyle.lineHeightDp(): Dp {
    val density = androidx.compose.ui.platform.LocalDensity.current
    return if (lineHeight.isSp) with(density) { lineHeight.toDp() } else 0.dp
}
