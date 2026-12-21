package com.orchel.catalog.material.g1

import com.orchel.catalog.DrawnLooks
import com.orchel.catalog.PartLook
import com.orchel.catalog.ref
import com.orchel.catalog.reportLooks
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.textLook
import com.orchel.catalog.with
import androidx.compose.ui.unit.dp
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import com.orchel.catalog.icons.catalogIcon
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import com.orchel.catalog.orchel.Child
import com.orchel.catalog.g1.BadgeContract
import com.orchel.catalog.g1.badgeAnchor
import com.orchel.catalog.g1.BadgeSpec
import com.orchel.catalog.g1.BadgeVariant
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `Badge` (parts `anchor`, `badge`): Material's `Badge` in the
 * tone's recipe colours (a 6 dp dot, or the count or label), alone or on its child through Material's
 * `BadgedBox`. On a child the two are one node: the child's name, then the count or label.
 */
internal object MaterialBadge : BadgeContract() {
    @Composable
    override fun A2uiComponentScope.Draw(spec: BadgeSpec, modifier: Modifier) {
        val recipe = recipe("Badge", spec.variant.wire)
        // core-components: the family (`badge<Family>`, soft), then `badge<Family>Solid` when solid.
        val style = spec.toned(recipe.part("badge", *spec.details))
        val badge: @Composable (Modifier) -> Unit = { badgeModifier ->
            val spoken = spec.spoken
            val typography = androidx.compose.material3.MaterialTheme.typography
            val node = badgeModifier.reportLooks {
                val tag = spec.variant == BadgeVariant.Tag && spec.shown != null
                val text = spec.shown != null && spec.variant != BadgeVariant.Dot
                val pill = if (tag) style.surfaceLook("badge", inset = true) else PartLook("badge", fill = style.background, radius = DrawnLooks.MATERIAL_CORNER_FULL, source = buildMap { style.ref("background")?.let { put("fill", it) }; put("radius", "platform.material.cornerFull") })
                listOf(
                    when {
                        tag -> pill.with(style.textLook("badge"))
                        text -> pill.with(style.textLook("badge", font = typography.labelSmall, fontSource = "platform.material.labelSmall"))
                        else -> pill
                    },
                )
            }.clearAndSetSemantics { if (spoken != null) contentDescription = spoken }
            val shown = spec.shown
            if (spec.variant == BadgeVariant.Tag && shown != null) {
                // catalog-range: Material has no tag, so a Surface in the family's colours at `badgeTag`'s size, its glyph and Material's Text.
                Surface(node, shape = style.shape, color = style.background, contentColor = style.content) {
                    Row(
                        Modifier.sizeIn(minWidth = style.minWidth, minHeight = style.minHeight).padding(horizontal = style.paddingX, vertical = style.paddingY),
                        horizontalArrangement = Arrangement.spacedBy(style.gap),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        spec.icon?.let { name -> catalogIcon(name, style.iconSize)?.let { Icon(it, contentDescription = null, modifier = Modifier.size(style.iconSize)) } }
                        Text(shown, style = style.type, maxLines = 1)
                    }
                }
            } else if (spec.variant == BadgeVariant.Dot || spec.shown == null) Badge(node, containerColor = style.background) else Badge(node, containerColor = style.background, contentColor = style.content) { Text(spec.shown) }
        }
        val child = spec.child
        if (child == null) {
            Box(modifier) { badge(Modifier) }
        } else {
            val scope = this
            BadgedBox(badge = { badge(Modifier) }, modifier = modifier.badgeAnchor(spec)) { scope.Child(child) }
        }
    }
}
