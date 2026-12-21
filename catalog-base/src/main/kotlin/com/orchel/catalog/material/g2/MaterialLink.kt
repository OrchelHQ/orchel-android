package com.orchel.catalog.material.g2

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.g2.ExternalLinks
import com.orchel.catalog.g2.LinkComponent
import com.orchel.catalog.g2.LinkModel
import com.orchel.catalog.g2.linkText
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `Link` (part `label`): Material's `Text` carrying a
 * `LinkAnnotation` (so the platform exposes it as a link), underlined in the recipe's colour, with an
 * external marker; the row is the target, and its click label names the destination host. Its
 * ripple and focus are Material's. A URL the media policy refuses is drawn as plain text and opens
 * nothing.
 */
internal object MaterialLink : LinkComponent() {

    @Composable
    override fun Draw(model: LinkModel, modifier: Modifier) {
        val label = recipe("Link").part("label")
        val host = model.host
        val target = if (host != null) {
            Modifier.clickable(onClickLabel = ExternalLinks.clickLabel(host), onClick = model.open)
        } else {
            Modifier.semantics(mergeDescendants = true) {}
        }
        Row(
            modifier.sizeIn(minHeight = label.minHeight).then(target),
            horizontalArrangement = Arrangement.spacedBy(label.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(linkText(model, label.content), style = label.type, color = if (host != null) label.content else LocalContentColor.current)
            if (host != null) catalogIcon(iconRole("openInNew"))?.let { Icon(it, contentDescription = null, modifier = Modifier.size(label.iconSize), tint = label.content) }
        }
    }
}
