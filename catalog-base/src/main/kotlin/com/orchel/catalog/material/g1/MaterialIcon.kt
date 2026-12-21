package com.orchel.catalog.material.g1

import com.orchel.catalog.g1.mediaStatus
import com.orchel.catalog.g1.LoadingAsset
import com.orchel.catalog.g1.ownSize
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.g1.G1Size
import com.orchel.catalog.g1.IconContract
import com.orchel.catalog.g1.IconGlyph
import com.orchel.catalog.g1.TextTone
import com.orchel.catalog.g1.tonedContent
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.media.rememberMediaImage
import com.orchel.catalog.recipe
import com.orchel.core.media.MediaSource

/**
 * [com.orchel.catalog.Material3Pack]'s `Icon` (part `glyph`): Material's `Icon` drawing the pack's glyph
 * for the name at the size's step (`glyph<Size>`), Material Symbols' filled form with `filled`, in the
 * tone's role (`glyph<Tone>`), a toned surface's content colour, or else the content colour; an `asset`
 * is the app's own picture at that size, tinted only by a `tone`. An image named by its description, or
 * hidden when it has none.
 */
internal object MaterialIcon : IconContract() {
    @Composable
    override fun A2uiComponentScope.Draw(glyph: IconGlyph, description: String?, size: G1Size, tone: TextTone?, modifier: Modifier) {
        val style = recipe("Icon").part("glyph", size.detail, tone?.detail.orEmpty())
        val named = (if (description == null) modifier.semantics { hideFromAccessibility() } else modifier).ownSize().size(style.iconSize)
        val color = tonedContent(tone?.wire, style.content, LocalContentColor.current)
        val asset = glyph.asset
        if (asset != null) {
            val image = rememberMediaImage(asset, setOf(MediaSource.ASSET))
            // While it loads, its room, saying so (what the render worker waits on); unavailable, nothing.
            val painter = image.painter ?: return LoadingAsset(image, named, description)
            Image(painter, contentDescription = null, modifier = named.semantics { if (description != null) contentDescription = description; mediaStatus = image.status }, contentScale = ContentScale.Fit, colorFilter = if (tone != null) ColorFilter.tint(color) else null)
            return
        }
        val vector = catalogIcon(glyph.name ?: return, style.iconSize, glyph.filled) ?: return
        Icon(painter = vector, contentDescription = description, modifier = named, tint = color)
    }
}
