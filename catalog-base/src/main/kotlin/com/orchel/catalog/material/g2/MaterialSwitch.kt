package com.orchel.catalog.material.g2

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.g2.SwitchComponent
import com.orchel.catalog.g2.SwitchModel
import com.orchel.catalog.g2.fillMaxWidthOrHug
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `Switch` (parts `track`, `thumb`, `label`): Material's
 * `Switch` after its label, the whole row the target (toggleable, Switch role). The label never
 * changes with the state. Track and thumb colours are the recipe's for on and off.
 */
internal object MaterialSwitch : SwitchComponent() {

    @Composable
    override fun Draw(model: SwitchModel, modifier: Modifier) {
        val on = recipe("Switch", states = setOf("on"))
        val off = recipe("Switch", states = setOf("off"))
        val current = if (model.checked) on else off
        val track = current.part("track")
        Row(
            modifier
                .fillMaxWidthOrHug()
                .heightIn(min = track.minHeight)
                .toggleable(value = model.checked, enabled = model.enabled, role = Role.Switch, onValueChange = model.onChange)
                // Disabled (looked-controls `enabled`): the whole row at the pack's disabled opacity.
                .alpha(if (model.enabled) 1f else LocalOrchelTokens.current.opacity.disabled)
                .padding(horizontal = track.paddingX),
            horizontalArrangement = Arrangement.spacedBy(track.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MaterialControlWords(model.label, model.description, current, Modifier.weight(1f))
            Switch(
                checked = model.checked,
                onCheckedChange = null,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = on.part("thumb").background,
                    checkedTrackColor = on.part("track").background,
                    checkedBorderColor = on.part("track").border,
                    uncheckedThumbColor = off.part("thumb").background,
                    uncheckedTrackColor = off.part("track").background,
                    uncheckedBorderColor = off.part("track").border,
                ),
            )
        }
    }
}
