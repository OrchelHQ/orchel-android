package com.orchel.catalog.material.g4

import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.min
import com.orchel.catalog.g4.PageIndicatorModel
import com.orchel.catalog.g4.PageIndicatorComponent
import com.orchel.catalog.g4.pageIndicatorInput
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `PageIndicator` (part `dots`): Material 3 has no page
 * indicator, so the dots are the recipe's `selected` and `unselected` (both 3:1 on the surface), as
 * one adjustable element at the part's minimum height whose dot slots are its minimum width while
 * they fit: tap a dot, adjust, or step by the next and previous page actions.
 */
internal object MaterialPageIndicator : PageIndicatorComponent() {
    @Composable
    override fun A2uiComponentScope.DrawPageIndicator(model: PageIndicatorModel, modifier: Modifier) {
        val selection = model.selection
        val base = recipe("PageIndicator").part("dots")
        BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val slot = min(base.minWidth, maxWidth / selection.count)
            Row(Modifier.height(base.minHeight).pageIndicatorInput(selection), verticalAlignment = Alignment.CenterVertically) {
                repeat(selection.count) { i ->
                    val current = i == selection.index
                    val dot = recipe("PageIndicator", states = setOf(if (current) "selected" else "unselected")).part("dots")
                    Box(Modifier.width(slot), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(dot.width, dot.height).background(dot.background, dot.shape))
                    }
                }
            }
        }
    }
}
