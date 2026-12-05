package com.orchel.catalog.orchel.g4

import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.orchel.catalog.g4.ChartComponent
import com.orchel.catalog.g4.ChartModel
import com.orchel.catalog.g4.ChartView
import com.orchel.catalog.g4.chartStyleOf
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Chart` (parts `plot`, `axes`): the shared Canvas [ChartView]
 * in the recipe's series, slices (each 3:1 on the background in light and dark, and parted by the
 * background), axis, labels and sizes.
 */
internal object OrchelChart : ChartComponent() {
    @Composable
    override fun A2uiComponentScope.DrawChart(model: ChartModel, modifier: Modifier) {
        ChartView(model, chartStyleOf(recipe("Chart")), modifier)
    }
}
