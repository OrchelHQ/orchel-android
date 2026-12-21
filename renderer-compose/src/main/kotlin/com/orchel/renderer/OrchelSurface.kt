package com.orchel.renderer

import androidx.a2ui.model.processor.A2uiSurfaceModel
import androidx.a2ui.model.protocol.A2uiException
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.a2ui.A2uiSurface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.orchel.catalog.LocalOrchelColors
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.LocalNavigationSelection
import com.orchel.catalog.LocalWindowClasses
import com.orchel.catalog.currentWindowClasses
import com.orchel.catalog.g1.GutterInset
import com.orchel.catalog.g1.BodyTop
import com.orchel.catalog.g1.LocalBodyTop
import com.orchel.catalog.g1.LocalScaffoldTopClear
import com.orchel.catalog.g1.LocalSurfaceViewport
import com.orchel.catalog.g1.screenGutter
import com.orchel.catalog.g1.LocalSurfaceScroll
import com.orchel.catalog.g1.bodyMaxWidth
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import com.orchel.catalog.g1.surfaceScroll
import com.orchel.catalog.overlay.OverlayHost
import com.orchel.core.diagnostics.AppEvent
import com.orchel.core.diagnostics.ApprovedCodes
import com.orchel.core.diagnostics.DiagnosticsSink
import com.orchel.core.state.SizeClass
import com.orchel.core.state.WindowClasses

/**
 * Renders the surface [surfaceId] owned by [renderer]; failures show value-free native text. The
 * host may own [scrollState] so a surface it takes off screen and back (another pushed over it,
 * then back) returns to the same place. The surface
 * scrolls as a whole (its lists lie in its scroll, a long one composing only the rows in view, see `PackList`), unless its root is a `Scaffold`, which
 * scrolls its body, so every control stays reachable at large
 * font scales, a screen reader's scroll requests land within two frames (see [surfaceScroll]),
 * its overlays are drawn by one [OverlayHost] above the scrolling content,
 * and it sets its own content colour from the pack instead of relying on the host to wrap it in a
 * Material `Surface`. Its own colours and type are the pack's tokens, as the host's
 * [com.orchel.catalog.CatalogPack.Theme] provides them; nothing here reads `MaterialTheme`. A surface
 * draws in the pack it was presented under (style-packs): when a hot bundle has changed the theme
 * since, it keeps that pack's theme until it is presented again, and the host's chrome moves on.
 *
 * The surface owns the gutter (design-foundations): with no Scaffold, its content is inset by the
 * pack's `sys.layout.gutter` (`gutterWide` at medium and expanded width, the body then at most
 * `sys.layout.contentWidth`, centred) here, and a root Scaffold insets its own body. Components that
 * bleed reach through it to the edge (`com.orchel.catalog.g1.LocalGutter`).
 *
 * The surface keeps clear of the window's top safe area (the status bar, a cutout) only where it
 * actually lies under it ([topOverlap]): a surface the host placed below its own chrome takes none,
 * a surface drawn from the window's top starts its content (its top bar first) below the status bar.
 * Its top bar therefore takes no window insets of its own. A root whose first child is not a
 * `TopAppBar` or a hero (a header `Image`, which starts at the surface's top and bleeds to the sides;
 * core-components) starts its content `sys.layout.gutter` below the surface's top (after that clearance),
 * and a root `Column` is at least the viewport's height, so its `justify` places its children on
 * the screen while longer content scrolls ([SurfaceRoot]).
 *
 * The surface is drawn by AndroidX's `A2uiSurface`, which lives in the Material A2UI artifact
 * (`material3-a2ui`, 1.0.0-alpha03): the non-Material A2UI artifacts have no surface composable, only
 * its parts. Its loading indicator and root transition read the `MaterialTheme` each pack's theme
 * sets, so they follow the pack's colours.
 *
 * The surface adapts to the window's size classes (window-size): [window] when the host gives them (a
 * preview's width switch, a test), else those the host set around it ([LocalWindowClasses]: the shell,
 * which writes the same classes into the surface's scope), else measured from the window it is in. Its components read them in
 * composition ([LocalWindowClasses]), and the renderer resolves per-size maps against the width class.
 * Drawn in a pane (canonical-layouts), [pane] is the pane's width class: the components and the size
 * maps read it in place of the window's width, so a phone layout reads right in a narrow pane. The
 * item [SurfaceRenderer.select] names is drawn selected ([LocalNavigationSelection]).
 */
