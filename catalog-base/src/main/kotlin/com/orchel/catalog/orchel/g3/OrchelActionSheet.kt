package com.orchel.catalog.orchel.g3

import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.reportLooks
import com.orchel.catalog.overlay.overlayPanel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.g3.ActionSheetComponent
import com.orchel.catalog.g3.ActionSheetModel
import com.orchel.catalog.g3.menuRowSemantics
import com.orchel.catalog.g3.swipeDownToDismiss
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `ActionSheet` (parts `trigger`, `scrim`, `container`, `title`,
 * `text`, `items`, `cancel`): a panel rising from the bottom edge over the window's scrim, drawn by the
 * overlay host, its top corners rounded (`container`); the title and text, then each item a row of the
 * interaction size (`items`: icon, label and a check place when it has `selected`), a destructive one
 * in `itemsDestructive`, a selected one in `itemsSelected` and a disabled one dimmed by `itemsDisabled`,
 * each said n of m; then the cancel row (`cancel`). A swipe down, back and the scrim close it as the
 * cancel row does, raising nothing. On Compose foundation.
 */
internal object OrchelActionSheet : ActionSheetComponent() {

    @Composable
    override fun Draw(model: ActionSheetModel) {
        val recipe = recipe("ActionSheet", null, setOf("open"))
        val container = recipe.part("container")
        val shape = RoundedCornerShape(topStart = container.corner, topEnd = container.corner, bottomEnd = ZeroCornerSize, bottomStart = ZeroCornerSize)
        CompositionLocalProvider(LocalOrchelContentColor provides recipe.part("items").content) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .swipeDownToDismiss(model.cancel)
                    .partPanel(container, shape)
                    .overlayPanel()
                    .reportLooks { listOf(container.surfaceLook("container", inset = true)) }
                    .navigationBarsPadding()
                    .padding(horizontal = container.paddingX, vertical = container.paddingY),
            ) {
                if (model.title != null) {
                    val title = recipe.part("title")
                    OrchelText(model.title, title, Modifier.fillMaxWidth().padding(horizontal = title.paddingX, vertical = title.paddingY).semantics { heading() }.textLooks(title, "title"))
                }
                if (model.text != null) {
                    val text = recipe.part("text")
                    OrchelText(model.text, text, Modifier.fillMaxWidth().padding(horizontal = text.paddingX).padding(bottom = recipe.part("title").paddingY).textLooks(text, "text"))
                }
                Column(Modifier.fillMaxWidth().semantics { collectionInfo = CollectionInfo(rowCount = model.items.size, columnCount = 1) }) {
                    model.items.forEachIndexed { index, row ->
                        val style = recipe.part("items", *row.details)
                        OrchelTarget(
                            recipe,
                            "items",
                            onClick = row.press,
                            enabled = row.enabled,
                            details = row.details,
                            modifier = Modifier
                                .fillMaxWidth()
                                .alpha(if (row.enabled) 1f else style.opacity ?: 1f)
                                .semantics {
                                    collectionItemInfo = CollectionItemInfo(index, 1, 0, 1)
                                    menuRowSemantics(row)
                                }
                                .targetLooks(style, "items"),
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(style.gap)) {
                                row.icon?.let { OrchelIcon(it, style) }
                                BasicText(row.label, Modifier.weight(1f), style = style.text)
                                // A check place only when the item has `selected`; the mark shows while it is on.
                                if (row.selected != null) OrchelIcon(iconRole("check"), style, Modifier.alpha(if (row.selected) 1f else 0f))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(container.paddingY))
                val cancel = recipe.part("cancel")
                OrchelTarget(recipe, "cancel", onClick = model.cancel, modifier = Modifier.fillMaxWidth().targetLooks(cancel, "cancel")) {
                    BasicText(model.cancelLabel, Modifier.fillMaxWidth(), style = cancel.text.copy(textAlign = TextAlign.Center))
                }
            }
        }
    }
}
