package com.orchel.catalog.g1

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import com.orchel.catalog.LocalPinnedBottom
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.currentWidthClass
import com.orchel.core.state.SizeClass
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.takeOrElse
import com.orchel.catalog.PartStyle
import com.orchel.catalog.RendererDefaults
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What a test finds a `Scaffold`'s parts by. */
object ScaffoldTags {
    const val BODY = "orchel.scaffold.body"
    const val BOTTOM = "orchel.scaffold.bottom"
    /** The `top` part (catalog-range): an app bar or search bar pinned above the body. */
    const val TOP = "orchel.scaffold.top"
    /** The `floating` part (catalog-range): a button in the bottom trailing corner above the body. */
    const val FLOATING = "orchel.scaffold.floating"
    /** The body's content: the body's width, or the pack's content width centred at expanded (window-size). */
    const val CONTENT = "orchel.scaffold.content"
    /** The navigation as a bottom bar (compact width). */
    const val BAR = "orchel.scaffold.bar"
    /** The navigation as a rail at the start edge (medium and expanded width; the expanded rail at expanded). */
    const val RAIL = "orchel.scaffold.rail"
}

/**
 * Where a `Scaffold` draws its `navigation` (window-size, canonical-layouts): a bottom bar at compact
 * width, the collapsed rail beside the body at medium, and the expanded rail, labels beside the
 * icons, at expanded (Material 3 Expressive's successor to the navigation drawer).
 */
enum class NavigationPlacement { BAR, RAIL, WIDE_RAIL }

/**
 * How the `NavigationBar` being drawn is placed: [NavigationPlacement.RAIL] or
 * [NavigationPlacement.WIDE_RAIL] only as a `Scaffold`'s `navigation` at medium or expanded width. A
 * `NavigationBar` placed anywhere else draws as a bar.
 */
val LocalNavigationPlacement = compositionLocalOf { NavigationPlacement.BAR }

/**
 * The system bars' and keyboard's height a `Scaffold`'s bottom navigation bar keeps clear of: the bar
 * draws its own colour under it, with its items above it. Zero anywhere else.
 */
val LocalNavigationInset = compositionLocalOf { 0.dp }

/**
 * looked-controls: the status bar's clearance a looked TopAppBar as a Scaffold's `top` takes inside
 * its own fill, so its ground runs up under the status bar; 0 anywhere else.
 */
val LocalTopBarInset = compositionLocalOf { 0.dp }

/** The navigation rail's width (Material's navigation rail, 80 dp); the Studio's preview draws the same. */
val NavigationRailWidth: Dp = 80.dp

/** The expanded navigation rail's width (canonical-layouts): Material 3 Expressive's expanded rail at its least, 220 dp. */
val WideNavigationRailWidth: Dp = 220.dp

/**
 * The surface's scroll, for the `Scaffold` that scrolls its body instead of the surface scrolling as a
 * whole (catalog-fixes), so a surface a host takes off screen and back still returns to the same place.
 */
val LocalSurfaceScroll = staticCompositionLocalOf<ScrollState?> { null }

/**
 * What every surface's content scrolls by: [state], with a screen reader's requests in two frames.
 *
 * TalkBack scrolls the surface with ACTION_SCROLL_FORWARD when a swipe runs past the last visible
 * item, then acts once the scroll events stop for 110 ms (TalkBack 15 `AutoScrollInterpreter`;
 * newer builds also require 60 % of the container to have moved). Compose's own `scrollBy`
 * semantics action animates the scroll over several frames and reports it as one scroll event per
 * 100 ms batch, so a frame gap mid-animation makes TalkBack decide on a partial scroll; when nothing
 * new is visible yet it re-navigates and, at the edge of the window, wraps to the window's first
 * node, the host toolbar (`FocusProcessorForLogicalNavigation`). At 2x font scale, where cards are
 * cut by the bottom edge, that sent focus back to the toolbar (TB-1).
 *
 * The request is applied in two steps, one pixel now and the rest on the next frame, inside one
 * scroll transaction. Two steps, not one: Compose 1.13.0-alpha03 reports a `ScrollState` change
 * that lands in a single step only as a subtree change, without TYPE_VIEW_SCROLLED, and TalkBack
 * then treats its request as failed and leaves the surface (observed with TalkBack 15 on the
 * emulator, 2026-10-31); a step followed by another on the next frame is reported for both. The
 * page is in place by the second frame however slow the frames are, so the one event TalkBack waits
 * for already shows the final layout. Placed before `verticalScroll`, this action replaces the
 * animated one (the outer semantics modifier wins); touch scrolling is unchanged.
 */
