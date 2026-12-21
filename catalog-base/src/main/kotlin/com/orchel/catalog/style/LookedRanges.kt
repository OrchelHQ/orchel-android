package com.orchel.catalog.style

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.g1.ownSize
import com.orchel.catalog.g2.SliderModel
import com.orchel.catalog.g2.rangeThumbName
import com.orchel.catalog.g2.sliderStepActions
import com.orchel.catalog.g3.G3Strings
import com.orchel.catalog.g3.rememberReducedMotion
import com.orchel.catalog.reportLooks
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * census-batch-4: ProgressIndicator and Slider drawn by their `look`, as looked-controls draws the
 * toggles: their value, semantics and interaction kept, the look's sizes and colours in place of the
 * pack's, what the look does not say absent. The same under every drawer set.
 */

/** The test tags of census-batch-4's range parts, which a ruler finds under the control's node. */
object RangeLookParts {
    const val INDICATOR = "look.indicator"
    const val THUMB_END = "look.thumbEnd"
    const val TICKS = "look.ticks"
}

/** A linear bar with no `thickness`, a ring with no `size` or `thickness`. */
private const val BAR_THICKNESS = 4f
private const val RING_SIZE = 40f
private const val RING_THICKNESS = 4f

/** Where an indeterminate indicator is drawn still when the person asked for reduced motion, as the packs draw it. */
private const val STILL = 0.25f

/** A ProgressIndicator's look, read once. */
private class ProgressLook(raw: Map<*, *>, reader: StyleReader) {
    val width = StyleReader.length(raw["width"])
    val size = StyleReader.number(raw["size"]) ?: RING_SIZE
    val thickness = StyleReader.number(raw["thickness"])
    val radius = StyleReader.number(raw["radius"]) ?: 0f
    val round = raw["cap"] == "round"
    val track = reader.names.colour(raw["track"])
    val trackSource = raw["track"]?.let(::sourceOf)
    val indicator = reader.names.colour(raw["indicator"])
    val indicatorSource = raw["indicator"]?.let(::sourceOf)
    val gap = StyleReader.number(raw["gap"]) ?: 0f
}

/**
 * A ProgressIndicator drawn by its [raw] look. Linear: a bar `thickness` tall (4 dp absent) as wide as
 * `width` (absent, its parent's inner width), the track in `track` and the indicator from the start to
 * [value] in `indicator`, both in `radius`'s corners; with `gap`, the track starts that far past the
 * indicator's end. Circular: a `size` square, the track's ring and the indicator's arc from 12 o'clock
 * clockwise, each `thickness` wide inside the diameter, the arc's ends `cap`; with `gap`, the track
 * leaves that much space at each end of the arc. Indeterminate ([value] null), the platform's motion
 * (Material's indicators, which Android's own progress bars are) in the look's sizes and colours, or
 * drawn still at a quarter when the person asked for reduced motion. It draws no label: its [label] is
 * what is spoken, with its value as a percent and completion announced once.
 */
