package com.orchel.catalog.orchel.g3

import com.orchel.catalog.with
import com.orchel.catalog.textLook
import com.orchel.catalog.glyphLook
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.reportLooks
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import com.orchel.catalog.orchel.packShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.PartStyle
import com.orchel.catalog.Recipe
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.partSurface
import com.orchel.catalog.unstyled.UnstyledButton
import com.orchel.catalog.unstyled.focusRing

/*
 * The Orchel pack's small parts for group G3 (close buttons, month arrows, toast and banner actions,
 * menu items): Compose Unstyled's `UnstyledButton` with the part's focus ring and pressed overlay,
 * at least the part's size on each side. Every value is the recipe's part. No Material.
 */

/** A target on `UnstyledButton` drawn as [recipe]'s [part] read on [details]: [role] (a Button by default), its minimum size, fill and border, a focus ring and a pressed overlay. */
@Composable
internal fun OrchelTarget(
    recipe: Recipe,
    part: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    role: Role = Role.Button,
    details: Array<String> = emptyArray(),
    content: @Composable () -> Unit,
) {
    val style = recipe.part(part, *details)
    val focused = recipe.with("focused").part(part, *details)
    val interactions = remember { MutableInteractionSource() }
    UnstyledButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = style.paddingX, vertical = style.paddingY),
        role = role,
        modifier = modifier
            .focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing, shape = style.shape, offset = focused.focusRingWidth)
            .sizeIn(minWidth = style.minWidth, minHeight = style.minHeight)
            .alpha(style.alpha)
            .partSurface(style),
        indication = recipe.indication(part, *details),
        interactionSource = interactions,
        content = content,
    )
}

/** A catalog icon in [style]'s colour and icon size; decorative unless it has a [description]. */
@Composable
internal fun OrchelIcon(name: String, style: PartStyle, modifier: Modifier = Modifier, description: String? = null, filled: Boolean = false) {
    val vector = catalogIcon(name, style.iconSize, filled) ?: return
    Image(
        painter = vector,
        contentDescription = description,
        modifier = modifier.size(style.iconSize),
        colorFilter = ColorFilter.tint(style.content),
    )
}

/** An icon-only button named [description], drawn as [recipe]'s [part]. */
@Composable
internal fun OrchelIconButton(icon: String, description: String, recipe: Recipe, part: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    OrchelTarget(recipe, part, onClick = onClick, enabled = enabled, modifier = modifier.semantics { contentDescription = description }) {
        OrchelIcon(icon, recipe.part(part))
    }
}

/** A text button: its [label] in [recipe]'s [part]. */
@Composable
internal fun OrchelTextButton(label: String, recipe: Recipe, part: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OrchelTarget(recipe, part, onClick = onClick, modifier = modifier) {
        BasicText(label, style = recipe.part(part).text)
    }
}

/** Text in [style]'s type and colour. */
@Composable
internal fun OrchelText(text: String, style: PartStyle, modifier: Modifier = Modifier) =
    BasicText(text, modifier, style = style.text)

/**
 * A panel: [style]'s elevation, fill and border in [shape], leaving what it holds unclipped, so a
 * child's focus ring and overlay reach as far as they always did. A target clips; a panel doesn't.
 */
@Composable
internal fun Modifier.partPanel(style: PartStyle, shape: Shape = style.shape): Modifier {
    val filled = packShadow(style.elevation, shape).background(style.background.takeOrElse { Color.Transparent }, shape)
    return if (style.hasBorder) filled.border(style.borderWidth, style.border, shape) else filled
}

/**
 * Reports [style] as the anatomy part [part] of a target ([OrchelTarget]): its fill, edge, corner and
 * inset, with its [glyph] when it draws one, else its label's ink and font. Only while looks are reported.
 */
internal fun Modifier.targetLooks(style: PartStyle, part: String, glyph: String? = null): Modifier = reportLooks {
    // OrchelTarget paints no shadow, whatever elevation the part inherits through its details.
    val surface = style.surfaceLook(part, inset = true, shadowed = false)
    listOf(if (glyph != null) surface.with(style.glyphLook(part, glyph)) else surface.with(style.textLook(part)))
}

/** Reports [style] as the anatomy part [part] drawn as text. Only while looks are reported. */
internal fun Modifier.textLooks(style: PartStyle, part: String): Modifier = reportLooks { listOf(style.textLook(part)) }
