package com.orchel.catalog.orchel.g3

import com.orchel.catalog.style.LookBanner
import com.orchel.catalog.style.lookObject
import com.orchel.catalog.icons.iconRole
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.takeOrElse
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.g3.G3Properties
import com.orchel.catalog.g3.G3Strings
import com.orchel.catalog.g3.Tone
import com.orchel.catalog.g3.boundItemAction
import com.orchel.catalog.g3.dismissActions
import com.orchel.catalog.g3.rememberDismissible
import com.orchel.catalog.partSurface
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Banner` (parts `container`, `halo`, `icon`, `title`,
 * `text`, `action`, `dismiss`): an inline, bordered card toned by `tone`, one of the ten status
 * families (core-components). The family shows in its mark only, the card does not change: its glyph
 * on a disc (`icon` ⊕ `icon<Family>`) in a halo (`halo` ⊕ `halo<Family>`, the family's container).
 * `container`'s `paddingTop` and `paddingBottom` inset its top and bottom. Where the halo draws, the mark stands over the words with the dismiss button beside it, `container`'s
 * `gap` between, as the standard's banner does; where it is empty the mark sits beside the words. The
 * tone's name, title and text read together as one node, then the action button, its label on the
 * words' keyline, and, when `open` is bound, a dismiss button that writes `false`. It shows while its
 * bound `open` is true (always when `open` is absent), announced once when it appears without moving
 * focus: politely, assertively only for the error tone. On Compose foundation.
 */
internal object OrchelBanner : A2uiComponent {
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
        val container = recipe.part("container", tone.detail)
        val halo = recipe.part("halo", tone.detail)
        val disc = recipe.part("icon", tone.detail)
        val titleStyle = recipe.part("title")
        val textStyle = recipe.part("text")
        val actionStyle = recipe.part("action")
        val stacked = halo.width.isSpecified
        val scope = this
        val mark = @Composable {
            Box(Modifier.size(halo.width.takeOrElse { disc.width }, halo.height.takeOrElse { disc.height }).partSurface(halo), contentAlignment = Alignment.Center) {
                Box(Modifier.size(disc.width, disc.height).partSurface(disc), contentAlignment = Alignment.Center) {
                    OrchelIcon(iconRole(tone.icon), disc, description = tone.spoken, filled = true)
                }
            }
        }
        val words = @Composable { wordsModifier: Modifier ->
            Column(wordsModifier, verticalArrangement = Arrangement.spacedBy(textStyle.gap)) {
                if (title != null) OrchelText(title, titleStyle)
                OrchelText(text, textStyle)
            }
        }
        // The action's label sits on the words' keyline, `action`'s `gap` in from the start (0 in the shipped packs): its
        // press area reaches into the inset (the design brief, section 6).
        val actionButton = @Composable {
            if (action != null && actionLabel != null) {
                OrchelTextButton(actionLabel, recipe, "action", onClick = { scope.dispatchAction(action) }, modifier = Modifier.padding(start = actionStyle.gap).offset(x = -actionStyle.paddingX))
            }
        }
        val dismiss = @Composable { if (state.dismissible) OrchelIconButton(iconRole("close"), G3Strings.DISMISS, recipe, "dismiss", { state.dismiss() }) }
        val announced = modifier
            .fillMaxWidth()
            .semantics { liveRegion = if (tone == Tone.ERROR) LiveRegionMode.Assertive else LiveRegionMode.Polite }
            .then(if (state.dismissible) Modifier.dismissActions { state.dismiss() } else Modifier)
            .partPanel(container)
        if (stacked) {
            Box(announced) {
                Column(Modifier.fillMaxWidth().padding(start = container.paddingX, end = container.paddingX, top = container.paddingTop, bottom = container.paddingBottom), verticalArrangement = Arrangement.spacedBy(container.gap)) {
                    // The mark and the words are one node; the buttons stay their own.
                    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, verticalArrangement = Arrangement.spacedBy(container.gap)) {
                        mark()
                        words(Modifier.fillMaxWidth().padding(vertical = textStyle.paddingY))
                    }
                    actionButton()
                }
                // The dismiss button stands beside the mark, at the card's top end, its target taking the end inset.
                Box(Modifier.align(Alignment.TopEnd).padding(top = container.paddingTop)) { dismiss() }
            }
        } else {
            Row(
                announced.padding(start = container.paddingX, top = container.paddingTop, bottom = container.paddingBottom),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(container.gap),
            ) {
                Column(Modifier.weight(1f).padding(vertical = textStyle.paddingY)) {
                    Row(Modifier.semantics(mergeDescendants = true) { }, horizontalArrangement = Arrangement.spacedBy(container.gap)) {
                        mark()
                        words(Modifier.weight(1f))
                    }
                    actionButton()
                }
                dismiss()
            }
        }
    }
}