@Composable
internal fun LookProgressIndicator(value: Float?, circular: Boolean, label: String?, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { ProgressLook(raw, StyleReader(names)) }
    val ink = look.indicator ?: LocalOrchelContentColor.current
    val track = look.track ?: Color.Transparent
    val still = value == null && rememberReducedMotion()
    val shown = value ?: if (still) STILL else null
    val said = Modifier
        .semantics(mergeDescendants = true) {
            label?.let { contentDescription = it }
            if (value != null) {
                stateDescription = if (value >= 1f) G3Strings.COMPLETE else G3Strings.percent(value)
                // Announced once, on completion; never on each tick.
                if (value >= 1f) liveRegion = LiveRegionMode.Polite
            }
        }
        .then(if (value != null) Modifier.progressSemantics(value) else Modifier.progressSemantics())
        .reportLooks { progressLooks(look, circular) }
    if (circular) {
        val stroke = look.thickness ?: RING_THICKNESS
        val sized = modifier.ownSize().size(look.size.dp).then(said)
        if (shown == null) {
            Box(sized) {
                CircularProgressIndicator(
                    modifier = Modifier.matchParentSize().clearAndSetSemantics {},
                    color = ink,
                    strokeWidth = stroke.dp,
                    trackColor = track,
                    strokeCap = if (look.round) StrokeCap.Round else StrokeCap.Butt,
                    gapSize = look.gap.dp,
                )
            }
        } else {
            Canvas(sized) { ring(shown, stroke.dp.toPx(), look.round, look.gap.dp.toPx(), ink, track) }
        }
        return
    }
    val thickness = look.thickness ?: BAR_THICKNESS
    val sized = modifier
        .boxSize(look.width ?: StyleLength.Fill, StyleLength.Fixed(thickness), 0f, 0f)
        .then(said)
    if (shown == null) {
        Box(sized) {
            LinearProgressIndicator(
                // Material's bar takes one cap for its ends: round where the look's corners are half its height or more.
                modifier = Modifier.matchParentSize().clearAndSetSemantics {},
                color = ink,
                trackColor = track,
                strokeCap = if (look.radius * 2f >= thickness) StrokeCap.Round else StrokeCap.Butt,
                gapSize = look.gap.dp,
            )
        }
    } else {
        Canvas(sized) { bar(shown, look.radius.dp.toPx(), look.gap.dp.toPx(), ink, track) }
    }
}

/** The track's and the indicator's looks, as the render map reports them (`track`, `indicator`). */
private fun progressLooks(look: ProgressLook, circular: Boolean): List<com.orchel.catalog.PartLook> {
    val corners = if (circular) Corners.ZERO else Corners.of(look.radius)
    return listOfNotNull(
        partLookOf("track", corners, look.track, look.trackSource?.let(::plainFill), null, null),
        partLookOf("indicator", corners, look.indicator, look.indicatorSource?.let(::plainFill), null, null),
    )
}

/** A bar: the track (from the indicator's end and [gap] past it, or whole with no gap) and the indicator from the start to [value]. */
private fun DrawScope.bar(value: Float, radius: Float, gap: Float, ink: Color, track: Color) {
    val r = radius.coerceAtMost(size.height / 2f)
    val corner = CornerRadius(r, r)
    val rtl = layoutDirection == LayoutDirection.Rtl
    val end = size.width * value.coerceIn(0f, 1f)
    fun span(from: Float, to: Float, color: Color) {
        if (to <= from || color.alpha == 0f) return
        val left = if (rtl) size.width - to else from
        drawRoundRect(color, topLeft = Offset(left, 0f), size = Size(to - from, size.height), cornerRadius = corner)
    }
    span(if (gap > 0f && end > 0f) end + gap else 0f, size.width, track)
    span(0f, end, ink)
}

/**
 * A ring: the indicator's arc from 12 o'clock clockwise to [value] and the track's ring; with [gap], the
 * track leaves that much visible space at each end of the arc (a round cap's reach counted in it).
 */
private fun DrawScope.ring(value: Float, stroke: Float, round: Boolean, gap: Float, ink: Color, track: Color) {
    val inset = stroke / 2f
    val arc = Size(size.width - stroke, size.height - stroke)
    val topLeft = Offset(inset, inset)
    val cap = if (round) StrokeCap.Round else StrokeCap.Butt
    val sweep = 360f * value.coerceIn(0f, 1f)
    val radius = arc.width / 2f
    // The angle the gap and the caps' reach take along the ring's centre line.
    val apart = if (gap > 0f && sweep > 0f && sweep < 360f && radius > 0f) ((gap + if (round) stroke else 0f) / radius * 180f / PI.toFloat()) else 0f
    val trackSweep = if (apart > 0f) 360f - sweep - 2f * apart else 360f
    if (trackSweep > 0f && track.alpha > 0f) {
        drawArc(track, -90f + sweep + apart, trackSweep, useCenter = false, topLeft = topLeft, size = arc, style = Stroke(stroke, cap = if (apart > 0f) cap else StrokeCap.Butt))
    }
    if (sweep > 0f) drawArc(ink, -90f, sweep, useCenter = false, topLeft = topLeft, size = arc, style = Stroke(stroke, cap = cap))
}

