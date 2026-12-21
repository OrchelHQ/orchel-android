package com.orchel.catalog.material.g2

import com.orchel.catalog.LocalOrchelTokens
import androidx.compose.ui.draw.alpha
import com.orchel.catalog.g1.ownSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.takeOrElse
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.orchel.catalog.PartStyle
import com.orchel.catalog.Recipe
import com.orchel.catalog.g2.StepperComponent
import com.orchel.catalog.g2.StepperModel
import com.orchel.catalog.g2.stepperValue
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.recipe
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.RippleConfiguration

/**
 * [com.orchel.catalog.Material3Pack]'s `Stepper` (parts `label`, `decrement`, `value`, `increment`,
 * `empty`): the label, then two Material `OutlinedIconButton`s (Material's 48 dp targets, "Decrease" and
 * "Increase" with the label) around the value. The value is the adjustable element: a value picker
 * with the range, `setProgress`, increment and decrement actions, a polite live region and arrow
 * keys. A button at its bound is disabled, its edge at the recipe's disabled opacity.
 *
 * catalog-range: `compact` is one Material `Surface` pill in the recipe's compact parts (`valueCompact`
 * its fill, the `empty` part's shape) holding two `IconButton`s and the value, with no visible label;
 * `emptyLabel` at the minimum is one Material `Button` in the `empty` part in place of the buttons,
 * raising the increment; `enabled` false disables both buttons; with `increment` and `decrement` each
 * button raises its action and the value is only shown ([StepperModel.displayOnly]).
 */
internal object MaterialStepper : StepperComponent() {

    @Composable
    override fun Draw(model: StepperModel, modifier: Modifier) {
        val recipe = recipe("Stepper")
        val label = recipe.part("label")
        if (model.compact) {
            // The pill (or its empty button) is its own size: a stretching Row or Column leaves it so (renderer-parity).
            Box(modifier.ownSize(), contentAlignment = Alignment.CenterStart) { if (model.showsEmpty) Empty(model, recipe) else Pill(model, recipe) }
            return
        }
        val value = recipe.part("value")
        val decrement = partFor(model.canDecrement, "decrement")
        val increment = partFor(model.canIncrement, "increment")
        Row(
            modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(label.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Material dims its buttons when disabled but not the words beside them: those take the pack's disabled opacity.
            val words = if (model.enabled) 1f else LocalOrchelTokens.current.opacity.disabled
            Text(model.label, style = label.type, modifier = Modifier.weight(1f).alpha(words).clearAndSetSemantics {})
            if (model.showsEmpty) {
                Empty(model, recipe)
                return@Row
            }
            OutlinedIconButton(
                onClick = { model.decrement() },
                enabled = model.canDecrement,
                colors = IconButtonDefaults.outlinedIconButtonColors(contentColor = decrement.content),
                border = BorderStroke(decrement.borderWidth, decrement.border.copy(alpha = decrement.alpha)),
            ) { catalogIcon(iconRole("remove"))?.let { Icon(it, contentDescription = "Decrease ${model.label}") } }
            Text(
                model.shown,
                style = value.type,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(min = value.minWidth).alpha(words).focusable().stepperValue(model),
            )
            OutlinedIconButton(
                onClick = { model.increment() },
                enabled = model.canIncrement,
                colors = IconButtonDefaults.outlinedIconButtonColors(contentColor = increment.content),
                border = BorderStroke(increment.borderWidth, increment.border.copy(alpha = increment.alpha)),
            ) { catalogIcon(iconRole("add"))?.let { Icon(it, contentDescription = "Increase ${model.label}") } }
        }
    }

    /** A button's part as it is now: the recipe's `disabled` state when it can't be pressed; on [detail] (`Compact`) when given. */
    @Composable
    private fun partFor(enabled: Boolean, part: String, detail: String = ""): PartStyle =
        recipe("Stepper", states = setOfNotNull("disabled".takeUnless { enabled })).part(part, detail)

    /** `compact`: one pill of minus, value and plus, the label its name only. */
    @Composable
    private fun Pill(model: StepperModel, recipe: Recipe) {
        val value = recipe.part("value", "Compact")
        Surface(
            shape = recipe.part("empty").shape,
            color = value.background,
            contentColor = value.content,
            shadowElevation = value.elevationLevel,
            border = if (value.hasBorder) BorderStroke(value.borderWidth, value.border) else null,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Step(model, "decrement", iconRole("remove"), "Decrease ${model.label}", model.canDecrement) { model.decrement() }
                Text(
                    model.shown,
                    style = value.type,
                    color = value.content,
                    textAlign = TextAlign.Center,
                    // A pack's disabled `valueCompact.opacity` (renderer-parity's honoured pairs); material3 writes none.
                    modifier = Modifier.widthIn(min = value.minWidth.takeOrElse { recipe.part("value").minWidth })
                        .alpha(partFor(model.enabled, "value", "Compact").alpha).focusable().stepperValue(model),
                )
                Step(model, "increment", iconRole("add"), "Increase ${model.label}", model.canIncrement) { model.increment() }
            }
        }
    }

    /** One of the pill's two buttons: Material's `IconButton` in its compact part's colour, dimmed by the recipe when disabled. */
    @Composable
    private fun Step(model: StepperModel, part: String, icon: String, name: String, enabled: Boolean, onClick: () -> Unit) {
        val style = partFor(enabled, part, "Compact")
        val dimmed = style.content.copy(alpha = style.content.alpha * partFor(false, part, "Compact").alpha)
        val fill = style.background.takeOrElse { Color.Transparent }
        IconButton(
            onClick = onClick,
            enabled = enabled,
            colors = IconButtonDefaults.iconButtonColors(containerColor = fill, contentColor = style.content, disabledContainerColor = fill, disabledContentColor = dimmed),
            modifier = if (style.hasBorder) Modifier.border(style.borderWidth, style.border, CircleShape) else Modifier,
        ) { catalogIcon(icon)?.let { Icon(it, contentDescription = name) } }
    }

    /** `emptyLabel` at the minimum: one Material `Button` in the `empty` part, raising the increment. */
    @Composable
    private fun Empty(model: StepperModel, recipe: Recipe) {
        val empty = recipe.part("empty")
        // The pressed layer in the part's `overlay`: Material's ripple in that colour.
        CompositionLocalProvider(LocalRippleConfiguration provides RippleConfiguration(color = empty.overlay)) {
        Button(
            onClick = { model.increment() },
            enabled = model.canIncrement,
            shape = empty.shape,
            colors = ButtonDefaults.buttonColors(containerColor = empty.background, contentColor = empty.content),
            elevation = ButtonDefaults.buttonElevation(defaultElevation = empty.elevationLevel),
            contentPadding = PaddingValues(horizontal = empty.paddingX.takeOrElse { ButtonDefaults.ContentPadding.calculateLeftPadding(LayoutDirection.Ltr) }, vertical = ButtonDefaults.ContentPadding.calculateTopPadding()),
            modifier = Modifier.heightIn(min = empty.minHeight).widthIn(min = empty.minWidth).semantics { contentDescription = model.emptyName },
        ) { Text(model.emptyLabel.orEmpty(), style = empty.type) }
        }
    }
}
