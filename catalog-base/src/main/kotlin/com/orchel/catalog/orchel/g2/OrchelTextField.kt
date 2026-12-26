package com.orchel.catalog.orchel.g2

import com.orchel.catalog.icons.iconRole
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalFocusManager
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.g2.CodeBoxes
import com.orchel.catalog.g2.ErrorLine
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.orchel.catalog.g2.TextFieldComponent
import com.orchel.catalog.g2.TextFieldModel
import com.orchel.catalog.g2.PasswordStrings
import com.orchel.catalog.g2.TextFieldVariant
import com.orchel.catalog.g2.counterText
import com.orchel.catalog.g2.keyboard
import com.orchel.catalog.g2.lineLimits
import com.orchel.catalog.g2.passwordMask
import com.orchel.catalog.g2.isPrivate
import com.orchel.catalog.g2.rememberEchoingTextFieldState
import com.orchel.catalog.g2.textFieldContentType
import com.orchel.catalog.orchel.partHeight
import com.orchel.catalog.partSurface
import com.orchel.catalog.recipe
import com.orchel.catalog.PartLook
import com.orchel.catalog.ref
import com.orchel.catalog.reportLooks
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.textLook
import com.orchel.catalog.unstyled.TextInput
import com.orchel.catalog.unstyled.UnstyledButton
import com.orchel.catalog.unstyled.UnstyledTextField

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `TextField` (parts `container`, `containerRule`, `label`,
 * `input`, `inputIcon`, `inputPrefix`, `inputSuffix`, `inputToggle`, `placeholder`, `supportingText`)
 * on Compose Unstyled's `UnstyledTextField`: the underlined field of the design brief (section 6,
 * core-components), the label above, then the field at the recipe's height with no fill and no
 * corners and one rule along its foot (`containerRule`, its `focused` colour and weight while
 * focused, which is the field's focus indicator), the placeholder while empty, a leading glyph
 * (`icon`, or the search glyph for `search`), a prefix and a suffix around the input that are never
 * part of the value, and for `password` the value masked with a show and hide toggle; under the rule
 * the supporting text with the `maxLength` counter, all merged into the field's node. The variant's
 * keyboard and IME action; what the person types is dispatched once and the hydrated echo never
 * moves the cursor. catalog-range: `error` draws the `invalid` state (the rule in the error colour)
 * and its text in the `error` part in place of the supporting text, announced; `enabled` false draws
 * `disabled` and takes no input; `readOnly` draws `readOnly`, selectable and never changed; `action` is
 * raised by the return key; `boxes` is one `inputBox` per character ([CodeBoxes]).
 */
internal object OrchelTextField : TextFieldComponent() {

    @Composable
    override fun Draw(model: TextFieldModel, modifier: Modifier) {
        val focus = LocalFocusManager.current
        val state = rememberEchoingTextFieldState(model.value, model.variant.isPrivate, model.onChange)
        val interactions = remember { MutableInteractionSource() }
        val focused by interactions.collectIsFocusedAsState()
        val empty by remember(state) { derivedStateOf { state.text.isEmpty() } }
        var revealed by rememberSaveable { mutableStateOf(false) }
        val invalid = model.contract.invalid
        val recipe = recipe("TextField", model.variant.wire,
            setOfNotNull(
                "focused".takeIf { focused },
                if (empty) "empty" else "filled",
                "invalid".takeIf { invalid },
                "disabled".takeUnless { model.enabled },
                "readOnly".takeIf { model.readOnly },
            ),
        )
        if (model.boxes != null) return Boxes(model, state, recipe, modifier)
        val container = recipe.part("container")
        val rule = recipe.part("containerRule")
        val input = recipe.part("input")
        val label = recipe.part("label")
        val icon = recipe.part("inputIcon")
        val prefix = recipe.part("inputPrefix")
        val suffix = recipe.part("inputSuffix")
        val placeholder = recipe.part("placeholder")
        val help = recipe.part("supportingText")
        val counter = recipe.part("supportingTextCounter")
        val max = model.maxLength
        val supporting = model.help
        val glyph = model.icon ?: iconRole("search").takeIf { model.variant == TextFieldVariant.SEARCH }
        UnstyledTextField(
            state = state,
            // The field is named by its label on its own node: the label drawn above it is part of the
            // field's node and leaves the screen first when a scroll cuts the field, and a field with
            // no words of its own is an unnamed edit box (ATF's SpeakableTextPresentCheck; a11y-audits).
            modifier = modifier.textFieldContentType(model.variant).semantics { contentDescription = model.label }.reportLooks {
                listOfNotNull(
                    label.textLook("label"),
                    input.textLook("input"),
                    if (empty && model.placeholder != null) placeholder.textLook("placeholder") else null,
                    if (invalid && supporting != null) recipe.part("error").textLook("error")
                    else if (supporting != null) help.textLook("supportingText") else null,
                )
            },
            enabled = model.enabled,
            readOnly = model.readOnly,
            cursorBrush = SolidColor(input.overlay),
            selectionColors = selectionColors(input),
            textStyle = input.type,
            textColor = input.content,
            lineLimits = model.variant.lineLimits,
            inputTransformation = max?.let { InputTransformation.maxLength(it) },
            outputTransformation = passwordMask(model.variant, revealed),
            keyboardOptions = model.variant.keyboard,
            // catalog-range `action`: the return key raises it; otherwise it leaves the field.
            onKeyboardAction = { if (!model.submit() && model.variant != TextFieldVariant.LONG_TEXT) focus.clearFocus() },
            interactionSource = interactions,
        ) {
            // The label above the field (design-foundations): `label` at `label.gap`, then the underlined
            // field at the recipe's visual `height` with the input inside, then help and counter.
            Column(verticalArrangement = Arrangement.spacedBy(help.gap)) {
                Label(model.label, label.type, label.content, Modifier.padding(bottom = (label.gap - help.gap).coerceAtLeast(0.dp)).semantics { hideFromAccessibility() }) // layout: the gap above the field less the column's
                Row(
                    Modifier
                        .widthIn(min = container.minWidth)
                        .partHeight(container)
                        .partSurface(container)
                        .reportLooks {
                            val ruled = rule.height.value > 0f
                            val look = container.surfaceLook("container", inset = true)
                            listOf(
                                if (!ruled) look else PartLook(
                                    part = look.part, fill = look.fill, radius = look.radius, shadow = look.shadow, opacity = look.opacity, padding = look.padding, gap = look.gap,
                                    // The field's edge is one rule along its foot, in the rule part's colour and weight.
                                    borderWidth = rule.height, borderColor = rule.background,
                                    source = look.source + listOfNotNull(rule.ref("height")?.let { "border.width" to it }, rule.ref("background")?.let { "border.colour" to it }),
                                ),
                            )
                        }
                        // One rule along the field's foot, in its state's colour and weight (core-components).
                        .drawBehind {
                            val weight = rule.height.toPx()
                            drawRect(rule.background, topLeft = Offset(0f, size.height - weight), size = Size(size.width, weight))
                        }
                        .padding(horizontal = container.paddingX, vertical = container.paddingY),
                    horizontalArrangement = Arrangement.spacedBy(container.gap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (glyph != null) Glyph(glyph, icon.content, size = icon.iconSize)
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(input.gap), verticalAlignment = Alignment.CenterVertically) {
                        model.prefix?.let { Label(it, prefix.type, prefix.content) }
                        TextInput(
                            Modifier.weight(1f),
                            placeholder = model.placeholder?.let { { Label(it, placeholder.type, placeholder.content) } },
                        )
                        model.suffix?.let { Label(it, suffix.type, suffix.content) }
                    }
                    if (model.variant == TextFieldVariant.PASSWORD) RevealToggle(revealed, recipe) { revealed = !revealed }
                }
                if (supporting != null || max != null) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = help.paddingX), horizontalArrangement = Arrangement.spacedBy(counter.gap)) {
                        // catalog-range `error`: in place of the supporting text, in the `error` part, announced when it appears.
                        if (invalid) ErrorLine(supporting.orEmpty(), recipe.part("error").text, Modifier.weight(1f))
                        else Label(supporting.orEmpty(), help.type, help.content, Modifier.weight(1f))
                        if (max != null) Label(counterText(state.text.length, max), counter.type, counter.content)
                    }
                }
            }
        }
    }

    /**
     * A box field (catalog-range `boxes`): the label above, then one box per character from the recipe's
     * `inputBox` (the next box edged as the focused rule, every box in the invalid rule's colour while
     * invalid), then the help line, as the underlined field's.
     */
    @Composable
    private fun Boxes(model: TextFieldModel, state: androidx.compose.foundation.text.input.TextFieldState, recipe: com.orchel.catalog.Recipe, modifier: Modifier) {
        val boxes = model.boxes ?: return
        val focus = LocalFocusManager.current
        val label = recipe.part("label")
        val help = recipe.part("supportingText")
        val active = recipe.with("focused").part("containerRule")
        Column(modifier, verticalArrangement = Arrangement.spacedBy(help.gap)) {
            Label(model.label, label.type, label.content, Modifier.padding(bottom = (label.gap - help.gap).coerceAtLeast(0.dp)).clearAndSetSemantics {}) // layout: the gap above the field less the column's
            CodeBoxes(
                state = state,
                count = boxes,
                box = recipe.part("inputBox"),
                gap = recipe.part("supportingTextCounter").gap,
                active = active.background,
                activeWidth = active.height,
                invalid = recipe.part("containerRule").background.takeIf { model.contract.invalid },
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
            val text = model.help
            if (text != null) {
                if (model.contract.invalid) ErrorLine(text, recipe.part("error").text, Modifier.padding(horizontal = help.paddingX))
                else Label(text, help.type, help.content, Modifier.padding(horizontal = help.paddingX))
            }
        }
    }

    /** A password's show and hide toggle (`inputToggle`): a button in the target's frame, named for what it does. */
    @Composable
    private fun RevealToggle(revealed: Boolean, recipe: com.orchel.catalog.Recipe, onToggle: () -> Unit) {
        val toggle = recipe.part("inputToggle")
        val interactions = remember { MutableInteractionSource() }
        UnstyledButton(
            onClick = onToggle,
            modifier = Modifier
                .sizeIn(minWidth = toggle.minWidth, minHeight = toggle.minHeight)
                .semantics { contentDescription = if (revealed) PasswordStrings.HIDE else PasswordStrings.SHOW },
            indication = recipe.indication("inputToggle", toggle.content),
            interactionSource = interactions,
            contentPadding = PaddingValues(),
        ) {
            Glyph(iconRole(if (revealed) "visibilityOff" else "visibility"), toggle.content, size = toggle.iconSize)
        }
    }
}
