package com.orchel.catalog.material.g3

import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.orchel.catalog.g3.G3Properties
import com.orchel.catalog.g3.G3Strings
import com.orchel.catalog.g3.rememberReducedMotion
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `ProgressIndicator` (parts `track`, `indicator`): Material's
 * `LinearProgressIndicator` or `CircularProgressIndicator`, the indicator and the track in the
 * recipe's colours (the track 3:1 against the surface; Material 1.4.0 leaves a gap between them, so the
 * indicator meets the surface). With a `value`, determinate (the range set on the whole, the
 * percent as its state, completion announced once); without, indeterminate, moving unless the person
 * asked for reduced motion, when a still indicator is drawn and the node says indeterminate. Its
 * label is its name.
 */
internal object MaterialProgressIndicator : A2uiComponent {
    override val name = "ProgressIndicator"
    override val description = "Progress of a task, determinate or not."
    override val properties = G3Properties.progressIndicator

    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val value = properties.bind(G3Properties.progressValue)?.toFloat()?.coerceIn(0f, 1f)
        val circular = properties.get(G3Properties.shape) == "circular"
        val label = properties.get(G3Properties.label)
        val still = value == null && rememberReducedMotion()
        val recipe = recipe("ProgressIndicator", null, setOf(if (value != null) "determinate" else "indeterminate"))
        val labelStyle = recipe.part("trackLabel")
        val indicator = recipe.part("indicator").background
        val track = recipe.part("track").background
        Column(
            modifier.semantics(mergeDescendants = true) {
                if (value != null) {
                    stateDescription = if (value >= 1f) G3Strings.COMPLETE else G3Strings.percent(value)
                    if (value >= 1f) liveRegion = LiveRegionMode.Polite
                }
                // Material's indicators are merge boundaries of their own; their semantics are set here, once.
                progressBarRangeInfo = if (value != null) ProgressBarRangeInfo(value, 0f..1f) else ProgressBarRangeInfo.Indeterminate
            },
            horizontalAlignment = if (circular) Alignment.CenterHorizontally else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(labelStyle.gap),
        ) {
            if (label != null) Text(label, style = labelStyle.type)
            val drawn = Modifier.clearAndSetSemantics { }
            when {
                circular && value != null -> CircularProgressIndicator(progress = { value }, modifier = drawn, color = indicator, trackColor = track)
                circular && still -> CircularProgressIndicator(progress = { STILL }, modifier = drawn, color = indicator, trackColor = track)
                circular -> CircularProgressIndicator(modifier = drawn, color = indicator, trackColor = track)
                value != null -> LinearProgressIndicator(progress = { value }, modifier = drawn.fillMaxWidth(), color = indicator, trackColor = track)
                still -> LinearProgressIndicator(progress = { STILL }, modifier = drawn.fillMaxWidth(), color = indicator, trackColor = track)
                else -> LinearProgressIndicator(modifier = drawn.fillMaxWidth(), color = indicator, trackColor = track)
            }
        }
    }

    private const val STILL = 0.25f
}
