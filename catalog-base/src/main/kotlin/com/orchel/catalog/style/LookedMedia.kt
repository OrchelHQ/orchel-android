package com.orchel.catalog.style

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.media3.ui.compose.PlayerSurface
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.PartLook
import com.orchel.catalog.g4.AudioModel
import com.orchel.catalog.g4.G4Strings
import com.orchel.catalog.g4.ImageViewerModel
import com.orchel.catalog.g4.Playback
import com.orchel.catalog.g4.VideoModel
import com.orchel.catalog.g4.politeStatus
import com.orchel.catalog.g4.seekSemantics
import com.orchel.catalog.g4.zoomable
import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.media.MediaImage
import com.orchel.catalog.reportLooks
import kotlin.math.roundToInt

// -- the players' controls ------------------------------------------------------------------------

/** A square button of a look (MediaControlsLook's `button`, VideoLook's `play`): its box, glyph style and pressed partner. */
private class SquareButton(raw: Map<*, *>?, reader: StyleReader) {
    private val size = StyleReader.number(raw?.get("size")) ?: 40f
    val box = reader.box(raw.orEmpty(), Justify.CENTER, CrossAlign.CENTER).copy(
        width = StyleLength.Fixed(size),
        height = StyleLength.Fixed(size),
        padding = Edges.ZERO,
        minHeight = 0f,
    )
    val icon = reader.icon(raw?.get("icon") as? Map<*, *>)
    val play = raw?.get("play") as? String
    val pause = raw?.get("pause") as? String
    val glyph = raw?.get("glyph") as? String

    /** Its face: a disabled button is not faded by itself (the row's `disabled` fades the row). */
    val face = ButtonFace(box, icon.color, reader.state(raw?.get("pressed")), StateSpec(null, 1f))
}

/** A ScrubberLook, read once: SliderLook's track and thumb. */
private class ScrubberSpec(raw: Map<*, *>?, reader: StyleReader) {
    private val track = raw?.get("track") as? Map<*, *>
    val trackHeight = StyleReader.number(track?.get("height")) ?: 4f
    val trackRadius = StyleReader.number(track?.get("radius")) ?: 0f
    val trackGap = StyleReader.number(track?.get("gap")) ?: 0f
    val trackFill = reader.names.colour(track?.get("fill"))
    val trackActive = reader.names.colour(track?.get("active"))
    private val thumbRaw = raw?.get("thumb") as? Map<*, *>
    val hasThumb = thumbRaw != null
    val thumbWidth = if (hasThumb) StyleReader.number(thumbRaw?.get("width")) ?: 12f else 0f
    val thumbHeight = if (hasThumb) StyleReader.number(thumbRaw?.get("height")) ?: 12f else 0f
    val thumb = BoxSpec(
        fill = reader.names.colour(thumbRaw?.get("fill")),
        fillSource = thumbRaw?.get("fill")?.let(reader::fillPaint),
        radius = Corners.of(StyleReader.number(thumbRaw?.get("radius")) ?: 0f),
        border = reader.border(thumbRaw?.get("border")),
        shadow = reader.names.shadow(thumbRaw?.get("shadow")),
    )
}

/** A MediaControlsLook, read once. */
private class ControlsLook(raw: Map<*, *>, reader: StyleReader) {
    val box = reader.box(raw, Justify.START, CrossAlign.CENTER)
    val button = SquareButton(raw["button"] as? Map<*, *>, reader)
    val scrubber = ScrubberSpec(raw["scrubber"] as? Map<*, *>, reader)
    val time = reader.type(raw["time"] as? Map<*, *>)
    val disabledOpacity = StyleReader.number((raw["disabled"] as? Map<*, *>)?.get("opacity"))
}

/** Whether a player can play yet: not while it loads, nor when it failed. */
private val Playback.ready: Boolean get() = status != Playback.Status.LOADING && status != Playback.Status.FAILED

