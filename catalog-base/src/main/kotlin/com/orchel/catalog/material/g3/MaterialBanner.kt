package com.orchel.catalog.material.g3

import com.orchel.catalog.style.LookBanner
import com.orchel.catalog.style.lookObject
import com.orchel.catalog.icons.iconRole
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.takeOrElse
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.g3.G3Properties
import com.orchel.catalog.g3.G3Strings
import com.orchel.catalog.g3.Tone
import com.orchel.catalog.g3.boundItemAction
import com.orchel.catalog.g3.dismissActions
import com.orchel.catalog.g3.rememberDismissible
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `Banner` (parts `container`, `halo`, `icon`, `title`, `text`, `action`,
 * `dismiss`): Material 3 1.4.0 has no banner, so it is an outlined Material `Surface` on the pack's
 * recipe, edged and iconed in the tone's colour, the tone (named, and shown by the icon's
 * shape), title and text read together, a `TextButton` for its action
 * and, when `open` is bound, an `IconButton` that dismisses it by writing `false`. It shows while its
 * bound `open` is true (always when absent), announced once on appearance without moving focus:
 * politely, assertively only for the error tone.
 */
internal object MaterialBanner : A2uiComponent {
    override val name = "Banner"
    override val description = "An inline message, toned."
    override val properties = G3Properties.banner

    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        // census-batch-5: a looked banner draws its look under every drawer set.
        properties.lookObject()?.let { return LookBanner(properties, it, modifier) }
        val state = rememberDismissible(properties, alwaysWhenAbsent = true)
        if (!state.shown) return
        val tone = Tone.of(properties.get(G3Properties.tone))
        val title = properties.bind(G3Properties.title)?.takeIf { it.isNotBlank() }
        val text = properties.bind(G3Properties.bannerText).orEmpty()
        val actionLabel = properties.get(G3Properties.actionLabel)
        val action = boundItemAction(properties)?.takeIf { actionLabel != null }
        val recipe = recipe("Banner", null, setOf("open"))
        val container = recipe.part("container${tone.detail}")
        val icon = recipe.part("icon${tone.detail}")
        val halo = recipe.part("halo", tone.detail)
        val titleStyle = recipe.part("title")
        val textStyle = recipe.part("text")
        val actionStyle = recipe.part("action")
        val scope = this
        Surface(
            modifier
                .fillMaxWidth()
                .semantics { liveRegion = if (tone == Tone.ERROR) LiveRegionMode.Assertive else LiveRegionMode.Polite }
                .then(if (state.dismissible) Modifier.dismissActions { state.dismiss() } else Modifier),
            shape = container.shape,
            color = container.background,
            contentColor = textStyle.content,
            border = BorderStroke(container.borderWidth, container.border),
        ) {
            Row(Modifier.padding(start = container.paddingX, top = container.paddingTop, bottom = container.paddingBottom), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f).padding(vertical = textStyle.paddingY)) {
                    Row(Modifier.semantics(mergeDescendants = true) { }, horizontalArrangement = Arrangement.spacedBy(container.gap)) {
                        // A halo (core-components) where the pack gives one: material3's is empty, so the glyph stands alone.
                        if (halo.width.isSpecified) {
                            Box(Modifier.size(halo.width, halo.height.takeOrElse { halo.width }).clip(halo.shape).background(halo.background), contentAlignment = Alignment.Center) {
                                CatalogIcon(iconRole(tone.icon), tone.spoken, Modifier.size(icon.iconSize), tint = icon.content, filled = true)
                            }
                        } else {
                            CatalogIcon(iconRole(tone.icon), tone.spoken, Modifier.size(icon.iconSize), tint = icon.content, filled = true)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(textStyle.gap)) {
                            if (title != null) Text(title, style = titleStyle.text)
                            Text(text, style = textStyle.text)
                        }
                    }
                    if (action != null && actionLabel != null) {
                        TextButton(
                            onClick = { scope.dispatchAction(action) },
                            modifier = Modifier.padding(start = actionStyle.gap),
                            colors = ButtonDefaults.textButtonColors(contentColor = actionStyle.content),
                        ) { Text(actionLabel) }
                    }
                }
                if (state.dismissible) CatalogIconButton(iconRole("close"), G3Strings.DISMISS, { state.dismiss() }, tint = recipe.part("dismiss").content)
            }
        }
    }
}
