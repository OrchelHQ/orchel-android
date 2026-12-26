package com.orchel.catalog.g4

import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.media3.common.C
import androidx.media3.common.Player
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** The words G4's components speak and show, in one place (English, as the rest of the catalog). */
internal object G4Strings {
    const val BACK = "Back"
    const val CLOSE = "Close"
    /** The menu button's name: it opens the navigation drawer. */
    const val MENU = "Open navigation menu"
    /** The navigation drawer's pane, as it is announced when it opens. */
    const val NAVIGATION = "Navigation menu"
    const val SEARCH = "Search"
    const val CLEAR_SEARCH = "Clear search"
    const val EXPANDED = "Expanded"
    const val COLLAPSED = "Collapsed"
    const val PREVIOUS_SLIDE = "Previous slide"
    const val NEXT_SLIDE = "Next slide"
    const val PREVIOUS_PAGE = "Previous page"
    const val NEXT_PAGE = "Next page"
    const val PLAY = "Play"
    const val PAUSE = "Pause"
    const val REPLAY = "Play again"
    const val SEEK = "Position"
    const val FORWARD = "Forward 10 seconds"
    const val REWIND = "Back 10 seconds"
    const val ZOOM_IN = "Zoom in"
    const val ZOOM_OUT = "Zoom out"
    const val MEDIA_UNAVAILABLE = "Media unavailable"
    const val IMAGE_UNAVAILABLE = "Image unavailable"
    const val NO_DATA = "No data"

    fun slide(index: Int, count: Int) = "Slide ${index + 1} of $count"

    fun page(index: Int, count: Int) = "Page ${index + 1} of $count"

    /** A player's button: what a press does and to which media ("Play, Studio tour"), so two players on one screen are told apart. */
    fun media(action: String, description: String?) = if (description.isNullOrBlank()) action else "$action, $description"

    fun zoom(scale: Float) = "Zoom ${(scale * 100).roundToInt()}%"

    fun status(status: Playback.Status) = when (status) {
        Playback.Status.LOADING -> "Loading"
        Playback.Status.PAUSED -> "Paused"
        Playback.Status.PLAYING -> "Playing"
        Playback.Status.ENDED -> "Ended"
        Playback.Status.FAILED -> MEDIA_UNAVAILABLE
    }

    /** A media time as `m:ss` (or `h:mm:ss`). */
    fun time(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }
}

// -- playback (Video, AudioPlayer) -------------------------------------------------------------------

/**
 * What a media component draws from its paused Media3 player: where playback stands, the position
 * and duration, and the person's controls. Nothing starts playback but [toggle]. A refused source
 * (no player) is [Status.FAILED] and its controls are disabled.
 */
@Stable
internal class Playback(val player: Player?, atRest: Boolean = false) {
    enum class Status { LOADING, PAUSED, PLAYING, ENDED, FAILED }

    /** The moment a player shows until its media has loaded (census-batch-7: `position`, `duration`, `playing`); never sought to or played from. */
    @Immutable
    data class Moment(val positionMs: Long = 0L, val durationMs: Long = 0L, val playing: Boolean = false) {
        companion object {
            val NONE = Moment()

            /** From the properties' seconds; a length unknown (absent or 0) leaves the position's share 0. */
            fun of(position: Double?, duration: Double?, playing: Boolean?): Moment = Moment(
                ((position ?: 0.0).coerceAtLeast(0.0) * 1000).toLong(),
                ((duration ?: 0.0).coerceAtLeast(0.0) * 1000).toLong(),
                playing == true,
            )
        }
    }

    // At rest (a preview, [com.orchel.catalog.media.MediaAtRest]): paused with no player, nothing loaded.
    var status by mutableStateOf(if (atRest) Status.PAUSED else if (player == null) Status.FAILED else Status.LOADING)
        private set
    private var mediaPositionMs by mutableLongStateOf(0L)
    private var mediaDurationMs by mutableLongStateOf(0L)

    /** Whether the media has loaded once: from then its own position, length and state replace the [moment]. */
    var loaded by mutableStateOf(false)
        private set

    /** The moment shown until the media has loaded. */
    var moment by mutableStateOf(Moment.NONE)
        internal set

    /** The position shown: the media's once loaded, else the [moment]'s. */
    val positionMs: Long get() = if (loaded) mediaPositionMs else moment.positionMs

