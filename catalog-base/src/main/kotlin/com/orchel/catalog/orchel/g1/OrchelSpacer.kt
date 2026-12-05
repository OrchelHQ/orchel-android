package com.orchel.catalog.orchel.g1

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

/** [com.orchel.catalog.orchel.OrchelPack]'s `Spacer` (part `space`): foundation `Spacer` of the recipe's step, hidden; `fill` is weighed by its Row or Column. */
internal object OrchelSpacer : SpacerContract() {
    @Composable
    override fun A2uiComponentScope.Draw(size: SpacerSize, modifier: Modifier) {
        val recipe = recipe("Spacer")
        val space = recipe.part(size.part)
        Spacer(modifier.semantics { hideFromAccessibility() }.size(space.width, space.height))
    }
}
