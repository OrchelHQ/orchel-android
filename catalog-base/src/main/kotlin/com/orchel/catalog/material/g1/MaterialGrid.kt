package com.orchel.catalog.material.g1

import androidx.a2ui.compose.runtime.A2uiComponentReference
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.orchel.Child
import com.orchel.catalog.g1.GridContract
import com.orchel.catalog.g1.GridSpacing
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `Grid` (parts `container`, `children`): rows of equal cells
 * built eagerly from Compose's `Column` and `Row` (Material has no grid; a lazy grid could not sit
 * in the scrolling surface), filled row by row, read in that order.
 */
internal object MaterialGrid : GridContract() {
    @Composable
    override fun A2uiComponentScope.Draw(children: List<A2uiComponentReference>, columns: Int, spacing: GridSpacing, modifier: Modifier) {
        val recipe = recipe("Grid")
        val gap = recipe.part(spacing.part).gap
        val scope = this
        Column(modifier.fillMaxWidth().semantics { isTraversalGroup = true }, verticalArrangement = Arrangement.spacedBy(gap)) {
            for (row in children.chunked(columns)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    for (reference in row) key(reference.id, reference.baseDataPath) {
                        // A cell's child fills its width, so a row of cards lines up whatever they hold.
                        Box(Modifier.weight(1f), propagateMinConstraints = true) { com.orchel.catalog.g1.NoGutter { scope.Child(reference) } }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
