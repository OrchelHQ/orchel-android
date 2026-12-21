package com.orchel.catalog.material.g4

import com.orchel.catalog.g1.Ungutter
import com.orchel.catalog.g1.LocalBled
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.size
import com.orchel.catalog.heightWithFloor
import com.orchel.catalog.icons.catalogIcon
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orchel.catalog.g4.ChildById
import com.orchel.catalog.g4.TabsComponent
import com.orchel.catalog.g4.TabsModel
import com.orchel.catalog.recipe
import androidx.compose.material3.LocalTextStyle

/**
 * [com.orchel.catalog.Material3Pack]'s `Tabs` (parts `tabList`, `tabs`, `panel`): Material's
 * `PrimaryTabRow`, or `PrimaryScrollableTabRow` when `scrollable` or at large font scales (the
 * contract's text-scale overflow is scroll), of Material `Tab`s (role tab, selected), each tab its
 * position in the row, its `icon` above its title and its `badge` Material's dot `Badge` (on the icon,
 * or the title without one), read with its name as "new"; then only the selected tab's panel.
 */
internal object MaterialTabs : TabsComponent() {
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun A2uiComponentScope.DrawTabs(model: TabsModel, modifier: Modifier) {
        // The size (core-components) reads `tabs<Size>` from the material3 recipe: its label type over Material's tab style.
        val step = model.size.detail
        val on = recipe("Tabs", states = setOf("selected")).part("tabs", step)
        val off = recipe("Tabs", states = setOf("unselected")).part("tabs", step)
        val dot = recipe("Tabs").part("tabsBadge")
        val glyphs = recipe("Tabs").part("tabsIcon")
        val scroll = model.scrollable || LocalDensity.current.fontScale >= LARGE_TEXT
        val selected = model.selection.index
        val count = model.tabs.size
        val row = Modifier.fillMaxWidth().semantics { collectionInfo = CollectionInfo(1, count) }
        val tabs: @Composable () -> Unit = {
            model.tabs.forEachIndexed { i, tab ->
                Tab(
                    selected = i == selected,
                    onClick = { model.selection.select(i) },
                    // The tab's name is its title, with "new" when it carries a badge (TabsContract).
                    modifier = Modifier.semantics { collectionItemInfo = CollectionItemInfo(0, 1, i, 1); if (tab.badge) contentDescription = model.name(i) }.heightIn(min = off.heightWithFloor),
                    text = {
                        val label = @Composable { Text(tab.title, maxLines = if (scroll) 1 else 2, overflow = TextOverflow.Ellipsis, softWrap = !scroll, style = LocalTextStyle.current.merge(off.type)) }
                        // catalog-range: with no icon, the badge's dot sits on the title.
                        if (tab.badge && tab.icon == null) BadgedBox(badge = { Badge(containerColor = dot.background) }) { label() } else label()
                    },
                    // catalog-range: the icon above the title (Material's icon-and-label tab), the badge's dot on it.
                    icon = tab.icon?.let { name ->
                        catalogIcon(name, filled = i == selected)?.let { vector ->
                            {
                                val glyph = @Composable { Icon(vector, contentDescription = null, Modifier.size(glyphs.iconSize)) }
                                if (tab.badge) BadgedBox(badge = { Badge(containerColor = dot.background) }) { glyph() } else glyph()
                            }
                        }
                    },
                    selectedContentColor = on.content,
                    unselectedContentColor = off.content,
                )
            }
        }
        Column(modifier.fillMaxWidth()) {
            if (scroll) PrimaryScrollableTabRow(selectedTabIndex = selected, modifier = row, edgePadding = LocalBled.current, tabs = tabs) // layout: tabs bleed and scroll under the edge, the first on the gutter (design-foundations)
            else PrimaryTabRow(selectedTabIndex = selected, modifier = row, tabs = tabs)
            // The panel is content again: back on the gutter.
            Ungutter { inset -> Box(Modifier.fillMaxWidth().padding(top = recipe("Tabs").part("panel").paddingY).then(inset)) { ChildById(model.tabs[selected].panel) } }
        }
    }

    /** From this font scale a fixed row scrolls instead, so no tab title is cut. */
    private const val LARGE_TEXT = 1.5f
}