/** A Slider's look, read once. */
private class SliderLook(raw: Map<*, *>, reader: StyleReader) {
    val width = StyleReader.length(raw["width"])
    val minHeight = StyleReader.number(raw["minHeight"]) ?: 0f
    val labelled = raw["label"] is Map<*, *>
    val label = reader.type(raw["label"] as? Map<*, *>)
    val gap = StyleReader.number(raw["gap"]) ?: 0f
    private val track = raw["track"] as? Map<*, *>
    val trackHeight = StyleReader.number(track?.get("height")) ?: TRACK_HEIGHT
    val trackRadius = StyleReader.number(track?.get("radius")) ?: 0f
    val trackGap = StyleReader.number(track?.get("gap")) ?: 0f
    val trackFill = reader.names.colour(track?.get("fill"))
    val trackActive = reader.names.colour(track?.get("active"))
    private val thumb = raw["thumb"] as? Map<*, *>
    val thumbWidth = StyleReader.number(thumb?.get("width")) ?: THUMB
    val thumbHeight = StyleReader.number(thumb?.get("height")) ?: THUMB
    val thumbRadius = StyleReader.number(thumb?.get("radius")) ?: 0f
    val thumbFill = reader.names.colour(thumb?.get("fill"))
    val thumbFillSource = thumb?.get("fill")?.let(reader::fillPaint)
    val thumbBorder = reader.border(thumb?.get("border"))
    val thumbShadow = reader.names.shadow(thumb?.get("shadow"))
    private val ticks = raw["ticks"] as? Map<*, *>
    val tickSize = StyleReader.number(ticks?.get("size"))
    val tickColor = reader.names.colour(ticks?.get("color"))
    val tickActive = reader.names.colour(ticks?.get("active"))
    val pressed = reader.state(raw["pressed"])
    private val disabledRaw = raw["disabled"] as? Map<*, *>
    val disabled = disabledRaw != null
    val disabledFill = reader.names.colour(disabledRaw?.get("fill"))
    val disabledActive = reader.names.colour(disabledRaw?.get("active"))
    val disabledThumb = reader.names.colour(disabledRaw?.get("thumb"))
    val disabledOpacity = StyleReader.number(disabledRaw?.get("opacity"))

    companion object {
        /** A track or thumb with no size. */
        const val TRACK_HEIGHT = 4f
        const val THUMB = 20f
    }
}

/**
 * A Slider drawn by its [raw] look: its label above (in the look's `label` style; absent, only spoken),
 * `gap` apart from the track's row, which is at least `minHeight` and as tall as the thumb and the track.
 * The track spans the slider's width, centred across its row, `height` tall in `radius`'s corners: the
 * active part (from the start to the thumb, or between a range's thumbs) in `active`, the rest in `fill`,
 * cut `track.gap` from each thumb's edge on both sides (absent, the thumb lies over the track); the step
 * marks (`steps`) round, `size` across, centred on each step in `color` or `active`. Each thumb (a range's
 * two alike) is `width` by `height`, its centre travelling from half its width in from the start (min) to
 * half its width in from the end (max), in `radius`, `fill`, `border` and `shadow`. Pressed or dragged, the thumb takes the `pressed`
 * partner's fill and shadow and the whole slider its opacity (absent, a veil of the active colour at the
 * pack's pressed opacity on the thumb). It keeps everything a pack's slider does: each thumb its own
 * adjustable element (its name and value, `setProgress` within its bounds, increase and decrease as
 * custom actions, arrows, Home and End once focused, the pack's keyboard focus ring), a tap moving the
 * nearest thumb and a drag moving it, the value written once the gesture ends, the drag's area at least
 * the platform's touch size across. Disabled, it takes no press or key, writes nothing, is announced
 * disabled and draws the `disabled` partner's colours and opacity (absent, the pack's disabled opacity).
 */
