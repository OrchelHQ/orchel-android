package com.orchel.core.contract

import kotlinx.serialization.json.JsonElement

/**
 * `SplitButton` (catalog-range): a primary action with a trailing part that opens a menu of related
 * ones. The two parts are separate targets: the primary is named by its label, the trailing one
 * [MORE_NAME] and expanded while its menu is open; `enabled` false dims both and raises nothing.
 */
class SplitButtonContract(
    /** The primary part's accessible name, read from its `child` (a Text or an Icon's description). */
    val label: String,
    val action: JsonElement,
    val items: List<MenuItemValues>,
    val enabled: Boolean = true,
) {
    fun pressPrimary(): List<Raise> = if (enabled) listOf(Raise.Dispatch(action)) else emptyList()

    /** The trailing part: whether the menu opens (false when disabled); its open state is the drawer's own. */
    fun trailingOpens(): Boolean = enabled

    fun pressItem(index: Int): List<Raise> = MenuItems.press(items, index)

    fun primarySemantics(): Semantics = Semantics(role = "button", name = label, enabled = enabled)

    fun trailingSemantics(expanded: Boolean): Semantics = Semantics(role = "button", name = MORE_NAME, expanded = expanded, enabled = enabled)

    fun itemSemantics(index: Int): Semantics = MenuItems.semantics(items, index)

    companion object {
        /** The trailing part's accessible name; a drawer gives the platform's own words for it. */
        const val MORE_NAME = "More options"
        val STATES = listOf("enabled", "disabled", "pressed", "focused", "expanded", "collapsed")
    }
}

/** One destination of a NavigationDrawer, its `heading` starting a new group. */
data class DrawerItem(
    val label: String,
    val action: JsonElement,
    val icon: String? = null,
    /** A literal dot saying something there is new; announced as "new". */
    val badge: Boolean = false,
    val heading: String? = null,
)

/**
 * `NavigationDrawer` (catalog-range): the app's destinations in a panel from the leading edge, only in
 * a `Scaffold`'s `drawer` slot and opened by a `TopAppBar` with `navigation: menu`. Items with a
 * `heading` start a group; the `selected` index (two-way) is marked; pressing an item writes its index,
 * raises its action and closes the panel.
 */
class NavigationDrawerContract(val items: List<DrawerItem>, val selected: Int? = null) {
    /** The groups in order: each its heading (null for the items before the first heading) and the item indices under it. */
    val groups: List<Pair<String?, List<Int>>>
        get() {
            val out = mutableListOf<Pair<String?, MutableList<Int>>>()
            items.forEachIndexed { i, item ->
                if (item.heading != null || out.isEmpty()) out += item.heading to mutableListOf()
                out.last().second += i
            }
            return out
        }

    /** Pressing item [index]: the selection written, its action, then the panel closed (the drawer's own state). */
    fun press(index: Int): List<Raise> {
        val item = items.getOrNull(index) ?: return emptyList()
        return listOf(Raise.WriteSelected(index), Raise.Dispatch(item.action))
    }

    fun itemSemantics(index: Int): Semantics =
        Semantics(
            role = "tab",
            name = items[index].let { if (it.badge) "${it.label}, $NEW_NAME" else it.label },
            selected = selected == index,
            position = (index + 1) to items.size,
        )

    companion object {
        const val NEW_NAME = "new"
        const val MIN_ITEMS = 2
        const val MAX_ITEMS = 24
        val STATES = listOf("open", "closed", "selected", "unselected", "focused")
    }
}

/**
 * `RichText` (catalog-range) as a person meets it: [maxLines] clamps it and, when [expandable], a
 * "more" control toggles the rest; a link opens on the platform (never fetched).
 */
class RichTextContract(val maxLines: Int? = null, val expandable: Boolean = false) {
    /** The lines shown: all when expanded or not clamped. */
    fun lines(expanded: Boolean): Int? = if (expanded && expandable) null else maxLines

    /** Whether the more control is offered (only when clamped and expandable, and the text overflows). */
    fun offersMore(overflows: Boolean): Boolean = expandable && maxLines != null && overflows

    fun pressLink(url: String): List<Raise> = listOf(Raise.OpenUrl(url))
}

/** A ListItem's swipe action (`SwipeAction`). */
data class SwipeActionValues(val label: String, val action: JsonElement, val icon: String? = null, val destructive: Boolean = false)

/**
 * A `ListItem`'s `swipe` (catalog-range): up to two actions revealed from the leading edge and three from
 * the trailing. Every action is also a custom accessibility action on the row and an entry of its long
 * press menu, in order leading then trailing, so none needs the gesture; a full swipe raises the
 * outermost action of that edge.
 */
