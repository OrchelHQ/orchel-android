package com.orchel.catalog.material

import com.orchel.catalog.CatalogGroup
import com.orchel.catalog.PackGroup
import com.orchel.catalog.material.g2.MaterialButton
import com.orchel.catalog.material.g2.MaterialButtonGroup
import com.orchel.catalog.material.g2.MaterialCheckBox
import com.orchel.catalog.material.g2.MaterialChip
import com.orchel.catalog.material.g2.MaterialChoicePicker
import com.orchel.catalog.material.g2.MaterialLink
import com.orchel.catalog.material.g2.MaterialRating
import com.orchel.catalog.material.g2.MaterialSlider
import com.orchel.catalog.material.g2.MaterialSplitButton
import com.orchel.catalog.material.g2.MaterialStepper
import com.orchel.catalog.material.g2.MaterialSwitch
import com.orchel.catalog.material.g2.MaterialTextField

/**
 * [com.orchel.catalog.Material3Pack]'s actions and inputs (group G2), on Material 3's composables.
 * Each is Orchel's own component (its property schema the catalog's, in `com.orchel.catalog.g2`)
 * drawn by Material; Button and TextField no longer extend A2UI's basic-catalog components, whose
 * schemas refuse the catalog's variants.
 */
internal val MaterialG2 = PackGroup.of(
    CatalogGroup.G2,
    implemented = listOf(
        MaterialButton, MaterialButtonGroup, MaterialLink, MaterialChip, MaterialTextField, MaterialCheckBox,
        MaterialSwitch, MaterialChoicePicker, MaterialSlider, MaterialStepper, MaterialRating, MaterialSplitButton,
    ),
    drawnParts = mapOf(
        // Material's Button, FilledTonalButton, OutlinedButton, TextButton, IconButton or FAB, its icon and child.
        "Button" to setOf("container", "icon", "label"),
        // A row of the Buttons (connected: equal widths, inner corners squared), or a wrapping flow.
        "ButtonGroup" to setOf("container", "buttons"),
        // Material Text with a link annotation, underlined, and an external marker.
        "Link" to setOf("label"),
        // FilterChip or AssistChip: the outline, the icon (a check when selected), the label and the remove target.
        "Chip" to setOf("container", "icon", "label", "remove"),
        // OutlinedTextField: the outline, floating label, input, placeholder, supporting text with counter and the error.
        "TextField" to setOf("container", "label", "input", "placeholder", "supportingText", "error"),
        // TriStateCheckbox in a toggleable row with its label.
        "CheckBox" to setOf("box", "label"),
        // Material Switch beside its label.
        "Switch" to setOf("track", "thumb", "label"),
        // Checkbox, RadioButton, FilterChip, SegmentedButton rows or an ExposedDropdownMenuBox; label and filter field.
        "ChoicePicker" to setOf("label", "filter", "options", "error"),
        // Material Slider or RangeSlider: track, thumbs, tick stops, and the label with the value.
        "Slider" to setOf("label", "track", "thumb", "thumbEnd", "ticks"),
        // Label, two OutlinedIconButtons and the value between them (a Surface pill when compact), or the empty Button.
        "Stepper" to setOf("label", "decrement", "value", "increment", "empty"),
        // Star icons, each a 48 dp target, and the label.
        "Rating" to setOf("label", "stars"),
        // SplitButtonLayout: the leading button (its icon and label) and the trailing button opening the menu.
        "SplitButton" to setOf("container", "primary", "label", "icon", "trailing", "menu"),
    ),
)
