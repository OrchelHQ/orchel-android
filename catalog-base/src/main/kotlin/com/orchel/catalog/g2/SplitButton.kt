package com.orchel.catalog.g2

import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.runtime.A2uiComponentState
import androidx.a2ui.compose.runtime.A2uiProperty
import androidx.a2ui.compose.runtime.observeA2uiComponentState
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.a2ui.compose.ui.catalog.A2uiBasicCatalogV1
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.selected
import com.orchel.catalog.boundButtonAction
import com.orchel.catalog.style.lookObject
import com.orchel.catalog.g3.G3Properties
import com.orchel.catalog.g3.boundItemAction
import com.orchel.catalog.overlay.OverlayTrigger
import com.orchel.catalog.overlay.rememberOverlayTrigger
import com.orchel.core.contract.MenuItemValues
import com.orchel.core.contract.Raise
import com.orchel.core.contract.SplitButtonContract
import kotlinx.serialization.json.JsonPrimitive

/*
 * `SplitButton` (catalog-range) in every pack: a primary action joined to a trailing part that opens a
 * menu of related actions ([SplitButtonContract]). What it does is here; each pack draws the two parts
 * and the menu from the recipe's `primary`, `trailing`, `menu` and `menu<State>` parts. No Material.
 */

/** `SplitButton.style`: how loud both parts are. [detail] names a part's detail (`primaryTonal`); `filled` is the base. */
enum class SplitStyle(val wire: String, val detail: String) {
    FILLED("filled", ""), TONAL("tonal", "Tonal"), OUTLINE("outline", "Outline"), ELEVATED("elevated", "Elevated");

    companion object {
        fun of(wire: String?): SplitStyle = entries.firstOrNull { it.wire == wire } ?: FILLED
    }
}

/**
 * One item of the menu as a pack draws it: its [label] and [icon]; [destructive]; [selected] for a check
 * mark (null for no check place); [enabled] false dims it and it raises nothing; [press] closes the menu
 * and raises its action (nothing when disabled).
 */
class SplitItem(val label: String, val icon: String?, val destructive: Boolean, val selected: Boolean?, val enabled: Boolean, val press: () -> Unit)

/**
 * A SplitButton as a pack draws it: the primary part's [label] child (drawn), [icon], [style] and
 * [size]; [enabled]; [onPrimary], which raises the main action; the trailing part's [open] state and
 * [toggle], which opens or closes the menu; [trigger], which the trailing part carries so the menu
 * anchors to it and focus returns to it; [items] and [close].
 */
class SplitButtonModel(
    val label: A2uiComponentState,
    val name: String?,
    val icon: String?,
    val style: SplitStyle,
    val size: ControlSize,
    val enabled: Boolean,
    val onPrimary: () -> Unit,
    val open: Boolean,
    val toggle: () -> Unit,
    val close: () -> Unit,
    val trigger: OverlayTrigger,
    val items: List<SplitItem>,
    /** census-batch-6: the SplitButton's `look`; each pack draws it ([com.orchel.catalog.style.LookSplitButton]) and opens its own menu. */
    val look: Map<*, *>? = null,
) {
    /** The details a primary or trailing part is read on after its own name: its size, then its style. */
    val details: Array<String> get() = arrayOf(size.detail, style.detail)

    /** The trailing part's semantics: named [SplitButtonContract.MORE_NAME], expanded or collapsed, its expand and collapse actions. */
    fun trailingSemantics(receiver: SemanticsPropertyReceiver) = with(receiver) {
        contentDescription = SplitButtonContract.MORE_NAME
        if (!enabled) disabled()
        else if (open) collapse { close(); true }
        else expand { toggle(); true }
    }

    /** An item's semantics beyond its button role: selected when it has a check mark that is on, disabled when it is. */
    fun itemSemantics(receiver: SemanticsPropertyReceiver, item: SplitItem) = with(receiver) {
        item.selected?.let { selected = it }
        if (!item.enabled) disabled()
    }
}

