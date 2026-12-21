package com.orchel.catalog.material.g3

import com.orchel.catalog.material.materialTextLook
import com.orchel.catalog.material.materialPanelLook
import com.orchel.catalog.ref
import com.orchel.catalog.with
import com.orchel.catalog.PartLook
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.glyphLook
import com.orchel.catalog.textLook
import com.orchel.catalog.reportLooks
import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.overlay.overlayPanel
import com.orchel.catalog.material.g3.menuIconSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.g3.ActionSheetComponent
import com.orchel.catalog.g3.ActionSheetModel
import com.orchel.catalog.g3.menuRowSemantics
import com.orchel.catalog.g3.swipeDownToDismiss
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `ActionSheet` (parts `trigger`, `scrim`, `container`, `title`,
 * `text`, `items`, `cancel`): Material has no action sheet; it is a modal bottom sheet as
 * `MaterialBottomSheet` draws one (the overlay host's sheet, not `ModalBottomSheet`'s own window), a
 * Material `Surface` in the sheet's expanded shape and the recipe's `container` fill, holding the title
 * and text and Material's `DropdownMenuItem`s (48 dp): an icon, the label, a check place when the item
 * has `selected`, in `items`, `itemsDestructive` or `itemsSelected`, dimmed by `itemsDisabled` and inert
 * when disabled, each said n of m; then the cancel row, a full-width `TextButton` in `cancel`. A swipe
 * down, back and the scrim close it as the cancel row does, raising nothing.
 */
internal object MaterialActionSheet : ActionSheetComponent() {

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun Draw(model: ActionSheetModel) {
        val recipe = recipe("ActionSheet", null, setOf("open"))
        val container = recipe.part("container")
        Surface(
            Modifier.fillMaxWidth().swipeDownToDismiss(model.cancel).overlayPanel().reportLooks {
                listOf(materialPanelLook("container", container, BottomSheetDefaults.ExpandedShape, padding = listOf(container.paddingY, container.paddingX, container.paddingY, container.paddingX)))
            },
            shape = BottomSheetDefaults.ExpandedShape,
            color = container.background,
        ) {
            Column(Modifier.navigationBarsPadding().padding(horizontal = container.paddingX, vertical = container.paddingY)) {
                if (model.title != null) {
                    val title = recipe.part("title")
                    Text(model.title, Modifier.fillMaxWidth().reportLooks { listOf(title.textLook("title")) }.padding(horizontal = title.paddingX, vertical = title.paddingY).semantics { heading() }, style = title.text)
                }
                if (model.text != null) {
                    val text = recipe.part("text")
                    Text(model.text, Modifier.fillMaxWidth().reportLooks { listOf(text.textLook("text")) }.padding(horizontal = text.paddingX).padding(bottom = recipe.part("title").paddingY), style = text.text)
                }
                Column(Modifier.fillMaxWidth().semantics { collectionInfo = CollectionInfo(rowCount = model.items.size, columnCount = 1) }) {
                    model.items.forEachIndexed { index, row ->
                        val style = recipe.part("items", *row.details)
                        val dimmed = style.content.copy(alpha = style.content.alpha * (style.opacity ?: 1f))
                        DropdownMenuItem(
                            text = { Text(row.label, style = style.type) },
                            onClick = row.press,
                            enabled = row.enabled,
                            modifier = Modifier.fillMaxWidth().heightIn(min = style.minHeight).semantics {
                                collectionItemInfo = CollectionItemInfo(index, 1, 0, 1)
                                menuRowSemantics(row)
                            }.reportLooks { listOf(style.textLook("items").with(style.glyphLook("items", row.icon))) },
                            leadingIcon = row.icon?.let { icon -> { CatalogIcon(icon, modifier = Modifier.size(menuIconSize(style.iconSize))) } },
                            // A check place only when the item has `selected`; the mark shows while it is on.
                            trailingIcon = row.selected?.let { on -> { CatalogIcon(iconRole("check"), modifier = Modifier.size(menuIconSize(style.iconSize)).alpha(if (on) 1f else 0f)) } },
                            colors = MenuDefaults.itemColors(
                                textColor = style.content, leadingIconColor = style.content, trailingIconColor = style.content,
                                disabledTextColor = dimmed, disabledLeadingIconColor = dimmed, disabledTrailingIconColor = dimmed,
                            ),
                            contentPadding = PaddingValues(horizontal = style.paddingX),
                        )
                    }
                }
                val cancel = recipe.part("cancel")
                TextButton(
                    onClick = model.cancel,
                    modifier = Modifier.fillMaxWidth().padding(top = container.paddingY).heightIn(min = cancel.minHeight).reportLooks { listOf(cancel.surfaceLook("cancel", fill = null, shadowed = false).with(cancel.textLook("cancel"))) },
                    shape = cancel.shape,
                    colors = ButtonDefaults.textButtonColors(contentColor = cancel.content),
                ) { Text(model.cancelLabel, style = cancel.type) }
            }
        }
    }
}
