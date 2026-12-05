package com.orchel.catalog.orchel.g2

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import com.orchel.catalog.partSurface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.g2.ButtonGroupComponent
import com.orchel.catalog.g2.ButtonGroupModel
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `ButtonGroup` (parts `container`, `buttons`) on Compose
 * foundation: connected, a segmented track (`track`) whose Buttons share it in equal widths at the
 * `containerConnected` gap, drawn as segments by the Button (`buttonsConnected`, the selected one `selection`); spaced, they wrap at the `container` gap. A traversal group.
 */
internal object OrchelButtonGroup : ButtonGroupComponent() {

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    override fun Draw(model: ButtonGroupModel, modifier: Modifier) {
        val recipe = recipe("ButtonGroup")
        val group = modifier.semantics { isTraversalGroup = true }
        if (model.connected) {
            // A segmented control (design-foundations): one track in `surfaceVariant`, inset by its padding,
            // the segments sharing it in equal widths with no outlines; the selected one is raised (`selection`).
            // The track and its segments follow the group's size (core-components): `track<Size>`, `buttonsConnected<Size>`.
            val track = recipe.part("track", model.size.detail)
            Row(
                group
                    .heightIn(min = track.height)
                    .partSurface(track)
                    .padding(horizontal = track.paddingX, vertical = track.paddingY)
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(recipe.part("containerConnected").gap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(model.count) { model.child(it, Modifier.weight(1f).fillMaxHeight()) }
            }
        } else {
            val spacing = recipe.part("container").gap
            FlowRow(group, horizontalArrangement = Arrangement.spacedBy(spacing), verticalArrangement = Arrangement.spacedBy(spacing)) {
                repeat(model.count) { model.child(it, Modifier) }
            }
        }
    }
}
