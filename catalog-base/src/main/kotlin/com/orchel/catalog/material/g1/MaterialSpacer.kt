package com.orchel.catalog.material.g1

import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.g1.SpacerContract
import com.orchel.catalog.g1.SpacerSize
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `Spacer` (part `space`): Compose's `Spacer` of the recipe's
 * step, hidden from accessibility; `fill` is weighed by the shared Row and Column.
 */
internal object MaterialSpacer : SpacerContract() {
    @Composable
    override fun A2uiComponentScope.Draw(size: SpacerSize, modifier: Modifier) {
        val recipe = recipe("Spacer")
        val space = recipe.part(size.part)
        Spacer(modifier.semantics { hideFromAccessibility() }.size(space.width, space.height))
    }
}
