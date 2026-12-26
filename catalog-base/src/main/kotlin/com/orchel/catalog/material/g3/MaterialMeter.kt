package com.orchel.catalog.material.g3

import com.orchel.catalog.drawn
import com.orchel.catalog.style.StyledMeter
import com.orchel.catalog.style.styleObject
import com.orchel.catalog.g1.ownSize
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.orchel.catalog.g3.G3Properties
import com.orchel.catalog.g3.MeterReading
import com.orchel.catalog.g3.MeterSize
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `Meter` (parts `label`, `track`, `indicator`): the label
 * and the value above Material's `LinearProgressIndicator` filled to the value's share of `min` to
 * `max`, in `indicator`, or in `indicatorOutside` outside `low` and `high`; one
 * node whose range is the value within min and max (no adjust action) and whose state is the value,
 * with "low" or "high" when it is. Material has no meter or gauge. `shape: circular` (catalog-range)
 * is Material's determinate `CircularProgressIndicator` at `trackCircular`'s size with the value
 * (`labelValueCircular`) at its centre and the label under it.
 */
internal object MaterialMeter : A2uiComponent {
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
        val indicator = recipe.part(if (reading.outside) "indicatorOutside" else "indicator")
        val meter = modifier.semantics(mergeDescendants = true) {
            progressBarRangeInfo = ProgressBarRangeInfo(reading.value.drawn(), reading.min.drawn()..reading.max.drawn())
            stateDescription = reading.spoken
        }
        if (properties.get(G3Properties.shape) == "circular") {
            // catalog-range: Material's determinate CircularProgressIndicator as the ring, the value at its centre, the label under it;
            // catalog-reach `size`: the ring and value of that size, the label inside the ring under the value at `large`.
            val sized = MeterSize.of(properties)
            val ring = recipe.part(sized.ring)
            // The ring is its own size (`trackCircular`, its label under it): a stretching Column leaves it so (renderer-parity).
            Column(meter.ownSize()) {
                Column(Modifier.width(IntrinsicSize.Max), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(label.gap)) {
                    Box(Modifier.size(width = ring.width, height = ring.height), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            progress = { reading.fraction },
                            modifier = Modifier.fillMaxSize().clearAndSetSemantics { },
                            color = indicator.background,
                            trackColor = recipe.part("track").background,
                        )
                        if (sized.inside) {
                            Column(Modifier.padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) { // layout: clear of Material's 4 dp ring
                                Text(reading.shown, style = recipe.part(sized.value).text)
                                Text(reading.label, style = recipe.part("labelInside").text, textAlign = TextAlign.Center, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            }
                        } else {
                            Text(reading.shown, style = recipe.part(sized.value).text)
                        }
                    }
                    if (!sized.inside) Text(reading.label, style = label.text, textAlign = TextAlign.Center)
                }
            }
            return
        }
        Column(
            meter,
            verticalArrangement = Arrangement.spacedBy(label.gap),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(reading.label, Modifier.weight(1f, fill = false), style = label.text)
                Text(reading.shown, style = recipe.part("labelValue").text)
            }
            LinearProgressIndicator(
                progress = { reading.fraction },
                modifier = Modifier.fillMaxWidth().clearAndSetSemantics { },
                color = indicator.background,
                trackColor = recipe.part("track").background,
            )
        }
    }
}
