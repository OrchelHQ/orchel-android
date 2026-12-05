package com.orchel.catalog.material.g4

import com.orchel.catalog.material.g3.menuIconSize
import androidx.compose.ui.unit.takeOrElse
import androidx.compose.foundation.layout.size
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.orchel.catalog.icons.OrchelIcons
import com.orchel.catalog.material.g1.MaterialScaffoldDrawer
import com.orchel.catalog.recipe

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
            modifier = modifier.width(container.width),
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
                                    Modifier.padding(horizontal = headings.paddingX, vertical = headings.paddingY).semantics { heading() },
                                    color = headings.content,
                                    style = headings.type,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            for (entry in group.entries) {
                                val selected = model.selected == entry.index
                                NavigationDrawerItem(
                                    label = { Text(entry.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    selected = selected,
                                    onClick = { model.press(entry.index) },
                                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding).drawerItemSemantics(model, entry),
                                    icon = entry.icon?.let { name -> OrchelIcons.get(name, filled = selected)?.let { vector -> { Icon(vector, contentDescription = null, Modifier.size(menuIconSize((if (selected) on else off).iconSize))) } } },
                                    badge = if (entry.badge) ({ Badge(containerColor = badge.background) }) else null,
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