fun Modifier.surfaceScroll(state: ScrollState, scope: CoroutineScope): Modifier = semantics {
    scrollBy { _, y ->
        scope.launch {
            state.scroll {
                val first = scrollBy(if (y < 0f) -1f else 1f)
                withFrameNanos { }
                scrollBy(y - first)
            }
        }
        true
    }
}.verticalScroll(state)

/**
 * `Scaffold`'s layout in every pack (catalog-fixes): [body] takes the space left and scrolls; [bottom]
 * stays below it, clear of the system bars and the keyboard, and scrolls itself past half of the space,
 * so a tall bottom at twice the font scale can neither crowd out the body nor be cut. A pack draws
 * only the bottom's [surface], with [style]'s padding around the content.
 *
 * [navigation] (window-size) is drawn by width class: at compact as a bar at the very bottom, below
 * [bottom], keeping clear of the bars itself ([LocalNavigationInset]); at medium as a rail,
 * [NavigationRailWidth] wide at the start edge, and at expanded as the expanded rail,
 * [WideNavigationRailWidth] wide, its labels beside the icons (canonical-layouts), with body and
 * bottom taking the width left. Inside a pane the width class is the pane's. At
 * expanded the body's content and the bottom's are at most the pack's `sys.layout.contentWidth`,
 * centred in the space beside the rail; below expanded they fill it.
 *
 * With a [float] above 0 (core-components; the design brief, section 5 rule 4) the compact bar floats:
 * it is drawn over the body at its foot, above the bottom safe area, and the body scrolls under it,
 * its content ending with [float] of room (the `Scaffold` recipe's `bodyClearance`) above the safe
 * area. A floating bar and a sticky [bottom] never show together: with a [bottom], it is the bottom.
 *
 * A [body] that is a Column ([ScaffoldBare.column]) is at least as tall as the room it has ([BodySlot]).
 *
 * What the bars and the keyboard cover is measured against where this slot actually ends, so a host
 * that has already lifted it by its own bar is not lifted twice. In a host that gives it no bounded
 * height, the parts stack and the host's scrolling serves them.
 *
 * [top] (catalog-range) is pinned above the body, the body scrolling under nothing: an app bar that
 * collapses as the body scrolls is not drawn; it stays at its height. [floating] (catalog-range) is
 * (here [fab]) drawn over the body in its bottom trailing corner, [floatingStyle]'s `paddingX` from the edge and its
 * `paddingY` above the body's foot (above a floating bar, or the bottom when there is one), and the
 * body's content ends with the button's height and that room clear of it, so nothing is left under it.
 *
 * What it keeps pinned below the body (the bottom, the bar, the clearance; a floating bar) it reports
 * to the host's [com.orchel.catalog.LocalPinnedBottom] while composed, so a bar the host lays over the
 * surface sits above it (device-fixes-from-a-customer-run, U22).
 */
