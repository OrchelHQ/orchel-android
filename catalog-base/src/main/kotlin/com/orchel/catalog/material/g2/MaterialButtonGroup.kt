package com.orchel.catalog.material.g2

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.g2.ButtonGroupComponent
import com.orchel.catalog.g2.ButtonGroupModel
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `ButtonGroup` (parts `container`, `buttons`): its Buttons laid
 * out in a row the way Material's connected group draws them: equal widths at the recipe's
 * `containerConnected` gap, inner corners squared by the Button itself; spaced, they wrap. A
 * traversal group, so the buttons are read in order.
 *
 * Not Material's own `ButtonGroup`, which 1.5.0-beta02 has: its only overload moves what doesn't fit
 * into an overflow menu, each item supplying its own menu entry. Here a Button is any child of the
 * surface, with no menu form, and at 2x text it must stay on screen, so overflowing would hide
 * controls that this layout keeps reachable.
 */
internal object MaterialButtonGroup : ButtonGroupComponent() {

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    override fun Draw(model: ButtonGroupModel, modifier: Modifier) {
        val recipe = recipe("ButtonGroup")
        val group = modifier.semantics { isTraversalGroup = true }
        if (model.connected) {
            Row(group, horizontalArrangement = Arrangement.spacedBy(recipe.part("containerConnected").gap), verticalAlignment = Alignment.CenterVertically) {
                repeat(model.count) { model.child(it, Modifier.weight(1f)) }
            }
        } else {
            val spacing = recipe.part("container").gap
            FlowRow(group, horizontalArrangement = Arrangement.spacedBy(spacing), verticalArrangement = Arrangement.spacedBy(spacing)) {
                repeat(model.count) { model.child(it, Modifier) }
            }
        }
    }
}