@Composable
internal fun LookSlider(model: SliderModel, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { SliderLook(raw, StyleReader(names)) }
    val enabled = model.enabled
    var start by remember { mutableStateOf<Float?>(null) }
    var end by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(model.value) { start = null }
    LaunchedEffect(model.valueEnd) { end = null }
    val shownStart = start ?: model.value
    val shownEnd = end ?: model.valueEnd
    val current by rememberUpdatedState(model)
    val startPress = remember { MutableInteractionSource() }
    val endPress = remember { MutableInteractionSource() }
    val startPressed by startPress.collectIsPressedAsState()
    val endPressed by endPress.collectIsPressedAsState()
    val partner = look.pressed
    val alpha = when {
        !enabled -> if (look.disabled) look.disabledOpacity ?: 1f else LocalOrchelTokens.current.opacity.disabled
        (startPressed || endPressed) && partner != null -> partner.opacity ?: 1f
        else -> 1f
    }
    val fallback = LocalOrchelContentColor.current
    val inactive = (if (!enabled) look.disabledFill else null) ?: look.trackFill
    val active = (if (!enabled) look.disabledActive else null) ?: look.trackActive
    val rowHeight = maxOf(look.minHeight, look.thumbHeight, look.trackHeight)
    // one-layout-engine: its size from its own data (it subcomposes, so it has no intrinsics): its width or the room, its label's lines and the row.
    val labelWords = model.label?.takeIf { look.labelled }?.let { rememberWords(it, look.label) }
    sizesItself("Slider") { room, _ ->
        val w = (look.width as? StyleLength.Fixed)?.dp ?: if (room.isFinite()) room else 0f
        floatArrayOf(w, rowHeight + (labelWords?.invoke(w)?.get(1)?.plus(look.gap) ?: 0f))
    }
    Column(
        modifier
            .boxSize(look.width ?: StyleLength.Fill, null, 0f, 0f)
            .lookOpacity(alpha)
            .then(if (!enabled) Modifier.semantics { disabled() } else Modifier),
        verticalArrangement = Arrangement.spacedBy(look.gap.dp),
    ) {
        val label = model.label
        if (label != null && look.labelled) StyledWords(label, look.label, Modifier.testTag(LookParts.LABEL).clearAndSetSemantics {})
        BoxWithConstraints(Modifier.fillRoom().height(rowHeight.dp)) {
            val density = LocalDensity.current
            val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            val thumbPx = with(density) { look.thumbWidth.dp.toPx() }
            val widthPx = constraints.maxWidth.toFloat()
            val trackStart = thumbPx / 2
            val trackWidth = (widthPx - thumbPx).coerceAtLeast(1f)
            val span = model.max - model.min
            fun xFor(v: Float): Float {
                val x = trackStart + (v - model.min) / span * trackWidth
                return if (rtl) widthPx - x else x
            }
            fun valueAt(x: Float): Float {
                val from = if (rtl) widthPx - x else x
                return model.min + ((from - trackStart) / trackWidth).coerceIn(0f, 1f) * span
            }
            val drag = if (!enabled) Modifier else Modifier.pointerInput(rtl, widthPx) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val m = current
                    val s = start ?: m.value
                    val e = end ?: m.valueEnd
                    val touched = valueAt(down.position.x)
                    // The nearest thumb moves; at a tie, the one the touch lies beyond.
                    val moveEnd = e != null && (abs(touched - e) < abs(touched - s) || (touched > e && e == s))
                    val source = if (moveEnd) endPress else startPress
                    val press = PressInteraction.Press(down.position)
                    source.tryEmit(press)
                    fun move(x: Float) {
                        val v = m.snap(valueAt(x))
                        if (moveEnd) end = v.coerceAtLeast(s) else start = v.coerceAtMost(e ?: m.max)
                    }
                    move(down.position.x)
                    down.consume()
                    val ended = drag(down.id) { change ->
                        move(change.position.x)
                        change.consume()
                    }
                    source.tryEmit(if (ended) PressInteraction.Release(press) else PressInteraction.Cancel(press))
                    if (moveEnd) end?.let { if (it != m.valueEnd) m.onValueEnd(it) } else start?.let { if (it != m.value) m.onValue(it) }
                }
            }
            val trackPx = with(density) { look.trackHeight.dp.toPx() }
            val radiusPx = with(density) { look.trackRadius.dp.toPx() }
            val gapPx = with(density) { look.trackGap.dp.toPx() }
            val tickPx = look.tickSize?.let { with(density) { it.dp.toPx() } }
            Canvas(
                Modifier
                    .matchParentSize()
                    .then(drag)
                    .reportLooks { sliderLooks(look, inactive, active, model.steps > 0) },
            ) {
                val top = (size.height - trackPx) / 2
                val r = radiusPx.coerceAtMost(trackPx / 2)
                // From the start edge (mirrored at right-to-left): the track spans the whole width.
                fun segment(from: Float, to: Float, color: Color?) {
                    if (color == null || to <= from) return
                    val left = if (rtl) size.width - to else from
                    drawRoundRect(color, topLeft = Offset(left, top), size = Size(to - from, trackPx), cornerRadius = CornerRadius(r, r))
                }
                fun centre(v: Float) = trackStart + (v - model.min) / span * trackWidth
                val half = thumbPx / 2
                // With `track.gap` the track stops that far from each thumb's edge, on both sides; with none the thumb lies over it.
                fun before(c: Float) = if (gapPx > 0f) c - half - gapPx else c
                fun after(c: Float) = if (gapPx > 0f) c + half + gapPx else c
                val s = centre(shownStart)
                if (shownEnd == null) {
                    segment(after(s), size.width, inactive)
                    segment(0f, before(s), active)
                } else {
                    val e = centre(shownEnd)
                    segment(0f, before(s), inactive)
                    segment(after(s), before(e), active)
                    segment(after(e), size.width, inactive)
                }
                if (model.steps > 0 && tickPx != null) {
                    for (i in 0..model.steps + 1) {
                        val v = model.min + i * model.step
                        val on = if (shownEnd != null) v in shownStart..shownEnd else v <= shownStart
                        val color = (if (on) look.tickActive else look.tickColor) ?: continue
                        drawCircle(color, radius = tickPx / 2, center = Offset(xFor(v), size.height / 2))
                    }
                }
            }
            // The track's box, drawing nothing, so a ruler finds the part the canvas above draws.
            Box(Modifier.align(Alignment.Center).fillRoom().height(look.trackHeight.dp).testTag(LookParts.TRACK))
            LookThumb(
                look = look,
                model = model,
                end = false,
                name = if (shownEnd != null) rangeThumbName(model.label, end = false) else model.label,
                stepName = if (shownEnd != null) "minimum" else null,
                value = shownStart,
                bounds = model.min..(shownEnd ?: model.max),
                write = model.onValue,
                x = trackStart + (shownStart - model.min) / span * trackWidth - thumbPx / 2,
                rowHeight = rowHeight,
                press = startPress,
                ink = active ?: fallback,
            )
            if (shownEnd != null) {
                LookThumb(
                    look = look,
                    model = model,
                    end = true,
                    name = rangeThumbName(model.label, end = true),
                    stepName = "maximum",
                    value = shownEnd,
                    bounds = shownStart..model.max,
                    write = model.onValueEnd,
                    x = trackStart + (shownEnd - model.min) / span * trackWidth - thumbPx / 2,
                    rowHeight = rowHeight,
                    press = endPress,
                    ink = active ?: fallback,
                )
            }
        }
    }
}

