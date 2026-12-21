package com.orchel.catalog.orchel.g4

import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.orchel.catalog.orchel.g2.insetWhenTaller
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.g1.LocalNavigationInset
import com.orchel.catalog.g4.NavigationBarComponent
import com.orchel.catalog.g4.NavigationItem
import com.orchel.catalog.g4.NavigationBarModel
import com.orchel.catalog.orchel.packShadow
import com.orchel.catalog.partSurface
import com.orchel.catalog.recipe
import com.orchel.catalog.PartLook
import com.orchel.catalog.reportLooks
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.textLook
import com.orchel.catalog.with
import com.orchel.catalog.unstyled.focusRing

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `NavigationBar` (parts `container`, `containerOuter`,
 * `items`, `itemsPill`, `itemsBadge`) on Compose foundation: a floating capsule (the design brief,
 * section 5 rule 4, core-components) `containerOuter`'s inset from both sides and above the bottom
 * safe area, in the container's fill, edge, shape and shadow; a selectable group of items that each
 * share the width, role tab, selected, their position in the bar, icon (filled while selected) over
 * the label, the selected one on its pill (`items` selected), a badge dot at the icon's corner; a
 * focus ring and a pressed overlay. As a `Scaffold`'s navigation at medium width, the same items in
 * a rail (window-size); at expanded, in the expanded rail with each label beside its icon
 * (canonical-layouts).
 */
