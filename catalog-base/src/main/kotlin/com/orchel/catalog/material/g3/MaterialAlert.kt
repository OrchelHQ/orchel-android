package com.orchel.catalog.material.g3

import com.orchel.catalog.paddingSources
import com.orchel.catalog.material.materialTextLook
import com.orchel.catalog.material.materialPanelLook
import com.orchel.catalog.ref
import com.orchel.catalog.with
import com.orchel.catalog.PartLook
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.glyphLook
import com.orchel.catalog.textLook
import com.orchel.catalog.reportLooks
import androidx.compose.foundation.layout.Arrangement
import com.orchel.catalog.overlay.overlayPanel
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
            Modifier.padding(horizontal = outer.paddingX, vertical = outer.paddingY).widthIn(min = dialog.minWidth, max = dialog.width).overlayPanel().reportLooks {
                // The Modal's dialog frame (its inset) round the Alert's own fill.
                listOf(materialPanelLook("container", container, AlertDialogDefaults.shape, padding = listOf(dialog.paddingY, dialog.paddingX, dialog.paddingY, dialog.paddingX), paddings = dialog.paddingSources()))
            },
            shape = AlertDialogDefaults.shape,
            color = container.background,
        ) {
            Column(Modifier.padding(horizontal = dialog.paddingX, vertical = dialog.paddingY)) {
                Text(model.title, Modifier.fillMaxWidth().semantics { heading() }.reportLooks { listOf(title.textLook("title")) }, style = title.text)
                if (model.text != null) Text(model.text, Modifier.fillMaxWidth().reportLooks { listOf(text.textLook("text")) }.padding(top = title.gap), style = text.text)
                FlowRow(
                    Modifier.fillMaxWidth().padding(top = dialog.paddingY),
                    horizontalArrangement = Arrangement.spacedBy(actions.gap, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(actions.gap),
                ) {
                    for (answer in model.answers) {
                        val style = recipe.part("actions", answer.detail)
                        TextButton(
                            onClick = answer.press,
                            // Material's text button: no fill, full corners, the recipe's ink and type.
                            modifier = Modifier.heightIn(min = style.minHeight).answerFocus(answer).reportLooks {
                                listOf(style.textLook("actions").with(PartLook("actions", radius = com.orchel.catalog.DrawnLooks.MATERIAL_CORNER_FULL, source = mapOf("radius" to "platform.material.cornerFull"))))
                            },
                            colors = ButtonDefaults.textButtonColors(contentColor = style.content),
                        ) { Text(answer.label, style = style.type) }
                    }
                }
            }
        }
    }
}