/**
 * A player's controls row drawn by its look: the play and pause button (`button`: its square, box and
 * glyph, `pressed` partner), the scrubber filling what the button and the time leave (its track's
 * inactive and active parts, cut `track.gap` round the thumb, the thumb's centre travelling from half
 * its width in from each end) and the time (`0:42 / 2:15`), `gap` apart and centred down the row
 * (least height, padding, fill, radius, edge, shadow); while nothing can play yet the row at `disabled`'s
 * opacity, nothing else faded. The button plays, pauses or plays again, named with the media's
 * [description]; the track is the pack's seek (tap or drag to a place, adjust it, step 10 seconds by accessibility actions).
 */
@Composable
private fun LookControls(playback: Playback, look: ControlsLook, description: String?, modifier: Modifier) {
    val alpha = if (playback.ready) 1f else look.disabledOpacity ?: LocalOrchelTokens.current.opacity.disabled
    val (glyph, name) = when (playback.face) {
        Playback.Status.PLAYING -> (look.button.pause ?: iconRole("pause")) to playback.action
        Playback.Status.ENDED -> (look.button.play ?: iconRole("play")) to playback.action
        else -> (look.button.play ?: iconRole("play")) to playback.action
    }
    val box = look.box
    Row(
        modifier.fillRoom().testTag(MediaLookParts.CONTROLS)
            .heightIn(min = box.minHeight.dp)
            .lookOpacity(alpha)
            .lookBox("controls", box)
            .padding(start = box.padding.left.dp, top = box.padding.top.dp, end = box.padding.right.dp, bottom = box.padding.bottom.dp),
        horizontalArrangement = Arrangement.spacedBy(box.gap.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LookSquareButton(look.button, glyph, G4Strings.media(name, description), playback.enabled, playback::toggle, MediaLookParts.BUTTON, "button")
        LookScrubber(playback, look.scrubber, Modifier.weight(1f))
        StyledWords(
            "${G4Strings.time(playback.positionMs)} / ${G4Strings.time(playback.durationMs)}",
            look.time,
            Modifier.testTag(MediaLookParts.TIME).inkLook("time", look.time.color),
            maxLines = 1,
        )
    }
}

/** A square button: its box round [glyph] in the icon's style; [part] to the render map; [touchOnly], a screen reader is not given it. */
@Composable
private fun LookSquareButton(button: SquareButton, glyph: String, name: String, enabled: Boolean, onClick: () -> Unit, tag: String, part: String, touchOnly: Boolean = false) {
    val ink = button.icon.color ?: LocalOrchelContentColor.current
    LookedButtonFrame(button.face, enabled, onClick, Modifier.testTag(tag).semantics { if (touchOnly) hideFromAccessibility() else contentDescription = name }, part = part) {
        AutoLayout(StackAxis.STACK, button.box.copy(fill = null, border = null, shadow = null, radius = Corners.ZERO)) {
            LookGlyph(glyph, button.icon.size, ink, Modifier.inkLook(null, ink))
        }
    }
}

/** The seek track drawn by a ScrubberLook, with the pack's seek: tap or drag, the range and its actions. */
@Composable
private fun LookScrubber(playback: Playback, look: ScrubberSpec, modifier: Modifier) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    var dragging by remember { mutableStateOf<Float?>(null) }
    val duration = playback.durationMs
    val enabled = playback.enabled && duration > 0
    val fraction = dragging ?: if (duration > 0) (playback.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val rowHeight = maxOf(look.trackHeight, look.thumbHeight)
    BoxWithConstraints(
        modifier
            .height(rowHeight.dp)
            .seekSemantics(playback)
            .semantics {
                contentDescription = G4Strings.SEEK
                customActions = playback.seekActions
            },
    ) {
        val width = constraints.maxWidth.toFloat()
        val thumbPx = look.thumbWidth * density.density
        val travel = (width - thumbPx).coerceAtLeast(1f)
        fun at(x: Float): Float = (((if (rtl) width - x else x) - thumbPx / 2) / travel).coerceIn(0f, 1f)
        val centre = thumbPx / 2 + fraction * travel
        val input = if (!enabled) Modifier else Modifier
            .pointerInput(duration, rtl) { detectTapGestures { playback.seekTo((at(it.x) * duration).toLong()) } }
            .pointerInput(duration, rtl) {
                detectHorizontalDragGestures(
                    onDragStart = { dragging = at(it.x) },
                    onDragEnd = { dragging?.let { f -> playback.seekTo((f * duration).toLong()) }; dragging = null },
                    onDragCancel = { dragging = null },
                ) { change, _ -> dragging = at(change.position.x) }
            }
        val trackPx = look.trackHeight * density.density
        val gapPx = look.trackGap * density.density
        Box(
            Modifier.matchParentSize().then(input).drawBehind {
                val top = (size.height - trackPx) / 2
                val r = (look.trackRadius * density.density).coerceAtMost(trackPx / 2)
                fun segment(from: Float, to: Float, color: Color?) {
                    if (color == null || to <= from) return
                    val left = if (rtl) size.width - to else from
                    drawRoundRect(color, Offset(left, top), Size(to - from, trackPx), CornerRadius(r, r))
                }
                val cut = if (look.hasThumb && gapPx > 0f) thumbPx / 2 + gapPx else 0f
                segment(0f, centre - cut, look.trackActive)
                segment(centre + cut, size.width, look.trackFill)
            },
        )
        // The track's box, drawing nothing, so a ruler finds the part drawn above.
        Box(
            Modifier.align(Alignment.Center).fillRoom().height(look.trackHeight.dp).testTag(LookParts.TRACK)
                .reportLooks { listOfNotNull(partLookOf("track", Corners.of(look.trackRadius), look.trackFill ?: look.trackActive, null, null, null)) },
        )
        if (look.hasThumb) {
            // From the start edge: the row mirrors the offset itself at right to left.
            val x = centre - thumbPx / 2
            Box(
                Modifier.align(Alignment.CenterStart).offset { IntOffset(x.roundToInt(), 0) }.size(look.thumbWidth.dp, look.thumbHeight.dp)
                    .testTag(LookParts.THUMB).lookBox("thumb", look.thumb),
            )
        }
    }
}

// -- Video -------------------------------------------------------------------------------------------

/** A Video's look, read once. */
private class VideoLook(raw: Map<*, *>, reader: StyleReader) {
    private val surfaceRaw = raw["surface"] as? Map<*, *>
    val aspect = StyleReader.aspect(surfaceRaw?.get("aspectRatio")) ?: (16f / 9f)
    val surface = reader.box(surfaceRaw.orEmpty())
    val play = (raw["play"] as? Map<*, *>)?.let { SquareButton(it, reader) }
    val controls = ControlsLook((raw["controls"] as? Map<*, *>).orEmpty(), reader)
    val over = raw["place"] == "over"
    val gap = StyleReader.number(raw["gap"]) ?: 0f
    private val captionRaw = raw["caption"] as? Map<*, *>
    val captioned = captionRaw != null
    val caption = reader.type(captionRaw?.get("text") as? Map<*, *>)
    val status = reader.type(captionRaw?.get("status") as? Map<*, *>)
    val captionGap = StyleReader.number(captionRaw?.get("gap")) ?: 0f
    private val unavailableRaw = raw["unavailable"] as? Map<*, *>
    val unavailableIcon = reader.icon(unavailableRaw?.get("icon") as? Map<*, *>)
    val unavailableText = reader.type(unavailableRaw?.get("text") as? Map<*, *>)
}

/**
 * A Video drawn by its [raw] look: the frame (`surface`: its ratio, fill, radius, edge and shadow)
 * clipping Media3's picture, drawn whole, and the poster over it, cut to cover, until the first play,
 * with the `play` button centred on it; the controls row (`controls`) under the frame or (`place: over`)
 * over its foot inside its clip; and the caption line (the description, the state at its end, `gap`
 * apart). A clip that cannot play shows the broken glyph over "Media unavailable" on the frame's fill
 * with no poster. Playback, never autoplaying, and the state said politely stay the platform's.
 */
@Composable
internal fun LookVideo(model: VideoModel, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { VideoLook(raw, StyleReader(names)) }
    val playback = model.playback
    val failed = playback.status == Playback.Status.FAILED
    val status = G4Strings.status(playback.shown)
    Column(modifier.fillRoom().semantics { isTraversalGroup = true }, verticalArrangement = Arrangement.spacedBy(look.gap.dp)) {
        Box(
            Modifier.fillRoom().aspectRatio(look.aspect).testTag(MediaLookParts.SURFACE).lookBox("surface", look.surface, clip = true)
                .semantics { contentDescription = model.description ?: "Video" },
            contentAlignment = Alignment.Center,
        ) {
            val player = playback.player
            // A TextureView, drawn in the window with what is over it: clipped to the frame's corners, under the
            // controls and the poster, and in a screenshot (a SurfaceView's picture sits apart from the window's,
            // unclipped, and lags a scroll).
            if (player != null) PlayerSurface(player, Modifier.fillMaxSize(), surfaceType = androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW)
            val poster = model.poster?.painter
            val before = !playback.started && !failed
            if (before && poster != null) {
                Image(poster, contentDescription = null, modifier = Modifier.fillMaxSize().reportLooks { listOf(PartLook("poster", image = true)) }, contentScale = ContentScale.Crop)
            }
            if (before && look.play != null) {
                val button = look.play
                // A larger target for the controls' own button, which a screen reader is given: read here too it
                // was a second "Play" beside it, doing the same (a11y-audits).
                LookSquareButton(button, button.glyph ?: look.controls.button.play ?: iconRole("play"), G4Strings.PLAY, playback.enabled, playback::toggle, MediaLookParts.PLAY, "play", touchOnly = true)
            }
            if (failed) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    LookGlyph(iconRole("brokenImage"), look.unavailableIcon.size, look.unavailableIcon.color)
                    StyledWords(G4Strings.MEDIA_UNAVAILABLE, look.unavailableText)
                }
            }
            if (look.over) LookControls(playback, look.controls, model.description, Modifier.align(Alignment.BottomCenter))
            EdgeOver(look.surface)
            // Where no line draws the state, it is said from inside the frame: no row (and no gap) of its own.
            if (!look.captioned) SpokenStatus(status)
        }
        if (!look.over) LookControls(playback, look.controls, model.description, Modifier)
        if (look.captioned) {
            Row(Modifier.fillRoom(), horizontalArrangement = Arrangement.spacedBy(look.captionGap.dp), verticalAlignment = Alignment.CenterVertically) {
                StyledWords(model.description.orEmpty(), look.caption, Modifier.weight(1f).testTag(MediaLookParts.CAPTION).inkLook("caption", look.caption.color))
                StyledWords(status, look.status, Modifier.testTag(MediaLookParts.STATUS).inkLook("status", look.status.color).politeStatus())
            }
        }
    }
}

