package com.orchel.catalog.material.g4

import com.orchel.catalog.icons.orBlank
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.orchel.catalog.Recipe
import com.orchel.catalog.g4.G4Strings
import com.orchel.catalog.g4.Playback
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.icons.iconRole

/**
 * The Material pack's media controls, for Video and AudioPlayer (part `controls`), drawn by the
 * caller's `recipe("Video")` or `recipe("AudioPlayer")`, which name the same details: a filled icon
 * button that plays, pauses or plays again (named by what it does and the media's [description],
 * Material's own target and disabled look), Material's `Slider` to seek (with forward and back 10 seconds as accessibility actions), and
 * the time.
 */
@Composable
internal fun MaterialMediaControls(playback: Playback, recipe: Recipe, description: String?, modifier: Modifier = Modifier) {
    val play = recipe.part("controlsPlay")
    val time = recipe.part("controlsTime")
    var dragging by remember { mutableStateOf<Float?>(null) }
    val duration = playback.durationMs.toFloat()
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(time.gap)) {
        val (icon, name) = when (playback.face) {
            Playback.Status.PLAYING -> iconRole("pause") to playback.action
            Playback.Status.ENDED -> iconRole("play") to playback.action
            else -> iconRole("play") to playback.action
        }
        FilledIconButton(
            onClick = playback::toggle,
            enabled = playback.enabled,
            colors = IconButtonDefaults.filledIconButtonColors().copy(containerColor = play.background, contentColor = play.content),
        ) {
            Icon(catalogIcon(icon).orBlank(), contentDescription = G4Strings.media(name, description))
        }
        Slider(
            value = dragging ?: playback.positionMs.toFloat().coerceIn(0f, duration.coerceAtLeast(0f)),
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { playback.seekTo(it.toLong()) }
                dragging = null
            },
            valueRange = 0f..duration.coerceAtLeast(1f),
            enabled = playback.enabled && duration > 0f,
            modifier = Modifier.weight(1f).semantics {
                contentDescription = G4Strings.SEEK
                stateDescription = "${G4Strings.time(playback.positionMs)} of ${G4Strings.time(playback.durationMs)}"
                customActions = playback.seekActions
            },
        )
        Text(
            "${G4Strings.time(playback.positionMs)} / ${G4Strings.time(playback.durationMs)}",
            style = time.type,
            color = time.content,
        )
    }
}
