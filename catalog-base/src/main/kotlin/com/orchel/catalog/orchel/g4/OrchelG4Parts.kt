package com.orchel.catalog.orchel.g4

import com.orchel.catalog.with
import com.orchel.catalog.glyphLook
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.reportLooks
import com.orchel.catalog.icons.iconRole
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.orchel.catalog.Recipe
import com.orchel.catalog.g4.G4Strings
import com.orchel.catalog.g4.Playback
import com.orchel.catalog.g4.seekSemantics
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.partSurface
import com.orchel.catalog.unstyled.UnstyledButton
import com.orchel.catalog.unstyled.focusRing
import com.orchel.catalog.orchel.touchTarget
import androidx.compose.ui.unit.takeOrElse
import androidx.compose.ui.unit.isSpecified

/*
 * The Orchel pack's parts for group G4, on Compose foundation and the copied Unstyled primitives,
 * every value from the recipe the caller reads. Nothing here imports Material.
 */

/** A catalog icon, tinted; decorative unless it carries a [description]. */
@Composable
internal fun OrchelG4Icon(name: String, tint: Color, size: Dp, modifier: Modifier = Modifier, filled: Boolean = false, description: String? = null) {
    val vector = catalogIcon(name, size, filled) ?: return
    Image(vector, contentDescription = description, modifier = modifier.size(size), colorFilter = ColorFilter.tint(tint))
}

/** Text in a style of the pack's type scale and a colour. */
@Composable
internal fun OrchelG4Text(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
    // Ellipsised only where the lines are limited.
    BasicText(text, modifier, style = style.copy(color = color), maxLines = maxLines, overflow = if (maxLines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis)
}

/**
 * An icon button on `UnstyledButton` (role button, tap, Enter, Space), drawn by [part] of [recipe]:
 * its target, fill, shape, glyph, pressed overlay and focus ring. Named by [description]; inert when
 * disabled, at [disabledAlpha].
 */
@Composable
internal fun OrchelG4IconButton(icon: String, description: String, onClick: () -> Unit, recipe: Recipe, part: String, modifier: Modifier = Modifier, enabled: Boolean = true, disabledAlpha: Float = 1f) {
    val style = recipe.part(part)
    val focused = recipe.with("focused").part(part)
    val interactions = remember { MutableInteractionSource() }
    // A part that gives its own size (TopAppBar's 44 round back button, core-components) is drawn at that size,
    // centred in its touch frame (`minWidth` by `minHeight`); one that gives none fills the frame.
    val sized = style.width.isSpecified && style.height.isSpecified
    UnstyledButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .then(if (sized) Modifier.touchTarget(maxOf(style.minWidth.takeOrElse { style.width }, style.minHeight.takeOrElse { style.height })) else Modifier)
            .focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing, shape = style.shape, offset = focused.focusRingWidth)
            .then(if (sized) Modifier.size(style.width, style.height) else Modifier.sizeIn(minWidth = style.minWidth, minHeight = style.minHeight))
            .alpha(if (enabled) 1f else disabledAlpha)
            .partSurface(style),
        indication = recipe.indication(part),
        interactionSource = interactions,
    ) {
        OrchelG4Icon(icon, style.content, style.iconSize, Modifier.semantics { contentDescription = description })
    }
}

/**
 * The Orchel pack's media controls, for Video and AudioPlayer (part `controls`), drawn by the
 * caller's `recipe("Video")` or `recipe("AudioPlayer")`, which name the same details: a filled icon
 * button that plays, pauses or plays again (named with the media's [description]), a seek track drawn
 * on foundation (tap or drag to a position, adjust it, or step 10 seconds by accessibility actions), and the time.
 */
@Composable
internal fun OrchelMediaControls(playback: Playback, recipe: Recipe, description: String?, modifier: Modifier = Modifier, part: String? = null) {
    val time = recipe.part("controlsTime")
    val (icon, name) = when (playback.face) {
        Playback.Status.PLAYING -> iconRole("pause") to playback.action
        Playback.Status.ENDED -> iconRole("play") to playback.action
        else -> iconRole("play") to playback.action
    }
    androidx.compose.foundation.layout.Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(time.gap),
    ) {
        // Reported as the anatomy's [part] when the controls are one of the component's parts (a Video's `controls`).
        val play = recipe.part("controlsPlay")
        val looks = if (part == null) Modifier else Modifier.reportLooks { listOf(play.surfaceLook(part, inset = true).with(play.glyphLook(part, icon))) }
        OrchelG4IconButton(icon, G4Strings.media(name, description), playback::toggle, recipe, "controlsPlay", modifier = looks, enabled = playback.enabled, disabledAlpha = recipe.part("controlsDisabled").opacity ?: 1f)
        SeekTrack(playback, recipe, Modifier.weight(1f))
        OrchelG4Text("${G4Strings.time(playback.positionMs)} / ${G4Strings.time(playback.durationMs)}", time.type, time.content)
    }
}

/** A seek track: the played part on a track, a thumb, the thumb's minimum height of touch. */
@Composable
private fun SeekTrack(playback: Playback, recipe: Recipe, modifier: Modifier) {
    val track = recipe.part("controlsSeek")
    val played = recipe.part("controlsSeekActive")
    val thumb = recipe.part("controlsThumb")
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var size by remember { mutableStateOf(IntSize.Zero) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    val duration = playback.durationMs
    val enabled = playback.enabled && duration > 0
    val fraction = dragging ?: if (duration > 0) (playback.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f
    fun at(x: Float): Float = ((if (rtl) size.width - x else x) / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
    val density = LocalDensity.current
    Box(
        modifier
            .height(thumb.minHeight)
            .onSizeChanged { size = it }
            .seekSemantics(playback)
            .semantics {
                contentDescription = G4Strings.SEEK
                customActions = playback.seekActions
            }
            .then(
                if (!enabled) Modifier else Modifier
                    .pointerInput(duration, rtl) { detectTapGestures { playback.seekTo((at(it.x) * duration).toLong()) } }
                    .pointerInput(duration, rtl) {
                        detectHorizontalDragGestures(
                            onDragStart = { dragging = at(it.x) },
                            onDragEnd = { dragging?.let { playback.seekTo((it * duration).toLong()) }; dragging = null },
                            onDragCancel = { dragging = null },
                        ) { change, _ -> dragging = at(change.position.x) }
                    },
            )
            .alpha(if (enabled) 1f else recipe.part("controlsDisabled").opacity ?: 1f),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(track.height).background(track.background, track.shape))
        Box(Modifier.fillMaxWidth(fraction).height(track.height).background(played.background, track.shape))
        val x = with(density) { (size.width * fraction).toDp() } - thumb.width / 2
        Box(Modifier.offset(x = x.coerceAtLeast(Dp.Hairline)).size(thumb.width, thumb.height).background(thumb.background, thumb.shape).border(thumb.borderWidth, thumb.border, thumb.shape))
    }
}
