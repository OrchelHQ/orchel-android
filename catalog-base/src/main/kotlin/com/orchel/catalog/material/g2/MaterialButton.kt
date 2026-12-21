package com.orchel.catalog.material.g2

import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.DrawnLooks
import com.orchel.catalog.PartLook
import com.orchel.catalog.glyphLook
import com.orchel.catalog.ref
import com.orchel.catalog.reportLooks
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.textLook
import com.orchel.catalog.with
import com.orchel.catalog.material.MaterialTarget
import com.orchel.catalog.g1.ownSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.takeOrElse
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.orchel.catalog.g2.BusySwap
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.PartStyle
import com.orchel.catalog.g2.ButtonComponent
import com.orchel.catalog.g2.ButtonModel
import com.orchel.catalog.g2.ButtonStyle
import com.orchel.catalog.g2.ButtonVariant
import com.orchel.catalog.g2.ChildContent
import com.orchel.catalog.g2.ControlSize
import com.orchel.catalog.g2.ControlColors
import com.orchel.catalog.g2.shrinkingSides
import com.orchel.catalog.g2.tonedColors
import com.orchel.catalog.g2.LocalButtonGroupItem
import com.orchel.catalog.g2.connectedShape
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.recipe
import androidx.compose.foundation.border
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.RippleConfiguration

/**
 * [com.orchel.catalog.Material3Pack]'s `Button` (parts `container`, `icon`, `label`) on Material 3, by
 * the button's axes (core-components): `filled` is `Button`, `weak` `FilledTonalButton`, `outline`
 * `OutlinedButton` and `link` `TextButton`, at Material 3 Expressive's extra small, small and medium
 * heights for `small`, `medium` and `large` (32, 40, 56) with Material's own padding, icon size and
 * label style for that height; `icon` is `IconButton` (or `FilledIconButton` when selected) and `fab`
 * `FloatingActionButton` (`ExtendedFloatingActionButton` when `extended`); `elevated` is `ElevatedButton`,
 * and the icon follows the label for `iconPosition: trailing` (catalog-range). A toggle button keeps the Button role and adds its on/off state. Colours,
 * shape and border come from the pack's recipe, read as `part` ⊕ `part<Size>` ⊕ `part<Type><Style>`
 * (Material's colour roles for brand, neutral and error), and a disabled filled, weak, link or
 * outline button draws the recipe's `disabled` state as it resolves, its fill, label and edge at
 * its opacity, wherever that state changes the part (Material's grey where it changes nothing; the
 * `icon` and `fab` variants keep Material's disabled look); what Material's composables
 * own (padding, gap, elevation) the pack declares fixed, and the target is Material's own minimum
 * interactive size. In a connected ButtonGroup its corners are the group's.
 */
internal object MaterialButton : ButtonComponent() {

    @Composable
    override fun Draw(model: ButtonModel, modifier: Modifier) {
        // The pressed layer in the recipe's `overlay` (renderer-parity, an honoured pair): Material's ripple in that
        // colour, its content colour where the pack names none.
        val overlay = recipeOf(model).part("container", *detailsOf(model)).overlay
        CompositionLocalProvider(LocalRippleConfiguration provides RippleConfiguration(color = overlay)) { DrawButton(model, modifier) }
    }

    @Composable
    private fun recipeOf(model: ButtonModel) = recipe("Button", model.variant.wire, setOfNotNull("selected".takeIf { model.selected == true }))

