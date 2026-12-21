package com.orchel.catalog.g3

import com.orchel.catalog.overlay.OpensWhenDrawnOpen
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.orchel.catalog.overlay.Overlay
import com.orchel.catalog.overlay.OverlayKind
import com.orchel.catalog.overlay.rememberOverlayTrigger
import com.orchel.core.contract.ActionSheetContract
import com.orchel.core.contract.AlertAnswer
import com.orchel.core.contract.AlertContract
import com.orchel.core.contract.AlertRole
import com.orchel.core.contract.Raise
import kotlinx.serialization.json.JsonPrimitive

/*
 * `Alert` and `ActionSheet` (catalog-range) in every pack: what they do is here, from core's
 * [AlertContract] and [ActionSheetContract]; each pack draws the alert and the sheet from its recipes.
 * No Material here.
 */

/** One answer of an Alert as a pack draws it: its [label], its [role] and [press], which raises its action (if any) and closes. */
@Immutable
internal class AlertButton(val label: String, val role: AlertRole, val focus: FocusRequester, val press: () -> Unit) {
    /** The detail its part is read on after `actions`: `Destructive`, `Cancel` or none. */
    val detail: String get() = when (role) {
        AlertRole.DESTRUCTIVE -> "Destructive"
        AlertRole.CANCEL -> "Cancel"
        AlertRole.DEFAULT -> ""
    }
}

/**
 * An Alert as a pack draws it: its [title] (a heading) and [text]; its [answers] in the platform's
 * order, the cancel one first (Android's dismiss place, before the confirming answers at the end).
 */
@Immutable
internal class AlertModel(val title: String, val text: String?, val answers: List<AlertButton>)

/**
 * Orchel's `Alert`: opened by its `trigger` or from its two-way `open`; one to three answers. Pressing
 * an answer dispatches its action through the host's action queue like any action (so a consequential
 * one still meets the trust zone's own confirmation sheet; an answer never stands in for it), then
 * closes. Back, Escape and the scrim pick the `cancel` answer, else only close. Focus starts on the
 * least destructive answer; the title and text are the pane's name, announced when it opens.
 */
internal abstract class AlertComponent : A2uiComponent {
    final override val name = "Alert"
    final override val description = "The platform's alert: a short question or statement with one to three answers."
    final override val properties = G3Properties.alert

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val entries = properties.get(G3Properties.alertActions).orEmpty().take(AlertContract.MAX_ANSWERS)
        if (entries.isEmpty()) return
        val title = properties.get(G3Properties.alertTitle).orEmpty()
        val text = properties.bind(G3Properties.alertText)?.takeIf { it.isNotBlank() }
        val opening = rememberOverlayOpening(properties)
        val trigger = rememberOverlayTrigger()
        val scope = this
        val actions = entries.map { scope.boundItemAction(it) }
        val contract = AlertContract(
            title = title,
            text = text,
            answers = entries.map { entry ->
                val label = entry.get(G3Properties.answerLabel).orEmpty()
                AlertAnswer(label, action = if (entry.get(G3Properties.action) != null) JsonPrimitive(label) else null, role = AlertRole.of(entry.get(G3Properties.answerRole)))
            },
            control = opening.control,
        )
        val latest by rememberUpdatedState(contract)
        val currentActions by rememberUpdatedState(actions)
        val currentOpening by rememberUpdatedState(opening)
        fun run(raises: List<Raise>, index: Int?) {
            // The answer's action first, through the host's queue like any action; then the close.
            if (index != null && raises.any { it is Raise.Dispatch }) currentActions.getOrNull(index)?.let(scope::dispatchAction)
            currentOpening.close()
        }
        val focus = remember(entries.size) { List(entries.size) { FocusRequester() } }
        val buttons = contract.answers.mapIndexed { index, answer -> AlertButton(answer.label, answer.role, focus[index]) { run(latest.press(index), index) } }
        val ordered = buttons.filter { it.role == AlertRole.CANCEL } + buttons.filter { it.role != AlertRole.CANCEL }

