package com.orchel.catalog.material.g2

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.RangeSliderState
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.orchel.catalog.PartStyle
import com.orchel.catalog.g2.SliderComponent
import com.orchel.catalog.g2.SliderModel
import com.orchel.catalog.g2.rangeThumbName
import com.orchel.catalog.g2.sliderStepActions
import com.orchel.catalog.recipe
import kotlin.math.abs

/**
 * [com.orchel.catalog.Material3Pack]'s `Slider` (parts `label`, `track`, `thumb`, `thumbEnd`,
 * `ticks`): Material's `Slider`, or its `RangeSlider` when `valueEnd` is bound, with `steps` as
 * Material's tick stops. The value follows the drag locally and is written once, when the drag (or
 * tap, key or accessibility adjustment) ends. Each thumb is one adjustable element announcing its
 * name and value, with increase and decrease as custom actions; a range's thumbs are boxes the size
 * of the recipe's target (Material's own are 4 dp wide), so the track runs under them without
 * Material's gap. Its colours are the recipe's; the track and handle's shapes and sizes are Material's.
 */
internal object MaterialSlider : SliderComponent() {

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun Draw(model: SliderModel, modifier: Modifier) {
        val recipe = recipe("Slider")
        val thumb = recipe.part("thumb")
        val thumbEnd = recipe.part("thumbEnd")
        val sliderColors = SliderDefaults.colors(
            thumbColor = thumb.background,
            activeTrackColor = recipe.part("trackActive").background,
            activeTickColor = recipe.part("ticksActive").background,
            inactiveTrackColor = recipe.part("track").background,
            inactiveTickColor = recipe.part("ticks").background,
        )
        val endColors = sliderColors.copy(thumbColor = thumbEnd.background)
        // What the drag shows until the written value comes back hydrated.
        var start by remember { mutableStateOf<Float?>(null) }
        var end by remember { mutableStateOf<Float?>(null) }
        LaunchedEffect(model.value) { start = null }
        LaunchedEffect(model.valueEnd) { end = null }
        val shownStart = start ?: model.value
        val valueEnd = model.valueEnd
        Column(modifier, verticalArrangement = Arrangement.spacedBy(recipe.part("label").gap)) {
            Header(model, shownStart, end ?: valueEnd)
            if (valueEnd == null) {
                val singleSource = remember { MutableInteractionSource() }
                val state = remember(model.min, model.max, model.steps) {
                    SliderState(value = shownStart, steps = model.steps, trackRange = model.min..model.max)
                }
                SideEffect { state.value = shownStart }
                Slider(
                    state = state,
                    // census-batch-4 `enabled`: Material's own disabled slider.
                    enabled = model.enabled,
                    onValueChange = { start = model.snap(it) },
                    onValueChangeFinished = { start?.let(model.onValue) },
                    colors = sliderColors,
                    interactionSource = singleSource,
                    // Material's handle is 44 dp high; a box at the recipe's target makes the slider (its target) that high.
                    thumb = {
                        Box(Modifier.height(thumb.minHeight), contentAlignment = Alignment.Center) {
                            SliderDefaults.Thumb(interactionSource = singleSource, colors = sliderColors, enabled = model.enabled)
                        }
                    },
                    modifier = Modifier
                        .semantics {
                            model.label?.let { contentDescription = it }
                            stateDescription = model.valueText(shownStart)
                            if (model.enabled) customActions = sliderStepActions(null, model.value, model.step, model.onValue)
                        }
                        .fillMaxWidth(),
                )
            } else {
                val shownEnd = end ?: valueEnd
                val startSource = remember { MutableInteractionSource() }
                val endSource = remember { MutableInteractionSource() }
                val state = remember(model.min, model.max, model.steps) {
                    RangeSliderState(startValue = shownStart, endValue = shownEnd, steps = model.steps, trackRange = model.min..model.max)
                }
                SideEffect {
                    state.startValue = shownStart
                    state.endValue = shownEnd
                }
                RangeSlider(
                    state = state,
                    enabled = model.enabled,
                    onValueChange = { range ->
                        // Material hands back both ends, the unmoved one round-tripped through a fraction.
                        val epsilon = (model.max - model.min) * 1e-4f
                        if (abs(range.start - shownStart) > epsilon) start = model.snap(range.start).coerceAtMost(shownEnd)
                        if (abs(range.endInclusive - shownEnd) > epsilon) end = model.snap(range.endInclusive).coerceAtLeast(shownStart)
                    },
                    onValueChangeFinished = {
                        start?.let { if (it != model.value) model.onValue(it) }
                        end?.let { if (it != valueEnd) model.onValueEnd(it) }
                    },
                    colors = sliderColors,
                    startThumbInteractionSource = startSource,
                    endThumbInteractionSource = endSource,
                    startThumb = { RangeThumb(model, end = false, shownStart, startSource, sliderColors, thumb) },
                    endThumb = { RangeThumb(model, end = true, shownEnd, endSource, endColors, thumbEnd) },
                    track = { SliderDefaults.Track(rangeSliderState = it, colors = sliderColors, thumbTrackGapSize = 0.dp) }, // layout: the track runs under a range's boxed thumbs
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    /** The label and the value (or range) as text; hidden from accessibility, as each thumb announces both. */
    @Composable
    private fun Header(model: SliderModel, value: Float, valueEnd: Float?) {
        val text = listOfNotNull(model.valueText(value), valueEnd?.let(model::valueText)).joinToString(" – ")
        val recipe = recipe("Slider")
        val labelValue = recipe.part("labelValue")
        Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically) {
            Text(model.label.orEmpty(), style = recipe.part("label").type, modifier = Modifier.weight(1f))
            Text(text, style = labelValue.type, color = labelValue.content)
        }
    }

    @Composable
    private fun RangeThumb(model: SliderModel, end: Boolean, value: Float, source: MutableInteractionSource, colors: SliderColors, style: PartStyle) {
        val name = rangeThumbName(model.label, end)
        val write = if (end) model.onValueEnd else model.onValue
        val current = if (end) model.valueEnd ?: model.max else model.value
        Box(
            Modifier
                .size(style.minWidth, style.minHeight)
                .semantics {
                    contentDescription = name
                    stateDescription = model.valueText(value)
                    if (model.enabled) customActions = sliderStepActions(if (end) "maximum" else "minimum", current, model.step, write)
                },
            contentAlignment = Alignment.Center,
        ) {
            SliderDefaults.Thumb(interactionSource = source, colors = colors, enabled = model.enabled)
        }
    }
}