@Composable
fun ScaffoldLayout(
    style: PartStyle,
    modifier: Modifier,
    surface: @Composable (Modifier, @Composable () -> Unit) -> Unit,
    body: @Composable (Modifier) -> Unit,
    bottom: (@Composable (Modifier) -> Unit)?,
    navigation: (@Composable (Modifier) -> Unit)? = null,
    float: Dp = 0.dp,
    top: (@Composable (Modifier) -> Unit)? = null,
    fab: (@Composable (Modifier) -> Unit)? = null,
    floatingStyle: PartStyle? = null,
    bare: ScaffoldBare = ScaffoldBare.NONE,
) {
    var floatingHeight by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    // The floating button's room at the body's foot: its height and the recipe's space below it, plus the same again above it.
    val floatingRoom = if (fab == null || floatingStyle == null) 0.dp else with(density) { floatingHeight.toDp() } + floatingStyle.paddingY * 2
    val view = LocalView.current
    val inset = WindowInsets.safeDrawing.getBottom(LocalDensity.current)
    var below by remember { mutableIntStateOf(0) }
    val clear = with(LocalDensity.current) { (inset - below).coerceAtLeast(0).toDp() }
    val scroll = LocalSurfaceScroll.current ?: rememberScrollState()
    val scope = rememberCoroutineScope()
    val width = currentWidthClass()
    // census-batch-2: a looked bar becomes its rail where the pack's own bar does (medium and wider), one
    // rail at every wide width, its width the look's; it never floats.
    val rail = navigation != null && width != SizeClass.COMPACT
    val wide = rail && width == SizeClass.EXPANDED && !bare.navigation
    val compactBar = navigation != null && !rail
    val floating = compactBar && !bare.navigation && float > 0.dp // layout: a recipe clearance above 0 is a floating bar
    // A sticky bottom replaces the floating bar (brief section 5, rule 4): never both.
    val bar = compactBar && !(floating && bottom != null)
    // At medium and expanded, the content is the pack's content width at most (with its gutters), centred beside the rail (design-foundations).
    val content = Modifier.widthIn(max = bodyMaxWidth()).fillMaxWidth()
    val gutter = screenGutter()
    // With no `top`, the status bar's clearance is the body's own (catalog-reach): its first child may reach behind it.
    val topClear = if (top == null) LocalScaffoldTopClear.current else 0.dp
    // What it keeps pinned at its foot, for a host that lays a bar over it (U22): the slot's foot less the body's.
    val pinned = LocalPinnedBottom.current
    val edges = remember { IntArray(2) { Int.MIN_VALUE } } // the slot's foot and the body's, in the window
    fun measured(slotFoot: Int? = null, bodyFoot: Int? = null) {
        slotFoot?.let { edges[0] = it }
        bodyFoot?.let { edges[1] = it }
        if (pinned != null && edges.none { it == Int.MIN_VALUE }) pinned.report(edges, (edges[0] - edges[1]).coerceAtLeast(0))
    }
    if (pinned != null) DisposableEffect(pinned) { onDispose { pinned.forget(edges) } }
    val bodyEnd = if (pinned == null) Modifier else Modifier.onGloballyPositioned { measured(bodyFoot = (it.positionInWindow().y + it.size.height).roundToInt()) }
    val barTop = if (pinned == null) Modifier else Modifier.onGloballyPositioned { measured(bodyFoot = it.positionInWindow().y.roundToInt()) }
    // The body's scroll is the surface's: a List's pull to refresh (catalog-range) reads whether it is at its top.
    CompositionLocalProvider(LocalSurfaceScroll provides scroll) {
    BoxWithConstraints(
        modifier.fillMaxSize().onGloballyPositioned { slot ->
            below = (view.rootView.height - slot.positionInWindow().y - slot.size.height).roundToInt().coerceAtLeast(0)
            measured(slotFoot = (slot.positionInWindow().y + slot.size.height).roundToInt())
        },
    ) {
        val bounded = constraints.hasBoundedHeight
        val most = (maxHeight - clear) / 2
        // No intrinsic height here: a part may subcompose (an auto grid), which intrinsics can't measure.
        Row(if (bounded) Modifier.fillMaxSize() else Modifier.fillMaxWidth()) {
            if (rail) {
                CompositionLocalProvider(LocalNavigationPlacement provides if (wide) NavigationPlacement.WIDE_RAIL else NavigationPlacement.RAIL) {
                    val railWidth = if (wide) WideNavigationRailWidth else NavigationRailWidth
                    // A looked rail takes its look's width (`rail.width`, 80 absent).
                    navigation!!((if (bare.navigation) Modifier else Modifier.width(railWidth)).then(if (bounded) Modifier.fillMaxHeight() else Modifier).padding(top = if (bare.top) LocalScaffoldTopClear.current else topClear).testTag(ScaffoldTags.RAIL))
                }
            }
            Column(Modifier.weight(1f).then(if (bounded) Modifier.fillMaxHeight() else Modifier)) {
                // Drawn after the body, so a bar's shadow falls over what scrolls below it (orchel-drawer-fidelity).
                if (top != null) {
                    // looked-controls: a looked top takes the status bar's clearance under its own fill.
                    CompositionLocalProvider(LocalTopBarInset provides if (bare.top) LocalScaffoldTopClear.current else 0.dp) {
                        Box(Modifier.zIndex(1f)) { top(Modifier.fillMaxWidth().testTag(ScaffoldTags.TOP)) }
                    }
                }
                val button: @Composable BoxScope.(Dp) -> Unit = { above ->
                    if (fab != null && floatingStyle != null) {
                        Box(
                            Modifier.align(Alignment.BottomEnd)
                                .padding(end = floatingStyle.paddingX, bottom = above + floatingStyle.paddingY)
                                .onSizeChanged { floatingHeight = it.height }
                                .testTag(ScaffoldTags.FLOATING),
                        ) { NoGutter { fab(Modifier) } }
                    }
                }
                if (!bounded) {
                    Centred(content, Modifier.fillMaxWidth().testTag(ScaffoldTags.BODY), body, top = topClear, bare = bare.body)
                    if (fab != null && floatingStyle != null) Box(Modifier.fillMaxWidth()) { button(0.dp) }
                    if (bottom != null) Bottom(bare.bottom, surface) { BottomContent(style, gutter, 0.dp, Dp.Unspecified, content, bottom, bare.bottom) }
                    if (bar) Bar(navigation!!, 0.dp)
                    return@Column
                }
                if (bar && floating) {
                    // The body runs to the slot's foot under the floating bar, its content ending clear of it.
                    BodySlot(bare.column, above = topClear, below = float + clear + floatingRoom, Modifier.weight(1f).fillMaxWidth()) {
                        Centred(content, Modifier.fillMaxSize().testTag(ScaffoldTags.BODY).surfaceScroll(scroll, scope), body, end = float + clear + floatingRoom, top = topClear, bare = bare.body)
                        Box(Modifier.align(Alignment.BottomCenter).then(barTop)) { Bar(navigation!!, clear) }
                        button(float + clear)
                    }
                    return@Column
                }
                BodySlot(bare.column, above = topClear, below = floatingRoom, Modifier.weight(1f).fillMaxWidth()) {
                    Centred(content, Modifier.fillMaxSize().testTag(ScaffoldTags.BODY).then(bodyEnd).surfaceScroll(scroll, scope), body, end = floatingRoom, top = topClear, bare = bare.body)
                    button(0.dp)
                }
                // The bottom keeps clear of the bars unless the bar below it does.
                val bottomClear = if (bar) 0.dp else clear
                when {
                    bottom != null -> Bottom(bare.bottom, surface) { BottomContent(style, gutter, bottomClear, most, content, bottom, bare.bottom) }
                    !bar -> Spacer(Modifier.height(clear))
                }
                if (bar) Bar(navigation!!, clear)
            }
        }
    }
    }
}

