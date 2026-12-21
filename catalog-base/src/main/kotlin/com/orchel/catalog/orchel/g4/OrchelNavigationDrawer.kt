package com.orchel.catalog.orchel.g4

import com.orchel.catalog.textLook
import com.orchel.catalog.with
import com.orchel.catalog.overlay.overlayPanel
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.reportLooks
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.takeOrElse
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.g1.NoGutter
import com.orchel.catalog.g1.reducedMotion
import com.orchel.catalog.g4.ChildById
import com.orchel.catalog.g4.G4Strings
import com.orchel.catalog.g4.NavigationDrawerComponent
import com.orchel.catalog.g4.NavigationDrawerModel
import com.orchel.catalog.g4.ScaffoldDrawer
import com.orchel.catalog.g4.drawerItem
import com.orchel.catalog.g4.drawerItems
import com.orchel.catalog.orchel.g3.partPanel
import com.orchel.catalog.overlay.Overlay
import com.orchel.catalog.overlay.OverlayKind
import com.orchel.catalog.overlay.OverlayTrigger
import com.orchel.catalog.partSurface
import com.orchel.catalog.recipe
import com.orchel.catalog.spec
import com.orchel.catalog.unstyled.focusRing

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `NavigationDrawer` (parts `scrim`, `container`, `header`,
 * `headings`, `items`) on Compose foundation: a panel from the leading edge, drawn by the surface's
 * overlay host over the window's scrim ([OverlayKind.LEADING]), so it is modal, traps focus, is named as
 * a pane and closes on back, Escape and a tap on the scrim, focus returning to the menu button. It slides
 * in on the pack's `sheetEnter` motion (no slide when motion is reduced) and a drag toward the leading
 * edge closes it. The panel is the recipe's `container` (fill, width, shadow, its trailing corners
 * rounded), the `header` component, each group's heading, and the items as 48 dp rows: icon, label and
 * the `itemsBadge` dot, the selected one on the recipe's `selected` fill.
 */
internal object OrchelNavigationDrawer : NavigationDrawerComponent() {
    @Composable
    override fun A2uiComponentScope.DrawDrawer(model: NavigationDrawerModel, modifier: Modifier) {
        val drawer = model.drawer
        Overlay(drawer.isOpen, onDismiss = drawer::close, kind = OverlayKind.LEADING, title = G4Strings.NAVIGATION, trigger = drawer.trigger) {
            Panel(model)
        }
    }

    @Composable
    private fun A2uiComponentScope.Panel(model: NavigationDrawerModel) {
        val recipe = recipe("NavigationDrawer")
        val container = recipe.part("container")
        val header = recipe.part("header")
        val headings = recipe.part("headings")
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        // Rounded on its trailing corners only: it meets the window's leading edge.
        val shape = RoundedCornerShape(topStart = ZeroCornerSize, bottomStart = ZeroCornerSize, topEnd = container.corner, bottomEnd = container.corner)
        val scope = this
        Column(
            slidingPanel(model.drawer, container.width, rtl)
                .partPanel(container, shape)
                .overlayPanel()
                .reportLooks { listOf(container.surfaceLook("container", inset = true)) }
                .verticalScroll(rememberScrollState())
                .padding(horizontal = container.paddingX, vertical = container.paddingY),
        ) {
            NoGutter {
                model.header?.let { id ->
                    Box(Modifier.fillMaxWidth().padding(horizontal = header.paddingX, vertical = header.paddingY)) { scope.ChildById(id) }
                }
                Column(Modifier.drawerItems(model.count)) {
                    for (group in model.groups) {
                        group.heading?.let {
                            // The padding on a wrapper, so the heading's text node is its words alone.
                            Box(Modifier.padding(horizontal = headings.paddingX, vertical = headings.paddingY)) {
                                OrchelG4Text(it, headings.type, headings.content, Modifier.reportLooks { listOf(headings.textLook("headings")) }.semantics { heading() }, maxLines = 1)
                            }
                        }
                        for (entry in group.entries) Item(model, entry)
                    }
                }
            }
        }
    }

