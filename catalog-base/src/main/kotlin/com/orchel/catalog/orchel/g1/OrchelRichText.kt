package com.orchel.catalog.orchel.g1

import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.LocalOrchelTextAlign
import com.orchel.catalog.g1.CountdownComponent
import com.orchel.catalog.g1.Expandable
import com.orchel.catalog.g1.PackTextDrawer
import com.orchel.catalog.g1.PlainRule
import com.orchel.catalog.g1.RichTextComponent
import com.orchel.catalog.g1.RichTextLayout
import com.orchel.catalog.g1.TextLook
import com.orchel.catalog.g1.TextTone
import com.orchel.catalog.g1.tonedContent
import com.orchel.catalog.orchel.MoreControl
import com.orchel.catalog.recipe
import com.orchel.core.contract.RichTextContract
import com.orchel.core.richtext.RichDocument

/** The `orchel` pack's texts: `BasicText`, ellipsised when clamped, aligned as the stack around it says. */
private val OrchelTexts: PackTextDrawer = { text, style, modifier, maxLines, onLayout ->
    BasicText(
        text,
        modifier,
        style = style.copy(textAlign = LocalOrchelTextAlign.current),
        onTextLayout = onLayout,
        overflow = if (maxLines != null) TextOverflow.Ellipsis else TextOverflow.Clip,
        maxLines = maxLines ?: Int.MAX_VALUE,
    )
}

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `RichText` (parts `label`, `heading`, `list`, `quote`,
 * `rule`, `code`, `link`, `more`): the shared [RichTextLayout] in `BasicText`, its rule a bar in the
 * recipe's `rule` fill, its More and Less control the pack's [MoreControl].
 */
internal object OrchelRichText : RichTextComponent() {
    @Composable
    override fun A2uiComponentScope.Draw(document: RichDocument, tone: TextTone?, contract: RichTextContract, modifier: Modifier) {
        val recipe = recipe("RichText")
        Expandable(
            contract,
            modifier,
            text = { textModifier, lines, overflowed -> RichTextLayout(document, tone, recipe, lines, overflowed, textModifier, OrchelTexts) { PlainRule(it) } },
            more = { word, toggle -> MoreControl(recipe, word, toggle) },
        )
    }
}

/** [com.orchel.catalog.orchel.OrchelPack]'s `Countdown` (part `label`): `BasicText` in the recipe's `label` on the look's details, its tone as Text's. */
internal object OrchelCountdown : CountdownComponent() {
    @Composable
    override fun A2uiComponentScope.Draw(text: String, look: TextLook, modifier: Modifier) {
        val countdown = recipe("Countdown")
        val label = countdown.part("label", *look.details(countdown))
        val color = tonedContent(look.tone?.wire, label.content, LocalOrchelContentColor.current)
        BasicText(text, modifier, style = label.type.copy(color = color, textAlign = LocalOrchelTextAlign.current))
    }
}
