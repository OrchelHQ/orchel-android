package com.orchel.shell

import com.orchel.catalog.g1.reducedMotion
import com.orchel.catalog.media.LocalOrchelFiles
import com.orchel.catalog.media.LocalStoredPictures
import com.orchel.catalog.media.OrchelMedia
import android.os.SystemClock
import android.view.ViewTreeObserver
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orchel.catalog.OrchelTokens
import com.orchel.catalog.LocalOrchelColors
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.LocalWindowClasses
import com.orchel.catalog.measuredWindowClasses
import com.orchel.catalog.measuredWindowWidthDp
import com.orchel.core.flow.Panes
import com.orchel.core.state.SizeClass
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.movableContentOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import com.orchel.catalog.recipe
import com.orchel.core.action.ActionNotice
import com.orchel.core.action.Approval
import com.orchel.renderer.OrchelSurface
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import com.orchel.catalog.LocalPinnedBottom
import com.orchel.catalog.PinnedBottom
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.takeOrElse
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.LocalTextStyle
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.filter

/**
 * Whether touch exploration (TalkBack) is on, as the host knows it; null asks the system. Tests
 * provide it as the screen reader would.
 */
val LocalTouchExploration = compositionLocalOf<Boolean?> { null }

/**
 * The pack in effect as the theme (FR-K-18): the host's own chrome draws from the same tokens and
 * recipes as the surfaces, and follows a hot bundle that changes them. A launch draws the restored
 * bundle's pack from its first frame: nothing shows the host's fallback for a moment first.
 */
@Composable
fun FlowShell.Theme(content: @Composable () -> Unit) {
    val pack by activePack.collectAsStateWithLifecycle()
    val restored by bundleRestored.collectAsStateWithLifecycle()
    val icons by activeIcons.collectAsStateWithLifecycle()
    if (!restored) HoldDrawing()
    androidx.compose.runtime.CompositionLocalProvider(com.orchel.catalog.icons.LocalIconBook provides icons) { pack.Theme(content = content) }
}

/**
 * Keeps the window from drawing while this is composed, for at most [DRAW_HOLD_MS], so a launch stays
 * on its splash until the restored bundle's pack is known. The window then draws what the same
 * composition has become, the pack already in it. Past the limit it draws the fallback, and the pack
 * follows when it comes: a stuck restore must not leave a person looking at nothing.
 */
@Composable
private fun HoldDrawing() {
    val view = LocalView.current
    DisposableEffect(view) {
        val until = SystemClock.uptimeMillis() + DRAW_HOLD_MS
        val hold = ViewTreeObserver.OnPreDrawListener { SystemClock.uptimeMillis() >= until }
        view.viewTreeObserver.addOnPreDrawListener(hold)
        onDispose { view.viewTreeObserver.removeOnPreDrawListener(hold) }
    }
}

/** Twice and more what a restore took on a cold emulator launch (about 400 ms, 5 November 2026), and short enough not to read as a hang. */
private const val DRAW_HOLD_MS = 1_000L

/**
 * The shell's content area (generic-shell): the surface on top of the flow's stack with its native
 * status, retry and back, over its foot (above what it pins there) the SDK's undo bar and action notice, and over it a consequential
 * action's confirmation sheet. The host puts its own chrome (app bar, sign-in controls) around it and
 * passes its [copy]. It draws in the pack in effect
 * whatever the host wraps it in; a host's own chrome follows by wrapping it in [Theme].
 */