    /** The length shown: the media's once loaded, else the [moment]'s (0 unknown). */
    val durationMs: Long get() = if (loaded) mediaDurationMs else moment.durationMs

    /** The state the button's glyph shows: playing while the [moment] says so and nothing has loaded. */
    val face: Status get() = if (!loaded && moment.playing) Status.PLAYING else status

    /** The state said in words: as [face], but a failure is always said. */
    val shown: Status get() = if (status == Status.FAILED) Status.FAILED else face

    /**
     * What a press of the button does ([toggle]), which names it with the media ([G4Strings.media]),
     * from where playback stands, never from the moment drawn ([face]). A moment drawn playing before anything has loaded, or a player that cannot play,
     * is not said to pause: a press there plays (or does nothing), so it is "Play".
     */
    val action: String get() = when (status) {
        Status.PLAYING -> G4Strings.PAUSE
        Status.ENDED -> G4Strings.REPLAY
        else -> G4Strings.PLAY
    }

    /** Whether the person has started playback once (a video's poster shows until then). */
    var started by mutableStateOf(false)
        private set

    val enabled: Boolean get() = status != Status.FAILED

    /** The control's action: play, pause, or play again from the start once ended. */
    fun toggle() {
        val p = player ?: return
        when (status) {
            Status.PLAYING -> p.pause()
            Status.ENDED -> {
                p.seekTo(0)
                p.play()
            }
            Status.FAILED -> return
            else -> p.play()
        }
        started = true
        refresh()
    }

    fun seekTo(ms: Long) {
        val p = player ?: return
        p.seekTo(ms.coerceIn(0L, mediaDurationMs.coerceAtLeast(0L)))
        refresh()
    }

    fun seekBy(deltaMs: Long) = seekTo(mediaPositionMs + deltaMs)

    internal fun refresh() {
        val p = player ?: return
        mediaPositionMs = p.currentPosition.coerceAtLeast(0L)
        mediaDurationMs = p.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L
        if (p.playbackState == Player.STATE_READY || p.playbackState == Player.STATE_ENDED || p.isPlaying) loaded = true
        status = when {
            p.playerError != null -> Status.FAILED
            p.playbackState == Player.STATE_ENDED -> Status.ENDED
            p.isPlaying -> Status.PLAYING
            p.playbackState == Player.STATE_READY -> Status.PAUSED
            else -> Status.LOADING
        }
    }

    /** The seek accessibility actions (the contract's increment and decrement). */
    val seekActions: List<CustomAccessibilityAction>
        get() = listOf(
            CustomAccessibilityAction(G4Strings.FORWARD) { seekBy(SEEK_STEP_MS).let { enabled } },
            CustomAccessibilityAction(G4Strings.REWIND) { seekBy(-SEEK_STEP_MS).let { enabled } },
        )

    companion object {
        const val SEEK_STEP_MS = 10_000L
    }
}

/** A [Playback] over [player] (null when the source was refused), refreshed by the player's events and twice a second while playing. */
@Composable
internal fun rememberPlayback(player: Player?, atRest: Boolean = false, moment: Playback.Moment = Playback.Moment.NONE): Playback {
    val playback = remember(player, atRest) { Playback(player, atRest) }
    playback.moment = moment
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = playback.refresh()
        }
        player?.addListener(listener)
        playback.refresh()
        onDispose { player?.removeListener(listener) }
    }
    LaunchedEffect(playback, playback.status) {
        while (playback.status == Playback.Status.PLAYING) {
            playback.refresh()
            delay(500)
        }
    }
    return playback
}

/**
 * A seek track's semantics, for a pack's own track: the position as a range (in seconds), set by
 * the person's adjustment, and the position and duration as its state.
 */
internal fun Modifier.seekSemantics(playback: Playback): Modifier = semantics {
    val duration = (playback.durationMs / 1000f).coerceAtLeast(0f)
    progressBarRangeInfo = ProgressBarRangeInfo((playback.positionMs / 1000f).coerceIn(0f, duration), 0f..duration)
    stateDescription = "${G4Strings.time(playback.positionMs)} of ${G4Strings.time(playback.durationMs)}"
    if (playback.enabled) setProgress { seconds -> playback.seekTo((seconds * 1000).toLong()); true }
}

// -- zoom (ImageViewer) ------------------------------------------------------------------------------

