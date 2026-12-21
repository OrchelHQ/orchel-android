package com.orchel.catalog.orchel.g3

import com.orchel.catalog.overlay.overlayPanel
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.reportLooks
import com.orchel.catalog.overlay.OpensWhenDrawnOpen
import com.orchel.catalog.icons.iconRole
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.g3.G3Properties
import com.orchel.catalog.g3.TriggerChild
import com.orchel.catalog.g3.menuContract
import com.orchel.catalog.g3.menuRowSemantics
import com.orchel.catalog.g3.menuRows
import com.orchel.catalog.overlay.Overlay
import com.orchel.catalog.overlay.OverlayKind
import com.orchel.catalog.overlay.rememberOverlayTrigger
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Menu` (parts `trigger`, `container`, `items`): opened by its
 * trigger's action (which announces expanded or collapsed), an anchored, bordered list drawn by the
 * overlay host. Each item is an `UnstyledButton` of at least the interaction size with its icon and
 * label, a destructive one in `itemsDestructive`, its position given as n of m; activating it closes
 * the menu and dispatches its action exactly as a Button's is. catalog-range: an item with `selected`
 * has a check place, the mark shown while on and the row in `itemsSelected`; a disabled one is dimmed
 * by `itemsDisabled` and inert. With `openOn: longPress` it is a context menu: a long press on the
 * trigger opens it, a tap runs the trigger's own action, and the trigger carries a "Show menu" action. Back, Escape and a tap outside close
 * it, and focus returns to the trigger. On Compose foundation.
 */
internal object OrchelMenu : A2uiComponent {
    override val name = "Menu"
    override val description = "A list of actions anchored to its trigger."
    override val properties = G3Properties.menu

    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val triggerId = properties.get(G3Properties.trigger) ?: return
        val entries = com.orchel.catalog.g3.shownItems(properties.get(G3Properties.menuItems).orEmpty())
        var open by rememberSaveable { mutableStateOf(false) }
        OpensWhenDrawnOpen { open = true }
        val trigger = rememberOverlayTrigger()
        val contract = menuContract(properties, entries)
        val rows = menuRows(contract, entries) { open = false }
        if (contract.tapOpens) {
            TriggerChild(triggerId, trigger, onActivate = { open = true }, expanded = open, onCollapse = { open = false }, modifier = modifier)
        } else {
            // A context menu: a tap does what the trigger does; a long press opens the menu.
            TriggerChild(triggerId, trigger, onActivate = {}, onLongPress = { open = true }, modifier = modifier)
        }

        Overlay(open, onDismiss = { open = false }, kind = OverlayKind.ANCHORED, trigger = trigger) {
            val recipe = recipe("Menu", null, setOf("open", "expanded"))
            val container = recipe.part("container")
            Column(
                Modifier
                    .padding(vertical = recipe.part("containerOuter").paddingY)
                    .width(IntrinsicSize.Max)
                    .widthIn(min = container.minWidth, max = container.width)
                    .partPanel(container)
                    .overlayPanel()
                    .reportLooks { listOf(container.surfaceLook("container", inset = true)) }
                    .padding(vertical = container.paddingY)
                    .semantics { collectionInfo = CollectionInfo(rowCount = rows.size, columnCount = 1) },
            ) {
                rows.forEachIndexed { index, row ->
                    val item = recipe.part("items", *row.details)
                    OrchelTarget(
                        recipe,
                        "items",
                        onClick = row.press,
                        enabled = row.enabled,
                        details = row.details,
                        modifier = Modifier
                            .fillMaxWidth()
                            .targetLooks(item, "items", glyph = row.icon)
                            .alpha(if (row.enabled) 1f else item.opacity ?: 1f)
                            .semantics {
                                collectionItemInfo = CollectionItemInfo(index, 1, 0, 1)
                                menuRowSemantics(row)
                            },
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(item.gap)) {
                            row.icon?.let { OrchelIcon(it, item) }
                            OrchelText(row.label, item, Modifier.weight(1f))
                            // A check place only when the item has `selected`; the mark shows while it is on.
                            if (row.selected != null) OrchelIcon(iconRole("check"), item, Modifier.alpha(if (row.selected) 1f else 0f))
                        }
                    }
                }
            }
        }
    }
}
