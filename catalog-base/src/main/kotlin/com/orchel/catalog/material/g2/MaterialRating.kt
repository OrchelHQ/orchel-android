package com.orchel.catalog.material.g2

import com.orchel.catalog.icons.roleIcon
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.orchel.catalog.g2.RatingComponent
import com.orchel.catalog.g2.RatingModel
import com.orchel.catalog.g2.ratingValue
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `Rating` (parts `label`, `stars`): Material 3 has no rating,
 * so its `Icon`s draw the stars (filled, half or outlined), each a target that rates that many stars;
 * ten wrap when they do not fit. The stars are one adjustable element ("3 of 5"): `setProgress`,
 * increment and decrement, arrow keys. Read-only takes no input.
 */
internal object MaterialRating : RatingComponent() {

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    override fun Draw(model: RatingModel, modifier: Modifier) {
        val recipe = recipe("Rating", states = setOfNotNull("readOnly".takeIf { model.readOnly }))
        val label = recipe.part("label")
        val stars = recipe.part("stars")
        val empty = recipe.part("starsEmpty")
        Column(modifier, verticalArrangement = Arrangement.spacedBy(label.gap)) {
            model.label?.let { Text(it, style = label.type, modifier = Modifier.clearAndSetSemantics {}) }
            FlowRow(Modifier.focusable(enabled = !model.readOnly).ratingValue(model)) {
                repeat(model.max) { index ->
                    val fill = model.fill(index)
                    val name = when {
                        fill >= 1f -> "star"
                        fill > 0f -> "starHalf"
                        else -> "starOff"
                    }
                    Box(
                        Modifier
                            .size(stars.minWidth, stars.minHeight)
                            .then(if (model.readOnly) Modifier else Modifier.pointerInput(model) { detectTapGestures { model.rate(index + 1) } }),
                        contentAlignment = Alignment.Center,
                    ) {
                        roleIcon(name, filled = fill > 0f, fillOpen = fill > 0f)?.let {
                            Icon(it, contentDescription = null, tint = if (fill > 0f) stars.content else empty.content, modifier = Modifier.size(stars.iconSize))
                        }
                    }
                }
            }
        }
    }
}
