package com.orchel.catalog.material.g2

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.RowScope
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
import com.orchel.catalog.g2.LocalButtonGroupItem
import com.orchel.catalog.g2.connectedShape
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.recipe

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

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    override fun Draw(model: ButtonModel, modifier: Modifier) {
        val selected = model.selected
        val off = selected == false
        val recipe = recipe("Button", model.variant.wire, setOfNotNull("selected".takeIf { selected == true }))
        val details = listOfNotNull(model.size.detail, model.axes, "Off".takeIf { off }).toTypedArray()
        val container = recipe.part("container", *details)
        val icon = recipe.part("icon", *details)
        val label = recipe.part("label", *details)
        val semantics = Modifier.semantics {
            if (selected != null) toggleableState = ToggleableState(selected)
            if (model.variant.iconOnly && model.name != null) contentDescription = model.name
            if (model.busy) stateDescription = ButtonModel.BUSY
        }
        val group = LocalButtonGroupItem.current?.takeIf { it.connected }
        val shape: Shape = if (group != null) {
            val connected = recipe("ButtonGroup")
            connectedShape(group, connected.part("buttonsConnected").corner, connected.part("buttonsConnectedInner").corner)
        } else {
            container.shape
        }
        if (model.variant == ButtonVariant.ICON) {
            // Material 3 Expressive's icon button sizes for `small` and `large` (extra small and medium); `medium` is its default.
            val sized = when (model.size) {
                ControlSize.SMALL -> Modifier.size(IconButtonDefaults.extraSmallContainerSize())
                ControlSize.MEDIUM -> Modifier
                ControlSize.LARGE -> Modifier.size(IconButtonDefaults.mediumContainerSize())
            }
            val target = semantics.then(modifier).then(sized)
            val glyph = when (model.size) {
                ControlSize.SMALL -> IconButtonDefaults.extraSmallIconSize
                ControlSize.MEDIUM -> icon.iconSize
                ControlSize.LARGE -> IconButtonDefaults.mediumIconSize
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
                return
            }
            if (selected == true) {
                FilledIconButton(
                    onClick = model.onClick, modifier = target, enabled = model.enabled, shape = shape,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = container.background, contentColor = icon.content),
                ) { Glyph(model, icon) }
            } else {
                IconButton(
                    onClick = model.onClick, modifier = target, enabled = model.enabled, shape = shape,
                    colors = IconButtonDefaults.iconButtonColors(contentColor = icon.content.takeOrElse { LocalContentColor.current }),
                ) { Glyph(model, icon) }
            }
            return
        }
        if (model.variant == ButtonVariant.FAB && model.extended) {
            // catalog-range `extended`: Material's extended FAB, the child as its label beside the icon.
            ExtendedFloatingActionButton(
                text = { ChildContent(model.label, label = MaterialTheme.typography.labelLarge) },
                icon = { Glyph(model, icon) },
                onClick = { if (model.enabled) model.onClick() },
                modifier = semantics.then(modifier),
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
                modifier = semantics.then(modifier),
                shape = shape,
                containerColor = container.background,
                contentColor = icon.content,
            ) { Glyph(model, icon) }
            return
        }
        // Material 3 Expressive's button heights: extra small, small and medium.
        val height = when (model.size) {
            ControlSize.SMALL -> ButtonDefaults.ExtraSmallContainerHeight
            ControlSize.MEDIUM -> ButtonDefaults.MinHeight
            ControlSize.LARGE -> ButtonDefaults.MediumContainerHeight
        }
        val target = semantics.then(modifier).heightIn(min = height)
        val padding = ButtonDefaults.contentPaddingFor(height, hasStartIcon = model.icon != null && !model.iconTrailing, hasEndIcon = model.icon != null && model.iconTrailing)
        val face: @Composable RowScope.() -> Unit = { Face(model, height) }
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
                content = face,
            )
            ButtonStyle.WEAK -> FilledTonalButton(
                onClick = model.onClick, modifier = target, enabled = model.enabled, shape = shape, contentPadding = padding,
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = container.background, contentColor = label.content, disabledContainerColor = fill, disabledContentColor = ink),
                content = face,
            )
            ButtonStyle.LINK -> TextButton(
                onClick = model.onClick, modifier = target, enabled = model.enabled, shape = shape, contentPadding = padding,
                colors = ButtonDefaults.textButtonColors(containerColor = container.background, contentColor = label.content, disabledContainerColor = fill, disabledContentColor = ink),
                content = face,
            )
            // catalog-range: Material's elevated button, its raised fill and level from the recipe.
            ButtonStyle.ELEVATED -> ElevatedButton(
                onClick = model.onClick, modifier = target, enabled = model.enabled, shape = shape, contentPadding = padding,
                colors = ButtonDefaults.elevatedButtonColors(containerColor = container.background, contentColor = label.content, disabledContainerColor = fill, disabledContentColor = ink),
                elevation = ButtonDefaults.elevatedButtonElevation(defaultElevation = container.elevationLevel),
                content = face,
            )
            ButtonStyle.OUTLINE -> OutlinedButton(
                onClick = model.onClick, modifier = target, enabled = model.enabled, shape = shape, contentPadding = padding,
                colors = ButtonDefaults.outlinedButtonColors(containerColor = container.background, contentColor = label.content, disabledContainerColor = fill, disabledContentColor = ink),
                border = when {
                    model.enabled -> if (container.hasBorder) BorderStroke(container.borderWidth, container.border) else ButtonDefaults.outlinedButtonBorder(enabled = true)
                    !styled -> ButtonDefaults.outlinedButtonBorder(enabled = false)
                    offContainer.hasBorder -> BorderStroke(offContainer.borderWidth, offContainer.border.faded(offContainer.alpha))
                    offContainer.border == Color.Transparent -> null // layout: the disabled state names no edge
                    else -> ButtonDefaults.outlinedButtonBorder(enabled = false)
                },
                content = face,
            )
        }
    }

    /** A text button's face at [height]: Material's icon size, icon spacing and label style for that height, then the child. */
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    private fun Face(model: ButtonModel, height: Dp) {
        CompositionLocalProvider(LocalOrchelContentColor provides LocalContentColor.current) {
            BusySwap(model.busy, indicator = { Spinner(ButtonDefaults.iconSizeFor(height)) }) { FaceContent(model, height) }
        }
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    private fun FaceContent(model: ButtonModel, height: Dp) {
        androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            val icon = model.icon?.let { catalogIcon(it, ButtonDefaults.iconSizeFor(height), filled = model.selected == true) }
            // catalog-range `iconPosition`: the icon before the label, or after it.
            if (icon != null && !model.iconTrailing) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
                Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(height)))
            }
            // A label inside a control takes the control's label style (design-foundations): Material's for the height.
            ChildContent(model.label, label = ButtonDefaults.textStyleFor(height))
            if (icon != null && model.iconTrailing) {
                Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(height)))
                Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
            }
        }
    }

    /** An icon or fab variant's face: the icon alone (filled when selected); the child is the name. */
    @Composable
    private fun Glyph(model: ButtonModel, style: PartStyle, size: Dp = style.iconSize) {
        val icon = catalogIcon(model.icon ?: "add", size, filled = model.selected == true) ?: return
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