@Composable
fun FlowShellScreen(shell: FlowShell, copy: ShellCopy = ShellCopy(), modifier: Modifier = Modifier) = shell.Theme {
    DevelopmentInspection(shell)
    // The window's size classes into every surface scope before the first frame, and again in the frame they change (window-size).
    val window = measuredWindowClasses()
    val widthDp = measuredWindowWidthDp()
    SideEffect { shell.onWindow(window, widthDp) }
    // native-reach: what an own action is presented over. A new activity takes over before the old one leaves.
    val activity = LocalActivity.current as? ComponentActivity
    DisposableEffect(shell, activity) {
        shell.onScreen = activity
        onDispose { if (shell.onScreen === activity) shell.onScreen = null }
    }
    val context = LocalContext.current
    LaunchedEffect(shell) {
        shell.state.map { it.subject }.distinctUntilChanged().collect { subject ->
            if (shell.picturesOf != null && shell.picturesOf != subject) OrchelMedia.get(context).forgetStored()
            shell.picturesOf = subject
        }
    }
    CompositionLocalProvider(LocalWindowClasses provides window, LocalOrchelFiles provides shell.files, LocalStoredPictures provides shell.pictures, com.orchel.catalog.media.LocalOrchelAssets provides shell.assets) { ShellContent(shell, copy, modifier) }
}

@Composable
private fun ShellContent(shell: FlowShell, copy: ShellCopy, modifier: Modifier) {
    val entries by shell.entries.collectAsStateWithLifecycle()
    val layout by shell.panes.collectAsStateWithLifecycle()
    // System back pops the top surface, or closes the pane open beside a list; at the root it is the host's own back.
    BackHandler(enabled = entries.size > 1) { shell.back() }
    // The channel is read and the backend woken when the person comes back after a while (device-composes).
    LifecycleEventEffect(Lifecycle.Event.ON_START) { shell.onForeground() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { shell.onBackground() }

    // The action bar lies over the surfaces' foot, above what they keep pinned there (a Scaffold's
    // bottom or bar, U22), so it never covers a pinned Save button nor moves the surface under it.
    val pinned = remember { PinnedBottom() }
    // How far the shell's foot is from the window's: what of the system bars its host leaves to it.
    var foot by remember { mutableIntStateOf(Int.MAX_VALUE) }
    val bars = WindowInsets.navigationBars.getBottom(LocalDensity.current)
    Box(modifier.onGloballyPositioned { foot = (it.findRootCoordinates().size.height - it.positionInRoot().y - it.size.height).roundToInt() }) {
        Box(Modifier.fillMaxSize()) { CompositionLocalProvider(LocalPinnedBottom provides pinned) { PaneScreens(shell, copy, entries, layout) } }
        val above = with(LocalDensity.current) { pinned.pixels.toDp() }
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = above).testTag(ShellTags.ACTION_BAR)) {
            ActionBar(shell, copy, clear = if (pinned.pixels > 0) 0 else (bars - foot).coerceIn(0, bars))
        }
        // Over everything when the installed version is below the environment's minimum (store-release).
        UpdateGate(shell, copy, Modifier.matchParentSize())
    }
    ApprovalSheet(shell, copy)
    AccountDeleteSheet(shell, copy)
    DevicePickerSheet(shell.picker, copy)
}

/**
 * The surfaces on top of the stack as [layout] arranges them (canonical-layouts): one at full width,
 * or two side by side, a list pane at the pack's `listPane` width with its detail filling the rest,
 * or a main route with its supporting pane at the pack's `supportingPane` width at the end edge. Each
 * entry is one movable composition, so when the width changes and a surface moves between full width
 * and a pane, its composition moves with it: its scroll, focus and drawn state stay, and a surface's
 * renderer state never carries over into another entry's (a popped list's rows animating out on the
 * surface beneath).
 */
