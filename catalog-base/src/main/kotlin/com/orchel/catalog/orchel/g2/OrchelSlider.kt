package com.orchel.catalog.orchel.g2

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.disabled
import com.orchel.catalog.LocalOrchelTokens
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import com.orchel.catalog.g2.SliderComponent
import com.orchel.catalog.g2.SliderModel
import com.orchel.catalog.g2.rangeThumbName
import com.orchel.catalog.g2.sliderStepActions
import com.orchel.catalog.orchel.packShadow
import com.orchel.catalog.recipe
import com.orchel.catalog.unstyled.focusRing
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Slider` (parts `label`, `track`, `thumb`, `thumbEnd`,
 * `ticks`) on Compose foundation, single or a range: the label and value above the track (its
 * active part, and stops as dots when `steps` is set) with one or two thumbs. Each thumb is its
 * own adjustable element, a target at the recipe's minimum: its name and value, `setProgress` within its bounds,
 * increase and decrease as custom actions, arrows, Home and End once focused. A tap on the track
 * moves the nearest thumb there and a drag moves it; the value is written once the gesture ends.
 */
internal object OrchelSlider : SliderComponent() {

    @Composable
    override fun Draw(model: SliderModel, modifier: Modifier) {
        val recipe = recipe("Slider")
        val label = recipe.part("label")
        val labelValue = recipe.part("labelValue")
        val track = recipe.part("track")
        val trackActive = recipe.part("trackActive")
        val ticks = recipe.part("ticks")
        val ticksActive = recipe.part("ticksActive")
        val thumb = recipe.part("thumb")
        val thumbEnd = recipe.part("thumbEnd")
        // What a gesture shows until the written value comes back hydrated.
        var start by remember { mutableStateOf<Float?>(null) }
        var end by remember { mutableStateOf<Float?>(null) }
        LaunchedEffect(model.value) { start = null }
        LaunchedEffect(model.valueEnd) { end = null }
        val shownStart = start ?: model.value
        val shownEnd = end ?: model.valueEnd
        val current by rememberUpdatedState(model)
        // census-batch-4 `enabled`: disabled, the whole slider at the pack's disabled opacity, announced disabled.
        val enabled = model.enabled
        Column(
            modifier
                .alpha(if (enabled) 1f else LocalOrchelTokens.current.opacity.disabled)
                .then(if (enabled) Modifier else Modifier.semantics { disabled() }),
            verticalArrangement = Arrangement.spacedBy(label.gap),
        ) {
            Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically) {
                Label(model.label.orEmpty(), label.type, label.content, Modifier.weight(1f))
                Label(listOfNotNull(model.valueText(shownStart), shownEnd?.let(model::valueText)).joinToString(" – "), labelValue.type, labelValue.content)
            }
            BoxWithConstraints(Modifier.fillMaxWidth().height(thumb.minHeight)) {
                val density = LocalDensity.current
                val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                val thumbPx = with(density) { thumb.minWidth.toPx() }
                val thumbEndPx = with(density) { thumbEnd.minWidth.toPx() }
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
                Canvas(
                    Modifier
                        .matchParentSize()
                        .then(if (!enabled) Modifier else Modifier.pointerInput(rtl, widthPx) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                val m = current
                                val s = start ?: m.value
                                val e = end ?: m.valueEnd
                                val touched = valueAt(down.position.x)
                                // The nearest thumb moves; at a tie, the one the touch lies beyond.
                                val moveEnd = e != null && (abs(touched - e) < abs(touched - s) || (touched > e && e == s))
                                fun move(x: Float) {
                                    val v = m.snap(valueAt(x))
                                    if (moveEnd) end = v.coerceAtLeast(s) else start = v.coerceAtMost(e ?: m.max)
                                }
                                move(down.position.x)
                                down.consume()
                                drag(down.id) { change ->
                                    move(change.position.x)
                                    change.consume()
                                }
                                if (moveEnd) end?.let { if (it != m.valueEnd) m.onValueEnd(it) } else start?.let { if (it != m.value) m.onValue(it) }
                            }
                        }),
                ) {
                    val y = size.height / 2
                    val stroke = track.height.toPx()
                    drawLine(track.background, Offset(trackStart, y), Offset(widthPx - trackStart, y), stroke, StrokeCap.Round)
                    val from = if (shownEnd != null) xFor(shownStart) else xFor(model.min)
                    val to = if (shownEnd != null) xFor(shownEnd) else xFor(shownStart)
                    drawLine(trackActive.background, Offset(from, y), Offset(to, y), stroke, StrokeCap.Round)
                    if (model.steps > 0) {
                        for (i in 0..model.steps + 1) {
                            val v = model.min + i * model.step
                            val active = if (shownEnd != null) v in shownStart..shownEnd else v <= shownStart
                            drawCircle(if (active) ticksActive.background else ticks.background, radius = ticks.radius.toPx().coerceAtMost(stroke / 4), center = Offset(xFor(v), y))
                        }
                    }
                }
                Thumb(
                    part = "thumb",
                    model = model,
                    name = if (shownEnd != null) rangeThumbName(model.label, end = false) else model.label,
                    stepName = if (shownEnd != null) "minimum" else null,
                    value = shownStart,
                    bounds = model.min..(shownEnd ?: model.max),
                    write = model.onValue,
                    x = xFor(shownStart) - thumbPx / 2,
                )
                if (shownEnd != null) {
                    Thumb(
                        part = "thumbEnd",
                        model = model,
                        name = rangeThumbName(model.label, end = true),
                        stepName = "maximum",
                        value = shownEnd,
                        bounds = shownStart..model.max,
                        write = model.onValueEnd,
                        x = xFor(shownEnd) - thumbEndPx / 2,
                    )
                }
            }
        }
    }

    /** One thumb: an adjustable element at [x] the size of [part]'s target, drawn as its disc. */
    @Composable
    private fun Thumb(part: String, model: SliderModel, name: String?, stepName: String?, value: Float, bounds: ClosedFloatingPointRange<Float>, write: (Float) -> Unit, x: Float) {
        val recipe = recipe("Slider")
        val thumb = recipe.part(part)
        val focused = recipe.with("focused").part(part)
        val interactions = remember { MutableInteractionSource() }
        Box(
            Modifier
                .absoluteOffset { IntOffset(x.roundToInt(), 0) }
                .size(thumb.minWidth, thumb.minHeight)
                .semantics {
                    name?.let { contentDescription = it }
                    stateDescription = model.valueText(value)
                    progressBarRangeInfo = ProgressBarRangeInfo(value, bounds, model.steps)
                    if (!model.enabled) {
                        disabled()
                        return@semantics
                    }
                    setProgress { target ->
                        val next = model.snap(target.coerceIn(bounds.start, bounds.endInclusive))
                        if (next == value) false else { write(next); true }
                    }
                    customActions = sliderStepActions(stepName, value, model.step, write)
                }
                .onKeyEvent { event ->
                    if (!model.enabled) return@onKeyEvent false
                    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (event.key) {
                        Key.DirectionRight, Key.DirectionUp -> { write(value + model.step); true }
                        Key.DirectionLeft, Key.DirectionDown -> { write(value - model.step); true }
                        Key.MoveHome -> { write(bounds.start); true }
                        Key.MoveEnd -> { write(bounds.endInclusive); true }
                        else -> false
                    }
                }
                .focusable(enabled = model.enabled, interactionSource = interactions),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing, shape = thumb.shape, offset = focused.focusRingWidth)
                    .size(thumb.width, thumb.height)
                    .packShadow(thumb.elevation, thumb.shape)
                    .background(thumb.background, thumb.shape)
                    .border(thumb.borderWidth, thumb.border, thumb.shape),
            )
        }
    }
}
