package com.orchel.catalog.orchel.g1

import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import com.orchel.catalog.orchel.g2.Glyph
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import com.orchel.catalog.orchel.Child
import com.orchel.catalog.g1.BadgeContract
import com.orchel.catalog.g1.badgeAnchor
import com.orchel.catalog.g1.BadgeSpec
import com.orchel.catalog.g1.BadgeVariant
import com.orchel.catalog.recipe
import com.orchel.catalog.reportLooks
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.textLook
import com.orchel.catalog.with

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Badge` (parts `anchor`, `badge`): a pill (or the `dot`
 * variant's dot) in the tone's family, soft or solid (core-components), with the count or label, alone, or at the child's top end
 * corner by `anchor`'s `gap`. On a child the two are one node: the child's name, then the count or label.
 */
internal object OrchelBadge : BadgeContract() {
    @Composable
    override fun A2uiComponentScope.Draw(spec: BadgeSpec, modifier: Modifier) {
        val recipe = recipe("Badge", spec.variant.wire)
        // core-components: the family (`badge<Family>`, soft), then `badge<Family>Solid` when solid.
        val style = spec.toned(recipe.part("badge", *spec.details))
        val spoken = spec.spoken
        val badge = @Composable { badgeModifier: Modifier ->
            // The look before the clearing, which drops the semantics after it on its node.
            val node = badgeModifier.reportLooks {
                val text = spec.shown != null && spec.variant != BadgeVariant.Dot
                val pill = style.surfaceLook("badge", inset = text)
                listOf(if (text) pill.with(style.textLook("badge")) else pill)
            }.clearAndSetSemantics { if (spoken != null) contentDescription = spoken }
            val shown = spec.shown
            if (spec.variant == BadgeVariant.Tag && shown != null) {
                // catalog-range: the tag's glyph, then its text, in the family's colours at `badgeTag`'s size.
                Row(
                    node.sizeIn(minWidth = style.minWidth, minHeight = style.minHeight).background(style.background, style.shape).padding(horizontal = style.paddingX, vertical = style.paddingY),
                    horizontalArrangement = Arrangement.spacedBy(style.gap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    spec.icon?.let { Glyph(it, style.content, size = style.iconSize) }
                    BasicText(shown, style = style.text, maxLines = 1)
                }
            } else if (spec.variant == BadgeVariant.Dot || shown == null) {
                Box(node.size(style.width, style.height).background(style.background, style.shape))
            } else {
                Box(node.sizeIn(minWidth = style.minWidth, minHeight = style.minHeight).background(style.background, style.shape).padding(horizontal = style.paddingX, vertical = style.paddingY), contentAlignment = Alignment.Center) {
                    // The Box centres the text: a centred alignment would lay the line out against the full width
                    // offered, so its right edge would sit past the badge's own width.
                    BasicText(shown, style = style.text, maxLines = 1)
                }
            }
        }
        val child = spec.child
        if (child == null) {
            Box(modifier) { badge(Modifier) }
        } else {
            val scope = this
            val inset = recipe.part("anchor").gap
            Box(modifier.badgeAnchor(spec)) {
                scope.Child(child)
                badge(Modifier.align(Alignment.TopEnd).offset(x = inset, y = -inset))
            }
        }
    }
}
