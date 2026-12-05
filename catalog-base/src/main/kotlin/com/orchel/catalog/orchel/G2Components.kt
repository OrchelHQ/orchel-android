package com.orchel.catalog.orchel

import com.orchel.catalog.CatalogGroup
import com.orchel.catalog.PackGroup
import com.orchel.catalog.orchel.g2.OrchelButton
import com.orchel.catalog.orchel.g2.OrchelButtonGroup
import com.orchel.catalog.orchel.g2.OrchelCheckBox
import com.orchel.catalog.orchel.g2.OrchelChip
import com.orchel.catalog.orchel.g2.OrchelChoicePicker
import com.orchel.catalog.orchel.g2.OrchelLink
import com.orchel.catalog.orchel.g2.OrchelRating
import com.orchel.catalog.orchel.g2.OrchelSlider
import com.orchel.catalog.orchel.g2.OrchelSplitButton
import com.orchel.catalog.orchel.g2.OrchelStepper
import com.orchel.catalog.orchel.g2.OrchelSwitch
import com.orchel.catalog.orchel.g2.OrchelTextField

/**
 * [OrchelPack]'s actions and inputs (group G2), on Compose foundation, the pack's tokens and the
 * copied Compose Unstyled primitives (UnstyledButton, UnstyledTextField, UnstyledTriStateCheckbox,
 * UnstyledSwitch). Each is Orchel's own component from `com.orchel.catalog.g2`, drawn by this pack.
 */
internal val OrchelG2 = PackGroup.of(
    CatalogGroup.G2,
    implemented = listOf(
        OrchelButton, OrchelButtonGroup, OrchelLink, OrchelChip, OrchelTextField, OrchelCheckBox,
        OrchelSwitch, OrchelChoicePicker, OrchelSlider, OrchelStepper, OrchelRating, OrchelSplitButton,
    ),
    drawnParts = mapOf(
        // UnstyledButton: the container (filled, tonal, outlined, bare, round or fab), the icon and the child.
        "Button" to setOf("container", "icon", "label"),
        // A row of the Buttons (connected: equal widths, inner corners squared), or a wrapping flow.
        "ButtonGroup" to setOf("container", "buttons"),
        // BasicText with a link annotation, underlined, and an external marker.
        "Link" to setOf("label"),
        // An outlined pill (container), its icon or check, the label and the remove target.
        "Chip" to setOf("container", "icon", "label", "remove"),
        // UnstyledTextField: the bordered container, label, input, placeholder, supporting text and counter, and the error.
        "TextField" to setOf("container", "label", "input", "placeholder", "supportingText", "error"),
        // UnstyledTriStateCheckbox: the box and the label.
        "CheckBox" to setOf("box", "label"),
        // UnstyledSwitch: track and thumb, after the label.
        "Switch" to setOf("track", "thumb", "label"),
        // Box, ring, pill or segment options, or a dropdown field and its anchored overlay; label and filter field.
        "ChoicePicker" to setOf("label", "filter", "options", "error"),
        // Foundation track with stops, one or two thumbs, and the label with the value.
        "Slider" to setOf("label", "track", "thumb", "thumbEnd", "ticks"),
        // Label, two round UnstyledButtons and the value between them (one pill when compact), or the empty button.
        "Stepper" to setOf("label", "decrement", "value", "increment", "empty"),
        // Star icons, each a 48 dp target, and the label.
        "Rating" to setOf("label", "stars"),
        // Two UnstyledButtons (the primary with its icon and label, the trailing chevron) and the anchored menu panel.
        "SplitButton" to setOf("container", "primary", "label", "icon", "trailing", "menu"),
    ),
)