/** An image's zoom, 1x to 4x, and its pan while zoomed, kept inside the image's bounds. */
@Stable
internal class ZoomState {
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set
    internal var size: IntSize = IntSize.Zero

    fun zoomIn(): Boolean = setScale(scale + 1f)

    fun zoomOut(): Boolean = setScale(scale - 1f)

    /** Double tap: in to 2x about [at], or back to 1x. */
    fun toggle(at: Offset) {
        if (scale > MIN) {
            setScale(MIN)
        } else {
            val centre = Offset(size.width / 2f, size.height / 2f)
            setScale(2f)
            offset = clamp((centre - at) * (scale - 1f))
        }
    }

    /** A pinch or pan: the point under [centroid] stays under it while the scale changes, then the pan moves the image. */
    fun transform(centroid: Offset, zoom: Float, pan: Offset) {
        val before = scale
        setScale(scale * zoom)
        val centre = Offset(size.width / 2f, size.height / 2f)
        val anchored = (centroid - centre) - (centroid - centre - offset) * (scale / before)
        offset = if (scale > MIN) clamp(anchored + pan) else Offset.Zero
    }

    private fun setScale(next: Float): Boolean {
        val clamped = next.coerceIn(MIN, MAX)
        if (clamped == scale) return false
        scale = clamped
        offset = clamp(offset)
        return true
    }

    private fun clamp(o: Offset): Offset {
        val maxX = size.width * (scale - 1f) / 2f
        val maxY = size.height * (scale - 1f) / 2f
        return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
    }

    companion object {
        const val MIN = 1f
        const val MAX = 4f
    }
}

@Composable
internal fun rememberZoomState(): ZoomState = remember { ZoomState() }

/**
 * Pinch to zoom, double tap to zoom in or out, and pan with one finger only while zoomed (so the
 * surface still scrolls under an unzoomed image); zoom in and out as accessibility actions, the
 * single-pointer alternative, and the zoom level as the state.
 */
internal fun Modifier.zoomable(zoom: ZoomState): Modifier = composed {
    val transform = rememberTransformableState { centroid, change, pan, _ -> zoom.transform(centroid, change, pan) }
    this
        .onSizeChanged { zoom.size = it }
        .semantics {
            stateDescription = G4Strings.zoom(zoom.scale)
            customActions = listOf(
                CustomAccessibilityAction(G4Strings.ZOOM_IN) { zoom.zoomIn() },
                CustomAccessibilityAction(G4Strings.ZOOM_OUT) { zoom.zoomOut() },
            )
        }
        .pointerInput(zoom) { detectTapGestures(onDoubleTap = { zoom.toggle(it) }) }
        .transformable(transform, canPan = { zoom.scale > ZoomState.MIN })
}

// -- pager (Carousel) --------------------------------------------------------------------------------

/** Snapping by item: each slide takes most of the width, so the next one shows at the edge. */
internal object PeekPageSize : PageSize {
    override fun Density.calculateMainAxisPageSize(availableSpace: Int, pageSpacing: Int): Int = (availableSpace * 0.84f).roundToInt()
}

/** The previous and next slide as accessibility actions, false at either end. */
internal fun carouselActions(state: PagerState, go: (Int) -> Unit): List<CustomAccessibilityAction> = listOf(
    CustomAccessibilityAction(G4Strings.PREVIOUS_SLIDE) { (state.currentPage > 0).also { if (it) go(state.currentPage - 1) } },
    CustomAccessibilityAction(G4Strings.NEXT_SLIDE) { (state.currentPage < state.pageCount - 1).also { if (it) go(state.currentPage + 1) } },
)

// -- page indicator -----------------------------------------------------------------------------------

/**
 * One adjustable element for a page indicator: the current page as a discrete range, set by the
 * person's adjustment, "Page n of m", the next and previous page actions, a tap on a dot (the dot
 * nearest the touch, of [Selection.count] equal slots), and the arrow keys.
 */