/**
 * Orchel's `SplitButton`: `child` (the main action's label), `action`, `items` (each a `MenuItem`, its
 * `selected` and `enabled` a literal or a bound boolean), `style`, `size`, `icon` and `enabled`. The
 * main action is bound as a Button's; an item's action is dispatched as a Menu item's.
 */
abstract class SplitButtonComponent : A2uiComponent {
    final override val name = "SplitButton"
    final override val description = "A main action joined to a part that opens a menu of related actions."
    final override val properties = listOf(CHILD, A2uiBasicCatalogV1.Button.ActionProperty, G3Properties.menuItems, STYLE, SIZE, ICON, ENABLED, G2Properties.weight)

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val child = properties.get(CHILD) ?: return
        val action = boundButtonAction(properties) ?: return
        val label = observeA2uiComponentState(child)
        val current by rememberUpdatedState(action)
        val scope = this
        val enabled = label is A2uiComponentState.Success && (takesInput(properties, ENABLED))
        var open by rememberSaveable { mutableStateOf(false) }
        // Drawn open (the ruler, the render worker): its menu open as a tap on the menu part opens it.
        com.orchel.catalog.overlay.OpensWhenDrawnOpen { if (enabled) open = true }
        val trigger = rememberOverlayTrigger()
        val entries = com.orchel.catalog.g3.shownItems(properties.get(G3Properties.menuItems).orEmpty())
        // Each item's `selected` and `enabled` read in this data context (a literal or a bound boolean), and its action bound as a Menu item's.
        val values = entries.map { item ->
            MenuItemValues(
                label = item.get(G3Properties.itemLabel).orEmpty(),
                action = JsonPrimitive(item.get(G3Properties.itemLabel).orEmpty()),
                icon = item.get(G3Properties.itemIcon),
                destructive = item.get(G3Properties.itemDestructive) == true,
                selected = if (item.contains(G3Properties.itemSelected)) item.bind(G3Properties.itemSelected) == true else null,
                // Absent, enabled; given, only true enables (as a Button's `enabled`).
                enabled = !item.contains(G3Properties.itemEnabled) || item.bind(G3Properties.itemEnabled) == true,
            )
        }
        val actions = entries.map { scope.boundItemAction(it) }
        val contract = SplitButtonContract(childText(label).orEmpty(), JsonPrimitive(name), values, enabled)
        val currentActions by rememberUpdatedState(actions)
        // Enabled is read from the latest contract when a press lands.
        val latest by rememberUpdatedState(contract)
        val model = SplitButtonModel(
            label = label,
            name = childText(label),
            icon = properties.get(ICON),
            style = SplitStyle.of(properties.get(STYLE)),
            size = ControlSize.of(properties.get(SIZE)) ?: ControlSize.MEDIUM,
            enabled = enabled,
            onPrimary = { if (latest.pressPrimary().isNotEmpty()) scope.dispatchAction(current) },
            open = open && enabled,
            toggle = { open = latest.trailingOpens() && !open },
            close = { open = false },
            trigger = trigger,
            items = values.mapIndexed { index, item ->
                SplitItem(item.label, item.icon, item.destructive, item.selected, item.enabled) {
                    val raises = latest.pressItem(index)
                    if (raises.isEmpty()) return@SplitItem
                    open = false
                    if (raises.any { it is Raise.Dispatch }) currentActions.getOrNull(index)?.let(scope::dispatchAction)
                }
            },
            look = properties.lookObject(),
        )
        Draw(model, modifier)
    }

    @Composable
    abstract fun Draw(model: SplitButtonModel, modifier: Modifier)

    internal companion object {
        val CHILD = A2uiProperty.componentId("child", true, "The main action's label, as a Button's child.")
        val STYLE = G2Properties.enum("style", SplitStyle.entries.map { it.wire }, "Filled, tonal, outline or elevated; filled when absent.")
        val SIZE = G2Properties.enum("size", ControlSize.entries.map { it.wire }, "Small, medium or large; medium when absent.")
        val ICON = G2Properties.icon()
        val ENABLED = G2Properties.enabled()
    }
}
