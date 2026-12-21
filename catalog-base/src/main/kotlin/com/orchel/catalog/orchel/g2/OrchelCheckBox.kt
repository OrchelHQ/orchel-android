package com.orchel.catalog.orchel.g2

import androidx.compose.ui.draw.alpha
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.icons.iconRole
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.state.ToggleableState
import com.orchel.catalog.g2.CheckBoxComponent
import com.orchel.catalog.g2.CheckBoxModel
import com.orchel.catalog.recipe
import com.orchel.catalog.glyphLook
import com.orchel.catalog.reportLooks
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.textLook
import com.orchel.catalog.ref
import com.orchel.catalog.with
import com.orchel.catalog.unstyled.focusRing
import com.orchel.catalog.unstyled.g2.StateIndicator
import com.orchel.catalog.unstyled.g2.UnstyledTriStateCheckbox

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `CheckBox` (parts `box`, `label`) on Compose Unstyled's
 * `UnstyledTriStateCheckbox` (tri-state toggleable, Checkbox role; mixed is "partially checked"):
 * the whole row is the target; the recipe's box, filled with a check or a dash when on or mixed,
 * outlined when off; a focus ring around the box.
 */
internal object OrchelCheckBox : CheckBoxComponent() {

    @Composable
    override fun Draw(model: CheckBoxModel, modifier: Modifier) {
        val named = when (model.state) {
            ToggleableState.On -> "checked"
            ToggleableState.Off -> "unchecked"
            ToggleableState.Indeterminate -> "mixed"
        }
        val recipe = recipe("CheckBox", states = setOf(named))
        val box = recipe.part("box")
        val label = recipe.part("label")
        val focused = recipe.with("focused").part("box")
        val interactions = remember { MutableInteractionSource() }
        val shape = box.shape
        UnstyledTriStateCheckbox(
            value = model.state,
            onClick = model.onToggle,
            enabled = model.enabled,
            // Disabled (looked-controls `enabled`): the whole row at the pack's disabled opacity.
            modifier = modifier.alpha(if (model.enabled) 1f else LocalOrchelTokens.current.opacity.disabled).heightIn(min = box.minHeight)
                .reportLooks { listOf(recipe.part("label", *if (model.description != null) arrayOf("Title") else emptyArray()).textLook("label")) },
            interactionSource = interactions,
        ) {
            Row(
                Modifier.heightIn(min = box.minHeight).widthIn(min = box.minWidth).padding(end = label.paddingX),
                horizontalArrangement = Arrangement.spacedBy(box.gap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // The box sits on the keyline (design-foundations): the whole row is the touch target, so the
                // slot is as wide as the box, not a 48 dp square that would indent it.
                Box(Modifier.size(box.width, box.minHeight), contentAlignment = Alignment.Center) {
                    StateIndicator(
                        Modifier
                            .focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing, shape = shape, offset = focused.focusRingWidth)
                            .size(box.width, box.height)
                            .background(box.background, shape)
                            .border(box.borderWidth, box.border, shape)
                            .reportLooks {
                                val mark = when (model.state) { ToggleableState.On -> "check"; ToggleableState.Indeterminate -> "remove"; ToggleableState.Off -> null }
                                listOf(box.surfaceLook("box", ink = if (mark != null) box.content else null, inkSource = box.ref("content")).let { if (mark != null) it.with(box.glyphLook("box", mark)) else it })
                            },
                        indication = recipe.indication("box"),
                    ) { state ->
                        Box(Modifier.size(box.width, box.height), contentAlignment = Alignment.Center) {
                            when (state) {
                                ToggleableState.On -> Glyph(iconRole("check"), box.content, size = box.iconSize)
                                ToggleableState.Indeterminate -> Glyph(iconRole("remove"), box.content, size = box.iconSize)
                                ToggleableState.Off -> Unit
                            }
                        }
                    }
                }
                ControlWords(model.label, model.description, recipe.part("label"), recipe.part("label", "Title"), recipe.part("label", "Description"))
            }
        }
    }
}
