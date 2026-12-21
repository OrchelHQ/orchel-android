package com.orchel.catalog.material.g4

import androidx.compose.material3.surfaceColorAtElevation
import com.orchel.catalog.material.materialTextLook
import com.orchel.catalog.material.materialPanelLook
import com.orchel.catalog.ref
import com.orchel.catalog.with
import com.orchel.catalog.PartLook
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.glyphLook
import com.orchel.catalog.textLook
import com.orchel.catalog.reportLooks
import com.orchel.catalog.overlay.LocalOverlayIdentity
import com.orchel.catalog.overlay.isDrawnOpen
import androidx.compose.material3.MaterialTheme
import com.orchel.catalog.material.g3.menuIconSize
import androidx.compose.ui.unit.takeOrElse
import androidx.compose.foundation.layout.size
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.orchel.catalog.g1.NoGutter
import com.orchel.catalog.g4.ChildById
import com.orchel.catalog.g4.NavigationDrawerComponent
import com.orchel.catalog.g4.NavigationDrawerModel
import com.orchel.catalog.g4.drawerItemSemantics
import com.orchel.catalog.g4.drawerItems
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.material.g1.MaterialScaffoldDrawer
import com.orchel.catalog.recipe
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.RippleConfiguration

/**
 * [com.orchel.catalog.Material3Pack]'s `NavigationDrawer` (parts `scrim`, `container`, `header`,
 * `headings`, `items`): Material 3's modal navigation drawer. Its Scaffold draws Material's
 * `ModalNavigationDrawer` (the scrim, the slide from the leading edge, the edge drag and the swipe);
 * this draws its `ModalDrawerSheet` on the scaffold's `DrawerState` (so back closes it, with Material's
 * predictive back), in the recipe's fill and width, rounded on its trailing corners: the `header`
 * component, then the items as Material's `NavigationDrawerItem`s (56 dp, the full pill marking the
 * selected one in the recipe's colours), each group's heading before it, a badged item ending in
 * Material's dot `Badge` in the recipe's `itemsBadge` colour.
 */