@Composable
private fun PaneScreens(shell: FlowShell, copy: ShellCopy, entries: List<StackEntry>, layout: PaneLayout) {
    val screens = remember(shell) { HashMap<String, @Composable (Modifier, SizeClass?, Boolean) -> Unit>() }
    val kept = entries.map { it.id } + listOfNotNull(layout.beside?.id)
    screens.keys.retainAll(kept.toSet())
    val screen = { entry: StackEntry ->
        screens.getOrPut(entry.id) { movableContentOf { m: Modifier, pane: SizeClass?, backable: Boolean -> EntryScreen(shell, copy, entry, m, pane, backable) } }
    }
    val main = layout.main ?: entries.lastOrNull()
    if (main == null) return Column { RootScreen(shell, copy, null, null) }
    if (!layout.split) return screen(main)(Modifier.fillMaxSize(), null, true)
    val tokens = LocalOrchelTokens.current
    val colors = LocalOrchelColors.current
    val beside: @Composable (Modifier) -> Unit = { m ->
        val entry = layout.beside
        // An empty-pane screen was never opened, so it has nothing to go back from.
        if (entry != null) screen(entry)(m.testTag(PaneTags.BESIDE), layout.besidePane, !layout.emptyPane)
        // Nothing open and no empty-pane screen: a blank pane in the pack's surface colour.
        else Box(m.background(colors.surface.base).testTag(PaneTags.BLANK))
    }
    Row(Modifier.fillMaxSize()) {
        when (layout.kind) {
            Panes.Kind.SUPPORTING -> {
                screen(main)(Modifier.weight(1f).fillMaxHeight().testTag(PaneTags.MAIN), layout.mainPane, true)
                PaneDivider(colors.border.divider, tokens.size.stroke.hairline)
                beside(Modifier.width(tokens.layout.supportingPane).fillMaxHeight())
            }
            else -> {
                screen(main)(Modifier.width(tokens.layout.listPane).fillMaxHeight().testTag(PaneTags.MAIN), layout.mainPane, true)
                PaneDivider(colors.border.divider, tokens.size.stroke.hairline)
                beside(Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

/** What a test finds the shell's own chrome by. */
object ShellTags {
    /** The status line above a surface (loading, a failure and its retry), or the refresh bar over it; absent when there is nothing to say. */
    const val STATUS = "orchel.shell.status"
    /** The action bar's place over the surfaces' foot: preparing, an unknown outcome, a notice or the undo offer (U22). */
    const val ACTION_BAR = "orchel.shell.actionBar"
    /** The row over the surfaces' foot while files are sent (app-files). */
    const val SENDING = "orchel.shell.sending"
    /** The centred page drawn in place of a screen that is off (unavailable-state). */
    const val UNAVAILABLE = "orchel.shell.unavailable"
    /** The centred page drawn in place of a screen this build cannot draw (native-components, update-required). */
    const val UPDATE_REQUIRED = "orchel.shell.updateRequired"
}

/** What a test finds the panes by (canonical-layouts). */
object PaneTags {
    /** The start pane: the list, or the main route beside its supporting route. */
    const val MAIN = "orchel.pane.main"
    /** The end pane: the detail, the supporting route, or the list's empty-pane screen. */
    const val BESIDE = "orchel.pane.beside"
    /** The end pane with nothing to show. */
    const val BLANK = "orchel.pane.blank"
}

@Composable
private fun PaneDivider(color: Color, width: Dp) {
    Box(Modifier.fillMaxHeight().width(width).background(color))
}

/**
 * One entry's screen in [modifier]'s box: the root's, or a pushed route's (or a list's empty-pane
 * screen), drawn at [pane]'s width class. A route that can't be shown offers Back only when
 * [backable]: not for an empty-pane screen, which nothing opened.
 */
@Composable
private fun EntryScreen(shell: FlowShell, copy: ShellCopy, entry: StackEntry, modifier: Modifier, pane: SizeClass?, backable: Boolean) {
    Column(modifier) {
        val view = entry.view
        if (view != null) RouteScreen(view, entry, shell, copy, pane, backable) else RootScreen(shell, copy, entry, pane)
    }
}

@Composable
private fun RootScreen(shell: FlowShell, copy: ShellCopy, root: StackEntry?, pane: SizeClass?) {
    val state by shell.state.collectAsStateWithLifecycle()
    // A root that is off (screen-availability) is a whole page of its own, with nothing under it to go back to.
    if (state.status == ShellStatus.Unavailable) return UnavailableState(copy, onBack = null)
    // A root this build cannot draw (native-components): the same page, asking for the app's update.
    if (state.status is ShellStatus.UpdateRequired) return UpdateRequiredState(copy)
    // A load of the surface on screen, or of the data its layout waits for, is drawn over it, not above it, so the surface doesn't move.
    val refreshing = state.status == ShellStatus.Loading && state.rootVisible && root != null
    if (!refreshing) StatusLine(state.status, copy, onRetry = shell::retry)
    if (state.rootVisible && root != null) {
        KeepOutOfRecents(shell.isPrivate(root))
        val scroll = shell.rootScroll
        LaunchedEffect(scroll) {
            snapshotFlow { scroll.isScrollInProgress }.filter { !it }.collect { shell.onRootScrolled(scroll.value) }
        }
        Box(Modifier.fillMaxWidth()) {
            OrchelSurface(
                renderer = shell.renderer,
                surfaceId = root.surfaceId,
                diagnostics = shell.diagnostics,
                modifier = developmentDraw(shell,root.surfaceId).fillMaxWidth(), // the surface owns its gutter (design-foundations)
                scrollState = scroll,
                pane = pane,
            )
            if (refreshing) RefreshBar(copy.refreshing, Modifier.align(Alignment.TopCenter))
        }
    }
}

/**
 * An entry above the root: its surface, whole or its layout alone (device-composes), and its own status over it. Back is the template's
 * own back action, system back, or the native button shown when the surface could not be.
 */
@Composable
private fun RouteScreen(view: RouteViewModel, entry: StackEntry, shell: FlowShell, copy: ShellCopy, pane: SizeClass?, backable: Boolean) {
    val status by view.status.collectAsStateWithLifecycle()
    val visible by view.visible.collectAsStateWithLifecycle()
    val reloading by view.reloading.collectAsStateWithLifecycle()
    // A screen that is off for now (screen-availability): a page of its own, not a fault, with Back where the stack has one.
    if (status == RouteStatus.Unavailable) return UnavailableState(copy, onBack = { shell.back(); Unit }.takeIf { backable })
    // A screen this build cannot draw (native-components): the page asks for the update; system back still leaves it.
    if (status is RouteStatus.UpdateRequired) return UpdateRequiredState(copy)
    // A load of what is on screen is drawn over it ([RefreshBar]), not above it, so the surface doesn't move.
    val filling = status == RouteStatus.Loading && visible
    val refreshing = status == RouteStatus.Ready && reloading
    val waiting = status == RouteStatus.Loading && !visible
    val text = when (val s = status) {
        RouteStatus.Loading -> copy.loading.takeIf { waiting }
        RouteStatus.Ready -> null
        is RouteStatus.Failure -> copy.routeFailure(entry.route, s.code)
        is RouteStatus.Unsupported -> copy.unsupportedLine(s.code, entry.route)
        RouteStatus.Unavailable, is RouteStatus.UpdateRequired -> null // drawn above, as their own page
    }
    val tokens = LocalOrchelTokens.current
    val colors = LocalOrchelColors.current
    // Only while there is something to say: an empty line would leave a band above the surface's own top bar.
    if (waiting || text != null) Row(
        Modifier.fillMaxWidth().testTag(ShellTags.STATUS).heightIn(min = tokens.size.control.medium).padding(horizontal = tokens.layout.gutter, vertical = tokens.space.space100),
        horizontalArrangement = Arrangement.spacedBy(tokens.space.space150),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (waiting) StatusSpinner()
        if (text != null) {
            Text(
                text,
                style = tokens.wire.bodySmall,
                color = if (waiting) colors.text.sub else colors.status.error.text,
                modifier = Modifier.weight(1f).semantics { contentDescription = "Status: $text" },
            )
            if (status is RouteStatus.Failure) ChromeButton(copy.retry, view::retry)
            if (!waiting && !visible && backable) ChromeButton(copy.back) { shell.back() }
        }
    }
    if (visible) {
        KeepOutOfRecents(shell.isPrivate(entry))
        Box(Modifier.fillMaxWidth()) {
            OrchelSurface(
                renderer = shell.renderer,
                surfaceId = view.surfaceId,
                diagnostics = shell.diagnostics,
                modifier = developmentDraw(shell,view.surfaceId).fillMaxWidth(), // the surface owns its gutter (design-foundations)
                scrollState = view.scroll,
                pane = pane,
            )
            if (refreshing || filling) RefreshBar(if (filling) copy.loading else copy.refreshing, Modifier.align(Alignment.TopCenter))
        }
    }
}

/**
 * A load in progress (design-foundations): a thin indeterminate bar over the top edge of the
 * surface it refreshes, taking no layout space, so the surface stays where it is. On a surface drawn
 * from the window's top it sits below the status bar, as the surface's content does; it reads as the
 * status ([ShellTags.STATUS]).
 */
@Composable
private fun RefreshBar(text: String, modifier: Modifier) {
    val density = LocalDensity.current
    val safeTop = WindowInsets.safeDrawing.getTop(density)
    var top by remember { mutableIntStateOf(Int.MAX_VALUE) }
    Box(modifier.fillMaxWidth().onGloballyPositioned { top = it.positionInWindow().y.roundToInt() }) {
        val clear = with(density) { (safeTop - top).coerceIn(0, safeTop).toDp() }
        LinearProgressIndicator(
            modifier = Modifier.padding(top = clear).fillMaxWidth().testTag(ShellTags.STATUS)
                .semantics { contentDescription = "Status: $text"; liveRegion = LiveRegionMode.Polite },
            color = recipe("ProgressIndicator").part("indicator").background,
            trackColor = Color.Transparent,
        )
    }
}

@Composable
private fun StatusLine(status: ShellStatus, copy: ShellCopy, onRetry: () -> Unit) {
    val text = when (status) {
        ShellStatus.SessionRequired -> copy.sessionRequired
        ShellStatus.Loading -> copy.loading
        ShellStatus.Ready -> null
        is ShellStatus.Failure -> copy.failure(status.code)
        is ShellStatus.Unsupported -> copy.unsupportedLine(status.code)
        ShellStatus.Unavailable, is ShellStatus.UpdateRequired -> null // drawn by [RootScreen] as their own page
    }
    val tokens = LocalOrchelTokens.current
    val colors = LocalOrchelColors.current
    // Ready, there is nothing to say and no line: the surface starts where the shell does.
    if (status == ShellStatus.Loading || text != null) Row(
        Modifier.fillMaxWidth().testTag(ShellTags.STATUS).heightIn(min = tokens.size.control.medium).padding(horizontal = tokens.layout.gutter, vertical = tokens.space.space100),
        horizontalArrangement = Arrangement.spacedBy(tokens.space.space150),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (status == ShellStatus.Loading) StatusSpinner()
        if (text != null) {
            Text(
                text,
                style = tokens.wire.bodySmall,
                color = when (status) {
                    is ShellStatus.Failure, is ShellStatus.Unsupported -> colors.status.error.text
                    else -> colors.text.sub
                },
                modifier = Modifier.weight(1f).semantics { contentDescription = "Status: $text" },
            )
        }
        // Retry after a transient failure; unsupported content would fail the same way again.
        if (status is ShellStatus.Failure) {
            ChromeButton(copy.retry, onRetry)
        }
    }
}

/**
 * The SDK's undo bar and the actions' notices: native chrome, never a catalog component and never in
 * a template, with the words the action declares. The bar follows an applied action that declares
 * undo. It closes after five seconds (the
 * shell's timer), or stays until dismissed while touch exploration (TalkBack) is on, since a timed
 * control fails WCAG 2.2.1. A notice, which offers only an acknowledgement, closes the same way,
 * after four seconds (ten for what was not done; U22). Both announce themselves politely. Under them,
 * while files are on their way, how far they have got ([SendingRow]). Its colour goes on for [clear]
 * pixels under all of it, behind the system bars that lie over the shell's foot.
 */
@Composable
private fun ActionBar(shell: FlowShell, copy: ShellCopy, clear: Int) {
    val container = recipe("Toast").part("container").background
    Column(
        Modifier.drawBehind { drawRect(container) }.layout { measurable, constraints ->
            val rows = measurable.measure(constraints)
            layout(rows.width, if (rows.height == 0) 0 else rows.height + clear) { rows.place(0, 0) }
        },
    ) {
        ActionLines(shell, copy)
        SendingRow(shell, copy)
    }
}

@Composable
private fun ActionLines(shell: FlowShell, copy: ShellCopy) {
    val view by shell.actionView.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val screenReader = LocalTouchExploration.current ?: remember(context) {
        (context.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)?.isTouchExplorationEnabled == true
    }
    // Asked about, or being read: it stays above any notice until it has an answer.
    when (val approval = view.approval) {
        is Approval.Preparing -> BarRow(copy.preparing) { BarProgress() }
        is Approval.UnknownOutcome -> BarRow(copy.outcomeUnknown) {
            if (approval.checking) BarProgress() else BarAction(copy.checkAgain, shell::checkAgain)
        }
        else -> Unit
    }
    val notice = view.notice
    if (notice != null) {
        val text = notice.copy ?: when (notice.kind) {
            ActionNotice.Kind.UNDO_UNAVAILABLE -> copy.undoUnavailable
            ActionNotice.Kind.INCOMPLETE -> copy.incomplete
            ActionNotice.Kind.NOT_SENT -> copy.notSent
            ActionNotice.Kind.NOT_SENT_CONNECTION -> copy.notSentConnection
            ActionNotice.Kind.REFUSED, ActionNotice.Kind.NOT_MADE, ActionNotice.Kind.SESSION_LOST -> copy.notMade
            // Only ever raised with the declaration's words.
            ActionNotice.Kind.APPLIED -> ""
        }
        // Only an acknowledgement, no action of its own: it closes by itself unless it is being read (U22).
        LaunchedEffect(notice, screenReader) { shell.noticeShown(notice, timed = !screenReader) }
        BarRow(text) { BarAction(copy.acknowledge) { shell.acknowledge(notice) } }
        return
    }
    val offer = view.offer ?: return
    LaunchedEffect(offer, screenReader) { shell.undoShown(offer.id, timed = !screenReader) }
    BarRow(offer.copy) {
        BarAction(copy.undo) { shell.undo(offer.id) }
        if (screenReader) BarAction(copy.dismiss) { shell.dismissUndo(offer.id) }
    }
}

/**
 * How far the files of every press on its way have got (app-files), and Cancel, which gives up on the
 * newest: on every screen while it lasts, in the colours of the bar above it. A screen reader says it
 * once, as it appears, and finds the progress on the bar. With reduced motion the bar moves in steps.
 */
@Composable
private fun SendingRow(shell: FlowShell, copy: ShellCopy) {
    val bar = shell.sendingBar.collectAsStateWithLifecycle().value ?: return
    val tokens = LocalOrchelTokens.current
    val toast = recipe("Toast")
    val drawn = if (reducedMotion()) bar.fraction else animateFloatAsState(bar.fraction, label = "sending").value
    Surface(Modifier.testTag(ShellTags.SENDING), color = toast.part("container").background, contentColor = toast.part("text").content) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = tokens.layout.row.minHeight).padding(horizontal = tokens.layout.gutter, vertical = tokens.space.space050),
            horizontalArrangement = Arrangement.spacedBy(tokens.space.space100),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(tokens.space.space050)) {
                Row(horizontalArrangement = Arrangement.spacedBy(tokens.space.space100)) {
                    Text(copy.sending, style = tokens.wire.bodySmall, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
                    if (bar.total > 0) Text(copy.sendingAmount(bar.sentAmount, bar.totalAmount), style = tokens.wire.bodySmall)
                }
                val action = toast.part("action").content
                LinearProgressIndicator(
                    progress = { drawn },
                    modifier = Modifier.fillMaxWidth().progressSemantics(bar.fraction),
                    color = action,
                    trackColor = action.copy(alpha = 0.3f),
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
            }
            BarAction(copy.cancel, shell::cancelNewestSending)
        }
    }
}

/** The bar in the pack's `Toast` recipe: the same container, text and action colours as its toasts. */
@Composable
private fun BarRow(text: String, actions: @Composable () -> Unit) {
    val tokens = LocalOrchelTokens.current
    val toast = recipe("Toast")
    Surface(color = toast.part("container").background, contentColor = toast.part("text").content) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = tokens.layout.row.minHeight).padding(horizontal = tokens.layout.gutter, vertical = tokens.space.space050)
                .semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(tokens.space.space100),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, style = tokens.wire.bodySmall, modifier = Modifier.weight(1f))
            actions()
        }
    }
}

