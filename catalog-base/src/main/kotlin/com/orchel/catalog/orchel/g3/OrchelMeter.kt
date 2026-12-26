package com.orchel.catalog.orchel.g3

import com.orchel.catalog.drawn
import com.orchel.catalog.style.StyledMeter
import com.orchel.catalog.style.styleObject
import com.orchel.catalog.g1.ownSize
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.orchel.catalog.g3.G3Properties
import com.orchel.catalog.g3.MeterReading
import com.orchel.catalog.g3.MeterSize
import androidx.compose.foundation.layout.padding
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Meter` (parts `label`, `track`, `indicator`): the label and
 * the value above a bar from `min` to `max`, filled to the value in `indicator`, or in `indicatorOutside`
 * outside `low` and `high`; one node whose range is the value within min and max (no adjust action:
 * a meter is read, never set) and whose state is the value, with "low" or "high" when it is.
 * `shape: circular` (catalog-range) is a ring at `trackCircular`'s size, the value (`labelValueCircular`)
 * at its centre and the label under it. On Compose foundation.
 */
internal object OrchelMeter : A2uiComponent {
    override val name = "Meter"
    override val description = "A measurement within a known range."
    override val properties = G3Properties.meter

    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val reading = MeterReading.of(properties, properties.bind(G3Properties.meterValue)?.toDouble() ?: return)
        // sdk-style: a styled Meter draws its style's ring or bar, the same on every drawer set, and speaks its label and value.
        properties.styleObject()?.let { return StyledMeter(reading, properties.get(G3Properties.shape) == "circular", it, modifier) }
        val recipe = recipe("Meter")
        val label = recipe.part("label")
        val track = recipe.part("track")
        val indicator = recipe.part(if (reading.outside) "indicatorOutside" else "indicator")
        val meter = modifier.semantics(mergeDescendants = true) {
            progressBarRangeInfo = ProgressBarRangeInfo(reading.value.drawn(), reading.min.drawn()..reading.max.drawn())
            stateDescription = reading.spoken
        }
        if (properties.get(G3Properties.shape) == "circular") {
            // catalog-range: a ring at `trackCircular`'s size, its stroke the bar's height, the value at its centre and the label under it;
            // catalog-reach `size`: the ring and value of that size, the label inside the ring under the value at `large`.
            val sized = MeterSize.of(properties)
            val ring = recipe.part(sized.ring)
            // The ring is its own size (`trackCircular`, its label under it): a stretching Column leaves it so (renderer-parity).
            Column(meter.ownSize()) {
                Column(Modifier.width(IntrinsicSize.Max), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(label.gap)) {
                    Box(Modifier.size(width = ring.width, height = ring.height), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()) {
                            val stroke = track.height.toPx()
                            val inset = stroke / 2
                            val arc = Size(size.width - stroke, size.height - stroke)
                            drawArc(track.background, 0f, 360f, useCenter = false, topLeft = Offset(inset, inset), size = arc, style = Stroke(stroke))
                            drawArc(indicator.background, -90f, 360f * reading.fraction, useCenter = false, topLeft = Offset(inset, inset), size = arc, style = Stroke(stroke, cap = StrokeCap.Round))
                        }
                        if (sized.inside) {
                            val inner = recipe.part("labelInside")
                            Column(Modifier.padding(horizontal = track.height * 2), horizontalAlignment = Alignment.CenterHorizontally) {
                                OrchelText(reading.shown, recipe.part(sized.value))
                                BasicText(reading.label, style = inner.text.copy(textAlign = TextAlign.Center), maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            }
                        } else {
                            OrchelText(reading.shown, recipe.part(sized.value))
                        }
                    }
                    if (!sized.inside) BasicText(reading.label, style = label.text.copy(textAlign = TextAlign.Center))
                }
            }
            return
        }
        Column(
            meter,
            verticalArrangement = Arrangement.spacedBy(label.gap),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                OrchelText(reading.label, label, Modifier.weight(1f, fill = false))
                OrchelText(reading.shown, recipe.part("labelValue"))
            }
            Canvas(Modifier.fillMaxWidth().height(track.height)) { bar(track, indicator, reading.fraction, 0f) }
        }
    }
}