internal object MaterialNavigationDrawer : NavigationDrawerComponent() {
    @Composable
    override fun A2uiComponentScope.DrawDrawer(model: NavigationDrawerModel, modifier: Modifier) {
        val state = (model.drawer as? MaterialScaffoldDrawer)?.state ?: return
        val recipe = recipe("NavigationDrawer")
        val container = recipe.part("container")
        val header = recipe.part("header")
        val headings = recipe.part("headings")
        val badge = recipe.part("itemsBadge")
        val on = recipe("NavigationDrawer", states = setOf("selected")).part("items")
        val off = recipe("NavigationDrawer", states = setOf("unselected")).part("items")
        // Rounded on its trailing corners only: it meets the window's leading edge.
        val shape = RoundedCornerShape(topStart = ZeroCornerSize, bottomStart = ZeroCornerSize, topEnd = container.corner, bottomEnd = container.corner)
        val scope = this
        ModalDrawerSheet(
            drawerState = state,
            // Drawn open (render-open), the sheet is named as the component, as the overlay host names an `orchel` drawer's panel.
            modifier = modifier.then(if (isDrawnOpen) LocalOverlayIdentity.current else Modifier).width(container.width).reportLooks {
                // Material's drawer sheet casts no shadow: its tonal elevation tints a surface-coloured fill
                // (surfaceColorAtElevation), so the drawn fill is the tinted one, named as Material's surface at that level.
                val scheme = MaterialTheme.colorScheme
                val level = container.elevationLevel
                val tinted = container.background == scheme.surface && level.value > 0f
                val fill = if (tinted) scheme.surfaceColorAtElevation(level) else container.background
                val fillSource = if (tinted) "platform.material.surfaceAtElevation${level.value.toInt()}dp" else container.ref("background")
                listOf(container.surfaceLook("container", fill = fill, fillSource = fillSource, inset = true, shadowed = false))
            },
            drawerShape = shape,
            drawerContainerColor = container.background,
            drawerTonalElevation = container.elevationLevel,
        ) {
            NoGutter {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = container.paddingX, vertical = container.paddingY)) {
                    model.header?.let { id ->
                        Box(Modifier.fillMaxWidth().padding(horizontal = header.paddingX, vertical = header.paddingY)) { scope.ChildById(id) }
                    }
                    Column(Modifier.drawerItems(model.count)) {
                        for (group in model.groups) {
                            group.heading?.let {
                                Text(
                                    it,
                                    Modifier.reportLooks { listOf(headings.textLook("headings")) }.padding(horizontal = headings.paddingX, vertical = headings.paddingY).semantics { heading() },
                                    color = headings.content,
                                    style = headings.type,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            for (entry in group.entries) {
                                val selected = model.selected == entry.index
                                // The item's pressed layer in the recipe's `overlay`: Material's ripple in that colour.
                                CompositionLocalProvider(LocalRippleConfiguration provides RippleConfiguration(color = off.overlay)) {
                                NavigationDrawerItem(
                                    // Material's drawer label is labelLarge (its tokens' LabelTextFont); NavigationDrawerItem leaves the style to the label.
                                    label = { Text(entry.label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    selected = selected,
                                    onClick = { model.press(entry.index) },
                                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding).drawerItemSemantics(model, entry).reportLooks {
                                        // Material's item in the recipe's colours and shape; its label in labelLarge.
                                        val style = if (selected) on else off
                                        listOf(
                                            off.surfaceLook("items", fill = style.background.takeOrElse { Color.Transparent }.takeIf { it.alpha > 0f }, fillSource = style.ref("background"), shadowed = false)
                                                .with(style.materialTextLook("items", MaterialTheme.typography.labelLarge, "platform.material.labelLarge"))
                                                .with(style.glyphLook("items", entry.icon)),
                                        )
                                    },
                                    icon = entry.icon?.let { name -> catalogIcon(name, filled = selected)?.let { vector -> { Icon(vector, contentDescription = null, Modifier.size(menuIconSize((if (selected) on else off).iconSize))) } } },
                                    badge = if (entry.badge) ({
                                        Badge(
                                            Modifier.reportLooks { listOf(badge.surfaceLook("itemsBadge", shadowed = false).with(PartLook("itemsBadge", radius = com.orchel.catalog.DrawnLooks.MATERIAL_CORNER_FULL, source = mapOf("radius" to "platform.material.cornerFull")))) },
                                            containerColor = badge.background,
                                        )
                                    }) else null,
                                    shape = off.shape,
                                    colors = NavigationDrawerItemDefaults.colors(
                                        selectedContainerColor = on.background,
                                        unselectedContainerColor = off.background.takeOrElse { Color.Transparent },
                                        selectedIconColor = on.content,
                                        unselectedIconColor = off.content,
                                        selectedTextColor = on.content,
                                        unselectedTextColor = off.content,
                                    ),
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
     * census-batch-7: a looked panel on Material's own sheet and drawer state (the scrim, the slide, the edge
     * drag, the swipe and predictive back stay Material's): the sheet itself draws nothing (no fill, no
     * tonal elevation, no shape, no insets), exactly as wide as the panel (at most [width], within the
     * window), and the look draws the panel inside it.
     */
    @Composable
    override fun A2uiComponentScope.DrawLookedDrawer(model: NavigationDrawerModel, modifier: Modifier, width: androidx.compose.ui.unit.Dp, panel: @Composable (Modifier) -> Unit) {
        val state = (model.drawer as? MaterialScaffoldDrawer)?.state ?: return
        ModalDrawerSheet(
            drawerState = state,
            modifier = modifier.then(if (isDrawnOpen) LocalOverlayIdentity.current else Modifier).widthIn(max = width).fillMaxWidth(),
            drawerShape = androidx.compose.ui.graphics.RectangleShape,
            drawerContainerColor = Color.Transparent,
            drawerTonalElevation = 0.dp, // layout: the sheet draws nothing of its own, the look draws the panel
            windowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        ) { panel(Modifier.fillMaxWidth()) }
    }
}
