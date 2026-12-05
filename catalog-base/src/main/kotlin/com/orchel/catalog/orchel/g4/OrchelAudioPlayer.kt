package com.orchel.catalog.orchel.g4

import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.g4.AudioModel
import com.orchel.catalog.g4.AudioPlayerComponent
import com.orchel.catalog.g4.G4Strings
import com.orchel.catalog.g4.politeStatus
import com.orchel.catalog.partSurface
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `AudioPlayer` (parts `controls`, `title`): a panel with the
 * description as its title, the playing, paused or ended state announced politely, and
 * [OrchelMediaControls]. Paused at start; never autoplays.
 */
internal object OrchelAudioPlayer : AudioPlayerComponent() {
    @Composable
    override fun A2uiComponentScope.DrawAudio(model: AudioModel, modifier: Modifier) {
        val recipe = recipe("AudioPlayer", states = setOf(model.playback.status.name.lowercase()))
        val panel = recipe.part("controls")
        val icon = recipe.part("controlsIcon")
        val title = recipe.part("title")
        val status = recipe.part("controlsStatus")
        Column(
            modifier.fillMaxWidth().semantics { isTraversalGroup = true }.partSurface(panel).padding(horizontal = panel.paddingX, vertical = panel.paddingY),
            verticalArrangement = Arrangement.spacedBy(panel.gap),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(title.gap)) {
                OrchelG4Icon("musicNote", icon.content, icon.iconSize)
                OrchelG4Text(model.description ?: "Audio", title.type, title.content, Modifier.weight(1f))
                OrchelG4Text(G4Strings.status(model.playback.status), status.type, status.content, Modifier.politeStatus())
            }
            OrchelMediaControls(model.playback, recipe)
        }
    }
}
