package com.orchel.catalog.material.g2

import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.material3.CheckboxColors
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.PartStyle
import com.orchel.catalog.g2.CheckBoxComponent
import com.orchel.catalog.g2.CheckBoxModel
import com.orchel.catalog.recipe
import kotlin.math.floor

/**
 * [com.orchel.catalog.Material3Pack]'s `CheckBox` (parts `box`, `label`): Material's
 * `TriStateCheckbox` in Material's 48 dp box with its label, the whole row the target (tri-state
 * toggleable, Checkbox role); mixed is announced "partially checked".
 */
internal object MaterialCheckBox : CheckBoxComponent() {

    @Composable
    override fun Draw(model: CheckBoxModel, modifier: Modifier) {
        val filled = if (model.state == ToggleableState.Indeterminate) "mixed" else "checked"
        val on = recipe("CheckBox", states = setOf(filled)).part("box")
        val off = recipe("CheckBox", states = setOf("unchecked")).part("box")
        val box = if (model.state == ToggleableState.Off) off else on
        val label = recipe("CheckBox").part("label")
        Row(
            modifier
                .heightIn(min = box.minHeight)
                .triStateToggleable(state = model.state, enabled = model.enabled, role = Role.Checkbox, onClick = model.onToggle)
                // Disabled (looked-controls `enabled`): the whole row at the pack's disabled opacity.
                .alpha(if (model.enabled) 1f else LocalOrchelTokens.current.opacity.disabled)
                .padding(end = label.paddingX),
            horizontalArrangement = Arrangement.spacedBy(box.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The row takes the taps, so Material drops the box's own 48 dp; it keeps it here so the label
            // sits clear of the box as beside Material's interactive checkbox (renderer-parity).
            TriStateCheckbox(
                state = model.state,
                onClick = null,
                modifier = Modifier.minimumInteractiveComponentSize(),
                checkmarkStroke = checkmarkStroke(),
                outlineStroke = outlineStroke(box.borderWidth),
                colors = checkboxColors(on, off),
            )
            MaterialControlWords(model.label, model.description, recipe("CheckBox"))
        }
    }
}

/** A Material checkbox's colours from the recipe's parts for on and off: fill and edge may differ, and off's fill, unset, stays clear. */
@Composable
internal fun checkboxColors(on: PartStyle, off: PartStyle): CheckboxColors =
    CheckboxDefaults.colors(checkedColor = on.background, uncheckedColor = off.border, checkmarkColor = on.content)
        .copy(checkedBorderColor = on.border, uncheckedBoxColor = off.background)

/** The check as Material strokes it by default: its own width in whole pixels, square-capped. */
@Composable
internal fun checkmarkStroke(): Stroke = with(LocalDensity.current) { Stroke(width = floor(CheckboxDefaults.StrokeWidth.toPx()), cap = StrokeCap.Square) }

/** The box's edge as Material strokes it by default, in whole pixels, at the recipe's [width]. */
@Composable
internal fun outlineStroke(width: Dp): Stroke = with(LocalDensity.current) { Stroke(width = floor(width.toPx())) }

/**
 * A selection control's words in Material's `Text` (core-components): [label] in the recipe's
 * `label`; with a [description], the label as the row's title (`label` ⊕ `labelTitle`) over the
 * description (`label` ⊕ `labelDescription`), as the material3 recipe styles them.
 */
@Composable
internal fun MaterialControlWords(label: String, description: String?, recipe: com.orchel.catalog.Recipe, modifier: Modifier = Modifier) {
    val plain = recipe.part("label")
    if (description == null) return Text(label, modifier, style = plain.type)
    val title = recipe.part("label", "Title")
    val detail = recipe.part("label", "Description")
    androidx.compose.foundation.layout.Column(modifier) {
        Text(label, style = title.type, color = title.content)
        Text(description, style = detail.type, color = detail.content)
    }
}