/** The player's state, said politely where no line draws it. */
@Composable
private fun SpokenStatus(status: String) {
    Box(Modifier.size(0.dp).clearAndSetSemantics { contentDescription = status }.politeStatus())
}

// -- AudioPlayer -------------------------------------------------------------------------------------

/** An AudioPlayer's look, read once. */
private class AudioLook(raw: Map<*, *>, reader: StyleReader) {
    val box = reader.box(raw)
    private val titleRaw = raw["title"] as? Map<*, *>
    val titled = titleRaw != null
    val title = reader.type(titleRaw?.get("text") as? Map<*, *>)
    private val iconRaw = titleRaw?.get("icon") as? Map<*, *>
    val iconShown = iconRaw != null
    val glyph = iconRaw?.get("glyph") as? String ?: iconRole("musicNote")
    val iconSize = StyleReader.number(iconRaw?.get("size"))
    val iconColor = reader.names.colour(iconRaw?.get("color"))
    private val statusRaw = titleRaw?.get("status") as? Map<*, *>
    val statusShown = statusRaw != null
    val status = reader.type(statusRaw)
    val titleGap = StyleReader.number(titleRaw?.get("gap")) ?: 0f
    val controls = ControlsLook((raw["controls"] as? Map<*, *>).orEmpty(), reader)
}

