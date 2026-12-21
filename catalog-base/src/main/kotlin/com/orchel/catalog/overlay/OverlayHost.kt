package com.orchel.catalog.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.orchel.catalog.DrawnBox
import com.orchel.catalog.LocalOrchelColors
import com.orchel.catalog.PlacedDrawnBox
import com.orchel.catalog.drawnAt
import com.orchel.catalog.drawnHere
import com.orchel.catalog.rememberDrawnBox
import com.orchel.catalog.OrchelPreviewOnly
import kotlin.math.roundToInt

/**
 * How an overlay is presented (catalog-base-components, decision 3). The kinds that take focus move
 * it into the overlay when it opens and back to the trigger when it closes; the others never move it.
 *
 * - [DIALOG]: a Modal, centred, in its own window, modal; back or a tap outside dismisses it.
 * - [FULL_SCREEN]: a Modal whose presentation is `fullScreen`; back dismisses it.
 * - [SHEET]: a BottomSheet or an ActionSheet, at the bottom edge, modal; back or a tap outside dismisses it.
 * - [SIDE]: a Modal whose presentation is `side` (catalog-range), at the trailing edge, modal; back or a
 *   tap outside dismisses it.
 * - [LEADING]: a NavigationDrawer's panel in the `orchel` drawers (catalog-range), at the leading edge,
 *   modal; back or a tap outside dismisses it.
 * - [ANCHORED]: a Menu or Popover, below its trigger (above when there is no room), in a focusable
 *   window; back or a tap outside dismisses it.
 * - [TOOLTIP]: a Tooltip, above its trigger; never focusable, never modal.
 * - [TOAST]: a Toast, at the bottom of the surface, a polite live region: announced, never focused.
 */
enum class OverlayKind(val takesFocus: Boolean) {
    DIALOG(true),
    FULL_SCREEN(true),
    SHEET(true),
    SIDE(true),
    LEADING(true),
    ANCHORED(true),
    TOOLTIP(false),
    TOAST(false),
}

/**
 * The trigger an overlay opens from: put [overlayTrigger] on the trigger's outermost node, and the
 * host returns focus to it when the overlay closes and anchors a Menu, Popover or Tooltip to it.
 */
@Stable
class OverlayTrigger internal constructor() {
    internal val focus = FocusRequester()
    internal var bounds by mutableStateOf<Rect?>(null)
    internal var attached = false

    /** Moves focus back to the trigger; nothing when it has left the composition. */
    internal fun restoreFocus() {
        if (attached) runCatching { focus.requestFocus() }
    }
}

@Composable
fun rememberOverlayTrigger(): OverlayTrigger {
    val trigger = remember { OverlayTrigger() }
    DisposableEffect(trigger) {
        trigger.attached = true
        onDispose { trigger.attached = false }
    }
    return trigger
}

/** Marks this node as [trigger]'s: focus returns here and anchored overlays sit by it. */
fun Modifier.overlayTrigger(trigger: OverlayTrigger): Modifier =
    focusRequester(trigger.focus).onGloballyPositioned { trigger.bounds = it.boundsInWindow() }

/** One open overlay as the host draws it. Its parameters follow the latest composition of its [Overlay]. */
internal class OverlayLayer(kind: OverlayKind) {
    var kind by mutableStateOf(kind)
    var title by mutableStateOf<String?>(null)
    var trigger by mutableStateOf<OverlayTrigger?>(null)

    /** A tooltip shown below its anchor (a look's `side: below`); above by default. */
    var below by mutableStateOf(false)
    var onDismiss by mutableStateOf({})
    var locals by mutableStateOf<CompositionLocalContext?>(null)
    var identity by mutableStateOf<Modifier>(Modifier)
    var content by mutableStateOf<@Composable () -> Unit>({})
}

/** The overlays open on one surface, in the order they opened (the last is on top). */
@Stable
class OverlayHostState internal constructor() {
    internal val layers = mutableStateListOf<OverlayLayer>()

    /** The overlays' triggers that are also placed elsewhere on the surface (catalog-range). */
    internal val triggers = com.orchel.catalog.g3.PlacedTriggers()

    /** How many overlays are open; for tests and the host's own bookkeeping. */
    val openCount: Int get() = layers.size
}

/** The surface's overlay host, provided by [OverlayHost]; null outside one. */
val LocalOverlayHost = compositionLocalOf<OverlayHostState?> { null }

/**
 * What the host puts on the root of an overlay's content: the identity of the component that opened
 * it, as a semantics modifier (no layout node, no measurement). An [Overlay] takes the value of its
 * own call, so the host draws the toast bar, the dialog's panel or the sheet as that component's,
 * wherever it places them. Nothing in an app provides it; the ruler and the render worker do, with the
 * template id and catalog type they put on each component's own root, so the render map names an open
 * overlay as the component that opened it.
 */
