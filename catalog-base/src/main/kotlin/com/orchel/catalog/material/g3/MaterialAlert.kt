package com.orchel.catalog.material.g3

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.g3.AlertComponent
import com.orchel.catalog.g3.AlertModel
import com.orchel.catalog.g3.answerFocus
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `Alert` (parts `trigger`, `scrim`, `container`, `title`, `text`,
 * `actions`): Material's alert dialog as `AlertDialog` lays it out (title, text, then the answers as
 * `TextButton`s along the end, the dismissing one before the confirming), drawn by the surface's overlay
 * host rather than in `AlertDialog`'s own window, so focus moves in and back as for every overlay. A
 * Material `Surface` in `AlertDialogDefaults.shape` and the recipe's `container` fill, inset and sized
 * as Material's dialogs (the Modal recipe's dialog `container`: Material's fixed 24 dp inset, 280 to
 * 560 dp wide); an answer's colour is `actions`, `actionsCancel` or `actionsDestructive` (the error
 * colour), each a 48 dp target.
 */
internal object MaterialAlert : AlertComponent() {

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    override fun Draw(model: AlertModel) {
        val recipe = recipe("Alert", null, setOf("open"))
        val container = recipe.part("container")
        val title = recipe.part("title")
        val text = recipe.part("text")
        val actions = recipe.part("actions")
        val modal = recipe("Modal")
        val dialog = modal.part("container")
        val outer = modal.part("containerOuter")
        Surface(
            Modifier.padding(horizontal = outer.paddingX, vertical = outer.paddingY).widthIn(min = dialog.minWidth, max = dialog.width),
            shape = AlertDialogDefaults.shape,
            color = container.background,
        ) {
            Column(Modifier.padding(horizontal = dialog.paddingX, vertical = dialog.paddingY)) {
                Text(model.title, Modifier.fillMaxWidth().semantics { heading() }, style = title.text)
                if (model.text != null) Text(model.text, Modifier.fillMaxWidth().padding(top = title.gap), style = text.text)
                FlowRow(
                    Modifier.fillMaxWidth().padding(top = dialog.paddingY),
                    horizontalArrangement = Arrangement.spacedBy(actions.gap, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(actions.gap),
                ) {
                    for (answer in model.answers) {
                        val style = recipe.part("actions", answer.detail)
                        TextButton(
                            onClick = answer.press,
                            modifier = Modifier.heightIn(min = style.minHeight).answerFocus(answer),
                            colors = ButtonDefaults.textButtonColors(contentColor = style.content),
                        ) { Text(answer.label, style = style.type) }
                    }
                }
            }
        }
    }
}