    private fun detailsOf(model: ButtonModel) = listOfNotNull(model.size.detail, model.axes, "Off".takeIf { model.selected == false }).toTypedArray()

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    private fun DrawButton(model: ButtonModel, modifier: Modifier) {
        val selected = model.selected
        val recipe = recipeOf(model)
        val details = detailsOf(model)
        // catalog-reach fix 1: on a toned surface a weak, outline or elevated button takes the tone's control colours,
        // and a filled brand button on the brand tone draws inverted; not a segment of a connected group.
        val toned = if (LocalButtonGroupItem.current?.connected == true) null else model.tonedColors()
        val container = recipe.part("container", *details).toned(toned, fill = true)
        val icon = recipe.part("icon", *details).toned(toned)
        val label = recipe.part("label", *details).toned(toned)
        val semantics = Modifier.semantics {
            if (selected != null) toggleableState = ToggleableState(selected)
            if (model.variant.iconOnly && model.name != null) contentDescription = model.name
            if (model.busy) stateDescription = ButtonModel.BUSY
        }.reportLooks {
            // The recipe's values, which this drawer hands Material; Material's own where the recipe names none.
            val surface = container.surfaceLook("container", shadowed = false)
            val fill = PartLook("container", source = if (container.background.isSpecified) emptyMap() else mapOf("fill" to "platform.material.primary"))
            val raised = if (model.style == ButtonStyle.ELEVATED) PartLook("container", elevation = DrawnLooks.MATERIAL_LEVEL1, source = mapOf("shadow" to "platform.material.elevationLevel1")) else null
            listOfNotNull(
                surface.with(fill).let { if (raised != null) it.with(raised) else it },
                model.icon?.let { icon.glyphLook("icon", it, inkSource = icon.ref("content") ?: "platform.material.onPrimary") },
                if (!model.variant.iconOnly) label.textLook("label", inkSource = label.ref("content") ?: "platform.material.onPrimary") else null,
            )
        }
        val group = LocalButtonGroupItem.current?.takeIf { it.connected }
        val shape: Shape = if (group != null) {
            val connected = recipe("ButtonGroup")
            connectedShape(group, connected.part("buttonsConnected").corner, connected.part("buttonsConnectedInner").corner)
        } else {
            container.shape
        }
        if (model.variant == ButtonVariant.ICON) {
            // The size's square from the recipe (renderer-parity, its honoured `width` and `height`); Material 3
            // Expressive's icon button sizes (extra small, small and medium) where the pack gives none.
            val square = when (model.size) {
                ControlSize.SMALL -> IconButtonDefaults.extraSmallContainerSize()
                ControlSize.MEDIUM -> IconButtonDefaults.smallContainerSize()
                ControlSize.LARGE -> IconButtonDefaults.mediumContainerSize()
            }
            val edged = if (container.hasBorder && model.style != ButtonStyle.OUTLINE) Modifier.border(container.borderWidth, container.border, shape) else Modifier
            val sized = Modifier.size(width = container.width.takeOrElse { square.width }, height = container.height.takeOrElse { square.height }).then(edged)
            // Its own size (Material's icon button square): a stretching Row or Column leaves it so (renderer-parity).
            MaterialTarget { frame ->
                val target = semantics.then(modifier).ownSize().then(frame).then(sized)
                // The size's glyph from the recipe; Material's for the size where the pack gives none.
                val glyph = icon.iconSize.takeOrElse {
                    when (model.size) {
                        ControlSize.SMALL -> IconButtonDefaults.extraSmallIconSize
                        ControlSize.MEDIUM -> IconButtonDefaults.smallIconSize
                        ControlSize.LARGE -> IconButtonDefaults.mediumIconSize
                    }
                }
                // An icon button with a `style` other than link is Material's filled, tonal, outlined or (elevated) filled icon button.
                if (selected != true && model.style != ButtonStyle.LINK) {
                    when (model.style) {
                        ButtonStyle.WEAK -> FilledTonalIconButton(
                            onClick = model.onClick, modifier = target, enabled = model.enabled, shape = shape,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = container.background, contentColor = icon.content),
                        ) { Glyph(model, icon, glyph) }
                        ButtonStyle.OUTLINE -> OutlinedIconButton(
                            onClick = model.onClick, modifier = target, enabled = model.enabled, shape = shape,
                            colors = IconButtonDefaults.outlinedIconButtonColors(contentColor = icon.content.takeOrElse { LocalContentColor.current }),
                            border = if (container.hasBorder) BorderStroke(container.borderWidth, container.border) else null,
                        ) { Glyph(model, icon, glyph) }
                        else -> FilledIconButton(
                            onClick = model.onClick, modifier = target, enabled = model.enabled, shape = shape,
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = container.background, contentColor = icon.content),
                        ) { Glyph(model, icon, glyph) }
                    }
                    return@MaterialTarget
                }
                if (selected == true) {
                    FilledIconButton(
                        onClick = model.onClick, modifier = target, enabled = model.enabled, shape = shape,
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = container.background, contentColor = icon.content),
                    ) { Glyph(model, icon) }
                } else {
                    IconButton(
                        onClick = model.onClick, modifier = target, enabled = model.enabled, shape = shape,
                        colors = IconButtonDefaults.iconButtonColors(containerColor = container.background.takeOrElse { Color.Transparent }, contentColor = icon.content.takeOrElse { LocalContentColor.current }),
                    ) { Glyph(model, icon) }
                }
            }
            return
        }
        if (model.variant == ButtonVariant.FAB && model.extended) {
            // catalog-range `extended`: Material's extended FAB, the child as its label beside the icon.
            ExtendedFloatingActionButton(
                text = { ChildContent(model.label, label = MaterialTheme.typography.labelLarge) },
                icon = { Glyph(model, icon) },
                onClick = { if (model.enabled) model.onClick() },
                // As wide as its icon and label where it is not stretched; its own height (renderer-parity).
                modifier = semantics.then(modifier).ownSize(width = false),
                expanded = true,
                shape = shape,
                containerColor = container.background,
                contentColor = label.content.takeOrElse { icon.content },
            )
            return
        }
        if (model.variant == ButtonVariant.FAB) {
            FloatingActionButton(
                onClick = { if (model.enabled) model.onClick() },
                // Material's fab square: its own size, never stretched (renderer-parity).
                modifier = semantics.then(modifier).ownSize(),
                shape = shape,
                containerColor = container.background,
                contentColor = icon.content,
            ) { Glyph(model, icon) }
            return
        }
        // The size's `height` from the recipe (renderer-parity, an honoured pair); Material 3 Expressive's
        // button heights (extra small, small and medium) where the pack gives none.
        val height = container.height.takeOrElse {
            when (model.size) {
                ControlSize.SMALL -> ButtonDefaults.ExtraSmallContainerHeight
                ControlSize.MEDIUM -> ButtonDefaults.MinHeight
                ControlSize.LARGE -> ButtonDefaults.MediumContainerHeight
            }
        }
        // The size's own height: a stretching Row leaves it at that height; a stretching Column fills its width (renderer-parity).
        val target = semantics.then(modifier).ownSize(width = false).heightIn(min = height)
        val material = ButtonDefaults.contentPaddingFor(height, hasStartIcon = model.icon != null && !model.iconTrailing, hasEndIcon = model.icon != null && model.iconTrailing)
        // Material's side padding is the face's, so it shrinks to `sys.space.100` before the one-line label ends in an
        // ellipsis (catalog-reach fix 2); the button keeps Material's top and bottom.
        val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
        val start = material.calculateStartPadding(direction)
        val end = material.calculateEndPadding(direction)
        val padding = PaddingValues(top = material.calculateTopPadding(), bottom = material.calculateBottomPadding())
        val space = com.orchel.catalog.LocalOrchelTokens.current.space.space100
        val face: @Composable RowScope.() -> Unit = { Face(model, height, label.type, Modifier.shrinkingSides(start, end, space.coerceAtMost(minOf(start, end)))) }
        // The recipe's edge where it names one (none on the filled, weak, link and elevated styles in material3).
        val edge = if (container.hasBorder) BorderStroke(container.borderWidth, container.border) else null
        // Disabled: the recipe's `disabled` state as it resolves (fill, label and edge at its opacity) wherever it changes the part; Material's own look where it changes nothing.
        val disabled = recipe.with("disabled")
        val offContainer = disabled.part("container", *details)
        val offLabel = disabled.part("label", *details)
        val styled = offContainer.alpha < 1f || recipe.namesColor("container", "disabled", *details) || offLabel.content != label.content
        val fill = if (styled) offContainer.background.faded(offContainer.alpha) else Color.Unspecified
        val ink = if (styled) offLabel.content.faded(offContainer.alpha) else Color.Unspecified
        when (model.style) {
            ButtonStyle.FILLED -> Button(
                onClick = model.onClick, modifier = target, enabled = model.enabled, shape = shape, contentPadding = padding,
                colors = ButtonDefaults.buttonColors(containerColor = container.background, contentColor = label.content, disabledContainerColor = fill, disabledContentColor = ink),
                border = edge,
                content = face,
            )
            ButtonStyle.WEAK -> FilledTonalButton(
                onClick = model.onClick, modifier = target, enabled = model.enabled, shape = shape, contentPadding = padding,
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = container.background, contentColor = label.content, disabledContainerColor = fill, disabledContentColor = ink),
                border = edge,
                content = face,
            )
            ButtonStyle.LINK -> TextButton(
                onClick = model.onClick, modifier = target, enabled = model.enabled, shape = shape, contentPadding = padding,
                colors = ButtonDefaults.textButtonColors(containerColor = container.background, contentColor = label.content, disabledContainerColor = fill, disabledContentColor = ink),
                border = edge,
                content = face,
            )
            // catalog-range: Material's elevated button, its raised fill and level from the recipe.
            ButtonStyle.ELEVATED -> ElevatedButton(
                onClick = model.onClick, modifier = target, enabled = model.enabled, shape = shape, contentPadding = padding,
                colors = ButtonDefaults.elevatedButtonColors(containerColor = container.background, contentColor = label.content, disabledContainerColor = fill, disabledContentColor = ink),
                elevation = ButtonDefaults.elevatedButtonElevation(defaultElevation = container.elevationLevel),
                border = edge,
                content = face,
            )
            ButtonStyle.OUTLINE -> OutlinedButton(
                onClick = model.onClick, modifier = target, enabled = model.enabled, shape = shape, contentPadding = padding,
                colors = ButtonDefaults.outlinedButtonColors(containerColor = container.background, contentColor = label.content, disabledContainerColor = fill, disabledContentColor = ink),
                border = when {
                    container.hasBorder && model.enabled -> BorderStroke(container.borderWidth, container.border)
                    model.enabled && container.border == Color.Transparent -> null // layout: the recipe names no edge (a selected outlined button)
                    model.enabled -> ButtonDefaults.outlinedButtonBorder(enabled = true)
                    !styled -> ButtonDefaults.outlinedButtonBorder(enabled = false)
                    offContainer.hasBorder -> BorderStroke(offContainer.borderWidth, offContainer.border.faded(offContainer.alpha))
                    offContainer.border == Color.Transparent -> null // layout: the disabled state names no edge
                    else -> ButtonDefaults.outlinedButtonBorder(enabled = false)
                },
                content = face,
            )
        }
    }

    /** A text button's face at [height]: Material's icon size and icon spacing for that height, the recipe's label [type] over Material's label style for it, then the child. */
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    private fun Face(model: ButtonModel, height: Dp, type: TextStyle, sides: Modifier) {
        CompositionLocalProvider(LocalOrchelContentColor provides LocalContentColor.current) {
            BusySwap(model.busy, indicator = { Spinner(ButtonDefaults.iconSizeFor(height)) }) { FaceContent(model, height, type, sides) }
        }
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    private fun FaceContent(model: ButtonModel, height: Dp, type: TextStyle, sides: Modifier) {
        androidx.compose.foundation.layout.Row(sides, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            val icon = model.icon?.let { catalogIcon(it, ButtonDefaults.iconSizeFor(height), filled = model.selected == true) }
            // catalog-range `iconPosition`: the icon before the label, or after it.
            if (icon != null && !model.iconTrailing) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
                Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(height)))
            }
            // A label inside a control takes the control's label style (design-foundations): the recipe's `label<Size>`
            // type (renderer-parity), over Material's for the height.
            ChildContent(model.label, Modifier.weight(1f, fill = false), label = ButtonDefaults.textStyleFor(height).merge(type), oneLine = true)
            if (icon != null && model.iconTrailing) {
                Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(height)))
                Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
            }
        }
    }

    /** An icon or fab variant's face: the icon alone (filled when selected); the child is the name. */
    @Composable
    private fun Glyph(model: ButtonModel, style: PartStyle, size: Dp = style.iconSize) {
        val icon = catalogIcon(model.icon ?: iconRole("add"), size, filled = model.selected == true) ?: return
        BusySwap(model.busy, indicator = { Spinner(size) }) { Icon(icon, contentDescription = null, modifier = Modifier.size(size)) }
    }

    /**
     * A busy button's indicator (catalog-gaps): Material's indeterminate circular indicator at the
     * icon's size, in the content colour, its stroke in Material's own proportion (4 dp on 40 dp); still
     * when the person asked for reduced motion.
     */
    @Composable
    private fun Spinner(size: Dp) {
        val color = LocalContentColor.current
        val clear = androidx.compose.ui.graphics.Color.Transparent
        // Still (three quarters of a turn) when the person asked for reduced motion, as the pack's ProgressIndicator.
        if (com.orchel.catalog.g3.rememberReducedMotion()) {
            CircularProgressIndicator(progress = { STILL }, modifier = Modifier.size(size), color = color, strokeWidth = size * STROKE_RATIO, trackColor = clear)
        } else {
            CircularProgressIndicator(Modifier.size(size), color = color, strokeWidth = size * STROKE_RATIO, trackColor = clear)
        }
    }

    /** [this] colour at [alpha] of its own strength; unset or `none` stays as it is (no fill drawn). */
    private fun Color.faded(alpha: Float): Color = if (isSpecified) copy(alpha = this.alpha * alpha) else this

    /** A still indicator's arc. */
    private const val STILL = 0.75f

    /** Material's circular indicator stroke over its diameter. */
    private const val STROKE_RATIO = 0.1f
}

/** This part in [given] where a toned surface gives them (catalog-reach fix 1): its fill when [fill], its content, and an edge it draws. */
private fun PartStyle.toned(given: ControlColors?, fill: Boolean = false): PartStyle =
    if (given == null) this else recoloured(
        background = if (fill) given.fill else null,
        content = given.content,
        border = if (fill && hasBorder) given.content else null,
        tone = given.tone,
    )