@Composable
fun OrchelSurface(
    renderer: SurfaceRenderer,
    surfaceId: String,
    diagnostics: DiagnosticsSink,
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(),
    window: WindowClasses? = null,
    pane: SizeClass? = null,
) {
    val classes = window ?: currentWindowClasses()
    // Applied with the composition, before this frame is drawn; a renderer shared by several surfaces takes the same window.
    SideEffect {
        renderer.window(classes)
        renderer.pane(surfaceId, pane)
    }
    val selections by renderer.selections.collectAsState()
    val hiddenRoutes by renderer.hiddenRoutes.collectAsState()
    CompositionLocalProvider(
        // In a pane the surface's components lay out at the pane's width class (canonical-layouts).
        LocalWindowClasses provides (pane?.let { classes.copy(width = it) } ?: classes),
        LocalNavigationSelection provides selections[surfaceId],
        com.orchel.catalog.LocalActionWaits provides renderer.waits,
        com.orchel.catalog.LocalInputLeaves provides androidx.compose.runtime.remember(renderer, surfaceId) { renderer.inputLeaves(surfaceId) },
        com.orchel.catalog.LocalShownRoute provides renderer.shownRoute(surfaceId),
        com.orchel.catalog.LocalHiddenRoutes provides hiddenRoutes,
        // sdk-icons-from-data: the icons of the release the surface's definition came with.
        com.orchel.catalog.icons.LocalIconBook provides renderer.iconsOf(surfaceId),
    ) {
        SurfaceFrame(renderer, surfaceId, diagnostics, modifier, scrollState)
    }
}