val LocalOverlayIdentity = compositionLocalOf<Modifier> { Modifier }

/** The box the drawer of the overlay being composed draws its panel in ([overlayPanel]); null on a device. */
private val LocalOverlayPanel = compositionLocalOf<PlacedDrawnBox?> { null }

/**
 * On the element an overlay's drawer draws as the overlay (the toast bar, the dialog's panel, the
 * sheet): where it is placed is the drawn box ([DrawnBox]) of the overlay's node, the node that carries
 * its component's identity ([LocalOverlayIdentity]), so the map tells what is drawn apart from the room
 * the host gives it. Only where an identity is provided (a ruler, the render worker); nothing on a device.
 */
@Composable
fun Modifier.overlayPanel(): Modifier {
    val box = LocalOverlayPanel.current ?: return this
    return drawnHere(box)
}

/** True in the render worker: the host draws its window kinds in the surface's own window ([OverlaysInSurface]). */
private val LocalOverlaysInSurface = compositionLocalOf { false }

/**
 * [content]'s overlay hosts draw the kinds a device puts in a window of their own (a dialog, a
 * full-screen modal, a sheet, a side or leading panel) inside the surface's window instead: the pack's
 * `surface.scrim` over the screen and the panel placed as its window would place it. For the render
 * worker, which draws and maps one window; a device keeps its own windows, which its accessibility
 * services need. A menu, a popover and a tooltip are placed by their trigger as their popup would be.
 */
@OrchelPreviewOnly
@Composable
fun OverlaysInSurface(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalOverlaysInSurface provides true, content = content)
}

/** True for the component the ruler or the render worker draws open ([DrawnOpen]); false on a device. */
private val LocalDrawnOpen = compositionLocalOf { false }

/**
 * [content] is one component drawn [open], as a person opens it (render-open): a Modal, BottomSheet,
 * Alert, ActionSheet, Menu or Popover as if its trigger were tapped (a context menu long-pressed), a
 * Tooltip shown on its child and kept shown, a NavigationDrawer opened as from the menu button, the
 * Orchel pack's DateTimeInput with its picker open as a tap on its field opens it, an expandable Text
 * or RichText that overflows opened whole as a tap on More opens it, a SplitButton's menu as a tap on its
 * menu part opens it. Each
 * opens by itself once, through [OpensWhenDrawnOpen], and closes as it always does. The ruler and the
 * render worker provide it around the one component a job names; its children are drawn as they are.
 * Nothing on a device opens by it.
 */
@OrchelPreviewOnly
@Composable
fun DrawnOpen(open: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDrawnOpen provides open, content = content)
}

/** Whether this component is drawn open ([DrawnOpen]); false on a device. */
internal val isDrawnOpen: Boolean
    @Composable get() = LocalDrawnOpen.current

/** Calls [open] once when this component is drawn open ([DrawnOpen]); nothing on a device. */
@Composable
internal fun OpensWhenDrawnOpen(open: () -> Unit) {
    if (!LocalDrawnOpen.current) return
    val latest by rememberUpdatedState(open)
    LaunchedEffect(Unit) { latest() }
}

/**
 * One overlay host per surface (catalog-base-components, decision 3): every overlay of the surface
 * is drawn here, above [content] and outside its scrolling, whichever component opened it. The
 * renderer wraps each surface in one; a component opens an overlay with [Overlay].
 *
 * The modal and anchored kinds are drawn in Compose's own `Dialog` and focusable `Popup` windows,
 * which the platform's accessibility services enter when they appear and leave when they close (a
 * window is the only way Compose moves accessibility focus); a toast stays in the surface's window.
 * Under [OverlaysInSurface] (the render worker) the window kinds are drawn in the surface's window too.
 * [modifier] sizes the host; [content] gets the same constraints, as if it were not wrapped.
 */
@Composable
fun OverlayHost(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val state = remember { OverlayHostState() }
    CompositionLocalProvider(LocalOverlayHost provides state) {
        Box(modifier, propagateMinConstraints = true) {
            content()
            val toasts = state.layers.filter { it.kind == OverlayKind.TOAST }
            if (toasts.isNotEmpty()) {
                Box(Modifier.matchParentSize(), contentAlignment = Alignment.BottomCenter) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Bottom) {
                        for (layer in toasts) key(layer) { Layer(layer) }
                    }
                }
            }
            val inSurface = LocalOverlaysInSurface.current
            for (layer in state.layers) if (layer.kind != OverlayKind.TOAST) key(layer) {
                if (inSurface) InSurface(layer) else Layer(layer)
            }
        }
    }
}