internal fun Modifier.pageIndicatorInput(selection: Selection, interactionSource: MutableInteractionSource? = null): Modifier = composed {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val current by rememberUpdatedState(selection)
    val count = selection.count
    this
        .semantics(mergeDescendants = true) {
            progressBarRangeInfo = ProgressBarRangeInfo(selection.index.toFloat(), 0f..(count - 1).coerceAtLeast(0).toFloat(), (count - 2).coerceAtLeast(0))
            stateDescription = G4Strings.page(selection.index, count)
            setProgress { value -> current.select(value.roundToInt()); true }
            customActions = listOf(
                CustomAccessibilityAction(G4Strings.PREVIOUS_PAGE) { (current.index > 0).also { if (it) current.select(current.index - 1) } },
                CustomAccessibilityAction(G4Strings.NEXT_PAGE) { (current.index < count - 1).also { if (it) current.select(current.index + 1) } },
            )
        }
        .pointerInput(count, rtl) {
            detectTapGestures { at ->
                val slot = (at.x / (size.width.toFloat() / count)).toInt().coerceIn(0, count - 1)
                current.select(if (rtl) count - 1 - slot else slot)
            }
        }
        .onKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
            val step = when (event.key) {
                Key.DirectionRight -> if (rtl) -1 else 1
                Key.DirectionLeft -> if (rtl) 1 else -1
                else -> return@onKeyEvent false
            }
            current.select(current.index + step)
            true
        }
        .focusable(interactionSource = interactionSource)
}

// -- text (SearchBar) --------------------------------------------------------------------------------

/**
 * A text field's state that shows the bound [value] and reports what the person types to [onChange]
 * once per change; the shell's echo of what was typed never moves the cursor, and a value written
 * by anyone else replaces the text (as the Orchel pack's TextField does).
 */
@Composable
internal fun rememberEchoedTextState(value: String?, onChange: (String) -> Unit): TextFieldState {
    val state = rememberTextFieldState(value.orEmpty())
    val shown by rememberUpdatedState(value.orEmpty())
    val notify by rememberUpdatedState(onChange)
    // What this field reported and has not yet seen hydrated back, oldest first (bounded).
    val sent = remember { ArrayDeque<String>() }
    LaunchedEffect(value) {
        val incoming = value ?: return@LaunchedEffect
        val echoed = sent.indexOf(incoming)
        if (echoed >= 0) {
            repeat(echoed + 1) { sent.removeFirst() }
        } else {
            sent.clear()
            if (state.text.toString() != incoming) state.setTextAndPlaceCursorAtEnd(incoming)
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { text ->
            if (text != shown && text != sent.lastOrNull()) {
                sent.addLast(text)
                if (sent.size > MAX_PENDING) sent.removeFirst()
                notify(text)
            }
        }
    }
    return state
}

private const val MAX_PENDING = 32

// -- accordion header, live status ---------------------------------------------------------------------

/**
 * An accordion header's semantics, before the pack's own click handling on the same node: a
 * heading, expanded or collapsed as its state, and the expand or collapse action.
 */
internal fun Modifier.accordionHeader(open: Boolean, toggle: () -> Unit, enabled: Boolean = true): Modifier = semantics(mergeDescendants = true) {
    heading()
    stateDescription = if (open) G4Strings.EXPANDED else G4Strings.COLLAPSED
    // census-batch-6 `enabled`: a disabled header is announced so and offers neither action.
    if (!enabled) disabled()
    else if (open) collapse { toggle(); true } else expand { toggle(); true }
}

/** A status announced politely when it changes (a carousel's slide, a player's state), never moving focus. */
internal fun Modifier.politeStatus(): Modifier = semantics { liveRegion = LiveRegionMode.Polite }

/**
 * A carousel's dots with `controls: false` (catalog-reach): no previous and next buttons and no
 * "Slide n of m" line, only [dots] below the viewport; without them the slide is announced by
 * [CarouselQuietAnnouncement]. Previous and next stay as the pager's accessibility actions ([carouselActions]).
 */
@Composable
internal fun CarouselQuietStatus(dots: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxWidth(), contentAlignment = androidx.compose.ui.Alignment.Center) { dots() }
}

/**
 * catalog-reach `controls: false` with no dots: the slide line is still announced, from a 1 dp node over the
 * viewport's leading top corner, so it takes no room below the viewport (iOS adds nothing there either).
 */
@Composable
internal fun androidx.compose.foundation.layout.BoxScope.CarouselQuietAnnouncement(current: Int, count: Int) {
    androidx.compose.foundation.layout.Box(
        androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.TopStart).size(1.dp)
            .semantics { contentDescription = G4Strings.slide(current, count); liveRegion = LiveRegionMode.Polite },
    )
}