/**
 * An AudioPlayer drawn by its [raw] look: its box (padding, fill, radius, edge, shadow) holding the
 * title row (the glyph, the description filling the row and the state at its end, `title.gap` apart)
 * and, `gap` below, the controls row. Playback, never autoplaying, and the state said politely stay
 * the platform's.
 */
@Composable
internal fun LookAudioPlayer(model: AudioModel, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { AudioLook(raw, StyleReader(names)) }
    val playback = model.playback
    val p = look.box.padding
    Column(
        modifier.fillRoom().semantics { isTraversalGroup = true }.lookBox("container", look.box)
            .padding(start = p.left.dp, top = p.top.dp, end = p.right.dp, bottom = p.bottom.dp),
        verticalArrangement = Arrangement.spacedBy(look.box.gap.dp),
    ) {
        val status = G4Strings.status(playback.shown)
        if (look.titled) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(look.titleGap.dp)) {
                if (look.iconShown) LookGlyph(look.glyph, look.iconSize, look.iconColor, Modifier.testTag(LookParts.ICON).inkLook("icon", look.iconColor, look.glyph))
                StyledWords(model.description ?: "Audio", look.title, Modifier.weight(1f).testTag(LookParts.TITLE).inkLook("title", look.title.color))
                if (look.statusShown) StyledWords(status, look.status, Modifier.testTag(MediaLookParts.STATUS).inkLook("status", look.status.color).politeStatus())
                else SpokenStatus(status)
            }
        } else {
            SpokenStatus(status)
        }
        LookControls(playback, look.controls, model.description, Modifier)
    }
}

