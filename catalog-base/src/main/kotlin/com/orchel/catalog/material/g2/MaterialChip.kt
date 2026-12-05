package com.orchel.catalog.material.g2

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import com.orchel.catalog.g2.RemoveTarget
import com.orchel.catalog.g2.TrailingSpot
import com.orchel.catalog.g2.trailingFrame
import com.orchel.catalog.g2.trailingGlyph
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.orchel.catalog.g2.ChipComponent
import com.orchel.catalog.g2.ChipModel
import com.orchel.catalog.icons.OrchelIcons
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `Chip` (parts `container`, `icon`, `label`): Material's
 * `FilterChip` for a filter chip (a check when selected), `AssistChip` for an action chip, and for
 * a chip with neither, the same outline drawn as a plain `Surface` with no action. Drawn 32 dp high,
 * its target is Material's 48 dp. The role is Button, with the on/off state of a filter chip (the
 * contract's), replacing Material's checkbox role; colours and the outline are the recipe's, and
 * what Material's composables own (height, padding, shape, type) the pack declares fixed. With `remove`
 * (catalog-range) the chip's trailing icon is a close glyph and over it sits its own target, the
 * recipe's `remove` part in size, a Button named "Remove" and the label, raising `remove` only.
 */
internal object MaterialChip : ChipComponent() {

    @Composable
    override fun Draw(model: ChipModel, modifier: Modifier) {
        val onRemove = model.onRemove
        if (onRemove == null) return Chip(model, modifier, trailing = null)
        // catalog-range `remove`: the close glyph inside the chip, its own target (the recipe's `remove`) over it.
        val spot = remember { TrailingSpot() }
        val remove = recipe("Chip").part("remove")
        Box(modifier.trailingFrame(spot)) {
            Chip(model, Modifier, trailing = {
                OrchelIcons.get("close")?.let { Icon(it, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize).trailingGlyph(spot)) }
            })
            RemoveTarget(spot, remove.minWidth, remove.minHeight, model.removeName, onRemove, ripple(bounded = false, radius = remove.minWidth / 2, color = remove.overlay), remove.shape)
        }
    }

    @Composable
    private fun Chip(model: ChipModel, modifier: Modifier, trailing: (@Composable () -> Unit)?) {
        val plain = recipe("Chip")
        val remove = plain.part("remove")
        val container = plain.part("container")
        val iconAssist = plain.part("iconAssist")
        val labelStyle = plain.part("label")
        val icon = model.icon?.let { OrchelIcons.get(it) }
        val label: @Composable () -> Unit = { Text(model.label) }
        val leading: (@Composable () -> Unit)? = icon?.let { { Icon(it, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) } }
        val selected = model.selected
        val onClick = model.onClick
        when {
            selected != null && onClick != null -> {
                val on = recipe("Chip", states = setOf("selected"))
                val off = recipe("Chip", states = setOf("unselected"))
                FilterChip(
                    selected = selected,
                    onClick = onClick,
                    label = label,
                    modifier = Modifier.semantics {
                        role = Role.Button
                        toggleableState = ToggleableState(selected)
                    }.then(modifier),
                    leadingIcon = if (selected) {
                        { OrchelIcons.get("check")?.let { Icon(it, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }; Unit }
                    } else {
                        leading
                    },
                    trailingIcon = trailing,
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = off.part("container").background,
                        selectedContainerColor = on.part("container").background,
                        selectedLabelColor = on.part("label").content,
                        selectedLeadingIconColor = on.part("icon").content,
                        labelColor = off.part("label").content,
                        iconColor = off.part("icon").content,
                        // Material colours a filter chip's trailing icon as its leading one (`iconColor`) while unselected.
                        selectedTrailingIconColor = on.part("label").content,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = off.part("container").border,
                        selectedBorderColor = on.part("container").border,
                        borderWidth = off.part("container").borderWidth,
                        selectedBorderWidth = on.part("container").borderWidth,
                    ),
                )
            }
            onClick != null -> AssistChip(
                onClick = onClick,
                label = label,
                modifier = modifier,
                leadingIcon = leading,
                trailingIcon = trailing,
                colors = AssistChipDefaults.assistChipColors(containerColor = container.background, labelColor = labelStyle.content, leadingIconContentColor = iconAssist.content, trailingIconContentColor = remove.content),
                border = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = container.border, borderWidth = container.borderWidth),
            )
            else -> Surface(
                modifier = modifier,
                shape = AssistChipDefaults.shape,
                color = container.background,
                contentColor = labelStyle.content,
                border = BorderStroke(container.borderWidth, container.border),
            ) {
                Row(
                    Modifier.heightIn(min = AssistChipDefaults.Height).padding(horizontal = 8.dp), // layout: AssistChip's own inset, which its composable fixes
                    horizontalArrangement = Arrangement.spacedBy(8.dp), // layout: AssistChip's own gap, as above
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    icon?.let { Icon(it, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize), tint = iconAssist.content) }
                    Text(model.label, style = MaterialTheme.typography.labelLarge)
                    if (trailing != null) CompositionLocalProvider(LocalContentColor provides remove.content) { trailing() }
                }
            }
        }
    }
}
