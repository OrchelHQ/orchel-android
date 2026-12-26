package com.orchel.catalog.material.g2

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.g2.CodeBoxes
import com.orchel.catalog.g2.ErrorLine
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import com.orchel.catalog.g2.TextFieldComponent
import com.orchel.catalog.g2.TextFieldModel
import com.orchel.catalog.g2.TextFieldVariant
import com.orchel.catalog.g2.counterText
import com.orchel.catalog.g2.keyboard
import com.orchel.catalog.g2.lineLimits
import com.orchel.catalog.g2.isPrivate
import com.orchel.catalog.g2.rememberEchoingTextFieldState
import com.orchel.catalog.g2.textFieldContentType
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.recipe
import com.orchel.catalog.g2.passwordMask
import com.orchel.catalog.g2.PasswordStrings
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.IconButton

/**
 * [com.orchel.catalog.Material3Pack]'s `TextField` (parts `container`, `label`, `input`,
 * `placeholder`, `supportingText`): Material's `OutlinedTextField` on a `TextFieldState`, its label
 * floating, the variant's keyboard and IME action, a search icon for `search`, a one-time-code
 * autofill hint, and `maxLength` enforced as typed with a counter beside the supporting text. Its
 * colours are the recipe's, focused and not; what the person types is dispatched once and the
 * hydrated echo never moves the cursor. catalog-range: `error` is Material's error state, its text in
 * place of the supporting text and announced; `enabled` and `readOnly` are Material's own; `action`
 * is raised by the return key; `boxes` is one box per character ([CodeBoxes]), Material having none.
 */
internal object MaterialTextField : TextFieldComponent() {

    @Composable
    override fun Draw(model: TextFieldModel, modifier: Modifier) {
        val state = rememberEchoingTextFieldState(model.value, model.variant.isPrivate, model.onChange)
        val empty by remember(state) { derivedStateOf { state.text.isEmpty() } }
        val recipe = recipe("TextField", model.variant.wire,
            setOfNotNull(
                if (empty) "empty" else "filled",
                "invalid".takeIf { model.contract.invalid },
                "disabled".takeUnless { model.enabled },
                "readOnly".takeIf { model.readOnly },
            ),
        )
        val focused = recipe.with("focused")
        val focus = LocalFocusManager.current
        val error = recipe.part("error")
        if (model.boxes != null) return Boxes(model, state, recipe, modifier)
        val supporting = model.help
        val max = model.maxLength
        var revealed by rememberSaveable { mutableStateOf(false) }
        OutlinedTextField(
            state = state,
            modifier = modifier.textFieldContentType(model.variant),
            enabled = model.enabled,
            readOnly = model.readOnly,
            isError = model.contract.invalid,
            label = { Text(model.label) },
            placeholder = model.placeholder?.let { { Text(it) } },
            leadingIcon = (model.icon ?: iconRole("search").takeIf { model.variant == TextFieldVariant.SEARCH })?.let { name ->
                { catalogIcon(name)?.let { Icon(it, contentDescription = null) } }
            },
            // A password's show and hide toggle (core-components): Material's IconButton, named for what it does.
            trailingIcon = if (model.variant == TextFieldVariant.PASSWORD) {
                {
                    IconButton(onClick = { revealed = !revealed }) {
                        catalogIcon(iconRole(if (revealed) "visibilityOff" else "visibility"))?.let { Icon(it, contentDescription = if (revealed) PasswordStrings.HIDE else PasswordStrings.SHOW) }
                    }
                }
            } else {
                null
            },
            prefix = model.prefix?.let { { Text(it) } },
            suffix = model.suffix?.let { { Text(it) } },
            outputTransformation = passwordMask(model.variant, revealed),
            supportingText = if (supporting != null || max != null) {
                {
                    Row(Modifier.fillMaxWidth()) {
                        // The error is a polite live region: announced when it appears (catalog-range).
                        Text(supporting.orEmpty(), Modifier.weight(1f).then(if (model.contract.invalid) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier))
                        if (max != null) {
                            Spacer(Modifier.width(recipe.part("supportingTextCounter").gap))
                            Text(counterText(state.text.length, max))
                        }
                    }
                }
            } else {
                null
            },
            inputTransformation = max?.let { InputTransformation.maxLength(it) },
            keyboardOptions = model.variant.keyboard,
            // catalog-range `action`: the return key raises it; otherwise it leaves the field.
            onKeyboardAction = { if (!model.submit() && model.variant != TextFieldVariant.LONG_TEXT) focus.clearFocus() },
            lineLimits = model.variant.lineLimits,
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = recipe.part("container").border,
                focusedBorderColor = focused.part("container").border,
                unfocusedLabelColor = recipe.part("label").content,
                focusedLabelColor = focused.part("label").content,
                unfocusedSupportingTextColor = recipe.part("supportingText").content,
                focusedSupportingTextColor = focused.part("supportingText").content,
                unfocusedPlaceholderColor = recipe.part("placeholder").content,
                focusedPlaceholderColor = focused.part("placeholder").content,
                errorBorderColor = error.content,
                errorLabelColor = error.content,
                errorSupportingTextColor = error.content,
                errorLeadingIconColor = error.content,
                errorTrailingIconColor = error.content,
            ),
        )
    }

    /**
     * A box field (catalog-range `boxes`): Material has none, so the label in Material's body style, then
     * one box per character drawn from the recipe's `inputBox` (the next box edged in the focused
     * container's colour at Material's focused outline width, every box in the error colour while
     * invalid), then the help line.
     */
    @Composable
    private fun Boxes(model: TextFieldModel, state: androidx.compose.foundation.text.input.TextFieldState, recipe: com.orchel.catalog.Recipe, modifier: Modifier) {
        val boxes = model.boxes ?: return
        val focus = LocalFocusManager.current
        val label = recipe.part("label")
        Column(modifier, verticalArrangement = Arrangement.spacedBy(recipe.part("supportingTextCounter").gap)) {
            Text(model.label, style = MaterialTheme.typography.bodyMedium, color = label.content, modifier = Modifier.clearAndSetSemantics {})
            CodeBoxes(
                state = state,
                count = boxes,
                box = recipe.part("inputBox"),
                gap = recipe.part("supportingTextCounter").gap,
                active = recipe.with("focused").part("container").border,
                activeWidth = OutlinedTextFieldDefaults.FocusedBorderThickness,
                invalid = recipe.part("error").content.takeIf { model.contract.invalid },
                masked = model.variant == TextFieldVariant.PASSWORD,
                name = model.label,
                enabled = model.enabled,
                readOnly = model.readOnly,
                keyboard = model.variant.keyboard,
                onKeyboardAction = { if (!model.submit()) focus.clearFocus() },
                onFull = { model.onAction?.invoke() },
                disabledAlpha = LocalOrchelTokens.current.opacity.disabled,
                modifier = Modifier.textFieldContentType(model.variant),
            )
            val help = model.help
            if (help != null) {
                if (model.contract.invalid) ErrorLine(help, MaterialTheme.typography.bodySmall.copy(color = recipe.part("error").content))
                else Text(help, style = MaterialTheme.typography.bodySmall, color = recipe.part("supportingText").content)
            }
        }
    }
}
