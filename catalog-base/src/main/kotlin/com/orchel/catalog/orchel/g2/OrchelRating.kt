package com.orchel.catalog.orchel.g2

import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.foundation.Image
import com.orchel.catalog.icons.roleIcon
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.orchel.catalog.g2.RatingComponent
import com.orchel.catalog.g2.RatingModel
import com.orchel.catalog.g2.ratingValue
import com.orchel.catalog.recipe
import com.orchel.catalog.unstyled.focusRing

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Rating` (parts `label`, `stars`) on Compose foundation:
 * the catalog's star icons (filled, half or outlined), each a target rating that many stars,
 * wrapping when ten do not fit. The stars are one adjustable element ("3 of 5"), with
 * `setProgress`, increment and decrement and arrow keys; read-only takes no input.
 */
internal object OrchelRating : RatingComponent() {

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    override fun Draw(model: RatingModel, modifier: Modifier) {
        val recipe = recipe("Rating", states = setOfNotNull("readOnly".takeIf { model.readOnly }))
        val label = recipe.part("label")
        val stars = recipe.part("stars")
        val empty = recipe.part("starsEmpty")
        val focused = recipe.with("focused").part("stars")
        val interactions = remember { MutableInteractionSource() }
        Column(modifier, verticalArrangement = Arrangement.spacedBy(label.gap)) {
            model.label?.let { Label(it, label.type, label.content, Modifier.clearAndSetSemantics {}) }
            FlowRow(
                Modifier
                    .focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing, shape = stars.shape)
                    .focusable(enabled = !model.readOnly, interactionSource = interactions)
                    .ratingValue(model),
            ) {
                repeat(model.max) { index ->
                    val fill = model.fill(index)
                    Box(
                        Modifier
                            .size(stars.minWidth, stars.minHeight)
                            .then(if (model.readOnly) Modifier else Modifier.pointerInput(model) { detectTapGestures { model.rate(index + 1) } }),
                        contentAlignment = Alignment.Center,
                    ) {
                        // A rated star is the role's filled partner where the release has one, else its own paths filled.
                        val star = when {
                            fill >= 1f -> "star"
                            fill > 0f -> "starHalf"
                            else -> "starOff"
                        }
                        roleIcon(star, filled = fill > 0f, fillOpen = fill > 0f)?.let {
                            Image(it, contentDescription = null, colorFilter = ColorFilter.tint(if (fill > 0f) stars.content else empty.content), modifier = Modifier.size(stars.iconSize))
                        }
                    }
                }
            }
        }
    }
}