internal object OrchelNavigationBar : NavigationBarComponent() {
    @Composable
    override fun A2uiComponentScope.DrawNavigationBar(model: NavigationBarModel, modifier: Modifier) {
        val count = model.items.size
        val recipe = recipe("NavigationBar")
        val container = recipe.part("container")
        val outer = recipe.part("containerOuter")
        Box(modifier.fillMaxWidth().padding(bottom = LocalNavigationInset.current).padding(horizontal = outer.paddingX)) {
            Row(
                Modifier.fillMaxWidth()
                    .heightIn(min = container.height)
                    .height(IntrinsicSize.Min)
                    // A bar with no side inset is docked to the bottom edge: its elevation falls upward, on what scrolls under it.
                    .packShadow(container.elevation, container.shape, upward = outer.paddingX.value == 0f)
                    .partSurface(container)
                    .reportLooks { listOf(container.surfaceLook("container", inset = true)) }
                    .padding(horizontal = container.paddingX, vertical = container.paddingY)
                    .selectableGroup().semantics { collectionInfo = CollectionInfo(1, count) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                model.items.forEachIndexed { i, item ->
                    Item(model, i, item, Modifier.weight(1f).fillMaxHeight().semantics { collectionItemInfo = CollectionItemInfo(0, 1, i, 1) })
                }
            }
        }
    }

    /**
     * The rail (window-size): the bar's items and parts stacked from the top of a column in the
     * container's colour, each the rail's width; Orchel's own neutral rail, no Material.
     */
    @Composable
    override fun A2uiComponentScope.DrawNavigationRail(model: NavigationBarModel, modifier: Modifier) {
        val count = model.items.size
        val container = recipe("NavigationBar").part("container")
        Column(
            modifier.background(container.background).selectableGroup().semantics { collectionInfo = CollectionInfo(count, 1) }
                .padding(vertical = LocalOrchelTokens.current.space.space150),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(LocalOrchelTokens.current.space.space050),
        ) {
            model.items.forEachIndexed { i, item ->
                Item(model, i, item, Modifier.fillMaxWidth().semantics { collectionItemInfo = CollectionItemInfo(i, 1, 0, 1) })
            }
        }
    }

    /**
     * The expanded rail (canonical-layouts): the rail's column with each destination a row, its icon
     * on the pill at the start and its label beside it, the selected one's pill drawn across the row;
     * Orchel's own neutral expanded rail, no Material.
     */
    @Composable
    override fun A2uiComponentScope.DrawWideNavigationRail(model: NavigationBarModel, modifier: Modifier) {
        val count = model.items.size
        val container = recipe("NavigationBar").part("container")
        val tokens = LocalOrchelTokens.current
        Column(
            modifier.background(container.background).selectableGroup().semantics { collectionInfo = CollectionInfo(count, 1) }
                .padding(horizontal = tokens.space.space150, vertical = tokens.space.space150), // layout: the rail's inset, as the collapsed rail's
            verticalArrangement = Arrangement.spacedBy(tokens.space.space050), // layout: the rail's item gap, as the collapsed rail's
        ) {
            model.items.forEachIndexed { i, item ->
                WideItem(model, i, item, Modifier.fillMaxWidth().semantics { collectionItemInfo = CollectionItemInfo(i, 1, 0, 1) })
            }
        }
    }

    /** One destination of the expanded rail: icon and label in one row, on its pill when selected, selectable as a tab. */
    @Composable
    private fun WideItem(model: NavigationBarModel, i: Int, item: NavigationItem, modifier: Modifier) {
        val selected = i == model.selection.index
        val recipe = recipe("NavigationBar", states = setOf(if (selected) "selected" else "unselected"))
        val style = recipe.part("items")
        val pill = recipe.part("itemsPill")
        val focused = recipe.with("focused").part("items")
        val interactions = remember { MutableInteractionSource() }
        Row(
            modifier
                .heightIn(min = style.minHeight)
                .clip(pill.shape)
                .focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing, shape = pill.shape, offset = -focused.focusRingWidth)
                .selectable(
                    selected = selected,
                    onClick = { model.choose(i) },
                    role = Role.Tab,
                    interactionSource = interactions,
                    indication = recipe.indication("items"),
                )
                // The pill's own fill (none in the shipped packs), then the selected destination's: the item's own
                // fill (`items` selected), across the row.
                .background(pill.background.takeOrElse { Color.Transparent }, pill.shape)
                .background(style.background.takeOrElse { Color.Transparent }, style.shape)
                .padding(horizontal = pill.paddingX, vertical = pill.paddingY),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LocalOrchelTokens.current.space.space100),
        ) {
            OrchelG4Icon(item.icon, pill.content, pill.iconSize, filled = selected)
            OrchelG4Text(item.label, style.type, style.content)
        }
    }

    /** One destination: its icon over its label, on the item's pill when selected, selectable as a tab. */
    @Composable
    private fun Item(model: NavigationBarModel, i: Int, item: NavigationItem, modifier: Modifier) {
        val selected = i == model.selection.index
        val recipe = recipe("NavigationBar", states = setOf(if (selected) "selected" else "unselected"))
        val bar = recipe.part("container")
        val inner = bar.height - bar.paddingY * 2
        val style = recipe.part("items")
        val pill = recipe.part("itemsPill")
        val focused = recipe.with("focused").part("items")
        val interactions = remember { MutableInteractionSource() }
        Column(
            modifier
                .focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing, shape = style.shape, offset = -focused.focusRingWidth)
                .heightIn(min = style.minHeight)
                .clip(style.shape)
                .selectable(
                    selected = selected,
                    onClick = { model.choose(i) },
                    role = Role.Tab,
                    interactionSource = interactions,
                    indication = recipe.indication("items"),
                )
                .background(style.background.takeOrElse { Color.Transparent }, style.shape)
                .reportLooks { listOf(style.surfaceLook("items", shadowed = false).with(style.textLook("items")).with(PartLook("items", glyph = item.icon, source = mapOf("glyph" to "property")))) }
                // The bar is the recipe's height (62 in `orchel`): the item's `paddingY` gives way while its icon
                // and label fit inside it, and is kept once large text outgrows it.
                .insetWhenTaller(inner, style.paddingY),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(style.gap, Alignment.CenterVertically),
        ) {
            // The icon on the pill's own fill, inset by the padding the pill writes itself (an active indicator
            // behind the icon; no fill and no padding in the shipped packs). Not the item's `paddingY`, which
            // `itemsPill` inherits as a detail of `items` and the item has already applied.
            val pillX = if (recipe.writes("itemsPill", "paddingX")) pill.paddingX else 0.dp // layout: none unless the pill writes its own
            val pillY = if (recipe.writes("itemsPill", "paddingY")) pill.paddingY else 0.dp // layout: none unless the pill writes its own
            Box(
                Modifier.background(pill.background.takeOrElse { Color.Transparent }, pill.shape)
                    .padding(horizontal = pillX, vertical = pillY),
            ) {
                OrchelG4Icon(item.icon, pill.content, pill.iconSize, filled = selected)
                if (item.badge) {
                    val dot = recipe.part("itemsBadge")
                    Box(Modifier.align(Alignment.TopEnd).size(dot.width, dot.height).partSurface(dot))
                }
            }
            OrchelG4Text(
                item.label,
                style.type.copy(textAlign = TextAlign.Center),
                style.content,
            )
        }
    }
}