/**
 * The room the body scrolls in (design-run-fixes, the renderer contract's `bodyColumnMinHeight`). A body
 * that is a [column] is told its height ([LocalSurfaceViewport]), less the room the body keeps [above] and
 * [below] its content, as a root Column is told the viewport's: it is at least that tall, so its `justify`
 * and a growing child place its children in the slot, and longer content still scrolls. Any other body
 * hugs what it holds.
 */
@Composable
private fun BodySlot(column: Boolean, above: Dp, below: Dp, modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    if (!column || RendererDefaults.Frame.bodyColumnMinHeight != "slot") {
        Box(modifier, content = content)
        return
    }
    BoxWithConstraints(modifier) {
        // In whole px, as the padding round the body takes them, so the content never passes the slot by a rounding.
        val least = with(LocalDensity.current) { (constraints.maxHeight - above.roundToPx() - below.roundToPx()).coerceAtLeast(0).toDp() }
        CompositionLocalProvider(LocalSurfaceViewport provides least) { content() }
    }
}

/**
 * [body] in [modifier]'s box, its content [content]-wide and centred, inset by the surface's gutter
 * (design-foundations), which its rows and other bleeding components reach through, and ending with
 * [end] of room (a floating bar's clearance). [top] is the status bar's clearance when the Scaffold has
 * no `top` (catalog-reach), taken inside the scroll so the body's top Column's first child can reach
 * behind it ([BodyTop]).
 */