/** Waiting, in the colour of a toast's action. */
@Composable
private fun BarProgress() {
    CircularProgressIndicator(Modifier.size(LocalOrchelTokens.current.size.icon.large), color = recipe("Toast").part("action").content)
}

/** A bar action in the colour of a toast's action: a text button's own default, `primary`, is unreadable on the bar. */
@Composable
private fun BarAction(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, colors = ButtonDefaults.textButtonColors(contentColor = recipe("Toast").part("action").content)) { Text(label) }
}

/** The status line's spinner in the colour of the pack's `ProgressIndicator`. */
@Composable
private fun StatusSpinner() {
    CircularProgressIndicator(Modifier.heightIn(max = LocalOrchelTokens.current.size.icon.medium), color = recipe("ProgressIndicator").part("indicator").background)
}

/** Retry and back: the pack's `outlined` Button, shape, border and colours, on Material's own composable. */
@Composable
private fun ChromeButton(label: String, onClick: () -> Unit) {
    val button = recipe("Button", "outlined")
    val container = button.part("container")
    OutlinedButton(
        onClick = onClick,
        shape = container.shape,
        border = BorderStroke(container.borderWidth, container.border),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = button.part("label").content),
    ) { Text(label) }
}

/** A screen that is off for now (unavailable-state): the host's title and line, and Back when [onBack] is given. */
@Composable
private fun UnavailableState(copy: ShellCopy, onBack: (() -> Unit)?) {
    CentredState(
        title = copy.unavailableTitle,
        line = copy.unavailable,
        modifier = Modifier.testTag(ShellTags.UNAVAILABLE),
        action = onBack?.let { copy.back to it },
    )
}

