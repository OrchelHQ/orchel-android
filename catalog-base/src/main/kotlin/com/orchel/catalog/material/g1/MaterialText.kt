package com.orchel.catalog.material.g1

import com.orchel.catalog.ref
import com.orchel.catalog.reportLooks
import com.orchel.catalog.textLook
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.takeOrElse
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.catalog.A2uiBasicCatalogV1
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import com.orchel.catalog.LocalOrchelTextAlign
import com.orchel.catalog.g1.LocalSurfaceTone
import com.orchel.catalog.Recipe
import com.orchel.catalog.g1.Expandable
import com.orchel.catalog.g1.TextContract
import com.orchel.catalog.g1.TextLook
import com.orchel.catalog.g1.struck
import com.orchel.catalog.recipe
import com.orchel.core.contract.RichTextContract

/**
 * [com.orchel.catalog.Material3Pack]'s `Text` (part `label`): Material's `Text` in the variant's
 * recipe, which holds the style AndroidX's Material A2UI text gives each variant (headline large to
 * title medium for `h1` to `h5`, label medium for `caption`, body large for `body`) and its spacing
 * around headings, with its heading semantics, plus `maxLines`: the text ends in an ellipsis and keeps its full text as its name.
 * On a toned surface (catalog-range) it takes the tone's content colours; `struck` draws a line
 * through it, read out as deleted; `expandable` adds Material's `TextButton` in the recipe's `more`
 * part below a text that overflows ([Expandable]).
 */
internal object MaterialText : TextContract() {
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
        val toneAround0 = LocalSurfaceTone.current
        val contentNow = androidx.compose.material3.LocalContentColor.current
        val tone = if (control == null) LocalSurfaceTone.current?.forText(look.tone?.wire) else null
        val base = (control?.let { label.text.merge(it) } ?: label.text).copy(textAlign = LocalOrchelTextAlign.current, textDecoration = if (look.struck) TextDecoration.LineThrough else null)
        val style = if (tone != null) base.copy(color = tone) else base
        // catalog-reach fix 2: a button's label stays on one line, ending in an ellipsis.
        val oneLine = control != null && com.orchel.catalog.g2.LocalControlOneLine.current
        Expandable(
            if (oneLine) RichTextContract(1, false) else RichTextContract(maxLines, expandable),
            modifier,
            text = { textModifier, lines, overflowed ->
                Text(
                    text = text,
                    modifier = textModifier
                        .then(if (spoken != null) Modifier.semantics { contentDescription = spoken } else Modifier)
                        .then(if (isHeading(variant)) Modifier.semantics { heading() } else Modifier)
                        .struck(look.struck)
                        .reportLooks {
                            val toneAround = toneAround0
                            val inkSource = when {
                                tone != null && toneAround != null -> "tones.${toneAround.name}.${if (tone == toneAround.contentSub && tone != toneAround.content) "contentSub" else "content"}"
                                style.color.isSpecified -> label.ref("content") ?: if (control != null) "inherited" else "property"
                                // A label inside a control takes the control's ink (the map's rule 2).
                                control != null -> "inherited"
                                else -> "inherited"
                            }
                            listOf(label.textLook("label", ink = style.color.takeOrElse { contentNow }, inkSource = inkSource, font = style, fontSource = if (control != null) "control.label" else label.ref("type")))
                        },
                    style = style,
                    maxLines = lines ?: Int.MAX_VALUE,
                    overflow = if (lines != null) TextOverflow.Ellipsis else TextOverflow.Clip,
                    onTextLayout = { overflowed(it.hasVisualOverflow) },
                )
            },
            more = { word, toggle -> MaterialMore(recipe, word, toggle) },
        )
    }
}

/** The More and Less control (catalog-range; `Text` and `RichText`): Material's `TextButton` in the recipe's `more` part, at least its 48 dp target. */
@Composable
internal fun MaterialMore(recipe: Recipe, word: String, toggle: () -> Unit) {
    val more = recipe.part("more")
    TextButton(
        onClick = toggle,
        modifier = Modifier.sizeIn(minWidth = more.minWidth, minHeight = more.minHeight),
        colors = ButtonDefaults.textButtonColors(contentColor = more.content),
    ) { Text(word, style = more.type) }
}