@Composable
private fun Centred(content: Modifier, modifier: Modifier, body: @Composable (Modifier) -> Unit, end: Dp = 0.dp, top: Dp = 0.dp, bare: Boolean = false) {
    if (bare) {
        // sdk-style: a styled body is laid bare, at the slot's full width with no gutter and no content-width cap; it still scrolls.
        Box(modifier) {
            CompositionLocalProvider(LocalBodyTop provides BodyTop(top, top)) {
                Box(Modifier.fillMaxWidth().testTag(ScaffoldTags.CONTENT).padding(top = top, bottom = end)) { NoGutter { body(Modifier) } }
            }
        }
        return
    }
    Box(modifier, contentAlignment = Alignment.TopCenter) {
        GutterInset { inset ->
            CompositionLocalProvider(LocalBodyTop provides BodyTop(top, top)) {
                Box(content.testTag(ScaffoldTags.CONTENT).then(inset).padding(top = top, bottom = end)) { body(Modifier.fillMaxWidth()) }
            }
        }
    }
}

/** The bottom in the recipe's [surface], or bare (a styled bottom: no recipe fill or shadow). */
@Composable
private fun Bottom(bare: Boolean, surface: @Composable (Modifier, @Composable () -> Unit) -> Unit, content: @Composable () -> Unit) {
    val modifier = Modifier.fillMaxWidth().testTag(ScaffoldTags.BOTTOM)
    if (bare) Box(modifier) { content() } else surface(modifier, content)
}

/**
 * sdk-style: which of a Scaffold's parts draw their own look and are laid bare: a styled [body] (no
 * gutter, no content-width cap), a styled [bottom] (no recipe fill, shadow or padding) and a looked
 * [navigation] bar (at the foot at compact width, its rail where the pack's own bar becomes one,
 * census-batch-2); looked-controls adds a looked [top] bar, whose
 * fill runs up under the status bar ([LocalTopBarInset]). [column] (design-run-fixes): the body is a
 * Column, the pack's or styled, so it takes its slot's height at least ([BodySlot]).
 */
@androidx.compose.runtime.Immutable
data class ScaffoldBare(val body: Boolean, val bottom: Boolean, val navigation: Boolean, val top: Boolean = false, val column: Boolean = false) {
    companion object {
        val NONE = ScaffoldBare(false, false, false, false)
    }
}

/** The navigation as a bottom bar, its items above [clear]. */
@Composable
private fun Bar(navigation: @Composable (Modifier) -> Unit, clear: Dp) {
    CompositionLocalProvider(LocalNavigationPlacement provides NavigationPlacement.BAR, LocalNavigationInset provides clear) {
        navigation(Modifier.fillMaxWidth().testTag(ScaffoldTags.BAR))
    }
}

/**
 * The bottom's content above [clear], scrolling past [most] when that is given, [content]-wide and
 * centred: outside the gutter, its content aligned to it (the recipe's `paddingX` at the sides, widened
 * as [gutter] widens past the compact gutter, and its `paddingY` above and below).
 */
@Composable
private fun BottomContent(style: PartStyle, gutter: Dp, clear: Dp, most: Dp, content: Modifier, bottom: @Composable (Modifier) -> Unit, bare: Boolean = false) {
    val capped = if (most == Dp.Unspecified) Modifier else Modifier.heightIn(max = most).verticalScroll(rememberScrollState())
    if (bare) {
        // sdk-style: a styled bottom at the slot's full width with no recipe padding; its own style draws its fill and space.
        Box(Modifier.fillMaxWidth().padding(bottom = clear).then(capped)) { NoGutter { bottom(Modifier) } }
        return
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        // The recipe's `paddingX` at the sides (the gutter in the shipped packs), widened as the gutter widens.
        val sides = style.paddingX.takeOrElse { gutter } + (gutter - LocalOrchelTokens.current.layout.gutter).coerceAtLeast(0.dp) // layout: the gutter's arithmetic, no size of its own
        Box(content.padding(bottom = clear).then(capped).padding(horizontal = sides, vertical = style.paddingY)) {
            NoGutter { bottom(Modifier.fillMaxWidth()) }
        }
    }
}