@Composable
private fun SurfaceFrame(
    renderer: SurfaceRenderer,
    surfaceId: String,
    diagnostics: DiagnosticsSink,
    modifier: Modifier,
    scrollState: ScrollState,
) {
    val surfaces by renderer.surfaces.collectAsState()
    val failed by renderer.failedSurfaces.collectAsState()
    val roots by renderer.roots.collectAsState()
    if (surfaceId in failed) {
        FailureText(modifier)
        return
    }
    val surface = surfaces.firstOrNull { it.id == surfaceId }
    if (surface == null) {
        Box(modifier, contentAlignment = Alignment.Center) {
            BasicText("Preparing…", style = LocalOrchelTokens.current.wire.bodySmall.copy(color = LocalOrchelColors.current.text.strong))
        }
        return
    }
    val pack = renderer.packOf(surfaceId)
    val (placed, clear) = topOverlap()
    // Always its own theme, whatever the chrome's pack is, so the chrome moving to another restarts nothing here.
    pack.Theme {
        pack.SurfaceDefaults {
            val scope = rememberCoroutineScope()
            // One overlay host per surface (catalog-base-components): overlays sit above the scrolling content.
            val root = roots[surfaceId]
            OverlayHost(modifier.then(placed)) {
                if (root?.scaffold == true) {
                    // A root Scaffold fills the space given and scrolls its own body; a scroll around it would leave it no bottom to pin to.
                    // With no `top`, the Scaffold takes the status bar's clearance inside its body, so a `bleed: edges` head can reach behind it (catalog-reach).
                    if (root.scaffoldTop && !root.lookedTop) {
                        CompositionLocalProvider(LocalSurfaceScroll provides scrollState) { SurfaceContent(surface, diagnostics, Modifier.padding(top = clear)) }
                    } else {
                        CompositionLocalProvider(LocalSurfaceScroll provides scrollState, LocalScaffoldTopClear provides clear) { SurfaceContent(surface, diagnostics, Modifier) }
                    }
                } else if (root?.styled == true) {
                    // sdk-style: a styled root is its own box, laid bare below the status bar's clearance; it scrolls when taller.
                    CompositionLocalProvider(LocalSurfaceViewport provides Dp.Unspecified, LocalBodyTop provides null) {
                        SurfaceContent(surface, diagnostics, Modifier.surfaceScroll(scrollState, scope).fillMaxWidth().padding(top = clear))
                    }
                } else {
                    // A root with no top bar first keeps its content a gutter below the surface's top,
                    // after any status-bar clearance (design-foundations); a hero image starts at the top itself.
                    val above = clear + if (root?.topBar == true || root?.hero == true) 0.dp else screenGutter()
                    BoxWithConstraints(propagateMinConstraints = true) {
                        // A root Column is at least the viewport's height less the space above it, so its
                        // `justify` works; longer content scrolls.
                        val viewport = if (root?.column == true && constraints.hasBoundedHeight) (maxHeight - above).coerceAtLeast(0.dp) else Dp.Unspecified
                        // The surface owns the gutter (design-foundations): its content is inset once here,
                        // inside the scroll so what bleeds reaches the edge; at medium and expanded width the
                        // body stops at the pack's content width, centred.
                        GutterInset { inset ->
                            // A root Column's direct children may bleed to the edges, its first to the top behind the status bar (catalog-reach).
                            CompositionLocalProvider(LocalSurfaceViewport provides viewport, LocalBodyTop provides if (root?.column == true) BodyTop(above, clear) else null) {
                                SurfaceContent(
                                    surface,
                                    diagnostics,
                                    Modifier.surfaceScroll(scrollState, scope).fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally)
                                        .widthIn(max = bodyMaxWidth()).fillMaxWidth().then(inset).padding(top = above),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * How much of the window's top safe area (`WindowInsets.safeDrawing`: the status bar, a display
 * cutout) the surface's box lies under, measured against where the box actually is, like a
 * `Scaffold`'s bottom (`ScaffoldLayout`): a host that has already put the surface below its own bar,
 * or padded it by the status bar without consuming the inset, is not cleared twice, and an inset the
 * host consumed is not cleared at all. The first is the modifier that measures the box, the second
 * the padding its content takes; 0 until the box is placed. The content scrolls under the status
 * bar, as edge-to-edge content does.
 */
@Composable
private fun topOverlap(): Pair<Modifier, Dp> {
    val density = LocalDensity.current
    val safeTop = WindowInsets.safeDrawing.getTop(density)
    var top by remember { mutableIntStateOf(Int.MAX_VALUE) }
    val measure = Modifier.onGloballyPositioned { top = it.positionInWindow().y.roundToInt() }
    val overlap = (safeTop - top).coerceIn(0, safeTop)
    return measure to with(density) { overlap.toDp() }
}

@Composable
private fun SurfaceContent(surface: A2uiSurfaceModel, diagnostics: DiagnosticsSink, modifier: Modifier) {
    A2uiSurface(
        surfaceModel = surface,
        modifier = modifier,
        errorContent = { exception -> RendererFailure(exception, diagnostics) },
    )
}

/**
 * `A2uiSurface`'s own error path (the root failed to render). The exception's message and context
 * can carry definition or data text, so only its code goes out, and only if it is allowlisted.
 */
@Composable
internal fun RendererFailure(exception: A2uiException, diagnostics: DiagnosticsSink) {
    LaunchedEffect(exception) { diagnostics.emit(AppEvent.RENDERER_FAILED, code = ApprovedCodes.renderer(exception.code)) }
    FailureText(Modifier)
}

@Composable
private fun FailureText(modifier: Modifier) {
    BasicText(
        "This part of the screen could not be shown.",
        modifier = modifier.padding(16.dp),
        style = LocalOrchelTokens.current.wire.body.copy(color = LocalOrchelColors.current.status.error.text),
    )
}
