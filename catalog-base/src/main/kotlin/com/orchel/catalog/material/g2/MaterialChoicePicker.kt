package com.orchel.catalog.material.g2

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MultiChoiceSegmentedButtonRow
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `ChoicePicker` (parts `label`, `filter`, `options`) on
 * Material 3, by `displayStyle`: rows of `Checkbox` (toggleable rows), `FilterChip`s in a flow,
 * rows of `RadioButton` (selectable rows in a selectable group), an `ExposedDropdownMenuBox`
 * (editable, as a filter, when `filterable`), or a `SingleChoiceSegmentedButtonRow` /
 * `MultiChoiceSegmentedButtonRow`. Every option is at least the recipe's `minHeight` and announces
 * its position, n of m; a filterable picker other than the dropdown gets a filter field above its
 * options. catalog-range: `enabled` false is each Material control's own disabled state, their labels
 * at the pack's disabled opacity; `error` is the recipe's `error` line under the options, announced
 * (and the dropdown field's error state); `wheel` is a snapping list ([ChoiceWheel]), Material having
 * no wheel picker.
 */
internal object MaterialChoicePicker : ChoicePickerComponent() {

    /** The recipe for [model]'s selection mode, or for one state of an option when [selected] is given. */
    @Composable
    private fun pickerRecipe(model: ChoicePickerModel, selected: Boolean? = null): Recipe =
        recipe("ChoicePicker",
            if (model.multiple) "multipleSelection" else "mutuallyExclusive",
            setOfNotNull("selected".takeIf { selected == true }, "unselected".takeIf { selected == false }, "disabled".takeUnless { model.enabled }, "invalid".takeIf { model.invalid }),
        )

    @Composable
    override fun Draw(model: ChoicePickerModel, modifier: Modifier) {
        val recipe = pickerRecipe(model)
        if (model.style == ChoiceStyle.DROPDOWN) {
            Column(modifier.pickerGroup(model), verticalArrangement = Arrangement.spacedBy(recipe.part("options").gap)) {
                Dropdown(model, Modifier)
                ErrorText(model, recipe)
            }
            return
        }
        val filter = rememberTextFieldState()
        Column(modifier.pickerGroup(model), verticalArrangement = Arrangement.spacedBy(recipe.part("options").gap)) {
            model.label?.let { Text(it, style = recipe.part("label").type, modifier = Modifier.semantics { heading() }.alpha(model.alpha())) }
            if (model.filterable) Filter(filter, model)
            val shown = model.filtered(filter.text.toString())
            when (model.style) {
                ChoiceStyle.CHECKBOX -> Checkboxes(model, shown)
                ChoiceStyle.CHIPS -> Chips(model, shown)
                ChoiceStyle.RADIO -> Radios(model, shown)
                ChoiceStyle.SEGMENTED -> Segments(model, shown)
                ChoiceStyle.WHEEL -> Wheel(model, recipe)
                ChoiceStyle.DROPDOWN -> Unit
            }
            ErrorText(model, recipe)
        }
    }

    /** The disabled opacity of what Material's controls don't dim themselves (labels), from the pack. */
    @Composable
    private fun ChoicePickerModel.alpha(): Float = if (enabled) 1f else LocalOrchelTokens.current.opacity.disabled

    /** catalog-range `error`: the recipe's `error` part under the options, announced when it appears. */
    @Composable
    private fun ErrorText(model: ChoicePickerModel, recipe: Recipe) {
        val error = model.error ?: return
        // A disabled group's error line is dimmed with its labels (renderer-parity), as Material dims its controls.
        ErrorLine(error, recipe.part("error").text, Modifier.alpha(model.alpha()))
    }

    /**
     * catalog-range `wheel`: Material has no wheel picker, so a snapping list ([ChoiceWheel]) drawn from
     * the recipe: the chosen row in `optionsWheel`, the others in its type and the filter label's colour,
     * the centre marked in the filter's edge colour at the chip edge's width; each row the options' height.
     */
    @Composable
    private fun Wheel(model: ChoicePickerModel, recipe: Recipe) {
        val wheel = recipe.part("optionsWheel")
        ChoiceWheel(
            model,
            chosen = wheel.text,
            other = wheel.type.copy(color = recipe.part("filterLabel").content),
            rowHeight = recipe.part("options").minHeight,
            rule = recipe.part("filter").border,
            ruleWidth = recipe.part("optionsChip").borderWidth,
            modifier = Modifier.alpha(model.alpha()),
        )
    }

    @Composable
    private fun Filter(state: TextFieldState, model: ChoicePickerModel) {
        OutlinedTextField(
            state = state,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(listOfNotNull("Filter", model.label).joinToString(" ")) },
            leadingIcon = { catalogIcon(iconRole("search"))?.let { Icon(it, contentDescription = null) } },
            lineLimits = TextFieldLineLimits.SingleLine,
            enabled = model.enabled,
            colors = fieldColors(model, "filter", "filterLabel"),
        )
    }

    @Composable
    private fun Checkboxes(model: ChoicePickerModel, shown: List<ChoiceOption>) {
        val on = pickerRecipe(model, selected = true).part("optionsCheckbox")
        val off = pickerRecipe(model, selected = false).part("optionsCheckbox")
        val row = pickerRecipe(model).part("optionsRow")
        Column(Modifier.choiceCollection(shown.size).then(if (model.multiple) Modifier else Modifier.selectableGroup())) {
            shown.forEachIndexed { index, option ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = row.minHeight)
                        .toggleable(value = model.isSelected(option), enabled = model.enabled, role = Role.Checkbox, onValueChange = { model.onSelect(option.value) })
                        .choiceItem(index),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = model.isSelected(option),
                        onCheckedChange = null,
                        enabled = model.enabled,
                        checkmarkStroke = checkmarkStroke(),
                        outlineStroke = outlineStroke(if (model.isSelected(option)) on.borderWidth else off.borderWidth),
                        colors = checkboxColors(on, off),
                        modifier = Modifier.padding(horizontal = row.paddingX),
                    )
                    OptionLabel(model, option)
                }
            }
        }
    }

    @Composable
    private fun Radios(model: ChoicePickerModel, shown: List<ChoiceOption>) {
        val on = pickerRecipe(model, selected = true).part("optionsRadio")
        val off = pickerRecipe(model, selected = false).part("optionsRadio")
        val row = pickerRecipe(model).part("optionsRow")
        Column(Modifier.selectableGroup().choiceCollection(shown.size)) {
            shown.forEachIndexed { index, option ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = row.minHeight)
                        .selectable(selected = model.isSelected(option), enabled = model.enabled, role = Role.RadioButton, onClick = { model.onSelect(option.value) })
                        .choiceItem(index),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = model.isSelected(option),
                        onClick = null,
                        enabled = model.enabled,
                        colors = RadioButtonDefaults.colors(selectedColor = on.border, unselectedColor = off.border),
                        modifier = Modifier.padding(horizontal = row.paddingX),
                    )
                    OptionLabel(model, option)
                }
            }
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun Chips(model: ChoicePickerModel, shown: List<ChoiceOption>) {
        val on = pickerRecipe(model, selected = true)
        val off = pickerRecipe(model, selected = false)
        val chipOn = on.part("optionsChip")
        val chipOff = off.part("optionsChip")
        FlowRow(
            Modifier.choiceCollection(shown.size, horizontal = true).then(if (model.multiple) Modifier else Modifier.selectableGroup()),
            horizontalArrangement = Arrangement.spacedBy(off.part("optionsChipGroup").gap),
        ) {
            shown.forEachIndexed { index, option ->
                val selected = model.isSelected(option)
                FilterChip(
                    selected = selected,
                    onClick = { model.onSelect(option.value) },
                    label = { Text(option.label) },
                    enabled = model.enabled,
                    modifier = Modifier
                        .semantics { if (!model.multiple) role = Role.RadioButton }
                        .choiceItem(index, horizontal = true),
                    leadingIcon = (if (selected) iconRole("check") else option.icon)?.let { name ->
                        { catalogIcon(name)?.let { Icon(it, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) } }
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = chipOff.background,
                        selectedContainerColor = chipOn.background,
                        selectedLabelColor = chipOn.content,
                        selectedLeadingIconColor = on.part("optionsChipIcon").content,
                        labelColor = chipOff.content,
                        iconColor = off.part("optionsChipIcon").content,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = chipOff.border,
                        selectedBorderColor = chipOn.border,
                        borderWidth = chipOff.borderWidth,
                        selectedBorderWidth = chipOn.borderWidth,
                    ),
                )
            }
        }
    }

    @Composable
    private fun Segments(model: ChoicePickerModel, shown: List<ChoiceOption>) {
        val on = pickerRecipe(model, selected = true).part("optionsSegment")
        val off = pickerRecipe(model, selected = false).part("optionsSegment")
        val segmentColors = SegmentedButtonDefaults.colors(
            activeContainerColor = on.background,
            activeContentColor = on.content,
            activeBorderColor = on.border,
            inactiveContainerColor = off.background,
            inactiveContentColor = off.content,
            inactiveBorderColor = off.border,
        )
        val height = Modifier.heightIn(min = off.minHeight)
        if (model.multiple) {
            MultiChoiceSegmentedButtonRow(Modifier.fillMaxWidth().choiceCollection(shown.size, horizontal = true)) {
                shown.forEachIndexed { index, option ->
                    SegmentedButton(
                        checked = model.isSelected(option),
                        onCheckedChange = { model.onSelect(option.value) },
                        shape = SegmentedButtonDefaults.itemShape(index, shown.size),
                        modifier = height.choiceItem(index, horizontal = true),
                        enabled = model.enabled,
                        colors = segmentColors,
                        border = (if (model.isSelected(option)) on else off).let { SegmentedButtonDefaults.borderStroke(it.border, it.borderWidth) },
                        icon = { SegmentIcon(option, model.isSelected(option)) },
                    ) { Text(option.label) }
                }
            }
        } else {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().choiceCollection(shown.size, horizontal = true)) {
                shown.forEachIndexed { index, option ->
                    SegmentedButton(
                        selected = model.isSelected(option),
                        onClick = { model.onSelect(option.value) },
                        shape = SegmentedButtonDefaults.itemShape(index, shown.size),
                        modifier = height.choiceItem(index, horizontal = true),
                        enabled = model.enabled,
                        colors = segmentColors,
                        border = (if (model.isSelected(option)) on else off).let { SegmentedButtonDefaults.borderStroke(it.border, it.borderWidth) },
                        icon = { SegmentIcon(option, model.isSelected(option)) },
                    ) { Text(option.label) }
                }
            }
        }
    }

    @Composable
    private fun SegmentIcon(option: ChoiceOption, selected: Boolean) {
        val icon = (if (selected) iconRole("check") else option.icon)?.let { catalogIcon(it) } ?: return
        Icon(icon, contentDescription = null, modifier = Modifier.size(SegmentedButtonDefaults.IconSize))
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun Dropdown(model: ChoicePickerModel, modifier: Modifier) {
        var expanded by remember { mutableStateOf(false) }
        val query = rememberTextFieldState(model.summary)
        // The editable field shows the selection while collapsed; typing filters the options.
        LaunchedEffect(model.summary, expanded) { if (!expanded && query.text.toString() != model.summary) query.setTextAndPlaceCursorAtEnd(model.summary) }
        val typed = query.text.toString()
        val shown = if (model.filterable && typed != model.summary) model.filtered(typed) else model.options
        val label = model.label
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it && model.enabled }, modifier = modifier) {
            if (model.filterable) {
                OutlinedTextField(
                    state = query,
                    modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable).fillMaxWidth(),
                    label = label?.let { { Text(it) } },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    enabled = model.enabled,
                    isError = model.invalid,
                    colors = fieldColors(model, "optionsDropdownField", "optionsDropdownLabel"),
                )
            } else {
                OutlinedTextField(
                    value = model.summary,
                    onValueChange = {},
                    readOnly = true,
                    modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                    label = label?.let { { Text(it) } },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                    singleLine = true,
                    enabled = model.enabled,
                    isError = model.invalid,
                    colors = fieldColors(model, "optionsDropdownField", "optionsDropdownLabel"),
                )
            }
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, modifier = Modifier.choiceCollection(shown.size)) {
                shown.forEachIndexed { index, option ->
                    val selected = model.isSelected(option)
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        onClick = {
                            model.onSelect(option.value)
                            if (!model.multiple) expanded = false
                        },
                        modifier = Modifier.semantics { this.selected = selected }.choiceItem(index),
                        leadingIcon = (if (selected) iconRole("check") else option.icon)?.let { name -> { catalogIcon(name)?.let { Icon(it, contentDescription = null) } } },
                        contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                    )
                }
            }
        }
    }

    @Composable
    private fun OptionLabel(model: ChoicePickerModel, option: ChoiceOption) {
        val recipe = pickerRecipe(model)
        val icon = recipe.part("optionsIcon")
        val glyph = icon.iconSize
        Row(Modifier.alpha(model.alpha()), horizontalArrangement = Arrangement.spacedBy(icon.gap), verticalAlignment = Alignment.CenterVertically) {
            option.icon?.let { name -> catalogIcon(name)?.let { Icon(it, contentDescription = null, modifier = Modifier.size(glyph)) } }
            Text(option.label, style = recipe.part("optionsRow").type)
        }
    }

    /** A field's colours from the recipe's [field] and [label] parts, focused and not. */
    @Composable
    private fun fieldColors(model: ChoicePickerModel, field: String, label: String): TextFieldColors {
        val recipe = pickerRecipe(model)
        val focused = recipe.with("focused")
        return OutlinedTextFieldDefaults.colors(
            unfocusedBorderColor = recipe.part(field).border,
            focusedBorderColor = focused.part(field).border,
            unfocusedLabelColor = recipe.part(label).content,
            focusedLabelColor = focused.part(label).content,
            errorBorderColor = recipe.part("error").content,
            errorLabelColor = recipe.part("error").content,
        )
    }
}