class ListItemSwipeContract(val leading: List<SwipeActionValues> = emptyList(), val trailing: List<SwipeActionValues> = emptyList()) {
    init {
        require(leading.size <= MAX_LEADING && trailing.size <= MAX_TRAILING) { "at most two leading and three trailing swipe actions" }
    }

    val customActions: List<String> get() = (leading + trailing).map { it.label }

    /** Whether a long press offers the same actions as a menu (whenever there are any). */
    val longPressMenu: Boolean get() = leading.isNotEmpty() || trailing.isNotEmpty()

    fun pressLeading(index: Int): List<Raise> = listOfNotNull(leading.getOrNull(index)?.let { Raise.Dispatch(it.action) })

    fun pressTrailing(index: Int): List<Raise> = listOfNotNull(trailing.getOrNull(index)?.let { Raise.Dispatch(it.action) })

    /** A custom accessibility action by its place in [customActions]. */
    fun customAction(index: Int): List<Raise> =
        if (index < leading.size) pressLeading(index) else pressTrailing(index - leading.size)

    /** A full swipe from the leading edge raises the first leading action; from the trailing edge, the last trailing one. */
    fun fullSwipe(fromLeading: Boolean): List<Raise> =
        if (fromLeading) pressLeading(0) else pressTrailing(trailing.lastIndex)

    companion object {
        const val MAX_LEADING = 2
        const val MAX_TRAILING = 3
    }
}

/**
 * A `List`'s `refresh` (catalog-range): pull to refresh. The manifest's kind is `action`; the catalog
 * narrows it to `surface.refresh` or a declared action. Idle, refreshing on the pull (the indicator stays
 * until the action answers), idle again when it settles.
 */
class ListRefreshContract(val action: JsonElement?) {
    enum class State { IDLE, REFRESHING }

    var state: State = State.IDLE
        private set

    /** Whether pulling is offered at all. */
    val enabled: Boolean get() = action != null

    /** A pull past the threshold: refreshing, the action raised; a pull while refreshing raises nothing. */
    fun pull(): List<Raise> {
        if (action == null || state == State.REFRESHING) return emptyList()
        state = State.REFRESHING
        return listOf(Raise.Dispatch(action))
    }

    /** The refresh's answer arrived (new data, or the action failed): idle again. */
    fun settled() {
        state = State.IDLE
    }

    /** The refresh is also a custom accessibility action on the list. */
    val customActions: List<String> get() = if (enabled) listOf(REFRESH_NAME) else emptyList()

    companion object {
        const val REFRESH_NAME = "Refresh"
    }
}

/**
 * A `Stepper` (catalog-range adds `increment` and `decrement`, `emptyLabel` and `enabled`). With the two
 * actions it shows its value only and each button raises its action (the host writes the value); without
 * them it writes the value itself within `min`..`max` by `step`. At a bound its button is disabled.
 */
class StepperContract(
    val value: Double?,
    val min: Double? = null,
    val max: Double? = null,
    val step: Double = 1.0,
    val increment: JsonElement? = null,
    val decrement: JsonElement? = null,
    val emptyLabel: String? = null,
    val enabled: Boolean = true,
) {
    /** Whether the value is only shown (the actions given): the stepper never writes it then. */
    val displayOnly: Boolean get() = increment != null && decrement != null

    /** What the value field shows: the [emptyLabel] when there is none or it is zero at the minimum... and the number otherwise. */
    fun shown(format: (Double) -> String): String =
        if (emptyLabel != null && (value == null || value == (min ?: 0.0))) emptyLabel else format(value ?: min ?: 0.0)

    fun canIncrement(): Boolean = enabled && (max == null || (value ?: min ?: 0.0) < max)

    fun canDecrement(): Boolean = enabled && (min == null || (value ?: min) > min)

    /** The increment: its action, or the next value to write (null when it cannot). */
    fun increment(): Pair<List<Raise>, Double?> = when {
        !canIncrement() -> emptyList<Raise>() to null
        displayOnly -> listOf(Raise.Dispatch(increment!!)) to null
        else -> emptyList<Raise>() to ((value ?: min ?: 0.0) + step).let { if (max != null) minOf(it, max) else it }
    }

    fun decrement(): Pair<List<Raise>, Double?> = when {
        !canDecrement() -> emptyList<Raise>() to null
        displayOnly -> listOf(Raise.Dispatch(decrement!!)) to null
        else -> emptyList<Raise>() to ((value ?: min ?: 0.0) - step).let { if (min != null) maxOf(it, min) else it }
    }
}