// -- ImageViewer -------------------------------------------------------------------------------------

/** An ImageViewer's look, read once. */
private class ViewerLook(raw: Map<*, *>, reader: StyleReader) {
    val aspect = StyleReader.aspect(raw["aspectRatio"]) ?: (4f / 3f)
    val cover = raw["fit"] == "cover"
    val frame = reader.box(raw)
    private val placeholderRaw = raw["placeholder"] as? Map<*, *>
    val placeholder = reader.box(placeholderRaw.orEmpty())
    val placeholderIcon = reader.icon(placeholderRaw?.get("icon") as? Map<*, *>)
    val placeholderText = reader.type(placeholderRaw?.get("text") as? Map<*, *>)
}

/**
 * An ImageViewer drawn by its [raw] look: the frame (its ratio, the backdrop's fill, radius, edge and
 * shadow) clipping the picture, whole (`contain`) or cut to fill (`cover`) before any zoom; while it
 * loads or when it fails, the placeholder (its fill, the picture or broken glyph, and "Image
 * unavailable" when it fails). Pinch, double tap, pan and the zoom actions stay the platform's.
 */
@Composable
internal fun LookImageViewer(model: ImageViewerModel, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { ViewerLook(raw, StyleReader(names)) }
    val zoom = model.zoom
    val status = model.image.status
    Box(
        modifier.fillRoom().aspectRatio(look.aspect).testTag(MediaLookParts.FRAME).lookBox("frame", look.frame, clip = true)
            .semantics {
                contentDescription = model.description
                role = Role.Image
            }
            .zoomable(zoom)
            .clipToBounds(),
        contentAlignment = Alignment.Center,
    ) {
        model.image.painter?.let { painter ->
            Image(
                painter,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    scaleX = zoom.scale
                    scaleY = zoom.scale
                    translationX = zoom.offset.x
                    translationY = zoom.offset.y
                }.reportLooks { listOf(PartLook("image", image = status == MediaImage.Status.LOADED)) },
                contentScale = if (look.cover) ContentScale.Crop else ContentScale.Fit,
            )
        }
        if (status != MediaImage.Status.LOADED) {
            val unavailable = status == MediaImage.Status.FAILED || status == MediaImage.Status.REFUSED
            Column(
                Modifier.fillMaxSize().testTag(MediaLookParts.PLACEHOLDER).lookBox("placeholder", look.placeholder),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                LookGlyph(iconRole(if (unavailable) "brokenImage" else "image"), look.placeholderIcon.size, look.placeholderIcon.color)
                if (unavailable) StyledWords(G4Strings.IMAGE_UNAVAILABLE, look.placeholderText)
            }
        }
        EdgeOver(look.frame)
    }
}
