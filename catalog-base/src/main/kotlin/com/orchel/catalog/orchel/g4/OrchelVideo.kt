package com.orchel.catalog.orchel.g4

import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.media3.ui.compose.PlayerSurface
import com.orchel.catalog.g4.G4Strings
import com.orchel.catalog.g4.Playback
import com.orchel.catalog.g4.VideoComponent
import com.orchel.catalog.g4.VideoModel
import com.orchel.catalog.g4.politeStatus
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Video` (parts `poster`, `surface`, `controls`): Media3's
 * `PlayerSurface` in a 16:9 frame in the recipe's shape, named by the description, the poster over it
 * until the first play, then [OrchelMediaControls] and the description as caption with the playing,
 * paused or ended state announced politely. Paused at start; never autoplays.
 */
internal object OrchelVideo : VideoComponent() {
    @Composable
    override fun A2uiComponentScope.DrawVideo(model: VideoModel, modifier: Modifier) {
        val playback = model.playback
        val recipe = recipe("Video", states = setOf(playback.status.name.lowercase()))
        val surface = recipe.part("surface")
        val caption = recipe.part("controlsCaption")
        val status = recipe.part("controlsStatus")
        Column(modifier.fillMaxWidth().semantics { isTraversalGroup = true }, verticalArrangement = Arrangement.spacedBy(recipe.part("controls").gap)) {
            Box(
                Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(surface.shape).background(surface.background)
                    .semantics { contentDescription = model.description ?: "Video" },
                contentAlignment = Alignment.Center,
            ) {
                val player = playback.player
                if (player != null) PlayerSurface(player, Modifier.fillMaxSize())
                val poster = model.poster?.painter
                if (!playback.started && poster != null) Image(poster, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                if (playback.status == Playback.Status.FAILED) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        OrchelG4Icon("brokenImage", surface.content, surface.iconSize)
                        OrchelG4Text(G4Strings.MEDIA_UNAVAILABLE, surface.type, surface.content)
                    }
                }
            }
            OrchelMediaControls(playback, recipe)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(caption.gap)) {
                OrchelG4Text(model.description.orEmpty(), caption.type, caption.content, Modifier.weight(1f))
                OrchelG4Text(G4Strings.status(playback.status), status.type, status.content, Modifier.politeStatus())
            }
        }
    }
}
