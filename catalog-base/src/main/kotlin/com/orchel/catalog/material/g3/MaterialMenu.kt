package com.orchel.catalog.material.g3

import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import com.orchel.catalog.material.materialTextLook
import com.orchel.catalog.material.materialPanelLook
import com.orchel.catalog.ref
import com.orchel.catalog.with
import com.orchel.catalog.PartLook
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.glyphLook
import com.orchel.catalog.textLook
import com.orchel.catalog.reportLooks
import com.orchel.catalog.overlay.overlayPanel
import com.orchel.catalog.overlay.OpensWhenDrawnOpen
import com.orchel.catalog.icons.iconRole
import androidx.compose.ui.graphics.takeOrElse
import androidx.a2ui.compose.runtime.A2uiComponentModel
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.runtime.A2uiComponentState
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.boundButtonAction
import com.orchel.catalog.g2.ButtonComponent
import com.orchel.catalog.g2.ButtonVariant
import com.orchel.catalog.g2.childText
import com.orchel.catalog.g3.G3Properties
import com.orchel.catalog.g3.MenuRow
import com.orchel.catalog.g3.TriggerChild
import com.orchel.catalog.g3.menuContract
import com.orchel.catalog.g3.menuRowSemantics
import com.orchel.catalog.g3.menuRows
import com.orchel.catalog.overlay.Overlay
import com.orchel.catalog.overlay.OverlayKind
import com.orchel.catalog.overlay.rememberOverlayTrigger
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `Menu` (parts `trigger`, `container`, `items`): opened by its
 * trigger's action (which announces expanded or collapsed), Material's menu surface and
 * `DropdownMenuItem`s (48 dp high) drawn by the overlay host's anchored layer instead of
 * `DropdownMenu`'s own popup, so focus moves in and back as for every overlay. A destructive item is
 * in `itemsDestructive`; each item's position is given as n of m; activating it closes the menu and
 * dispatches its action exactly as a Button's is. catalog-range: an item with `selected` has a
 * trailing check place, the mark shown while on and the row in `itemsSelected`; a disabled one is
 * dimmed by `itemsDisabled` and inert. With `openOn: longPress` it is a context menu: a long press on
 * the trigger opens it, a tap runs the trigger's own action, and the trigger carries a "Show menu"
 * action. A tap-opened Menu whose trigger is a Button with `variant: fab` is Material 3 Expressive's
 * FAB menu: `ToggleFloatingActionButton` (the Button's icon, turning to a close mark) and
 * `FloatingActionButtonMenuItem`s above it, in place.
 */
internal object MaterialMenu : A2uiComponent {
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

        val fab = (observeA2uiComponentState(triggerId) as? A2uiComponentState.Success)?.component
            ?.takeIf { contract.tapOpens && it.type == "Button" && ButtonVariant.of(it.properties.get(ButtonComponent.VARIANT)) == ButtonVariant.FAB }
        if (fab != null) {
            FabMenu(fab, rows, open, { open = it }, modifier)
            return
        }

        if (contract.tapOpens) {
            TriggerChild(triggerId, trigger, onActivate = { open = true }, expanded = open, onCollapse = { open = false }, modifier = modifier)
        } else {
            // A context menu: a tap does what the trigger does; a long press opens the menu.
            TriggerChild(triggerId, trigger, onActivate = {}, onLongPress = { open = true }, modifier = modifier)
        }

        Overlay(open, onDismiss = { open = false }, kind = OverlayKind.ANCHORED, trigger = trigger) {
            val recipe = recipe("Menu", null, setOf("open", "expanded"))
            val container = recipe.part("container")
            Surface(
                Modifier.padding(vertical = recipe.part("containerOuter").paddingY).overlayPanel().reportLooks {
                    val fill = container.background.takeOrElse { MenuDefaults.containerColor }
                    listOf(
                        materialPanelLook(
                            "container", container, MenuDefaults.shape,
                            fill = fill, fillSource = container.ref("background") ?: "platform.material.surfaceContainer",
                            elevation = container.elevationLevel, elevationSource = container.ref("elevation") ?: "platform.material.elevationLevel2",
                            padding = listOf(container.paddingY, 0.dp, container.paddingY, 0.dp), // layout: a report of no side inset, not a style
                            paddings = container.ref("paddingY")?.let { mapOf("padding.y" to it) }.orEmpty(),
                        ),
                    )
                },
                shape = MenuDefaults.shape,
                // A fill material3 leaves to Material (its `fixed` list) is Material's own, surfaceContainer (renderer-parity).
                color = container.background.takeOrElse { MenuDefaults.containerColor },
                shadowElevation = container.elevationLevel,
            ) {
                Column(
                    Modifier
                        .width(IntrinsicSize.Max)
                        .widthIn(min = container.minWidth, max = container.width)
                        .padding(vertical = container.paddingY)
                        .semantics { collectionInfo = CollectionInfo(rowCount = rows.size, columnCount = 1) },
                ) {
                    rows.forEachIndexed { index, row ->
                        val item = recipe.part("items", *row.details)
                        val dimmed = item.content.copy(alpha = item.content.alpha * (item.opacity ?: 1f))
                        DropdownMenuItem(
                            text = { Text(row.label) },
                            onClick = row.press,
                            enabled = row.enabled,
                            modifier = Modifier.fillMaxWidth().semantics {
                                collectionItemInfo = CollectionItemInfo(index, 1, 0, 1)
                                menuRowSemantics(row)
                            }.reportLooks {
                                // Material's item: labelLarge in the recipe's ink.
                                listOf(item.materialTextLook("items", MaterialTheme.typography.labelLarge, "platform.material.labelLarge").with(item.glyphLook("items", row.icon)))
                            },
                            leadingIcon = row.icon?.let { icon -> { CatalogIcon(icon) } },
                            // A check place only when the item has `selected`; the mark shows while it is on.
                            trailingIcon = row.selected?.let { on -> { CatalogIcon(iconRole("check"), modifier = Modifier.alpha(if (on) 1f else 0f)) } },
                            colors = if (row.destructive || row.selected == true || !row.enabled) {
                                MenuDefaults.itemColors(
                                    textColor = item.content, leadingIconColor = item.content, trailingIconColor = item.content,
                                    disabledTextColor = dimmed, disabledLeadingIconColor = dimmed, disabledTrailingIconColor = dimmed,
                                )
                            } else {
                                MenuDefaults.itemColors(textColor = item.content)
                            },
                        )
                    }
                }
            }
        }
    }

    /**
     * Material's FAB menu for a fab trigger: the toggle takes the trigger Button's icon and name and,
     * opening, dispatches the Button's own action as its press would; the items rise above it.
     */
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    private fun FabMenu(fab: A2uiComponentModel, rows: List<MenuRow>, open: Boolean, setOpen: (Boolean) -> Unit, modifier: Modifier) {
        val icon = fab.properties.get(ButtonComponent.ICON) ?: iconRole("add")
        val name = fab.properties.get(ButtonComponent.CHILD)?.let { childText(fab.scope.observeA2uiComponentState(it)) }
        val action = with(fab.scope) { boundButtonAction(fab.properties) }
        val currentAction by rememberUpdatedState(action)
        val recipe = recipe("Menu", null, setOf("open", "expanded"))
        FloatingActionButtonMenu(
            expanded = open,
            button = {
                ToggleFloatingActionButton(
                    checked = open,
                    onCheckedChange = { opening ->
                        if (opening) currentAction?.let(fab.scope::dispatchAction)
                        setOpen(opening)
                    },
                    modifier = Modifier.semantics {
                        if (name != null) contentDescription = name
                        if (open) collapse { setOpen(false); true } else expand { setOpen(true); true }
                    },
                ) {
                    val progress = checkedProgress
                    CatalogIcon(if (progress > 0.5f) iconRole("close") else icon, modifier = Modifier.animateIcon({ progress }))
                }
            },
            modifier = modifier,
            horizontalAlignment = Alignment.End,
        ) {
            rows.forEachIndexed { index, row ->
                val item = recipe.part("items", *row.details)
                FloatingActionButtonMenuItem(
                    onClick = row.press,
                    text = {
                        Row(horizontalArrangement = Arrangement.spacedBy(item.gap), verticalAlignment = Alignment.CenterVertically) {
                            Text(row.label)
                            if (row.selected == true) CatalogIcon(iconRole("check"))
                        }
                    },
                    icon = { row.icon?.let { CatalogIcon(it) } },
                    modifier = Modifier
                        .alpha(if (row.enabled) 1f else item.opacity ?: 1f)
                        .semantics {
                            collectionItemInfo = CollectionItemInfo(index, 1, 0, 1)
                            menuRowSemantics(row)
                        },
                )
            }
        }
    }
}
