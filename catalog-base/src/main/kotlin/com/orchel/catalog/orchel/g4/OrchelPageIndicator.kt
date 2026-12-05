package com.orchel.catalog.orchel.g4

import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.min
import com.orchel.catalog.g4.PageIndicatorComponent
import com.orchel.catalog.g4.PageIndicatorModel
import com.orchel.catalog.g4.pageIndicatorInput
import com.orchel.catalog.recipe
import com.orchel.catalog.unstyled.focusRing

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `PageIndicator` (part `dots`) on Compose foundation: one
 * adjustable element at the part's minimum height, the current page and the others as the recipe's
 * `selected` and `unselected` dots, dot slots at its minimum width while they fit; tap a dot, adjust,
 * arrow keys, or the next and previous page actions; "Page n of m"; a focus ring.
 */
internal object OrchelPageIndicator : PageIndicatorComponent() {
    @Composable
    override fun A2uiComponentScope.DrawPageIndicator(model: PageIndicatorModel, modifier: Modifier) {
        val selection = model.selection
        val base = recipe("PageIndicator").part("dots")
        val interactions = remember { MutableInteractionSource() }
        BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val slot = min(base.minWidth, maxWidth / selection.count)
            Row(
                Modifier
                    .focusRing(interactions, width = base.focusRingWidth, color = base.focusRing, shape = base.shape)
                    .height(base.minHeight)
                    .pageIndicatorInput(selection, interactions),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(selection.count) { i ->
                    val current = i == selection.index
                    val dot = recipe("PageIndicator", states = setOf(if (current) "selected" else "unselected")).part("dots")
                    Box(Modifier.width(slot), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier.size(dot.width, dot.height).background(dot.background, dot.shape)
                                .then(if (dot.hasBorder) Modifier.border(dot.borderWidth, dot.border, dot.shape) else Modifier),
                        )
                    }
                }
            }
        }
    }
}
