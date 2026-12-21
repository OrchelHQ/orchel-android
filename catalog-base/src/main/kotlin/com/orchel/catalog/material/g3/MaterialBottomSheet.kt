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
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import com.orchel.catalog.overlay.overlayPanel
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.g3.G3Child
import com.orchel.catalog.g3.G3Properties
import com.orchel.catalog.g3.TriggerChild
import com.orchel.catalog.g3.rememberOverlayOpening
import com.orchel.catalog.g3.rememberSheetState
import com.orchel.catalog.g3.sheetAsDialog
import com.orchel.catalog.g3.sheetDialogFrame
import com.orchel.catalog.g3.sheetFrame
import com.orchel.catalog.g3.sheetHandle
import com.orchel.catalog.overlay.Overlay
import com.orchel.catalog.overlay.OverlayKind
import com.orchel.catalog.overlay.rememberOverlayTrigger
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `BottomSheet` (parts `trigger`, `scrim`, `handle`, `title`,
 * `content`): opened by its trigger's action or from its two-way `open` (catalog-range; any close
 * writes false), drawn by the surface's overlay host (not Material's
 * `ModalBottomSheet` window, so focus moves in and back as for every overlay) as a Material `Surface`
 * in the sheet's expanded shape, with Material's drag handle in a target of the recipe's size,
 * at its `detent`'s height (see [com.orchel.catalog.g3.SheetState]): drag it down or tap it to dismiss,
 * or use its dismiss, expand and collapse actions. The pane is named by its title; back, Escape and a
 * tap on the scrim dismiss it, and focus returns to the trigger. At expanded width it draws as a
 * centred dialog over the same scrim (window-size), in Material's dialog shape, with no handle.
 */
internal object MaterialBottomSheet : A2uiComponent {
    override val name = "BottomSheet"
    override val description = "A modal sheet at the bottom edge, opened from its trigger."
    override val properties = G3Properties.bottomSheet

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val contentId = properties.get(G3Properties.content) ?: return
        val title = properties.bind(G3Properties.title)?.takeIf { it.isNotBlank() }
        val detent = properties.get(G3Properties.detent)
        val opening = rememberOverlayOpening(properties)
        val trigger = rememberOverlayTrigger()
        val triggerId = properties.get(G3Properties.overlayTrigger)
        TriggerChild(triggerId, trigger, onActivate = { opening.show() }, modifier = modifier)

        val dialog = sheetAsDialog()
        Overlay(opening.open, onDismiss = { opening.close() }, kind = if (dialog) OverlayKind.DIALOG else OverlayKind.SHEET, title = title, trigger = trigger) {
            val sheet = rememberSheetState(detent) { opening.close() }
            val recipe = recipe("BottomSheet", null, setOf("open", if (sheet.expanded) "expanded" else "collapsed"))
            val handle = recipe.part("handle")
            val titleStyle = recipe.part("title")
            val content = recipe.part("content")
            Surface(
                (if (dialog) Modifier.sheetDialogFrame(sheet) else Modifier.fillMaxWidth().sheetFrame(sheet)).overlayPanel().reportLooks {
                    // The anatomy has no `container`: the sheet is its `content`, on the recipe's `contentSheet` fill.
                    val pane = recipe.part("contentSheet")
                    listOf(materialPanelLook("content", pane, if (dialog) MaterialTheme.shapes.extraLarge else BottomSheetDefaults.ExpandedShape, padding = listOf(content.paddingY, content.paddingX, content.paddingY, content.paddingX), paddings = content.paddingSources()))
                },
                // As a dialog, Material's dialog shape (extra large); as a sheet, the sheet's expanded shape.
                shape = if (dialog) MaterialTheme.shapes.extraLarge else BottomSheetDefaults.ExpandedShape,
                color = recipe.part("contentSheet").background,
            ) {
                Column(
                    if (dialog) Modifier.padding(top = content.paddingY) else Modifier.navigationBarsPadding(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // A dialog has no handle: nothing drags it, and back, Escape and the scrim dismiss it.
                    if (!dialog) {
                        Box(
                            Modifier
                                .sizeIn(minWidth = handle.minWidth, minHeight = handle.minHeight)
                                .sheetHandle(sheet)
                                .clickable(role = Role.Button) { sheet.dismiss() },
                            contentAlignment = Alignment.Center,
                        ) {
                            // Material's own handle: its pill in onSurfaceVariant, full corners.
                            BottomSheetDefaults.DragHandle(
                                // The look before the cleared semantics, which would wipe it.
                                Modifier.reportLooks {
                                    listOf(PartLook("handle", fill = MaterialTheme.colorScheme.onSurfaceVariant, radius = com.orchel.catalog.DrawnLooks.MATERIAL_CORNER_FULL, source = mapOf("fill" to "platform.material.onSurfaceVariant", "radius" to "platform.material.cornerFull")))
                                }.clearAndSetSemantics { },
                            )
                        }
                    }
                    if (title != null) {
                        Text(title, Modifier.fillMaxWidth().reportLooks { listOf(titleStyle.textLook("title")) }.padding(horizontal = titleStyle.paddingX).semantics { heading() }, style = titleStyle.text)
                    }
                    Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = content.paddingX, vertical = content.paddingY)) {
                        G3Child(contentId)
                    }
                }
            }
        }
    }
}
