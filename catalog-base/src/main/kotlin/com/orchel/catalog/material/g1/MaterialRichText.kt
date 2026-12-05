package com.orchel.catalog.material.g1

import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.LocalOrchelTextAlign
import com.orchel.catalog.g1.CountdownComponent
import com.orchel.catalog.g1.Expandable
import com.orchel.catalog.g1.PackTextDrawer
import com.orchel.catalog.g1.RichTextComponent
import com.orchel.catalog.g1.RichTextLayout
import com.orchel.catalog.g1.TextLook
import com.orchel.catalog.g1.TextTone
import com.orchel.catalog.g1.tonedContent
import com.orchel.catalog.recipe
import com.orchel.core.contract.RichTextContract
import com.orchel.core.richtext.RichDocument

/** Material's `Text` for a RichText's runs, ellipsised when clamped. */
private val MaterialTexts: PackTextDrawer = { text, style, modifier, maxLines, onLayout ->
    Text(
        text,
        modifier,
        style = style.copy(textAlign = LocalOrchelTextAlign.current),
        maxLines = maxLines ?: Int.MAX_VALUE,
        overflow = if (maxLines != null) TextOverflow.Ellipsis else TextOverflow.Clip,
        onTextLayout = onLayout,
    )
}

/**
 * [com.orchel.catalog.Material3Pack]'s `RichText` (parts `label`, `heading`, `list`, `quote`, `rule`,
 * `code`, `link`, `more`): the shared [RichTextLayout] in Material's `Text`, its rule Material's
 * `HorizontalDivider` in the recipe's `rule` thickness and colour, its More and Less control
 * Material's `TextButton` ([MaterialMore]).
 */
internal object MaterialRichText : RichTextComponent() {
    @Composable
    override fun A2uiComponentScope.Draw(document: RichDocument, tone: TextTone?, contract: RichTextContract, modifier: Modifier) {
        val recipe = recipe("RichText")
        Expandable(
            contract,
            modifier,
            text = { textModifier, lines, overflowed ->
                RichTextLayout(document, tone, recipe, lines, overflowed, textModifier, MaterialTexts) { rule -> HorizontalDivider(thickness = rule.height, color = rule.background) }
            },
            more = { word, toggle -> MaterialMore(recipe, word, toggle) },
        )
    }
}

/** [com.orchel.catalog.Material3Pack]'s `Countdown` (part `label`): Material's `Text` in the recipe's `label` on the look's details, its tone as Text's. */
internal object MaterialCountdown : CountdownComponent() {
    @Composable
    override fun A2uiComponentScope.Draw(text: String, look: TextLook, modifier: Modifier) {
        val countdown = recipe("Countdown")
        val label = countdown.part("label", *look.details(countdown))
        val color = tonedContent(look.tone?.wire, label.content, LocalOrchelContentColor.current)
        Text(text, modifier, style = label.type.copy(color = color, textAlign = LocalOrchelTextAlign.current))
    }
}
