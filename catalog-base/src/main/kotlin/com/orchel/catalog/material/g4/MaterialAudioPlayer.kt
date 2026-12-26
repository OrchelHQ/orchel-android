package com.orchel.catalog.material.g4

import com.orchel.catalog.icons.orBlank
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.g4.AudioModel
import com.orchel.catalog.g4.AudioPlayerComponent
import com.orchel.catalog.g4.G4Strings
import com.orchel.catalog.g4.politeStatus
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `AudioPlayer` (parts `controls`, `title`): a Material outlined
 * card with the description as its title, the playing, paused or ended state announced politely,
 * and [MaterialMediaControls]. Paused at start; it never plays by itself.
 */
internal object MaterialAudioPlayer : AudioPlayerComponent() {
    @Composable
    override fun A2uiComponentScope.DrawAudio(model: AudioModel, modifier: Modifier) {
        val recipe = recipe("AudioPlayer", states = setOf(model.playback.status.name.lowercase()))
        val panel = recipe.part("controls")
        val title = recipe.part("title")
        val status = recipe.part("controlsStatus")
        OutlinedCard(modifier.fillMaxWidth().semantics { isTraversalGroup = true }) {
            Column(Modifier.padding(horizontal = panel.paddingX, vertical = panel.paddingY), verticalArrangement = Arrangement.spacedBy(panel.gap)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(title.gap)) {
                    Icon(catalogIcon(iconRole("musicNote")).orBlank(), contentDescription = null, tint = recipe.part("controlsIcon").content)
                    Text(model.description ?: "Audio", Modifier.weight(1f), style = title.type, color = title.content)
                    Text(G4Strings.status(model.playback.shown), Modifier.politeStatus(), style = status.type, color = status.content)
                }
                MaterialMediaControls(model.playback, recipe, model.description)
            }
        }
    }
}
