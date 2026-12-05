package com.orchel.core.contract

import com.orchel.core.profile.BaseProfile
import kotlinx.serialization.json.JsonElement

/*
 * Headless behaviour contracts (catalog-range): what a component does, never how it looks, as pure
 * common code both platforms' drawers share (Android's Compose drawers and, through OrchelCoreKit, the
 * iOS SDK's SwiftUI drawers). Each contract takes the component's values as its drawer has resolved
 * them (bindings read, literals as written) and answers its state, its semantics (role, name, what is
 * announced), the floors its targets keep and what each gesture raises. A pack changes how a component
 * looks, never what these say. The catalog's `metadata.extensions.orchel_contract` is the source;
 * `BehaviourContractsTest` holds each contract's role, states and floors to the synced catalog.
 */

/**
 * What a gesture raises, in order (a list of these): the drawer carries them out exactly so.
 * - [Dispatch]: an action as the document wrote it, dispatched as a Button's is (its context resolved in
 *   the component's data context, a local action run by the host). A consequential declared action still
 *   goes through the action queue and the trust zone's own native confirmation sheet; nothing here, an
 *   Alert's answers included, stands in for it.
 * - [Back]: the built-in `flow.back` (a TopAppBar's `back` and `close`).
 * - [WriteOpen]: the device writes [open] to the component's `open` binding (a close writes false).
 * - [WriteSelected]: the device writes [index] to the component's `selected` binding.
 * - [OpenUrl]: the platform opens an allowed link (a RichText link); never fetched.
 */
sealed interface Raise {
    data class Dispatch(val action: JsonElement) : Raise
    data object Back : Raise
    data class WriteOpen(val open: Boolean) : Raise
    data class WriteSelected(val index: Int) : Raise
    data class OpenUrl(val url: String) : Raise
}

/** What a screen reader is told about a component or a part: its [role], its accessible [name], a state description and whether it is selected or expanded. */
data class Semantics(
    val role: String,
    val name: String? = null,
    val selected: Boolean? = null,
    val expanded: Boolean? = null,
    val enabled: Boolean = true,
    /** "n of m", 1-based, for an item of a set whose position is announced. */
    val position: Pair<Int, Int>? = null,
    /** The custom accessibility actions offered, by their labels, in order. */
    val customActions: List<String> = emptyList(),
)

/** The floors a component's parts keep (the catalog's `floors`): the least target size, in dp on Android and pt on iOS. */
object ContractFloors {
    /** The floor of [part] of [component] on Android, or the component's interactive floor; 0 for none. */
    fun android(component: String, part: String? = null): Int {
        val contract = BaseProfile.recipeContracts[component] ?: return 0
        return part?.let(contract.floors::get) ?: contract.interactiveFloor
    }

    /** The same on iOS (its column, Android's where the catalog gives none). */
    fun ios(component: String, part: String? = null): Int {
        val contract = BaseProfile.recipeContracts[component] ?: return 0
        return part?.let(contract.iosFloors::get) ?: contract.iosInteractiveFloor
    }
}

/** How an overlay with `trigger` or `open` (exactly one; catalog-range) is opened and closed. */
enum class OverlayControl {
    /** Opens when its trigger's own action is dispatched; closing changes nothing in state. */
    TRIGGER,

    /** Opens and closes from a two-way boolean in a scope a person writes; any close writes false. */
    STATE,
    ;

    /** What closing raises: for [STATE], the write of false. */
    fun close(): List<Raise> = if (this == STATE) listOf(Raise.WriteOpen(false)) else emptyList()

    companion object {
        /** By which of the two the document holds; [hasOpen] wins, as the validator allows only one. */
        fun of(hasOpen: Boolean): OverlayControl = if (hasOpen) STATE else TRIGGER
    }
}

/** One item of a Menu, an ActionSheet or a SplitButton's menu (`MenuItem`), its `selected` and `enabled` read. */
data class MenuItemValues(
    val label: String,
    val action: JsonElement,
    val icon: String? = null,
    val destructive: Boolean = false,
    /** catalog-range: a check mark; null when not given (no check place). */
    val selected: Boolean? = null,
    /** catalog-range: false draws a dimmed item that stays and raises nothing. */
    val enabled: Boolean = true,
)

/** The items of a menu-style list as a person meets them: each one's semantics and what pressing it raises. */
object MenuItems {
    /** Pressing item [index] of [items]: its action and then the close, or nothing at all when disabled. */
    fun press(items: List<MenuItemValues>, index: Int, control: OverlayControl = OverlayControl.TRIGGER): List<Raise> {
        val item = items.getOrNull(index) ?: return emptyList()
        if (!item.enabled) return emptyList()
        return listOf(Raise.Dispatch(item.action)) + control.close()
    }

    /** Item [index]'s semantics: a menu item named by its label, n of m, selected when it says so, dimmed when disabled. */
    fun semantics(items: List<MenuItemValues>, index: Int): Semantics {
        val item = items[index]
        return Semantics(role = "menuItem", name = item.label, selected = item.selected, enabled = item.enabled, position = (index + 1) to items.size)
    }
}
