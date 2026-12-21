package com.orchel.catalog.orchel.g2

import androidx.compose.ui.draw.alpha
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.icons.iconRole
import androidx.compose.ui.graphics.Color
import com.orchel.catalog.g2.controlColors
import androidx.compose.ui.semantics.role

import com.orchel.catalog.PlacedDrawnBox
import com.orchel.catalog.drawnHere
import com.orchel.catalog.drawnAt
import com.orchel.catalog.rememberDrawnBox
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import com.orchel.catalog.PartStyle
import com.orchel.catalog.g2.ChipComponent
import com.orchel.catalog.g2.ChipModel
import com.orchel.catalog.g2.RemoveTarget
import com.orchel.catalog.g2.TrailingSpot
import com.orchel.catalog.g2.trailingFrame
import com.orchel.catalog.g2.trailingGlyph
import com.orchel.catalog.partSurface
import com.orchel.catalog.recipe
import com.orchel.catalog.glyphLook
import com.orchel.catalog.reportLooks
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.textLook
import com.orchel.catalog.unstyled.focusRing

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Chip` (parts `container`, `icon`, `label`) on Compose
 * foundation: an outlined pill at the recipe's `height` (filled in `primary` when a filter chip is
 * selected, with no check mark) centred in a target at its `minHeight`. The role is Button, with the on/off
 * state of a filter chip; a chip with no action is drawn the same, with no action. With `remove`
 * (catalog-range) a close glyph ends the pill and over it sits its own target, the recipe's `remove`
 * part in size and overlay, a Button named "Remove" and the label, raising `remove` only.
 */
internal object OrchelChip : ChipComponent() {

    @Composable
    override fun Draw(model: ChipModel, modifier: Modifier) {
        val selected = model.selected
        val onClick = model.onClick
        val recipe = recipe("Chip", states = setOfNotNull("selected".takeIf { selected == true }, "unselected".takeIf { selected == false }))
        // catalog-reach fix 1: on a toned surface an unselected chip takes the tone's control colours, with no edge.
        val toned = if (selected != true) controlColors() else null
        val container = recipe.part("container").let { if (toned == null) it else it.recoloured(background = toned.fill, content = toned.content, border = Color.Transparent, tone = toned.tone) }
        val iconStyle = recipe.part("icon").let { if (toned == null) it else it.recoloured(content = toned.content, tone = toned.tone) }
        val labelStyle = recipe.part("label").let { if (toned == null) it else it.recoloured(content = toned.content, tone = toned.tone) }
        val interactions = remember { MutableInteractionSource() }
        // catalog-reach `dropdown`: announced as opening a list.
        val role = if (model.dropdown) Role.DropdownList else Role.Button
        val target = if (onClick != null) {
            Modifier
                .semantics { if (selected != null) toggleableState = ToggleableState(selected) }
                .clickable(interactionSource = interactions, indication = null, enabled = model.enabled, role = role, onClick = onClick)
        } else {
            Modifier.semantics(mergeDescendants = true) { if (model.dropdown) this.role = Role.DropdownList }
        }
        val onRemove = model.onRemove
        val spot = remember { TrailingSpot() }
        val remove = recipe.part("remove")
        val chevron = recipe.part("chevron")
        // The chip's bounds are its target; the pill drawn inside them is its drawn box (renderer-parity).
        val drawn = rememberDrawnBox()
        // A chip never shrinks: its row wraps or scrolls instead.
        val looks = Modifier.reportLooks {
            val icon = recipe.part("icon")
            listOfNotNull(
                container.surfaceLook("container", inset = true),
                model.icon?.let { icon.glyphLook("icon", it) },
                if (model.dropdown) chevron.glyphLook("chevron", "expandMore") else null,
                recipe.part("label").textLook("label"),
                if (onRemove != null) remove.glyphLook("remove", "close") else null,
            )
        }
        // Disabled (looked-controls `enabled`): the chip at the pack's disabled opacity, neither it nor its remove pressable.
        Box(modifier.drawnAt(drawn).then(looks).trailingFrame(spot).alpha(if (model.enabled) 1f else LocalOrchelTokens.current.opacity.disabled)) {
            Box(Modifier.then(target).sizeIn(minHeight = container.minHeight), contentAlignment = Alignment.Center) {
                Pill(
                    model.label, model.icon, selected == true, interactions.takeIf { onClick != null },
                    container, iconStyle, labelStyle, recipe.with("focused").part("container"), recipe.indication("container"),
                    // catalog-reach `dropdown`: the chevron after the label, the recipe's `chevron` part; catalog-range `remove`:
                    // the close glyph at the remove part's size, in its colour (the selected state's on a selected fill).
                    trailing = if (onRemove == null && !model.dropdown) null else {
                        {
                            if (model.dropdown) Glyph(iconRole("expandMore"), toned?.content ?: chevron.content, size = chevron.iconSize)
                            if (onRemove != null) Glyph(iconRole("close"), toned?.content ?: remove.content, size = remove.iconSize, modifier = Modifier.trailingGlyph(spot))
                        }
                    },
                    drawn = drawn,
                )
            }
            // Its own target, the remove part's size, centred on the glyph: a Button raising `remove`, never the chip's action.
            if (onRemove != null) RemoveTarget(spot, remove.minWidth, remove.minHeight, model.removeName, onRemove, recipe.indication("remove"), remove.shape, model.enabled)
        }
    }

    /**
     * The drawn chip: a pill with an optional leading icon  and the label.
     * The styles are its caller's, so `ChoicePicker`'s chips can name their own parts: [label] for
     * the text, [icon] for the glyph, [focused] for the ring.
     */
    @Composable
    internal fun Pill(
        label: String,
        icon: String?,
        selected: Boolean,
        interactions: MutableInteractionSource?,
        container: PartStyle,
        iconStyle: PartStyle,
        labelStyle: PartStyle,
        focused: PartStyle,
        indication: IndicationNodeFactory,
        trailing: (@Composable () -> Unit)? = null,
        drawn: PlacedDrawnBox? = null,
    ) {
        val shape = container.shape
        Row(
            Modifier
                .then(if (drawn != null) Modifier.drawnHere(drawn) else Modifier)
                .then(if (interactions != null) Modifier.focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing, shape = shape, offset = focused.focusRingWidth) else Modifier)
                .heightIn(min = container.height)
                .partSurface(container)
                .then(if (interactions != null) Modifier.indication(interactions, indication) else Modifier)
                .padding(horizontal = container.paddingX, vertical = container.paddingY),
            horizontalArrangement = Arrangement.spacedBy(container.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Selected is the fill alone (design-foundations): no check mark; the chip keeps its own icon.
            Glyph(icon, iconStyle.content, size = iconStyle.iconSize)
            Label(label, labelStyle.type, labelStyle.content)
            trailing?.invoke()
        }
    }
}