/**
 * An overlay of [kind], drawn by the surface's [OverlayHost] while [open] is true. [onDismiss] is
 * called on back, a tap outside (where the kind allows it) or Escape; the component then closes it
 * (a trigger-opened overlay forgets it is open, a bound one writes `false` through `writeInput`).
 * [title] names the pane for accessibility. When it closes, focus returns to [trigger]. [content]
 * is composed with the composition locals of this call, so a component's children render in it as
 * they would in place. Outside a host (a component previewed alone) it is drawn in place.
 */
@Composable
fun Overlay(
    open: Boolean,
    onDismiss: () -> Unit,
    kind: OverlayKind,
    title: String? = null,
    trigger: OverlayTrigger? = null,
    /** A tooltip's side: below its anchor rather than above (census-batch-6, `TooltipLook.side`). */
    below: Boolean = false,
    content: @Composable () -> Unit,
) {
    val host = LocalOverlayHost.current
    val identity = LocalOverlayIdentity.current
    // The identity from the first frame, so the content is not composed again when it arrives.
    val layer = remember { OverlayLayer(kind).also { it.identity = identity } }
    val locals = currentCompositionLocalContext
    SideEffect {
        layer.identity = identity
        layer.kind = kind
        layer.title = title
        layer.trigger = trigger
        layer.below = below
        layer.onDismiss = onDismiss
        layer.locals = locals
        // An overlay has no gutter to bleed through (design-foundations): its own inset rules.
        layer.content = { com.orchel.catalog.g1.NoGutter(content) }
    }
    if (host == null) {
        if (open) Layer(layer)
    } else {
        DisposableEffect(host, open) {
            if (open) host.layers.add(layer)
            onDispose { host.layers.remove(layer) }
        }
    }
    // Focus goes back to the trigger once the overlay's window has gone.
    var wasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (open) {
            wasOpen = true
        } else if (wasOpen) {
            wasOpen = false
            if (kind.takesFocus) {
                withFrameNanos { }
                trigger?.restoreFocus()
            }
        }
    }
}

/** [layer]'s content with its composition locals, named as a pane and focused as its kind asks. */
private fun bodyOf(layer: OverlayLayer): @Composable () -> Unit = {
    val locals = layer.locals
    if (locals != null) CompositionLocalProvider(locals) { Focused(layer) } else Focused(layer)
}

/**
 * [layer] in the surface's own window ([OverlaysInSurface]): a window kind drawn as its window would
 * show it, the pack's scrim over the screen and the panel where [Scrim] places it in a dialog window;
 * the kinds that have no window of their own as [Layer] draws them.
 */
@Composable
private fun BoxScope.InSurface(layer: OverlayLayer) {
    val body = bodyOf(layer)
    val alignment = when (layer.kind) {
        OverlayKind.DIALOG -> Alignment.Center
        OverlayKind.SHEET -> Alignment.BottomCenter
        OverlayKind.SIDE -> Alignment.CenterEnd
        OverlayKind.LEADING -> Alignment.CenterStart
        OverlayKind.FULL_SCREEN -> {
            Box(Modifier.matchParentSize()) { body() }
            return
        }
        OverlayKind.ANCHORED, OverlayKind.TOOLTIP -> {
            Anchored(layer, above = layer.kind == OverlayKind.TOOLTIP && !layer.below, centred = layer.kind == OverlayKind.TOOLTIP, body)
            return
        }
        else -> {
            Layer(layer)
            return
        }
    }
    Box(Modifier.matchParentSize().background(LocalOrchelColors.current.surface.scrim)) {
        Scrim(layer.onDismiss, alignment, body)
    }
}

@Composable
private fun Layer(layer: OverlayLayer) {
    val body = bodyOf(layer)
    when (layer.kind) {
        OverlayKind.DIALOG -> Dialog(onDismissRequest = layer.onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            PackWindowDim()
            Scrim(layer.onDismiss, Alignment.Center, body)
        }
        OverlayKind.FULL_SCREEN -> Dialog(
            onDismissRequest = layer.onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, decorFitsSystemWindows = false),
        ) { Box(Modifier.fillMaxSize()) { body() } }
        OverlayKind.SHEET -> Dialog(onDismissRequest = layer.onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            PackWindowDim()
            Scrim(layer.onDismiss, Alignment.BottomCenter, body)
        }
        OverlayKind.SIDE -> Dialog(onDismissRequest = layer.onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            PackWindowDim()
            Scrim(layer.onDismiss, Alignment.CenterEnd, body)
        }
        OverlayKind.LEADING -> Dialog(onDismissRequest = layer.onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            PackWindowDim()
            Scrim(layer.onDismiss, Alignment.CenterStart, body)
        }
        OverlayKind.ANCHORED -> Popup(
            popupPositionProvider = AnchoredTo(layer.trigger, above = false),
            onDismissRequest = layer.onDismiss,
            properties = PopupProperties(focusable = true),
            content = body,
        )
        OverlayKind.TOOLTIP -> Popup(popupPositionProvider = AnchoredTo(layer.trigger, above = !layer.below, centred = true), content = body)
        OverlayKind.TOAST -> Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) { body() }
    }
}

