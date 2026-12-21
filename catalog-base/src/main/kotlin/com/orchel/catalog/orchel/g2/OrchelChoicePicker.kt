package com.orchel.catalog.orchel.g2

import com.orchel.catalog.icons.iconRole
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.takeOrElse
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.orchel.catalog.orchel.packShadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.draw.alpha
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.Recipe
import com.orchel.catalog.g2.ChoiceWheel
import com.orchel.catalog.g2.ErrorLine
import com.orchel.catalog.g2.ChoiceOption
import com.orchel.catalog.g2.ChoicePickerComponent
import com.orchel.catalog.g2.ChoicePickerModel
import com.orchel.catalog.g2.pickerGroup
import com.orchel.catalog.g2.ChoiceStyle
import com.orchel.catalog.g2.choiceCollection
import com.orchel.catalog.g2.choiceItem
import com.orchel.catalog.overlay.Overlay
import com.orchel.catalog.overlay.OverlayKind
import com.orchel.catalog.overlay.overlayTrigger
import com.orchel.catalog.overlay.rememberOverlayTrigger
import com.orchel.catalog.orchel.partHeight
import com.orchel.catalog.partSurface
import com.orchel.catalog.recipe
import com.orchel.catalog.unstyled.TextInput
import com.orchel.catalog.unstyled.UnstyledTextField
import com.orchel.catalog.unstyled.focusRing

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `ChoicePicker` (parts `label`, `filter`, `options`) on
 * Compose foundation, by `displayStyle`: toggleable rows with a box (`checkbox`), pills like the
 * pack's Chip (`chips`), selectable rows with a ring (`radio`, a selectable group), a connected row
 * of segments (`segmented`), or a field that opens its options through the surface's overlay host
 * (`dropdown`, kind ANCHORED; the field is a drop-down list announcing the selection, with expand
 * and collapse). Each option is at least the recipe's `minHeight` and announces its position; a
 * filterable picker gets a filter field (inside the dropdown's overlay for `dropdown`). An option's
 * details (`optionsRow`, `optionsChip`, `optionsSegment`, `optionsMenuItem`) are parts over `options`.
 * catalog-range: `enabled` false makes every option inert and the picker drawn at the pack's disabled
 * opacity (its recipe's `disabled` names no colours); `error` draws `invalid` and the `error` line,
 * announced; `wheel` is a snapping list ([ChoiceWheel]).
 */
internal object OrchelChoicePicker : ChoicePickerComponent() {

    private fun variantOf(model: ChoicePickerModel) = if (model.multiple) "multipleSelection" else "mutuallyExclusive"

    /** The recipe for [model]'s selection mode, or for one option of it when [selected] is given. */
    @Composable
    private fun pickerRecipe(model: ChoicePickerModel, selected: Boolean? = null): Recipe =
        recipe("ChoicePicker", variantOf(model), setOfNotNull("selected".takeIf { selected == true }, "unselected".takeIf { selected == false }, *model.states()))

    /** The picker's own states (catalog-range): `disabled` and `invalid`. */
    private fun ChoicePickerModel.states(): Array<String> = listOfNotNull("disabled".takeUnless { enabled }, "invalid".takeIf { invalid }).toTypedArray()

    @Composable
    override fun Draw(model: ChoicePickerModel, modifier: Modifier) {
        val recipe = pickerRecipe(model)
        val filter = rememberTextFieldState()
        // Disabled, the whole picker at the pack's disabled opacity (its recipe names no disabled colours) and inert.
        val dim = if (model.enabled) 1f else LocalOrchelTokens.current.opacity.disabled
        Column(modifier.pickerGroup(model), verticalArrangement = Arrangement.spacedBy(recipe.part("options").gap)) {
            if (model.style == ChoiceStyle.DROPDOWN) {
                Box(Modifier.alpha(dim)) { Dropdown(model, filter) }
                model.error?.let { ErrorLine(it, recipe.part("error").text) }
                return@Column
            }
            val label = recipe.part("label")
            Column(Modifier.alpha(dim), verticalArrangement = Arrangement.spacedBy(recipe.part("options").gap)) {
            model.label?.let { Label(it, label.type, label.content, Modifier.semantics { heading() }) }
            if (model.filterable) FilterField(filter, model)
            val shown = model.filtered(filter.text.toString())
            when (model.style) {
                ChoiceStyle.CHECKBOX -> Column(Modifier.choiceCollection(shown.size)) {
                    shown.forEachIndexed { index, option -> OptionRow(model, option, index, Role.Checkbox) }
                }
                ChoiceStyle.RADIO -> Column(Modifier.selectableGroup().choiceCollection(shown.size)) {
                    shown.forEachIndexed { index, option -> OptionRow(model, option, index, Role.RadioButton) }
                }
                ChoiceStyle.CHIPS -> Chips(model, shown)
                ChoiceStyle.SEGMENTED -> Segments(model, shown)
                ChoiceStyle.WHEEL -> Wheel(model, recipe)
                ChoiceStyle.DROPDOWN -> Unit
            }
            }
            // catalog-range `error`: the recipe's `error` part under the options, announced when it appears.
            model.error?.let { ErrorLine(it, recipe.part("error").text) }
        }
    }

    /**
     * catalog-range `wheel`: a snapping list ([ChoiceWheel]) drawn from the recipe: the chosen row in
     * `optionsWheel`, the others in its type and the filter label's colour, the centre marked in the
     * filter's edge colour and width; each row the options' height.
     */
    @Composable
    private fun Wheel(model: ChoicePickerModel, recipe: Recipe) {
        val wheel = recipe.part("optionsWheel")
        val filter = recipe.part("filter")
        ChoiceWheel(
            model,
            chosen = wheel.text,
            other = wheel.type.copy(color = recipe.part("filterLabel").content),
            rowHeight = recipe.part("options").minHeight,
            rule = filter.border,
            ruleWidth = filter.borderWidth,
        )
    }

    /** A row option: the whole row is the target; a box for [Role.Checkbox] (toggleable), a ring for [Role.RadioButton] (selectable). */
    @Composable
    private fun OptionRow(model: ChoicePickerModel, option: ChoiceOption, index: Int, role: Role) {
        val selected = model.isSelected(option)
        val recipe = pickerRecipe(model, selected)
        val row = recipe.part("optionsRow")
        val icon = recipe.part("optionsIcon")
        val focused = recipe.with("focused").part("optionsRow")
        val interactions = remember { MutableInteractionSource() }
        val activation = if (role == Role.Checkbox) {
            Modifier.toggleable(value = selected, interactionSource = interactions, indication = recipe.indication("optionsRow"), enabled = model.enabled, role = role, onValueChange = { model.onSelect(option.value) })
        } else {
            Modifier.selectable(selected = selected, interactionSource = interactions, indication = recipe.indication("optionsRow"), enabled = model.enabled, role = role, onClick = { model.onSelect(option.value) })
        }
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = row.minHeight)
                .focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing, shape = row.shape)
                .then(activation)
                .choiceItem(index),
            horizontalArrangement = Arrangement.spacedBy(row.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val control = recipe.part(if (role == Role.Checkbox) "optionsCheckbox" else "optionsRadio")
            // The control sits on the keyline; the full-width row is the touch target (design-foundations).
            Box(Modifier.size(control.width, control.minHeight), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(control.width, control.height).background(control.background, control.shape).border(control.borderWidth, control.border, control.shape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        if (role == Role.Checkbox) Glyph(iconRole("check"), control.content, size = control.iconSize)
                        else Box(Modifier.size(control.iconSize).background(control.content, control.shape))
                    }
                }
            }
            Glyph(option.icon, icon.content, size = icon.iconSize)
            Label(option.label, row.type, row.content)
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun Chips(model: ChoicePickerModel, shown: List<ChoiceOption>) {
        FlowRow(
            Modifier.choiceCollection(shown.size, horizontal = true).then(if (model.multiple) Modifier else Modifier.selectableGroup()),
            horizontalArrangement = Arrangement.spacedBy(pickerRecipe(model).part("optionsChipGroup").gap),
        ) {
            shown.forEachIndexed { index, option ->
                val recipe = pickerRecipe(model, model.isSelected(option))
                val chip = recipe.part("optionsChip")
                val interactions = remember { MutableInteractionSource() }
                Box(
                    Modifier
                        .sizeIn(minHeight = chip.minHeight)
                        .selectable(
                            selected = model.isSelected(option),
                            interactionSource = interactions,
                            indication = null,
                            enabled = model.enabled,
                            role = if (model.multiple) Role.Checkbox else Role.RadioButton,
                            onClick = { model.onSelect(option.value) },
                        )
                        .choiceItem(index, horizontal = true),
                    contentAlignment = Alignment.Center,
                ) {
                    OrchelChip.Pill(
                        option.label, option.icon, model.isSelected(option), interactions,
                        chip, recipe.part("optionsChipIcon"), chip, recipe.with("focused").part("optionsChip"), recipe.indication("optionsChip"),
                    )
                }
            }
        }
    }

    @Composable
    private fun Segments(model: ChoicePickerModel, shown: List<ChoiceOption>) {
        // A segmented control (design-foundations): one `optionsSegmentTrack`, the selected segment raised
        // in `surface` (its `selected` state), no outlines and no check mark.
        val track = pickerRecipe(model).part("optionsSegmentTrack")
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = track.height)
                .partSurface(track)
                .padding(horizontal = track.paddingX, vertical = track.paddingY)
                .height(IntrinsicSize.Min)
                .choiceCollection(shown.size, horizontal = true)
                .then(if (model.multiple) Modifier else Modifier.selectableGroup()),
        ) {
            shown.forEachIndexed { index, option ->
                val selected = model.isSelected(option)
                val recipe = pickerRecipe(model, selected)
                val segment = recipe.part("optionsSegment")
                val focused = recipe.with("focused").part("optionsSegment")
                val shape = segment.shape
                val interactions = remember { MutableInteractionSource() }
                val activation = if (model.multiple) {
                    Modifier.toggleable(value = selected, interactionSource = interactions, indication = recipe.indication("optionsSegment"), enabled = model.enabled, role = Role.Checkbox, onValueChange = { model.onSelect(option.value) })
                } else {
                    Modifier.selectable(selected = selected, interactionSource = interactions, indication = recipe.indication("optionsSegment"), enabled = model.enabled, role = Role.RadioButton, onClick = { model.onSelect(option.value) })
                }
                Row(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        // The segment's own height (`comp.segmentedControl.segmentHeight`) inside the track's.
                        .heightIn(min = segment.height)
                        .packShadow(segment.elevation, shape)
                        .focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing, shape = shape, offset = focused.focusRingWidth)
                        .partSurface(segment, shape)
                        .then(activation)
                        .choiceItem(index, horizontal = true)
                        .padding(horizontal = segment.paddingX),
                    horizontalArrangement = Arrangement.spacedBy(segment.gap, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Glyph(option.icon, segment.content, size = segment.iconSize)
                    Label(option.label, segment.type, segment.content)
                }
            }
        }
    }

    /** The dropdown: a field showing the selection that opens the options, anchored to it, in the overlay host. */
    @Composable
    private fun Dropdown(model: ChoicePickerModel, filter: TextFieldState) {
        var expanded by remember { mutableStateOf(false) }
        val recipe = recipe("ChoicePicker", variantOf(model), setOf(if (expanded) "expanded" else "collapsed", *model.states()))
        val field = recipe.part("optionsDropdownField")
        val fieldLabel = recipe.part("optionsDropdownLabel")
        val arrow = recipe.part("optionsDropdownArrow")
        val focused = recipe.with("focused").part("optionsDropdownField")
        val trigger = rememberOverlayTrigger()
        val interactions = remember { MutableInteractionSource() }
        val summary = model.summary
        val name = model.label ?: "Choose"
        // Like a TextField, the label sits above the field (design-foundations).
        Column(verticalArrangement = Arrangement.spacedBy(recipe.part("label").gap.takeOrElse { fieldLabel.gap })) {
        model.label?.let { Label(it, recipe.part("label").type, recipe.part("label").content, Modifier.clearAndSetSemantics {}) }
        Row(
            Modifier
                .fillMaxWidth()
                .overlayTrigger(trigger)
                .focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing, shape = field.shape, offset = focused.focusRingWidth)
                .partHeight(field)
                .partSurface(field)
                .clickable(interactionSource = interactions, indication = recipe.indication("optionsDropdownField"), enabled = model.enabled, role = Role.DropdownList) { expanded = !expanded }
                .semantics(mergeDescendants = true) {
                    contentDescription = name
                    stateDescription = summary.ifEmpty { "None selected" }
                    if (expanded) collapse { expanded = false; true } else if (model.enabled) expand { expanded = true; true }
                }
                .padding(horizontal = field.paddingX, vertical = field.paddingY),
            horizontalArrangement = Arrangement.spacedBy(field.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(summary, field.type, field.content, Modifier.weight(1f).clearAndSetSemantics {})
            Glyph(iconRole(if (expanded) "arrowDropUp" else "arrowDropDown"), arrow.content, size = arrow.iconSize)
        }
        }
        Overlay(open = expanded, onDismiss = { expanded = false }, kind = OverlayKind.ANCHORED, title = name, trigger = trigger) {
            val shown = model.filtered(filter.text.toString())
            val menu = recipe.part("optionsMenu")
            Column(
                Modifier
                    .widthIn(min = menu.minWidth, max = menu.width)
                    .padding(top = recipe.part("optionsMenuOuter").paddingY)
                    .packShadow(menu.elevation, menu.shape)
                    .clip(menu.shape)
                    .background(menu.background, menu.shape)
                    .border(menu.borderWidth, menu.border, menu.shape)
                    .padding(vertical = menu.paddingY),
            ) {
                if (model.filterable) Box(Modifier.padding(horizontal = recipe.part("filterOuter").paddingX)) { FilterField(filter, model) }
                Column(Modifier.verticalScroll(rememberScrollState()).choiceCollection(shown.size)) {
                    shown.forEachIndexed { index, option ->
                        val selected = model.isSelected(option)
                        val itemRecipe = pickerRecipe(model, selected)
                        val item = itemRecipe.part("optionsMenuItem")
                        val icon = itemRecipe.part("optionsMenuIcon")
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = item.minHeight)
                                .clickable(indication = itemRecipe.indication("optionsMenuItem"), interactionSource = null) {
                                    model.onSelect(option.value)
                                    if (!model.multiple) expanded = false
                                }
                                .semantics { this.selected = selected }
                                .choiceItem(index)
                                .padding(horizontal = item.paddingX),
                            horizontalArrangement = Arrangement.spacedBy(item.gap),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(icon.iconSize)) { Glyph(if (selected) iconRole("check") else option.icon, icon.content, size = icon.iconSize) }
                            Label(option.label, item.type, item.content)
                        }
                    }
                }
            }
        }
    }

    /** The filter field: narrows the options shown as the person types; nothing is written. */
    @Composable
    private fun FilterField(state: TextFieldState, model: ChoicePickerModel) {
        val recipe = pickerRecipe(model)
        val filter = recipe.part("filter")
        val icon = recipe.part("filterIcon")
        val filterLabel = recipe.part("filterLabel")
        val focused = recipe.with("focused").part("filter")
        val interactions = remember { MutableInteractionSource() }
        UnstyledTextField(
            state = state,
            cursorBrush = SolidColor(filter.overlay),
            selectionColors = selectionColors(filter),
            textStyle = filter.type,
            textColor = filter.content,
            lineLimits = TextFieldLineLimits.SingleLine,
            interactionSource = interactions,
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing, shape = filter.shape, offset = focused.focusRingWidth)
                    .partHeight(filter)
                    .border(filter.borderWidth, filter.border, filter.shape)
                    .padding(horizontal = filter.paddingX, vertical = filter.paddingY),
                horizontalArrangement = Arrangement.spacedBy(filter.gap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph(iconRole("search"), icon.content, size = icon.iconSize)
                Column(Modifier.weight(1f)) {
                    Label(listOfNotNull("Filter", model.label).joinToString(" "), filterLabel.type, filterLabel.content)
                    TextInput(Modifier.fillMaxWidth())
                }
            }
        }
    }
}
