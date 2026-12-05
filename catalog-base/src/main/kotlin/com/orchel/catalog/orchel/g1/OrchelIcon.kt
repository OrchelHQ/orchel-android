package com.orchel.catalog.orchel.g1

import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.g1.G1Size
import com.orchel.catalog.g1.IconContract
import com.orchel.catalog.g1.IconGlyph
import com.orchel.catalog.g1.TextTone
import com.orchel.catalog.g1.tonedContent
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.media.rememberMediaImage
import com.orchel.catalog.recipe
import com.orchel.catalog.unstyled.g1.UnstyledIcon
import com.orchel.core.media.MediaSource

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Icon` (part `glyph`): Compose Unstyled's `UnstyledIcon` with the
 * pack's glyph for the name at the size's step (`glyph<Size>`; Lucide's stroke follows it), its filled form
 * with `filled`, tinted with the tone's role (`glyph<Tone>`), a toned surface's content colour, or else the
 * content colour; an `asset` is the app's own picture at that size, tinted only by a `tone`. An image named
 * by its description, or hidden when it has none.
 */
internal object OrchelIcon : IconContract() {
    @Composable
    override fun A2uiComponentScope.Draw(glyph: IconGlyph, description: String?, size: G1Size, tone: TextTone?, modifier: Modifier) {
        val style = recipe("Icon").part("glyph", size.detail, tone?.detail.orEmpty())
        val named = (if (description == null) modifier.semantics { hideFromAccessibility() } else modifier).size(style.iconSize)
        val asset = glyph.asset
        if (asset != null) {
            val painter = rememberMediaImage(asset, setOf(MediaSource.ASSET)).painter ?: return
            val tint = if (tone != null) ColorFilter.tint(tonedContent(tone.wire, style.content, LocalOrchelContentColor.current)) else null
            Image(painter, contentDescription = null, modifier = named.semantics { if (description != null) contentDescription = description }, contentScale = ContentScale.Fit, colorFilter = tint)
            return
        }
        val vector = catalogIcon(glyph.name ?: return, style.iconSize, glyph.filled) ?: return
        UnstyledIcon(
            imageVector = vector,
            contentDescription = description,
            modifier = named,
            tint = tonedContent(tone?.wire, style.content, LocalOrchelContentColor.current),
        )
    }
}