/** The track's and the ticks' looks (`track`, `ticks`), as the render map reports them. */
private fun sliderLooks(look: SliderLook, inactive: Color?, active: Color?, ticked: Boolean): List<com.orchel.catalog.PartLook> {
    val corners = Corners.of(look.trackRadius)
    return listOfNotNull(
        partLookOf("track", corners, inactive ?: active, null, null, null),
        if (ticked && look.tickSize != null) partLookOf("ticks", Corners.of(look.tickSize / 2f), look.tickColor ?: look.tickActive, null, null, null) else null,
    )
}

/**
 * One thumb: its own adjustable, focusable element at [x], the thumb's drawn box centred across the
 * row, in the look's fill, edge and shadow (pressed, the partner's; disabled, the partner's `thumb`).
 */
@Composable
private fun LookThumb(
    look: SliderLook,
    model: SliderModel,
    end: Boolean,
    name: String?,
    stepName: String?,
    value: Float,
    bounds: ClosedFloatingPointRange<Float>,
    write: (Float) -> Unit,
    x: Float,
    rowHeight: Float,
    press: MutableInteractionSource,
    ink: Color,
) {
    val enabled = model.enabled
    val pressed by press.collectIsPressedAsState()
    val partner = look.pressed
    val fill = when {
        !enabled && look.disabledThumb != null -> look.disabledThumb
        pressed && partner?.fill != null -> partner.fill
        else -> look.thumbFill
    }
    val fillSource = when {
        !enabled && look.disabledThumb != null -> null
        pressed && partner?.fill != null -> partner.fillSource
        else -> look.thumbFillSource
    }
    val shadow = if (pressed && partner != null) partner.shadow ?: look.thumbShadow else look.thumbShadow
    val corners = Corners.of(look.thumbRadius)
    val focus = remember { MutableInteractionSource() }
    val ring = packFocusRing("Slider", if (end) "thumbEnd" else "thumb")
    Box(
        Modifier
            // From the start edge (the row's own), so a right-to-left row mirrors it as it places the thumb.
            .offset { IntOffset(x.roundToInt(), 0) }
            .width(look.thumbWidth.dp)
            .height(rowHeight.dp)
            .semantics {
                name?.let { contentDescription = it }
                stateDescription = model.valueText(value)
                progressBarRangeInfo = ProgressBarRangeInfo(value, bounds, model.steps)
                if (enabled) {
                    setProgress { target ->
                        val next = model.snap(target.coerceIn(bounds.start, bounds.endInclusive))
                        if (next == value) false else { write(next); true }
                    }
                    customActions = sliderStepActions(stepName, value, model.step, write)
                } else {
                    disabled()
                }
            }
            .then(
                if (!enabled) Modifier else Modifier
                    .onKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                        when (event.key) {
                            Key.DirectionRight, Key.DirectionUp -> { write(model.snap((value + model.step).coerceIn(bounds.start, bounds.endInclusive))); true }
                            Key.DirectionLeft, Key.DirectionDown -> { write(model.snap((value - model.step).coerceIn(bounds.start, bounds.endInclusive))); true }
                            Key.MoveHome -> { write(bounds.start); true }
                            Key.MoveEnd -> { write(bounds.endInclusive); true }
                            else -> false
                        }
                    }
                    .focusable(interactionSource = focus),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .testTag(if (end) RangeLookParts.THUMB_END else LookParts.THUMB)
                .lookFocusRing(focusVisible(focus), ring, corners)
                .size(look.thumbWidth.dp, look.thumbHeight.dp)
                .designedBox(if (end) "thumbEnd" else "thumb", corners, fill, fillSource, look.thumbBorder, shadow)
                .pressVeil(pressed && partner == null, corners.shape(), ink, LocalOrchelTokens.current.opacity.pressed),
        )
    }
}
