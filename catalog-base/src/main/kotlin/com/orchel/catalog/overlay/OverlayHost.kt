package com.orchel.catalog.overlay

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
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
    var onDismiss by mutableStateOf({})
    var locals by mutableStateOf<CompositionLocalContext?>(null)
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
 * One overlay host per surface (catalog-base-components, decision 3): every overlay of the surface
 * is drawn here, above [content] and outside its scrolling, whichever component opened it. The
 * renderer wraps each surface in one; a component opens an overlay with [Overlay].
 *
 * The modal and anchored kinds are drawn in Compose's own `Dialog` and focusable `Popup` windows,
 * which the platform's accessibility services enter when they appear and leave when they close (a
 * window is the only way Compose moves accessibility focus); a toast stays in the surface's window.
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
            for (layer in state.layers) if (layer.kind != OverlayKind.TOAST) key(layer) { Layer(layer) }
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
    content: @Composable () -> Unit,
) {
    val host = LocalOverlayHost.current
    val layer = remember { OverlayLayer(kind) }
    val locals = currentCompositionLocalContext
    SideEffect {
        layer.kind = kind
        layer.title = title
        layer.trigger = trigger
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

@Composable
private fun Layer(layer: OverlayLayer) {
    val body: @Composable () -> Unit = {
        val locals = layer.locals
        if (locals != null) CompositionLocalProvider(locals) { Focused(layer) } else Focused(layer)
    }
    when (layer.kind) {
        OverlayKind.DIALOG -> Dialog(onDismissRequest = layer.onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Scrim(layer.onDismiss, Alignment.Center, body)
        }
        OverlayKind.FULL_SCREEN -> Dialog(
            onDismissRequest = layer.onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, decorFitsSystemWindows = false),
        ) { Box(Modifier.fillMaxSize()) { body() } }
        OverlayKind.SHEET -> Dialog(onDismissRequest = layer.onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Scrim(layer.onDismiss, Alignment.BottomCenter, body)
        }
        OverlayKind.SIDE -> Dialog(onDismissRequest = layer.onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Scrim(layer.onDismiss, Alignment.CenterEnd, body)
        }
        OverlayKind.LEADING -> Dialog(onDismissRequest = layer.onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Scrim(layer.onDismiss, Alignment.CenterStart, body)
        }
        OverlayKind.ANCHORED -> Popup(
            popupPositionProvider = AnchoredTo(layer.trigger, above = false),
            onDismissRequest = layer.onDismiss,
            properties = PopupProperties(focusable = true),
            content = body,
        )
        OverlayKind.TOOLTIP -> Popup(popupPositionProvider = AnchoredTo(layer.trigger, above = true), content = body)
        OverlayKind.TOAST -> Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) { body() }
    }
}

/** The overlay's content, named as a pane, with focus moved in on the first frame for the kinds that take it. */
@Composable
private fun Focused(layer: OverlayLayer) {
    if (!layer.kind.takesFocus) {
        layer.content()
        return
    }
    val focus = remember { FocusRequester() }
    val title = layer.title
    Box(
        Modifier
            .then(if (title != null) Modifier.semantics { paneTitle = title } else Modifier)
            .focusRequester(focus)
            .focusable(),
    ) { layer.content() }
    LaunchedEffect(focus) {
        withFrameNanos { }
        runCatching { focus.requestFocus() }
    }
}

/**
 * The area around a dialog or sheet: a tap on it dismisses (the window dims it). The taps are plain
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

/** Places a popup below (or above) its trigger, flipped when it does not fit; centred in the window without one. */
private class AnchoredTo(private val trigger: OverlayTrigger?, private val above: Boolean) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val bounds = trigger?.bounds ?: return IntOffset((windowSize.width - popupContentSize.width) / 2, (windowSize.height - popupContentSize.height) / 2)
        // A tooltip (above) is centred on its anchor (design-foundations: a tip anchored to its target);
        // a menu or dropdown starts at the anchor's start edge.
        val start = when {
            above -> ((bounds.left + bounds.right) / 2).roundToInt() - popupContentSize.width / 2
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
}
