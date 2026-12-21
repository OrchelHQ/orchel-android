package com.orchel.catalog.orchel.g3

import com.orchel.catalog.g3.progressToneDetail

import com.orchel.catalog.g1.ownSize
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.orchel.catalog.style.LookProgressIndicator
import com.orchel.catalog.style.lookObject
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.orchel.catalog.g3.G3Properties
import com.orchel.catalog.PartStyle
import com.orchel.catalog.recipe
import com.orchel.catalog.g3.G3Strings
import com.orchel.catalog.g3.rememberReducedMotion
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `ProgressIndicator` (parts `track`, `indicator`): a bar or a
 * ring drawn on a foundation `Canvas`, the track edged (3:1 against the surface) and the indicator
 * filled (3:1 against the track) in the recipe's colours; a ring reads `trackRing` and `indicatorRing`. With a `value` it is
 * determinate (`progressSemantics` from 0 to 1, the percent as its state, completion announced once);
 * without one it is indeterminate, moving unless the person asked for reduced motion, when it is
 * drawn still. Its label is its name. On Compose foundation.
 */
internal object OrchelProgressIndicator : A2uiComponent {
    override val name = "ProgressIndicator"
    override val description = "Progress of a task, determinate or not."
    override val properties = G3Properties.progressIndicator

    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val value = properties.bind(G3Properties.progressValue)?.toFloat()?.coerceIn(0f, 1f)
        val circular = properties.get(G3Properties.shape) == "circular"
        val label = properties.get(G3Properties.label)
        // census-batch-4: a looked indicator draws its look under every drawer set (its `indicator` in place of `tone`).
        properties.lookObject()?.let { return LookProgressIndicator(value, circular, label, it, modifier) }
        val recipe = recipe("ProgressIndicator", null, setOf(if (value != null) "determinate" else "indeterminate"))
        val labelStyle = recipe.part("trackLabel")
        val reduced = rememberReducedMotion()
        val phase = if (value == null && !reduced) indeterminatePhase() else remember { mutableFloatStateOf(STILL_PHASE) }
        // A ring is its own size (the pack's `trackRing`, its label over it): a stretching Column leaves it so (renderer-parity).
        Column(
            modifier.ownSize(width = circular, height = circular)
                .semantics(mergeDescendants = true) {
                    if (value != null) {
                        stateDescription = if (value >= 1f) G3Strings.COMPLETE else G3Strings.percent(value)
                        // Announced once, on completion; never on each tick.
                        if (value >= 1f) liveRegion = LiveRegionMode.Polite
                    }
                }
                .then(if (value != null) Modifier.progressSemantics(value) else Modifier.progressSemantics()),
            horizontalAlignment = if (circular) Alignment.CenterHorizontally else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(labelStyle.gap),
        ) {
            if (label != null) OrchelText(label, labelStyle, Modifier.background(labelStyle.background.takeOrElse { Color.Transparent })) // its fill: none in the shipped packs
            if (circular) {
                val track = recipe.part("trackRing")
                // catalog-reach `tone`: the ring in that family's fill (`indicator<Tone>`), its stroke the ring's.
                val detail = progressToneDetail(properties)
                val indicator = recipe.part("indicatorRing").let { ring -> if (detail.isEmpty()) ring else ring.recoloured(background = recipe.part("indicator", detail).background) }
                Canvas(Modifier.size(width = track.width, height = track.height)) { ring(track, indicator, value, phase.value) }
            } else {
                val track = recipe.part("track")
                // catalog-reach `tone`: the bar in that family's fill (`indicator<Tone>`).
                val indicator = recipe.part("indicator", progressToneDetail(properties))
                Canvas(Modifier.fillMaxWidth().height(track.height)) { bar(track, indicator, value, phase.value) }
            }
        }
    }

    private const val STILL_PHASE = 0.25f
}

/**
 * The pack's indeterminate ring at [size] in [color] (catalog-gaps: a busy Button's indicator, drawn in
 * the button's content colour so it holds the label's contrast on any container), the ring's stroke
 * the recipe's `indicatorRing`; still when the person asked for reduced motion.
 */
@Composable
internal fun OrchelBusyRing(color: androidx.compose.ui.graphics.Color, size: androidx.compose.ui.unit.Dp) {
    val indicator = recipe("ProgressIndicator", null, setOf("indeterminate")).part("indicatorRing")
    val phase = if (!rememberReducedMotion()) indeterminatePhase() else remember { mutableFloatStateOf(0.25f) }
    Canvas(Modifier.size(size)) {
        val stroke = indicator.borderWidth.toPx()
        drawArc(color, phase.value * 360f - 90f, 270f, useCenter = false, topLeft = Offset(stroke / 2, stroke / 2), size = Size(this.size.width - stroke, this.size.height - stroke), style = Stroke(stroke, cap = StrokeCap.Round))
    }
}

@Composable
private fun indeterminatePhase(): State<Float> =
    rememberInfiniteTransition(label = "progress").animateFloat(0f, 1f, infiniteRepeatable(tween(1_400, easing = LinearEasing), RepeatMode.Restart), label = "phase")

/** A bar: the edged track, and the indicator from the start to [value], or a third of the track at [phase] when indeterminate. */
internal fun DrawScope.bar(track: PartStyle, indicator: PartStyle, value: Float?, phase: Float) {
    val trackRadius = track.corner.toPx(size, this).let { CornerRadius(it, it) }
    drawRoundRect(track.background, cornerRadius = trackRadius)
    drawRoundRect(track.border, cornerRadius = trackRadius, style = Stroke(track.borderWidth.toPx()))
    val (start, end) = if (value != null) 0f to value else ((phase * 1.33f - 0.33f).coerceAtLeast(0f) to (phase * 1.33f).coerceAtMost(1f))
    if (end > start) {
        val rtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
        val left = if (rtl) size.width * (1 - end) else size.width * start
        val radius = indicator.corner.toPx(size, this)
        drawRoundRect(indicator.background, topLeft = Offset(left, 0f), size = Size(size.width * (end - start), size.height), cornerRadius = CornerRadius(radius, radius))
    }
}

/** A ring: the edged track, and the indicator's arc from the top, clockwise, to [value], or a quarter at [phase] when indeterminate. */
private fun DrawScope.ring(track: PartStyle, indicator: PartStyle, value: Float?, phase: Float) {
    val stroke = indicator.borderWidth.toPx()
    val inset = stroke / 2
    val arcSize = Size(size.width - stroke, size.height - stroke)
    val topLeft = Offset(inset, inset)
    drawArc(track.background, 0f, 360f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(stroke))
    drawCircle(track.border, radius = size.minDimension / 2, style = Stroke(track.borderWidth.toPx()))
    drawCircle(track.border, radius = size.minDimension / 2 - stroke, style = Stroke(track.borderWidth.toPx()))
    val (start, sweep) = if (value != null) -90f to 360f * value else (phase * 360f - 90f) to 90f
    if (sweep > 0f) drawArc(indicator.background, start, sweep, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
}
