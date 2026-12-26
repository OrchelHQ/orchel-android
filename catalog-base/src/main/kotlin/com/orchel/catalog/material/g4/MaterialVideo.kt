package com.orchel.catalog.material.g4

import com.orchel.catalog.icons.orBlank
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
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `Video` (parts `poster`, `surface`, `controls`): Media3's
 * `PlayerSurface` in a 16:9 frame in the recipe's shape, named by the description, the poster over it
 * until the first play, then [MaterialMediaControls] and the description as its caption with the
 * playing, paused or ended state announced politely. Paused at start; a refused source shows "Media
 * unavailable" on the surface with no poster under it (white words over a picture could not be read;
 * a11y-audits) and disables the controls.
 */
internal object MaterialVideo : VideoComponent() {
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
                // A TextureView, drawn in the window with what is over it: clipped to the frame's corners, under the
                // controls and the poster, and in a screenshot (a SurfaceView's picture sits apart from the window's,
                // unclipped, and lags a scroll).
                if (player != null) PlayerSurface(player, Modifier.fillMaxSize(), surfaceType = androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW)
                val poster = model.poster?.painter
                if (!playback.started && playback.status != Playback.Status.FAILED && poster != null) Image(poster, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                if (playback.status == Playback.Status.FAILED) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(catalogIcon(iconRole("brokenImage")).orBlank(), contentDescription = null, Modifier.size(surface.iconSize), tint = surface.content)
                        Text(G4Strings.MEDIA_UNAVAILABLE, color = surface.content, style = surface.type)
                    }
                }
            }
            MaterialMediaControls(playback, recipe, model.description)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(caption.gap)) {
                Text(model.description.orEmpty(), Modifier.weight(1f), style = caption.type, color = caption.content)
                Text(G4Strings.status(playback.shown), Modifier.politeStatus(), style = status.type, color = status.content)
            }
        }
    }
}
