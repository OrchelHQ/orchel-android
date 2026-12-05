package com.orchel.catalog.material.g4

import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationItemIconPosition
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailItemDefaults
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.orchel.catalog.g1.LocalNavigationInset
import com.orchel.catalog.g4.NavigationBarComponent
import com.orchel.catalog.g4.NavigationBarModel
import com.orchel.catalog.icons.OrchelIcons
import com.orchel.catalog.recipe
import com.orchel.catalog.g4.NavigationItem
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Badge

/**
 * [com.orchel.catalog.Material3Pack]'s `NavigationBar` (parts `container`, `items`): Material's
 * `NavigationBar` with no window insets (it sits in a surface) of `NavigationBarItem`s (role tab,
 * selected, each its position in the bar, at least 48 dp), the icon filled while selected and the
 * label always shown.
 */
internal object MaterialNavigationBar : NavigationBarComponent() {
    @Composable
    override fun A2uiComponentScope.DrawNavigationBar(model: NavigationBarModel, modifier: Modifier) {
        val count = model.items.size
        val unselected = recipe("NavigationBar", states = setOf("unselected"))
        NavigationBar(
            modifier = modifier.fillMaxWidth().semantics { collectionInfo = CollectionInfo(1, count) },
            windowInsets = WindowInsets(0.dp, 0.dp, 0.dp, LocalNavigationInset.current), // layout: in a surface; as a Scaffold's navigation, clear of the bars
        ) {
            model.items.forEachIndexed { i, item ->
                val selected = i == model.selection.index
                NavigationBarItem(
                    selected = selected,
                    onClick = { model.choose(i) },
                    icon = { BadgedIcon(item, selected) },
                    label = { Text(item.label, textAlign = TextAlign.Center) },
                    alwaysShowLabel = true,
                    modifier = Modifier.semantics { collectionItemInfo = CollectionItemInfo(0, 1, i, 1) },
                    colors = NavigationBarItemDefaults.colors(unselectedIconColor = unselected.part("itemsPill").content, unselectedTextColor = unselected.part("items").content),
                )
            }
        }
    }

    /**
     * Material's `NavigationRail` (window-size), no window insets, of `NavigationRailItem`s: the same
     * destinations stacked from the top, icon filled while selected, the label always shown, each its
     * position in the column. Material's rail spec sets its 80 dp width, item sizes and indicator.
     */
    @Composable
    override fun A2uiComponentScope.DrawNavigationRail(model: NavigationBarModel, modifier: Modifier) {
        val count = model.items.size
        val unselected = recipe("NavigationBar", states = setOf("unselected"))
        NavigationRail(
            modifier = modifier.semantics { collectionInfo = CollectionInfo(count, 1) },
            windowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp), // layout: the rail sits in a surface, not at the window's edge
        ) {
            model.items.forEachIndexed { i, item ->
                val selected = i == model.selection.index
                NavigationRailItem(
                    selected = selected,
                    onClick = { model.choose(i) },
                    icon = { BadgedIcon(item, selected) },
                    label = { Text(item.label, textAlign = TextAlign.Center) },
                    alwaysShowLabel = true,
                    modifier = Modifier.semantics { collectionItemInfo = CollectionItemInfo(i, 1, 0, 1) },
                    colors = NavigationRailItemDefaults.colors(unselectedIconColor = unselected.part("itemsPill").content, unselectedTextColor = unselected.part("items").content),
                )
            }
        }
    }

    /**
     * Material 3 Expressive's expanded rail (canonical-layouts): `WideNavigationRail`, held expanded,
     * no window insets, of `WideNavigationRailItem`s with the icon at the start and the label beside
     * it, each its position in the column. Material's expressive spec sets the item and indicator
     * sizes; the width is the Scaffold's.
     */
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    override fun A2uiComponentScope.DrawWideNavigationRail(model: NavigationBarModel, modifier: Modifier) {
        val count = model.items.size
        val unselected = recipe("NavigationBar", states = setOf("unselected"))
        WideNavigationRail(
            modifier = modifier.semantics { collectionInfo = CollectionInfo(count, 1) },
            state = rememberWideNavigationRailState(WideNavigationRailValue.Expanded),
            windowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp), // layout: the rail sits in a surface, not at the window's edge
        ) {
            model.items.forEachIndexed { i, item ->
                val selected = i == model.selection.index
                WideNavigationRailItem(
                    selected = selected,
                    onClick = { model.choose(i) },
                    icon = { BadgedIcon(item, selected) },
                    label = { Text(item.label) },
                    railExpanded = true,
                    iconPosition = NavigationItemIconPosition.Start,
                    modifier = Modifier.semantics { collectionItemInfo = CollectionItemInfo(i, 1, 0, 1) },
                    colors = WideNavigationRailItemDefaults.colors(unselectedIconColor = unselected.part("itemsPill").content, unselectedTextColor = unselected.part("items").content),
                )
            }
        }
    }
}

/**
 * A destination's icon (filled while selected) and, when the item has a `badge` (core-components),
 * Material's own dot `Badge` on it in `BadgedBox`, in the recipe's `itemsBadge` colour.
 */
@Composable
private fun BadgedIcon(item: NavigationItem, selected: Boolean) {
    val glyph = @Composable { OrchelIcons.get(item.icon, filled = selected)?.let { Icon(it, contentDescription = null) }; Unit }
    if (!item.badge) return glyph()
    BadgedBox(badge = { Badge(containerColor = recipe("NavigationBar").part("itemsBadge").background) }) { glyph() }
}