    /** census-batch-7: a looked panel in the same host, sliding and dragged as the pack's own. */
    @Composable
    override fun A2uiComponentScope.DrawLookedDrawer(model: NavigationDrawerModel, modifier: Modifier, width: Dp, panel: @Composable (Modifier) -> Unit) {
        val drawer = model.drawer
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        Overlay(drawer.isOpen, onDismiss = drawer::close, kind = OverlayKind.LEADING, title = G4Strings.NAVIGATION, trigger = drawer.trigger) {
            panel(slidingPanel(drawer, width, rtl).overlayPanel())
        }
    }

    /**
     * The panel's place: the window's height, at most [max] wide, sliding in on the pack's `sheetEnter`
     * motion (no slide when motion is reduced); a drag toward the leading edge follows the finger and
     * past a third of the panel closes it.
     */
    @Composable
    private fun slidingPanel(drawer: ScaffoldDrawer, max: Dp, rtl: Boolean): Modifier {
        val reduced = reducedMotion()
        val motion = LocalOrchelTokens.current.motion.sheetEnter
        val shown = remember { Animatable(if (reduced) 1f else 0f) }
        LaunchedEffect(Unit) { if (!reduced) shown.animateTo(1f, motion.spec()) }
        var dragged by remember { mutableFloatStateOf(0f) }
        var width by remember { mutableFloatStateOf(0f) }
        val inward = if (rtl) -1f else 1f
        val drag = rememberDraggableState { delta -> dragged = (dragged + delta * inward).coerceAtMost(0f) }
        return Modifier
            .fillMaxHeight()
            .widthIn(max = max)
            .fillMaxWidth()
            .onSizeChanged { width = it.width.toFloat() }
            .graphicsLayer {
                translationX = ((1f - shown.value) * -size.width + dragged) * inward
            }
            .draggable(drag, Orientation.Horizontal, onDragStopped = {
                if (-dragged > width / 3f) drawer.close()
                dragged = 0f
            })
    }

    /** One destination: a 48 dp row of icon, label and dot, on the `selected` fill when it is the selected one. */
    @Composable
    private fun Item(model: NavigationDrawerModel, entry: com.orchel.catalog.g4.DrawerEntry) {
        val selected = model.selected == entry.index
        val recipe = recipe("NavigationDrawer", states = setOf(if (selected) "selected" else "unselected"))
        val style = recipe.part("items")
        val focused = recipe.with("focused").part("items")
        val dot = recipe.part("itemsBadge")
        val interactions = remember { MutableInteractionSource() }
        Row(
            Modifier
                .fillMaxWidth()
                .focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing, shape = style.shape, offset = -focused.focusRingWidth)
                .heightIn(min = style.minHeight)
                .clip(style.shape)
                .drawerItem(model, entry, recipe.indication("items"), interactions)
                .reportLooks { listOf(style.surfaceLook("items", inset = true).with(style.textLook("items"))) }
                .background(style.background.takeOrElse { Color.Transparent }, style.shape)
                .padding(horizontal = style.paddingX),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(style.gap),
        ) {
            entry.icon?.let { OrchelG4Icon(it, style.content, style.iconSize, filled = selected) }
            OrchelG4Text(entry.label, style.type, style.content, Modifier.weight(1f), maxLines = 1)
            if (entry.badge) Box(Modifier.size(dot.width, dot.height).partSurface(dot).reportLooks { listOf(dot.surfaceLook("itemsBadge")) })
        }
    }
}

/** The `orchel` Scaffold's drawer: its open state the scaffold's own, and the menu button as the trigger focus returns to. */
@Stable
internal class OrchelScaffoldDrawer(override val trigger: OverlayTrigger) : ScaffoldDrawer {
    override var isOpen: Boolean by mutableStateOf(false)
        private set

    override fun open() {
        isOpen = true
    }

    override fun close() {
        isOpen = false
    }
}
