package com.orchel.catalog.orchel.g2

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.PartStyle
import com.orchel.catalog.icons.catalogIcon

/*
 * Small drawing parts the Orchel pack's G2 components share: a catalog icon tinted with a colour
 * role, and a line of text in a token style. Foundation only.
 */

/** Catalog icon [name] in the pack's icon set (filled when [filled]) in [color], [size] square; decorative unless [description] is given. */
@Composable
internal fun Glyph(name: String?, color: Color, size: Dp = LocalOrchelTokens.current.size.icon.large, filled: Boolean = false, description: String? = null, modifier: Modifier = Modifier) {
    val vector = name?.let { catalogIcon(it, size, filled) } ?: return
    Image(vector, contentDescription = description, colorFilter = ColorFilter.tint(color), modifier = modifier.size(size))
}

/** [text] in [style] and [color]. */
@Composable
internal fun Label(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) =
    BasicText(text, modifier, style = style.copy(color = color))

/** [text] (an annotated string, a link's) in [style] and [color]. */
@Composable
internal fun Label(text: AnnotatedString, style: TextStyle, color: Color, modifier: Modifier = Modifier) =
    BasicText(text, modifier, style = style.copy(color = color))

/** An editable part's selection: its `overlay` for the handles, and at its `opacity` behind the selected text. */
internal fun selectionColors(input: PartStyle) =
    TextSelectionColors(handleColor = input.overlay, backgroundColor = input.overlay.copy(alpha = input.opacity ?: 1f))

/**
 * A selection control's words (core-components): [label] in [plain] (the recipe's `label`); with a
 * [description], the label as the row's title in [title] (`label` ⊕ `labelTitle`) over the
 * description in [detail] (`label` ⊕ `labelDescription`), as the standard's CheckBox, Switch and
 * radio rows are.
 */
@Composable
internal fun ControlWords(label: String, description: String?, plain: PartStyle, title: PartStyle, detail: PartStyle, modifier: Modifier = Modifier) {
    if (description == null) return Label(label, plain.type, plain.content, modifier)
    Column(modifier) {
        Label(label, title.type, title.content)
        Label(description, detail.type, detail.content)
    }
}
