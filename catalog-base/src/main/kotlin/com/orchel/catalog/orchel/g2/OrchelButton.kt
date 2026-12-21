package com.orchel.catalog.orchel.g2

import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.g2.ControlColors
import com.orchel.catalog.g2.shrinkingSides
import com.orchel.catalog.g2.tonedColors

import com.orchel.catalog.g1.ownSize
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.takeOrElse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.orchel.catalog.g2.BusySwap
import com.orchel.catalog.orchel.g3.OrchelBusyRing
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.g2.ButtonComponent
import com.orchel.catalog.g2.ButtonModel
import com.orchel.catalog.g2.ButtonStyle
import com.orchel.catalog.g2.ChildContent
import com.orchel.catalog.g2.LocalButtonGroupItem
import com.orchel.catalog.orchel.packShadow
import com.orchel.catalog.orchel.touchTarget
import com.orchel.catalog.partSurface
import com.orchel.catalog.recipe
import com.orchel.catalog.glyphLook
import com.orchel.catalog.ref
import com.orchel.catalog.reportLooks
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.textLook
import com.orchel.catalog.unstyled.UnstyledButton
import com.orchel.catalog.unstyled.focusRing

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Button` (parts `container`, `icon`, `label`) on Compose
 * Unstyled's `UnstyledButton` (the Button role, tap, Enter and Space), every value from the pack's
 * recipe; the example `catalog-base/README.md` tells a drawer to follow. Each part is read on the
 * button's axes (core-components): `part` ⊕ `part<Size>` ⊕ `part<Type><Style>`, and an unselected
 * toggle adds the recipe's `Off` details last. A link is its label only (the design brief, section 6):
 * no side padding, so its label starts on the keyline of the container it sits in. An overlay and a
 * focus ring from the same recipe; in a connected ButtonGroup it is a segment of the group's track.
 */
internal object OrchelButton : ButtonComponent() {

    @Composable
    override fun Draw(model: ButtonModel, modifier: Modifier) {
        val selected = model.selected == true
        val off = model.selected == false
        val recipe = recipe("Button", model.variant.wire, setOfNotNull("selected".takeIf { selected }, "disabled".takeUnless { model.enabled }))
        // catalog-range `extended`: the fab's `Extended` detail (its side padding and gap) after its axes.
        val details = listOfNotNull(model.size.detail, model.axes, "Extended".takeIf { model.extended }, "Off".takeIf { off }).toTypedArray()
        val group = LocalButtonGroupItem.current?.takeIf { it.connected }
        // In a connected group the Button is a segment of the group's track (design-foundations), sized by the group.
        val groupRecipe = recipe("ButtonGroup")
        val segment = group?.let { groupRecipe.part("buttonsConnected", model.size.detail) }
        val chosen = if (segment != null && selected) groupRecipe.part("selection") else null
        // catalog-reach fix 1: on a toned surface a weak, outline or elevated button takes the tone's control colours,
        // and a filled brand button on the brand tone draws inverted.
        val toned = if (segment == null) model.tonedColors() else null
        val container = chosen ?: segment ?: recipe.part("container", *details).toned(toned, fill = true)
        val icon = chosen ?: segment ?: recipe.part("icon", *details).toned(toned)
        val label = chosen ?: segment ?: recipe.part("label", *details).toned(toned)
        val focused = recipe.with("focused").part("container", *details)
        val shape: Shape = container.shape
        val link = segment == null && model.style == ButtonStyle.LINK && !model.variant.iconOnly
        // An extended fab is as wide as its icon and label, not the fab's square.
        val width = if (model.extended) Dp.Unspecified else container.width
        val interactions = remember { MutableInteractionSource() }
        // A pressed state that names its own fill draws that colour (brief 4.2), not a layer over the resting one.
        val surface = chosen ?: segment ?: recipe.live(interactions).part("container", *details).toned(toned, fill = true)
        // A link is its label alone: no side padding round it or its label (the design brief, section 6). Its sides
        // shrink to `sys.space.100` before its one-line label ends in an ellipsis (catalog-reach fix 2), so they are
        // the content's ([shrinkingSides]), not the button's.
        val sides = PaddingValues()
        val sideX = if (link) 0.dp else container.paddingX // layout: a link has no sides
        // The visual height is the recipe's; `paddingY` is the inset kept once the label outgrows it (large text).
        val visual = if (segment != null) segment.height else container.height.takeOrElse { container.minHeight }
        // The touch target is the container's `minHeight` where the pack gives one (`sys.size.target`), the pack's target otherwise.
        val target = container.minHeight.takeOrElse { LocalOrchelTokens.current.interactiveSize }
        UnstyledButton(
            onClick = model.onClick,
            enabled = model.enabled,
            contentPadding = sides,
            modifier = Modifier
                .semantics {
                    model.selected?.let { toggleableState = ToggleableState(it) }
                    if (model.glyphOnly && model.name != null) contentDescription = model.name
                    if (model.busy) stateDescription = ButtonModel.BUSY
                }
                .then(modifier)
                // A width or height of its own (a fab's or icon button's square, the size's height) stays its own in a
                // stretching Row or Column; a button with no width of its own fills a stretched Column (renderer-parity).
                .ownSize(width = segment == null && !link && width.isSpecified, height = segment != null || container.height.isSpecified)
                // A control drawn smaller than the touch target (a 36 dp icon button) still takes and announces
                // the target's bounds, its visual centred in them, as Material's do (brief 3.2).
                .then(if (segment != null) Modifier else Modifier.touchTarget(target))
                .focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing, shape = shape, offset = focused.focusRingWidth)
                // The visual height is the recipe's `height` for the size (36 / 44 / 56); its 48 dp target is the
                // touch bounds Compose extends a smaller clickable to (`minHeight` is that target).
                .then(
                    // A segment takes the segmented control's own height (`comp.segmentedControl.segmentHeight`).
                    if (segment != null) Modifier.heightIn(min = segment.height)
                    else Modifier.sizeIn(
                        minWidth = when {
                            link -> Dp.Unspecified
                            width.isSpecified -> width
                            container.height.isSpecified -> container.minWidth.coerceAtMost(container.height)
                            else -> container.minWidth
                        },
                        minHeight = container.height.takeOrElse { container.minHeight },
                    ).then(if (width.isSpecified) Modifier.width(width) else Modifier),
                )
                .alpha(container.alpha)
                .packShadow(container.elevation, shape)
                .partSurface(surface, shape)
                .reportLooks {
                    val glyph = if (model.glyphOnly) (model.icon ?: iconRole("add")) else if (model.extended) (model.icon ?: iconRole("add")) else model.icon
                    listOfNotNull(
                        surface.surfaceLook("container", inset = !link),
                        if (glyph != null) icon.glyphLook("icon", glyph) else null,
                        if (!model.glyphOnly) label.textLook("label", ink = label.content.takeOrElse { icon.content }, inkSource = label.ref("content") ?: icon.ref("content"), font = segment?.type ?: label.type, fontSource = (segment ?: label).ref("type")) else null,
                    )
                },
            indication = recipe.indication("container", *details),
            interactionSource = interactions,
        ) {
            val content = label.content.takeOrElse { icon.content }
            CompositionLocalProvider(LocalOrchelContentColor provides content) {
                BusySwap(model.busy, indicator = {
                    // The recipe's `progress` part where the pack names one; the label's colour and the icon's size otherwise.
                    val progress = recipe.part("progress", *details)
                    OrchelBusyRing(progress.content.takeOrElse { content }, progress.iconSize.takeOrElse { icon.iconSize })
                }) {
                if (model.glyphOnly) {
                    Glyph(model.icon ?: iconRole("add"), icon.content, size = icon.iconSize, filled = selected)
                } else {
                    Row(Modifier.shrinkingSides(sideX, sideX, LocalOrchelTokens.current.space.space100.coerceAtMost(sideX)).insetWhenTaller(visual, container.paddingY), horizontalArrangement = Arrangement.spacedBy(container.gap), verticalAlignment = Alignment.CenterVertically) {
                        // catalog-range `iconPosition`: the icon before the label, or after it; an extended fab's icon leads.
                        val glyph = if (model.extended) (model.icon ?: iconRole("add")) else model.icon
                        if (!model.iconTrailing) Glyph(glyph, icon.content, size = icon.iconSize, filled = selected)
                        // The label's own sides give way too, to nothing, once the button's have shrunk and before a letter is cut
                        // (reach-fit): the button's least side still keeps the label off its edge.
                        val labelX = label.paddingX.takeOrElse { Dp.Hairline }
                        val labelSides = if (link || segment != null) Modifier else Modifier.shrinkingSides(labelX, labelX, 0.dp) // layout: the label's own sides give way entirely before a letter is cut
                        ChildContent(model.label, labelSides.weight(1f, fill = false), label = segment?.type ?: label.type, oneLine = segment == null)
                        if (model.iconTrailing) Glyph(glyph, icon.content, size = icon.iconSize, filled = selected)
                    }
                }
                }
            }
        }
    }
}

/**
 * Content drawn in a part whose visual height is [height] (a Button's label row, a navigation item):
 * centred in it while it leaves at least [inset] of room, so the part is exactly the recipe's height
 * whatever the font's metrics; once the content takes more (large text), it is inset [inset] above and
 * below, so the part grows round it.
 */
internal fun Modifier.insetWhenTaller(height: Dp, inset: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minHeight = 0))
    val extra = if (height.isSpecified && placeable.height > (height - inset).roundToPx()) inset.roundToPx() * 2 else 0
    // Filling a taller slot (a navigation item the bar's height), the content is centred in it.
    val drawn = (placeable.height + extra).coerceIn(constraints.minHeight, constraints.maxHeight)
    layout(placeable.width, drawn) { placeable.place(0, (drawn - placeable.height) / 2) }
}

/** This part in [given] where a toned surface gives them (catalog-reach fix 1): its fill when [fill], its content, and an edge it draws. */
private fun com.orchel.catalog.PartStyle.toned(given: ControlColors?, fill: Boolean = false): com.orchel.catalog.PartStyle =
    if (given == null) this else recoloured(
        background = if (fill) given.fill else null,
        content = given.content,
        border = if (fill && hasBorder) given.content else null,
        tone = given.tone,
    )
