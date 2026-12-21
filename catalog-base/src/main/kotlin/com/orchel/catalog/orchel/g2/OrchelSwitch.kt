package com.orchel.catalog.orchel.g2

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.g2.SwitchComponent
import com.orchel.catalog.g2.SwitchModel
import com.orchel.catalog.g2.fillMaxWidthOrHug
import com.orchel.catalog.recipe
import com.orchel.catalog.glyphLook
import com.orchel.catalog.reportLooks
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.textLook
import com.orchel.catalog.unstyled.focusRing
import com.orchel.catalog.unstyled.g2.Thumb
import com.orchel.catalog.unstyled.g2.Track
import com.orchel.catalog.unstyled.g2.UnstyledSwitch

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Switch` (parts `track`, `thumb`, `label`) on Compose
 * Unstyled's `UnstyledSwitch`: the label (never changed by the state) then the recipe's track for
 * the state, its thumb moving to the end. The whole row is the target (toggleable, Switch role), with
 * a focus ring around the track.
 */
internal object OrchelSwitch : SwitchComponent() {

    @Composable
    override fun Draw(model: SwitchModel, modifier: Modifier) {
        val recipe = recipe("Switch", states = setOf(if (model.checked) "on" else "off"))
        val track = recipe.part("track")
        val thumb = recipe.part("thumb")
        val focused = recipe.with("focused").part("track")
        val interactions = remember { MutableInteractionSource() }
        Row(
            modifier
                .fillMaxWidthOrHug()
                .heightIn(min = track.minHeight)
                .toggleable(value = model.checked, interactionSource = interactions, indication = null, enabled = model.enabled, role = Role.Switch, onValueChange = model.onChange)
                // Disabled (looked-controls `enabled`): the whole row at the pack's disabled opacity.
                .alpha(if (model.enabled) 1f else LocalOrchelTokens.current.opacity.disabled)
                .reportLooks { listOf(recipe.part("label", *if (model.description != null) arrayOf("Title") else emptyArray()).textLook("label")) },
            horizontalArrangement = Arrangement.spacedBy(track.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ControlWords(model.label, model.description, recipe.part("label"), recipe.part("label", "Title"), recipe.part("label", "Description"), Modifier.weight(1f))
            UnstyledSwitch(checked = model.checked, onCheckedChange = null, interactionSource = interactions) {
                Track(
                    Modifier
                        .focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing, shape = track.shape, offset = focused.focusRingWidth)
                        .size(track.width, track.height)
                        .background(track.background, track.shape)
                        .border(track.borderWidth, track.border, track.shape)
                        .reportLooks { listOf(track.surfaceLook("track")) },
                ) {
                    Thumb {
                        // The thumb's slot is the track's height, so the disc stays centred at any size.
                        Box(Modifier.size(track.height), contentAlignment = Alignment.Center) {
                            Box(Modifier.size(thumb.width, thumb.height).background(thumb.background, thumb.shape).reportLooks { listOf(thumb.surfaceLook("thumb")) })
                        }
                    }
                }
            }
        }
    }
}
