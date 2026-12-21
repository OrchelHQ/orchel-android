package com.orchel.catalog.orchel

import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.catalog.A2uiBasicCatalogV1
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.LocalOrchelTextAlign
import com.orchel.catalog.Recipe
import com.orchel.catalog.g1.Expandable
import com.orchel.catalog.g1.TextContract
import com.orchel.catalog.g1.TextLook
import com.orchel.catalog.g1.moreControl
import com.orchel.catalog.g1.struck
import com.orchel.catalog.g1.tonedContent
import com.orchel.catalog.recipe
import com.orchel.catalog.ref
import com.orchel.catalog.reportLooks
import com.orchel.catalog.textLook
import androidx.compose.ui.graphics.isSpecified
import com.orchel.core.contract.RichTextContract

/**
 * [OrchelPack]'s `Text` (contract part `label`): `BasicText` in the variant's recipe, in the content
 * colour and line alignment where it is drawn, or inside a control in the control's label style
 * ([com.orchel.catalog.g2.LocalControlLabel]). `h1` to `h5` are headings, as the contract announces;
 * a text carries no margin (design-foundations): its stack owns the space. With `maxLines` the text ends in an
 * ellipsis; its semantics keep the full text, so the accessible name is never cut. On a toned surface
 * (catalog-range) it takes the tone's content colours; `struck` draws a line through it, read out as
 * deleted; `expandable` adds the recipe's `more` control below a text that overflows ([Expandable]).
 */
internal object PackText : TextContract() {
    @Composable
    override fun A2uiComponentScope.Draw(
        text: String,
        variant: A2uiBasicCatalogV1.Text.Variant,
        maxLines: Int?,
        accessibility: A2uiBasicCatalogV1.AccessibilityAttributes?,
        look: TextLook,
        modifier: Modifier,
        expandable: Boolean,
    ) {
        // core-components: `label<Step>[Emphasized|Bold]` over the variant's style, then `label<Tone>`.
        val recipe = recipe("Text", variant.value)
        val label = recipe.part("label", *look.details(recipe))
        val spoken = spokenName(accessibility, text)
        val control = com.orchel.catalog.g2.LocalControlLabel.current
        val toneAround = com.orchel.catalog.g1.LocalSurfaceTone.current
        val color = if (control != null) label.content.takeIfSpecified() ?: LocalOrchelContentColor.current else tonedContent(look.tone?.wire, label.content, LocalOrchelContentColor.current)
        val style = (control ?: label.type).copy(
            color = color,
            textAlign = LocalOrchelTextAlign.current,
            textDecoration = if (look.struck) TextDecoration.LineThrough else null,
        )
        // catalog-reach fix 2: a button's label stays on one line, ending in an ellipsis.
        val oneLine = control != null && com.orchel.catalog.g2.LocalControlOneLine.current
        Expandable(
            if (oneLine) RichTextContract(1, false) else RichTextContract(maxLines, expandable),
            modifier,
            text = { textModifier, lines, overflowed ->
                BasicText(
                    text = text,
                    modifier = textModifier
                        .then(if (spoken != null) Modifier.semantics { contentDescription = spoken } else Modifier)
                        .then(if (isHeading(variant)) Modifier.semantics { heading() } else Modifier)
                        .struck(look.struck)
                        .reportLooks {
                            val tone = toneAround
                            val inkSource = when {
                                // A label inside a control takes the control's ink: `inherited`, which the
                                // ruler resolves to the control's token (the map's rule 2).
                                control != null -> if (label.content.isSpecified) label.ref("content") else "inherited"
                                tone != null -> "tones.${tone.name}.${if (tone.forText(look.tone?.wire) == tone.contentSub && tone.contentSub != tone.content) "contentSub" else "content"}"
                                label.content.isSpecified -> label.ref("content")
                                else -> "inherited"
                            }
                            listOf(label.textLook("label", ink = color, inkSource = inkSource, font = style, fontSource = if (control != null) "control.label" else label.ref("type")))
                        },
                    style = style,
                    overflow = if (lines != null) TextOverflow.Ellipsis else TextOverflow.Clip,
                    maxLines = lines ?: Int.MAX_VALUE,
                    onTextLayout = { overflowed(it.hasVisualOverflow) },
                )
            },
            more = { word, toggle -> MoreControl(recipe, word, toggle) },
        )
    }
}

/**
 * The More and Less control (catalog-range; `Text` and `RichText`): [word] in [recipe]'s `more` part,
 * in a target of at least its `minWidth` by `minHeight` (the 48 dp floor), with a pressed overlay in
 * its own colour.
 */
@Composable
internal fun MoreControl(recipe: Recipe, word: String, toggle: () -> Unit) {
    val more = recipe.part("more")
    val interactions = remember { MutableInteractionSource() }
    val indication = remember(recipe, more.content) { recipe.indication("more", more.content) }
    Box(
        Modifier
            .sizeIn(minWidth = more.minWidth, minHeight = more.minHeight)
            .moreControl()
            .clickable(interactionSource = interactions, indication = indication, onClick = toggle),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicText(word, style = more.text)
    }
}

private fun androidx.compose.ui.graphics.Color.takeIfSpecified() = takeIf { it != androidx.compose.ui.graphics.Color.Unspecified }
