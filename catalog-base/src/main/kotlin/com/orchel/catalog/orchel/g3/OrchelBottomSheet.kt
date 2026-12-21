package com.orchel.catalog.orchel.g3

import androidx.a2ui.compose.runtime.A2uiComponentProperties
import com.orchel.catalog.with
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.reportLooks
import com.orchel.catalog.paddingSources
import com.orchel.catalog.overlay.overlayPanel
import com.orchel.catalog.PartLook
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.LocalOrchelContentColor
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
 * [com.orchel.catalog.orchel.OrchelPack]'s `BottomSheet` (parts `trigger`, `scrim`, `handle`, `title`,
 * `content`): opened by its trigger's action or from its two-way `open` (catalog-range; any close
 * writes false), drawn by the surface's overlay host at the bottom edge
 * over the window's scrim, at its `detent`'s height (see [com.orchel.catalog.g3.SheetState]). The
 * handle is a pill (`handlePill`) in a target of the interaction size: drag it down to dismiss, tap
 * it to dismiss, or use its dismiss, expand and collapse actions. The sheet (`contentSheet`) rounds
 * its top corners only. The pane is named by its title; back, Escape and a tap on the scrim dismiss
 * it, and focus returns to the trigger. On Compose foundation. At expanded width it draws as a centred
 * dialog over the same scrim (window-size), every corner rounded, with no handle.
 */
internal object OrchelBottomSheet : A2uiComponent {
    override val name = "BottomSheet"
    override val description = "A modal sheet at the bottom edge, opened from its trigger."
    override val properties = G3Properties.bottomSheet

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
            val pane = recipe.part("contentSheet")
            val pill = recipe.part("handlePill")
            val titleStyle = recipe.part("title")
            val content = recipe.part("content")
            val shape = if (dialog) {
                RoundedCornerShape(pane.corner)
            } else {
                RoundedCornerShape(topStart = pane.corner, topEnd = pane.corner, bottomEnd = ZeroCornerSize, bottomStart = ZeroCornerSize)
            }
            // The sheet is the overlay's drawn box; under a ruler it reports its look, as the anatomy's
            // `content` (the sheet and what it holds), with the content's inset.
            val marked = Modifier.overlayPanel().reportLooks {
                listOf(pane.surfaceLook("content").with(PartLook("content", padding = listOf(content.paddingY, content.paddingX, content.paddingY, content.paddingX), source = content.paddingSources())))
            }
            CompositionLocalProvider(LocalOrchelContentColor provides pane.content) {
                Column(
                    if (dialog) {
                        Modifier.sheetDialogFrame(sheet).partPanel(pane, shape).then(marked).padding(top = content.paddingY)
                    } else {
                        Modifier.fillMaxWidth().sheetFrame(sheet).partPanel(pane, shape).then(marked).navigationBarsPadding()
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // A dialog has no handle: nothing drags it, and back, Escape and the scrim dismiss it.
                    if (!dialog) {
                        OrchelTarget(recipe, "handle", onClick = { sheet.dismiss() }, modifier = Modifier.sheetHandle(sheet)) {
                            Box(Modifier.size(width = pill.width, height = pill.height).background(pill.background, pill.shape).reportLooks { listOf(pill.surfaceLook("handle")) })
                        }
                    }
                    if (title != null) {
                        OrchelText(title, titleStyle, Modifier.fillMaxWidth().padding(horizontal = titleStyle.paddingX).semantics { heading() }.textLooks(titleStyle, "title"))
                    }
                    Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = content.paddingX, vertical = content.paddingY)) {
                        G3Child(contentId)
                    }
                }
            }
        }
    }
}
