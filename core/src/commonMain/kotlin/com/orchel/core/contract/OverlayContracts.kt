package com.orchel.core.contract

import kotlinx.serialization.json.JsonElement

/** An Alert's answer (`AlertAction`): with no action it only closes. */
data class AlertAnswer(val label: String, val action: JsonElement? = null, val role: AlertRole = AlertRole.DEFAULT)

enum class AlertRole(val wire: String) {
    DEFAULT("default"),

    /** The answer back and Escape pick, in the platform's cancel place. */
    CANCEL("cancel"),

    /** Drawn in the error style. */
    DESTRUCTIVE("destructive"),
    ;

    companion object {
        fun of(wire: String?): AlertRole = entries.firstOrNull { it.wire == wire } ?: DEFAULT
    }
}

/**
 * `Alert` (catalog-range): the platform's own alert, a short question or statement with one to three
 * answers, opened by its trigger or from state ([OverlayControl]). It is **not** the confirmation of a
 * consequential action: that sheet stays the trust zone's own, drawn natively by the action queue when
 * the answer's action is dispatched, and no answer here stands in for it.
 */
class AlertContract(
    val title: String,
    val text: String?,
    val answers: List<AlertAnswer>,
    val control: OverlayControl,
) {
    init {
        require(answers.size in 1..MAX_ANSWERS) { "an Alert has one to three answers" }
    }

    /** The answer back, Escape and the scrim pick: the `cancel` one, else none (they only close). */
    val cancelIndex: Int? get() = answers.indexOfFirst { it.role == AlertRole.CANCEL }.takeIf { it >= 0 }

    /** Where focus starts (`leastDestructive`): the cancel answer, else the first that is not destructive, else the first. */
    val initialFocus: Int
        get() = cancelIndex ?: answers.indexOfFirst { it.role != AlertRole.DESTRUCTIVE }.takeIf { it >= 0 } ?: 0

    /** Pressing answer [index]: its action, if any, then the close. */
    fun press(index: Int): List<Raise> = listOfNotNull(answers[index].action?.let(Raise::Dispatch)) + control.close()

    /** Back, Escape or the scrim: the cancel answer's press when there is one, else just the close. */
    fun dismiss(): List<Raise> = cancelIndex?.let(::press) ?: control.close()

    /** The alert dialog's semantics, named by its title. */
    val semantics: Semantics get() = Semantics(role = ROLE, name = title)

    /** What is announced when it opens: its title and text. */
    val announcement: String get() = listOfNotNull(title, text?.takeIf { it.isNotEmpty() }).joinToString(". ")

    companion object {
        const val ROLE = "alertDialog"
        const val MAX_ANSWERS = 3
        val STATES = listOf("open", "closed")
    }
}

/**
 * `ActionSheet` (catalog-range): actions on the thing a person touched, rising from the bottom, opened
 * by its trigger. Each item raises its action and closes; the cancel row closes and raises nothing,
 * labelled [cancelLabel] or the platform's own word when null.
 */
class ActionSheetContract(
    val title: String?,
    val text: String?,
    val items: List<MenuItemValues>,
    val cancelLabel: String?,
) {
    init {
        require(items.size in 1..MAX_ITEMS) { "an ActionSheet has one to eight items" }
    }

    fun press(index: Int): List<Raise> = MenuItems.press(items, index)

    /** The cancel row, back, Escape, the scrim and a swipe down: closed, nothing raised. */
    fun cancel(): List<Raise> = emptyList()

    fun itemSemantics(index: Int): Semantics = MenuItems.semantics(items, index)

    /** The sheet is a menu named by its title, or (null here) its trigger's name. */
    val semantics: Semantics get() = Semantics(role = ROLE, name = title)

    companion object {
        const val ROLE = "menu"
        const val MAX_ITEMS = 8
        val STATES = listOf("open", "closed")
    }
}

/** How a Menu opens from its trigger (catalog-range `openOn`). */
enum class MenuOpenOn(val wire: String) {
    TAP("tap"),

    /** A context menu on its trigger: a long press (and the platform's secondary click) opens it; a tap does what the trigger does. */
    LONG_PRESS("longPress"),
    ;

    companion object {
        fun of(wire: String?): MenuOpenOn = entries.firstOrNull { it.wire == wire } ?: TAP
    }
}

/** `Menu`'s catalog-range behaviour: its [openOn] and its items' `selected` and `enabled`. */
class MenuContract(val items: List<MenuItemValues>, val openOn: MenuOpenOn = MenuOpenOn.TAP) {
    /** Whether a tap on the trigger opens the menu; with [MenuOpenOn.LONG_PRESS] it only runs the trigger's own action. */
    val tapOpens: Boolean get() = openOn == MenuOpenOn.TAP

    /** Whether a long press on the trigger opens the menu. */
    val longPressOpens: Boolean get() = openOn == MenuOpenOn.LONG_PRESS

    /** The custom accessibility action a long-press menu adds to its trigger, so it is reachable without the gesture. */
    val triggerCustomAction: Boolean get() = openOn == MenuOpenOn.LONG_PRESS

    fun press(index: Int): List<Raise> = MenuItems.press(items, index)

    fun itemSemantics(index: Int): Semantics = MenuItems.semantics(items, index)
}

/**
 * A `Modal` or a `BottomSheet` with `open` (catalog-range) in place of `trigger`: it is open while the
 * bound boolean is true and closing it, by any of its dismiss gestures, writes false. With a trigger it
 * opens on the trigger's action, as before. A `Modal`'s `presentation: side` is a sheet from the trailing
 * edge; a `BottomSheet`'s `detent: small` its smallest height.
 */
class OpenableOverlayContract(val control: OverlayControl) {
    /** Whether the overlay is open now, given the bound value (for [OverlayControl.STATE]) or the drawer's own state (for a trigger). */
    fun isOpen(bound: Boolean?, local: Boolean): Boolean = if (control == OverlayControl.STATE) bound == true else local

    /** Any dismiss (back, Escape, the scrim, a swipe, the close button). */
    fun dismiss(): List<Raise> = control.close()
}