/**
 * A screen this build cannot draw (native-components, D5): the centred page, with [ShellCopy.update]
 * opening the app's own store page as the store-release gate does.
 */
@Composable
private fun UpdateRequiredState(copy: ShellCopy) {
    val context = LocalContext.current
    CentredState(
        title = copy.screenUpdateTitle,
        line = copy.screenUpdate,
        modifier = Modifier.testTag(ShellTags.UPDATE_REQUIRED),
        action = copy.update to { openStorePage(context) },
    )
}

/**
 * A state that is a whole page (unavailable-state; the shell's other states may adopt it): on the
 * pack's page colour edge to edge, a column centred across and, in the safe area, lifted a little (its
 * middle at [CENTRED_STATE_LIFT] of the height), at most [CENTRED_STATE_WIDTH] wide with the pack's
 * gutter beside it. A [title] in the pack's page-heading step (`wire.h3`) and `text.strong`, read as a
 * heading; a [line] in its body step (`wire.body`) and `text.muted`, `layout.stack.small` under it; and
 * at most one [action] (its label and what it does) as a [StateButton], its face `layout.stack.large`
 * under the line. It scrolls when large text does not fit. Nothing else is drawn: no top row, no
 * divider, no icon.
 */
@Composable
internal fun CentredState(title: String, line: String, modifier: Modifier = Modifier, action: Pair<String, () -> Unit>? = null) {
    val tokens = LocalOrchelTokens.current
    val colors = LocalOrchelColors.current
    BoxWithConstraints(modifier.fillMaxSize().background(colors.surface.page).windowInsetsPadding(WindowInsets.safeDrawing)) {
        val viewport = constraints.maxHeight
        Layout(
            content = {
                Column(
                    Modifier.padding(horizontal = tokens.layout.gutter).widthIn(max = CENTRED_STATE_WIDTH),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(title, style = tokens.wire.h3, color = colors.text.strong, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
                    Spacer(Modifier.height(tokens.layout.stack.small))
                    Text(line, style = tokens.wire.body, color = colors.text.muted, textAlign = TextAlign.Center)
                    if (action != null) {
                        // The gap is to the button's face: Material's button lays out a touch frame of the
                        // target's height around it, half the difference above the face.
                        val overhang = ((tokens.size.target - stateButtonFace()) / 2).coerceAtLeast(0.dp)
                        Spacer(Modifier.height((tokens.layout.stack.large - overhang).coerceAtLeast(0.dp)))
                        StateButton(action.first, action.second)
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        ) { measurables, outer ->
            val column = measurables.single().measure(outer.copy(minWidth = 0, minHeight = 0))
            val width = outer.maxWidth
            // Its middle at the lift when it fits; from the top, scrolling, when it does not.
            val top = (viewport * CENTRED_STATE_LIFT - column.height / 2f).roundToInt().coerceIn(0, (viewport - column.height).coerceAtLeast(0))
            layout(width, maxOf(viewport, column.height)) { column.place((width - column.width) / 2, top) }
        }
    }
}

/** The height of a [StateButton]'s face: the pack's Button `height`, or Material's own where the pack gives none. */
@Composable
private fun stateButtonFace(): Dp = recipe("Button", "outlined").part("container").height.takeOrElse { ButtonDefaults.MinHeight }

/**
 * A centred state's button: the pack's `outlined` Button on Material's own composable, as wide as its
 * label, its shape, edge, colours, padding and label step the recipe's (Material's own outline where
 * it names no edge), its face the recipe's `height` (Material's 40 where the pack gives none), inside
 * Material's touch frame of the target.
 */
@Composable
private fun StateButton(label: String, onClick: () -> Unit) {
    val button = recipe("Button", "outlined")
    val container = button.part("container")
    val text = button.part("label")
    val height = container.height
    val padding = if (height == Dp.Unspecified) ButtonDefaults.ContentPadding else {
        // The face is the recipe's height whatever the label's line: the rest of it is padding above and below.
        val line = with(LocalDensity.current) { (LocalTextStyle.current.merge(text.type).lineHeight.takeOrElse { text.type.fontSize }).toDp() }
        PaddingValues(horizontal = container.paddingX + text.paddingX, vertical = ((height - line) / 2).coerceAtLeast(0.dp))
    }
    OutlinedButton(
        onClick = onClick,
        shape = container.shape,
        // The recipe's edge where it names one; Material's own outline where it names none (material3), as the pack's Button drawer does.
        border = if (container.hasBorder) BorderStroke(container.borderWidth, container.border) else ButtonDefaults.outlinedButtonBorder(enabled = true),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = text.content),
        contentPadding = padding,
    ) { Text(label, style = LocalTextStyle.current.merge(text.type)) }
}

/** The widest a centred state's column grows (unavailable-state). */
private val CENTRED_STATE_WIDTH = 320.dp

/** Where a centred state's middle sits, as a share of the safe area's height: a little above the middle. */
private const val CENTRED_STATE_LIFT = 0.45f
