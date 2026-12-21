package com.orchel.catalog.orchel.g2

import com.orchel.catalog.icons.iconRole
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.g2.ExternalLinks
import com.orchel.catalog.g2.LinkComponent
import com.orchel.catalog.g2.LinkModel
import com.orchel.catalog.g2.linkText
import com.orchel.catalog.recipe
import com.orchel.catalog.unstyled.focusRing

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Link` (part `label`) on Compose foundation: `BasicText`
 * carrying a `LinkAnnotation` (exposed as a link), underlined in the recipe's colour, with an
 * external marker; the row is the target, its click label naming the destination host, with a
 * pressed overlay and a focus ring. A refused URL is plain text.
 */
internal object OrchelLink : LinkComponent() {

    @Composable
    override fun Draw(model: LinkModel, modifier: Modifier) {
        val recipe = recipe("Link")
        val label = recipe.part("label")
        val focused = recipe.with("focused").part("label")
        val host = model.host
        val interactions = remember { MutableInteractionSource() }
        val target = if (host != null) {
            Modifier
                .focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing, shape = label.shape)
                .clickable(interactionSource = interactions, indication = recipe.indication("label"), onClickLabel = ExternalLinks.clickLabel(host), onClick = model.open)
        } else {
            Modifier.semantics(mergeDescendants = true) {}
        }
        Row(
            modifier.sizeIn(minHeight = label.minHeight).then(target),
            horizontalArrangement = Arrangement.spacedBy(label.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(linkText(model, label.content), label.type, if (host != null) label.content else LocalOrchelContentColor.current)
            if (host != null) Glyph(iconRole("openInNew"), label.content, size = label.iconSize)
        }
    }
}
