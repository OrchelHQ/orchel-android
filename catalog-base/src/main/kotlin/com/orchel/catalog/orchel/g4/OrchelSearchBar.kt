package com.orchel.catalog.orchel.g4

import com.orchel.catalog.icons.iconRole
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import com.orchel.catalog.LocalOrchelTokens
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import com.orchel.catalog.g4.G4Strings
import com.orchel.catalog.g4.SearchBarComponent
import com.orchel.catalog.g4.SearchBarModel
import com.orchel.catalog.g4.rememberEchoedTextState
import com.orchel.catalog.orchel.partHeight
import com.orchel.catalog.partSurface
import com.orchel.catalog.recipe
import com.orchel.catalog.unstyled.focusRing
import androidx.compose.runtime.getValue
import androidx.compose.foundation.interaction.collectIsFocusedAsState

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `SearchBar` (parts `container`, `icon`, `input`,
 * `placeholder`, `clear`) on Compose foundation's `BasicTextField`: a field with the search icon, the
 * placeholder while empty (its name), a clear button while filled, the IME's search key raising
 * `action`, and a focus ring; what the person types is written to the bound value.
 */
internal object OrchelSearchBar : SearchBarComponent() {
    @Composable
    override fun A2uiComponentScope.DrawSearchBar(model: SearchBarModel, modifier: Modifier) {
        val state = rememberEchoedTextState(model.value, model::change)
        val interactions = remember { MutableInteractionSource() }
        // Active (focused) is a state of the bar itself (core-components): its own edge, not a ring round it.
        val active by interactions.collectIsFocusedAsState()
        val recipe = recipe("SearchBar", states = setOfNotNull(if (state.text.isEmpty()) "empty" else "filled", "focused".takeIf { active }))
        val container = recipe.part("container")
        val focused = recipe.with("focused").part("container")
        val icon = recipe.part("icon")
        val input = recipe.part("input")
        val placeholder = recipe.part("placeholder")
        CompositionLocalProvider(LocalTextSelectionColors provides TextSelectionColors(handleColor = input.overlay, backgroundColor = input.overlay.copy(alpha = input.opacity ?: 1f))) {
            BasicTextField(
                state = state,
                modifier = modifier
                    .fillMaxWidth()
                    .focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing, shape = container.shape, offset = focused.focusRingWidth)
                    .partHeight(container)
                    .partSurface(container)
                    // census-batch-4 `enabled`: disabled, the whole bar at the pack's disabled opacity.
                    .alpha(if (model.enabled) 1f else LocalOrchelTokens.current.opacity.disabled),
                enabled = model.enabled,
                textStyle = input.text,
                cursorBrush = SolidColor(input.overlay),
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                onKeyboardAction = { model.submit() },
                interactionSource = interactions,
                decorator = { field ->
                    Row(
                        Modifier.padding(start = container.paddingX, end = recipe.part("containerEnd").paddingX),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(container.gap),
                    ) {
                        OrchelG4Icon(iconRole("search"), icon.content, icon.iconSize)
                        Box(Modifier.weight(1f).padding(vertical = input.paddingY), contentAlignment = Alignment.CenterStart) {
                            if (state.text.isEmpty()) OrchelG4Text(model.placeholder, placeholder.type, placeholder.content, maxLines = 1)
                            field()
                        }
                        if (state.text.isNotEmpty()) OrchelG4IconButton(iconRole("close"), G4Strings.CLEAR_SEARCH, { state.clearText() }, recipe, "clear", enabled = model.enabled)
                    }
                },
            )
        }
    }
}
