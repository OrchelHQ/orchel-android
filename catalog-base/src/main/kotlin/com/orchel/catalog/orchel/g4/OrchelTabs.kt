package com.orchel.catalog.orchel.g4

import com.orchel.catalog.g1.lineHeightDp
import androidx.compose.ui.unit.dp
import com.orchel.catalog.g1.Ungutter
import com.orchel.catalog.g1.LocalBled
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.size
import com.orchel.catalog.heightWithFloor
import com.orchel.catalog.partSurface
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import com.orchel.catalog.g4.ChildById
import com.orchel.catalog.g4.TabsComponent
import com.orchel.catalog.g4.TabsModel
import com.orchel.catalog.recipe
import com.orchel.catalog.unstyled.focusRing
import com.orchel.catalog.unstyled.g4.TabList
import com.orchel.catalog.unstyled.g4.TabPanel
import com.orchel.catalog.unstyled.g4.UnstyledTabGroup
import com.orchel.catalog.unstyled.g4.Tab as UnstyledTabItem

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Tabs` (parts `tabList`, `tabs`, `panel`) on Compose
 * Unstyled's `UnstyledTabGroup` (copied): the tab list a selectable group with arrow and Home/End
 * keys, each tab role tab, selected, its position in the row, activated by tap or Enter (not on
 * focus); an underline and title mark the selected one; a tab's `icon` sits above its title and its
 * `badge` is the recipe's `tabsBadge` dot, read with its name as "new". The row shares the width when every title
 * fits its share on one line, and otherwise scrolls (as when `scrollable`), so no title is cut or
 * split. Only the selected panel is composed.
 */
internal object OrchelTabs : TabsComponent() {
    @Composable
    override fun A2uiComponentScope.DrawTabs(model: TabsModel, modifier: Modifier) {
        val recipe = recipe("Tabs")
        val rule = recipe.part("tabListRule")
        val dot = recipe.part("tabsBadge")
        val glyphs = recipe.part("tabsIcon")
        val count = model.tabs.size
        val keys = remember(count) { List(count) { it } }
        val selected = model.selection.index
        // Tabs bleed (design-foundations): the list and its rule span the width, the first label starts on the gutter.
        val bled = LocalBled.current
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        // The size (core-components) reads `tabs<Size>`: its label type, and its height where that is at least the touch floor.
        val step = model.size.detail
        val labelStyles = listOf("selected", "unselected").map { recipe("Tabs", states = setOf(it)).part("tabs", step) }
        BoxWithConstraints(modifier.fillMaxWidth()) {
        // The row shares the width only when every title fits its share on one line in either state; otherwise
        // (`scrollable`, large text, long titles) it scrolls and each tab is as wide as its title, never narrower.
        val share = (maxWidth - bled * 2) / count.coerceAtLeast(1)
        val fits = model.tabs.all { tab ->
            labelStyles.all { style ->
                val width = with(density) { measurer.measure(tab.title, style.type, maxLines = 1, softWrap = false).size.width.toDp() }
                width + style.paddingX * 2 <= share
            }
        }
        val scroll = model.scrollable || !fits
        UnstyledTabGroup(selectedTab = selected, onSelectedTabChange = { model.selection.select(it) }, tabs = keys, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) {
                TabList(Modifier.fillMaxWidth().semantics { collectionInfo = CollectionInfo(1, count) }) {
                    Row(
                        (if (scroll) Modifier.horizontalScroll(rememberScrollState()) else Modifier.fillMaxWidth())
                            .background(recipe.part("tabList").background)
                            .padding(horizontal = bled),
                    ) {
                        model.tabs.forEachIndexed { i, tab ->
                            val isSelected = i == selected
                            val item = recipe("Tabs", states = setOf(if (isSelected) "selected" else "unselected"))
                            val style = item.part("tabs", step)
                            val focused = item.with("focused").part("tabs", step)
                            // The size's `height`, never under the touch floor (`minHeight`).
                            val tall = style.heightWithFloor
                            val underline = item.part("tabsIndicator")
                            val interactions = remember { MutableInteractionSource() }
                            UnstyledTabItem(
                                key = i,
                                modifier = (if (scroll) Modifier else Modifier.weight(1f))
                                    // The tab's name is its title, with "new" when it carries a badge (TabsContract).
                                    .semantics { collectionItemInfo = CollectionItemInfo(0, 1, i, 1); if (tab.badge) contentDescription = model.name(i) }
                                    .focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing, offset = -focused.focusRingWidth)
                                    .heightIn(min = tall),
                                activateOnFocus = false,
                                indication = item.indication("tabs"),
                                interactionSource = interactions,
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    Modifier.fillMaxWidth().heightIn(min = tall).padding(horizontal = style.paddingX),
                                    contentAlignment = Alignment.BottomCenter,
                                ) {
                                    // The indicator is the label's width (brief, Tabs), at the tab's foot on the rule.
                                    Box(
                                        Modifier
                                            .drawBehind {
                                                if (isSelected) drawRect(underline.background, topLeft = Offset(0f, size.height - underline.height.toPx()), size = Size(size.width, underline.height.toPx()))
                                            }
                                            .padding(vertical = style.paddingY + (tall - style.type.lineHeightDp() - style.paddingY * 2).coerceAtLeast(0.dp) / 2), // layout: the gutter's arithmetic, no size of its own
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        // catalog-range: the icon above the title, the badge's dot on the icon (or beside the title without one).
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            tab.icon?.let { name ->
                                                Box {
                                                    OrchelG4Icon(name, style.content, glyphs.iconSize, filled = isSelected)
                                                    if (tab.badge) Box(Modifier.align(Alignment.TopEnd).size(dot.width, dot.height).partSurface(dot))
                                                }
                                            }
                                            Row(verticalAlignment = Alignment.Top) {
                                                OrchelG4Text(
                                                    tab.title,
                                                    style.type.copy(textAlign = TextAlign.Center),
                                                    style.content,
                                                    maxLines = 1,
                                                )
                                                if (tab.badge && tab.icon == null) Box(Modifier.size(dot.width, dot.height).partSurface(dot))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(rule.height).background(rule.background))
                // The panel is content again: back on the gutter.
                Ungutter { inset -> TabPanel(selected, Modifier.fillMaxWidth().padding(top = recipe.part("panel").paddingY).then(inset)) { ChildById(model.tabs[selected].panel) } }
            }
        }
        }
    }
}