        val triggerId = properties.get(G3Properties.overlayTrigger)
        TriggerChild(triggerId, trigger, onActivate = { opening.show() }, modifier = modifier)
        Overlay(opening.open, onDismiss = { run(latest.dismiss(), latest.cancelIndex) }, kind = OverlayKind.DIALOG, title = contract.announcement, trigger = trigger) {
            Draw(AlertModel(title, text, ordered))
            // Focus starts on the least destructive answer, after the host has moved it into the pane.
            val initial = focus.getOrNull(contract.initialFocus)
            LaunchedEffect(initial) {
                withFrameNanos { }
                withFrameNanos { }
                runCatching { initial?.requestFocus() }
            }
        }
    }

    /** The alert's pane: title, text and the answers, each answer carrying its [AlertButton.focus] on its target. */
    @Composable
    abstract fun Draw(model: AlertModel)
}

/** The focus an answer's target carries, so focus can start on the least destructive one. */
internal fun Modifier.answerFocus(button: AlertButton): Modifier = focusRequester(button.focus)

/**
 * An ActionSheet as a pack draws it: its optional [title] and [text], its [items] and the cancel row
 * labelled [cancelLabel], which [cancel] closes raising nothing.
 */
@Immutable
internal class ActionSheetModel(val title: String?, val text: String?, val items: List<MenuRow>, val cancelLabel: String, val cancel: () -> Unit)

/**
 * Orchel's `ActionSheet`: actions on the thing a person touched, rising from the bottom, opened by its
 * trigger. An item raises its action and closes (a disabled one stays and raises nothing); the cancel
 * row, back, Escape, the scrim and a swipe down close it and raise nothing.
 */
internal abstract class ActionSheetComponent : A2uiComponent {
    final override val name = "ActionSheet"
    final override val description = "Actions on the thing a person touched, rising from the bottom."
    final override val properties = G3Properties.actionSheet

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val triggerId = properties.get(G3Properties.trigger) ?: return
        val entries = shownItems(properties.get(G3Properties.sheetItems).orEmpty().take(ActionSheetContract.MAX_ITEMS))
        if (entries.isEmpty()) return
        val title = properties.get(G3Properties.sheetTitle)?.takeIf { it.isNotBlank() }
        val text = properties.get(G3Properties.sheetText)?.takeIf { it.isNotBlank() }
        var open by rememberSaveable { mutableStateOf(false) }
        OpensWhenDrawnOpen { open = true }
        val trigger = rememberOverlayTrigger()
        val scope = this
        val values = menuItemValues(entries)
        val actions = entries.map { scope.boundItemAction(it) }
        val contract = ActionSheetContract(title, text, values, properties.get(G3Properties.cancelLabel))
        val latest by rememberUpdatedState(contract)
        val currentActions by rememberUpdatedState(actions)
        val cancel = { if (latest.cancel().isEmpty()) open = false }
        val rows = values.mapIndexed { index, item ->
            MenuRow(item.label, item.icon, item.destructive, item.selected, item.enabled) {
                val raises = latest.press(index)
                if (raises.isNotEmpty()) {
                    open = false
                    if (raises.any { it is Raise.Dispatch }) currentActions.getOrNull(index)?.let(scope::dispatchAction)
                }
            }
        }
        TriggerChild(triggerId, trigger, onActivate = { open = true }, modifier = modifier)
        Overlay(open, onDismiss = cancel, kind = OverlayKind.SHEET, title = title, trigger = trigger) {
            Draw(ActionSheetModel(title, text, rows, contract.cancelLabel ?: G3Strings.CANCEL, cancel))
        }
    }

    /** The sheet at the bottom edge: title, text, the items as 48 dp rows and the cancel row; it closes on a swipe down ([swipeDownToDismiss]). */
    @Composable
    abstract fun Draw(model: ActionSheetModel)
}
