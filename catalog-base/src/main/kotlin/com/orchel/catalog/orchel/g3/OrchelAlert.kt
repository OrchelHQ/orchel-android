package com.orchel.catalog.orchel.g3

import androidx.compose.foundation.layout.Arrangement
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.reportLooks
import com.orchel.catalog.overlay.overlayPanel
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.g3.AlertComponent
import com.orchel.catalog.g3.AlertModel
import com.orchel.catalog.g3.answerFocus
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Alert` (parts `trigger`, `scrim`, `container`, `title`,
 * `text`, `actions`): a centred panel over the window's scrim drawn by the overlay host, in the recipe's
 * `container` (fill, edge, elevation, corners and inset), kept from the window's edges and at most as
 * wide as a Modal's dialog (its `containerOuter` and `container` width); the title a heading, the text
 * under it, and the answers end-aligned as text buttons of the interaction size (`actions`), the
 * cancel one first in `actionsCancel` and a destructive one in `actionsDestructive`. On Compose foundation.
 */
internal object OrchelAlert : AlertComponent() {

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    override fun Draw(model: AlertModel) {
        val recipe = recipe("Alert", null, setOf("open"))
        val container = recipe.part("container")
        val title = recipe.part("title")
        val text = recipe.part("text")
        val actions = recipe.part("actions")
        val modal = recipe("Modal")
        val outer = modal.part("containerOuter")
        CompositionLocalProvider(LocalOrchelContentColor provides title.content) {
            Column(
                Modifier
                    .padding(horizontal = outer.paddingX, vertical = outer.paddingY)
                    .widthIn(max = modal.part("container").width)
                    .partPanel(container)
                    .overlayPanel()
                    .reportLooks { listOf(container.surfaceLook("container", inset = true)) }
                    .padding(horizontal = container.paddingX, vertical = container.paddingY),
            ) {
                OrchelText(model.title, title, Modifier.fillMaxWidth().semantics { heading() }.textLooks(title, "title"))
                if (model.text != null) OrchelText(model.text, text, Modifier.fillMaxWidth().padding(top = title.gap).textLooks(text, "text"))
                FlowRow(
                    Modifier.fillMaxWidth().padding(top = container.paddingY),
                    horizontalArrangement = Arrangement.spacedBy(actions.gap, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(actions.gap),
                ) {
                    for (answer in model.answers) {
                        val details = listOf(answer.detail).filter(String::isNotEmpty).toTypedArray()
                        OrchelTarget(recipe, "actions", onClick = answer.press, modifier = Modifier.answerFocus(answer).targetLooks(recipe.part("actions", *details), "actions"), details = details) {
                            BasicText(answer.label, style = recipe.part("actions", *details).text)
                        }
                    }
                }
            }
        }
    }
}