/** A `TextField`'s IME action (catalog-range `action`): its key's label and what it raises. */
class TextFieldContract(
    val enabled: Boolean = true,
    val readOnly: Boolean = false,
    val error: String? = null,
    /** `boxes`: a one-time code drawn as that many single-character boxes; null for a plain field. */
    val boxes: Int? = null,
    val action: JsonElement? = null,
) {
    /** Whether a person may type (disabled and read-only fields are not editable; read-only stays focusable and readable). */
    val editable: Boolean get() = enabled && !readOnly

    val focusable: Boolean get() = enabled

    /** Invalid when an error is shown; the error is announced when it appears, not on every redraw. */
    val invalid: Boolean get() = !error.isNullOrEmpty()

    fun announceError(previous: String?): Boolean = invalid && error != previous

    /** The IME key: with an action it is submit-like and raises it; else the platform's default. */
    fun imeAction(): List<Raise> = if (enabled && action != null) listOf(Raise.Dispatch(action)) else emptyList()

    /** The boxes' text: at most [boxes] characters; null when not a box field. */
    fun clamp(text: String): String = boxes?.let { text.take(it) } ?: text

    /** A box field raises its action once it is full. */
    fun onText(text: String): List<Raise> = if (boxes != null && text.length == boxes) imeAction() else emptyList()

    fun semantics(label: String?): Semantics = Semantics(role = "textField", name = label, enabled = enabled)
}

/** A `ChoicePicker`'s catalog-range additions: `enabled`, `error` and the single-choice `wheel` look. */
class ChoicePickerContract(val enabled: Boolean = true, val error: String? = null, val wheel: Boolean = false, val multiple: Boolean = false) {
    init {
        require(!(wheel && multiple)) { "a wheel picks one" }
    }

    val invalid: Boolean get() = !error.isNullOrEmpty()

    /** Choosing option [index] (writes the selection; nothing when disabled). */
    fun choose(index: Int): Int? = if (enabled) index else null
}

/** A `Chip`'s catalog-range `remove`: a trailing remove button, its own target named "Remove label", raising the action. */
class ChipRemoveContract(val label: String, val remove: JsonElement?) {
    val offersRemove: Boolean get() = remove != null

    fun pressRemove(): List<Raise> = listOfNotNull(remove?.let(Raise::Dispatch))

    fun removeSemantics(): Semantics = Semantics(role = "button", name = "Remove $label", customActions = emptyList())
}

/** `Tabs` items (catalog-range adds `icon` and `badge`): the badge is read with the tab's name. */
data class TabItemValues(val label: String, val icon: String? = null, val badge: Boolean = false)

object TabsContract {
    fun semantics(items: List<TabItemValues>, index: Int, selected: Int): Semantics {
        val item = items[index]
        val name = if (item.badge) "${item.label}, ${NavigationDrawerContract.NEW_NAME}" else item.label
        return Semantics(role = "tab", name = name, selected = index == selected, position = (index + 1) to items.size)
    }
}

/** A `Steps` item's state (catalog-range adds `state` per item: `done`, `current`, `upcoming`, `error`; it wins over the set's `current`). */
enum class StepState(val wire: String) {
    DONE("done"),
    CURRENT("current"),
    UPCOMING("upcoming"),
    ERROR("error"),
    ;

    companion object {
        fun of(wire: String?): StepState? = entries.firstOrNull { it.wire == wire }
    }
}

object StepsContract {
    /** Item [index]'s state: its own `state` when it gives one, else by its place against [current]. */
    fun state(index: Int, current: Int, own: StepState?): StepState = own ?: when {
        index < current -> StepState.DONE
        index == current -> StepState.CURRENT
        else -> StepState.UPCOMING
    }
}

/** A `Card` with `action` (catalog-range): the whole card is one button, named by its content, raising the action. */
class CardContract(val action: JsonElement?) {
    val pressable: Boolean get() = action != null

    fun press(): List<Raise> = listOfNotNull(action?.let(Raise::Dispatch))

    fun semantics(name: String?): Semantics? = if (pressable) Semantics(role = "button", name = name) else null
}

/** A `TopAppBar`'s `navigation` (catalog-range adds `close` and `menu`). */
enum class BarNavigation(val wire: String) {
    BACK("back"),
    CLOSE("close"),

    /** Opens the Scaffold's NavigationDrawer (the drawer's own state; nothing raised). */
    MENU("menu"),
    ;

    /** What pressing it raises: back and close are `flow.back`; menu opens the drawer, raising nothing. */
    fun press(): List<Raise> = if (this == MENU) emptyList() else listOf(Raise.Back)

    companion object {
        fun of(wire: String?): BarNavigation? = entries.firstOrNull { it.wire == wire }
    }
}