/** The overlay's content, named as a pane, with focus moved in on the first frame for the kinds that take it. */
@Composable
private fun Focused(layer: OverlayLayer) {
    // Under a ruler or the render worker: the overlay's node is its component's, and its drawer's panel is its drawn box.
    val identity = layer.identity
    val drawn = if (identity == Modifier) null else rememberDrawnBox()
    val named = if (drawn == null) Modifier else identity.drawnAt(drawn)
    val content: @Composable () -> Unit = if (drawn == null) layer.content else { { CompositionLocalProvider(LocalOverlayPanel provides drawn, content = layer.content) } }
    if (!layer.kind.takesFocus) {
        if (drawn == null) content() else Box(named) { content() }
        return
    }
    val focus = remember { FocusRequester() }
    val title = layer.title
    Box(
        Modifier
            .then(named)
            .then(if (title != null) Modifier.semantics { paneTitle = title } else Modifier)
            .focusRequester(focus)
            .focusable(),
    ) { content() }
    LaunchedEffect(focus) {
        withFrameNanos { }
        runCatching { focus.requestFocus() }
    }
}

/**
 * The dim of the dialog window this is composed in: the pack's `surface.scrim` (renderer-parity), not
 * the platform's 60 %. A window dims in black, so the scrim's alpha is what is applied; every pack's
 * scrim is black. Outside a dialog window it does nothing.
 */
@Composable
fun PackWindowDim() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    val dim = LocalOrchelColors.current.surface.scrim.alpha
    SideEffect { window.setDimAmount(dim) }
}

/**
 * The area around a dialog or sheet: a tap on it dismisses (the window dims it, [PackWindowDim]). The taps are plain
 * pointer input, so the area is no node of its own for a screen reader, whose person dismisses with back.
 */
@Composable
private fun Scrim(onDismiss: () -> Unit, alignment: Alignment, content: @Composable () -> Unit) {
    val dismiss by rememberUpdatedState(onDismiss)
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { dismiss() } }, contentAlignment = alignment) {
        // The content takes its own taps, so only the area around it dismisses.
        Box(Modifier.pointerInput(Unit) { detectTapGestures { } }) { content() }
    }
}

/**
 * A menu, popover or tooltip in the surface's window ([OverlaysInSurface]): [body] placed in the host's
 * box where its popup would put it in the window ([AnchoredTo]), the trigger's window bounds taken
 * relative to the box; no scrim, as a popup has none.
 */
@Composable
private fun BoxScope.Anchored(layer: OverlayLayer, above: Boolean, centred: Boolean, body: @Composable () -> Unit) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    Layout(body, Modifier.matchParentSize().onPlaced { origin = it.positionInWindow() }) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(loose) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            val bounds = layer.trigger?.bounds?.translate(-origin)
            for (p in placeables) {
                p.place(anchoredAt(bounds, IntSize(constraints.maxWidth, constraints.maxHeight), layoutDirection, IntSize(p.width, p.height), above, centred))
            }
        }
    }
}

/** Places a popup below (or above) its trigger, flipped when it does not fit; centred in the window without one. */
private class AnchoredTo(private val trigger: OverlayTrigger?, private val above: Boolean, private val centred: Boolean = above) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset =
        anchoredAt(trigger?.bounds, windowSize, layoutDirection, popupContentSize, above, centred)
}

/** Where an anchored overlay of [popupContentSize] goes for a trigger at [bounds] in a window of [windowSize] ([AnchoredTo]). */
private fun anchoredAt(bounds: Rect?, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize, above: Boolean, centred: Boolean = above): IntOffset {
    bounds ?: return IntOffset((windowSize.width - popupContentSize.width) / 2, (windowSize.height - popupContentSize.height) / 2)
    // A tooltip (above, or below by its look's side) is centred on its anchor (design-foundations: a tip
    // anchored to its target); a menu or dropdown starts at the anchor's start edge.
    val start = when {
        centred -> ((bounds.left + bounds.right) / 2).roundToInt() - popupContentSize.width / 2
        layoutDirection == LayoutDirection.Ltr -> bounds.left.roundToInt()
        else -> bounds.right.roundToInt() - popupContentSize.width
    }
    val x = start.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
    val below = bounds.bottom.roundToInt()
    val over = bounds.top.roundToInt() - popupContentSize.height
    val fitsBelow = below + popupContentSize.height <= windowSize.height
    val fitsAbove = over >= 0
    val y = when {
        above && fitsAbove -> over
        !above && fitsBelow -> below
        fitsAbove -> over
        else -> below.coerceAtMost((windowSize.height - popupContentSize.height).coerceAtLeast(0))
    }
    return IntOffset(x, y)
}
