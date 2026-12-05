package com.orchel.catalog.material.g4

import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.orchel.catalog.g4.ChartComponent
import com.orchel.catalog.g4.ChartModel
import com.orchel.catalog.g4.ChartView
import com.orchel.catalog.g4.chartStyleOf
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `Chart` (parts `plot`, `axes`): Material 3 has no chart, so the
 * shared Canvas [ChartView] draws in the recipe's series, slices (each 3:1 on the background in light
 * and dark, and parted by the background), axis, labels and sizes.
 */
internal object MaterialChart : ChartComponent() {
    @Composable
    override fun A2uiComponentScope.DrawChart(model: ChartModel, modifier: Modifier) {
        ChartView(model, chartStyleOf(recipe("Chart")), modifier)
    }
}
