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
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.g3.G3Child
import com.orchel.catalog.g3.G3Properties
import com.orchel.catalog.g3.G3Strings
import com.orchel.catalog.g3.TriggerChild
import com.orchel.catalog.g3.rememberOverlayOpening
import com.orchel.catalog.currentWidthClass
import com.orchel.core.state.SizeClass
import com.orchel.catalog.overlay.Overlay
import com.orchel.catalog.overlay.OverlayKind
import com.orchel.catalog.overlay.rememberOverlayTrigger
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `Modal` (parts `trigger`, `scrim`, `container`, `title`,
 * `content`, `close`): opened by its trigger's action or from its two-way `open` (catalog-range; any
 * close writes false), drawn by the surface's overlay host (not
 * Material's own dialog window, so focus moves in and back as for every overlay). A dialog is a
 * Material `Surface` in the dialog shape, the title as a
 * heading beside an `IconButton` that closes it; `fullScreen` fills the window with the close button
 * and title along the top. Back, Escape, a tap on the scrim (dialog only) and the close button
 * dismiss it, and focus returns to the trigger. `presentation: side` (catalog-range) is Material's
 * modal side sheet: a Surface from the trailing edge over the scrim, `containerSide`'s width and
 * corners on its leading edge, the title and close button along the top; at compact width it is
 * drawn full-screen.
 */
internal object MaterialModal : A2uiComponent {
    override val name = "Modal"
    override val description = "A dialog or full-screen sheet opened from its trigger."
    override val properties = G3Properties.modal

    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val contentId = properties.get(G3Properties.content) ?: return
        val presentation = properties.get(G3Properties.presentation)
        // `side` (catalog-range): Material's modal side sheet beside the content; at compact width it covers the screen.
        val side = presentation == "side" && currentWidthClass() != SizeClass.COMPACT
        val fullScreen = presentation == "fullScreen" || (presentation == "side" && !side)
        val title = properties.bind(G3Properties.title)?.takeIf { it.isNotBlank() }
        val opening = rememberOverlayOpening(properties)
        val trigger = rememberOverlayTrigger()
        val triggerId = properties.get(G3Properties.overlayTrigger)
        TriggerChild(triggerId, trigger, onActivate = { opening.show() }, modifier = modifier)

        val kind = when {
            side -> OverlayKind.SIDE
            fullScreen -> OverlayKind.FULL_SCREEN
            else -> OverlayKind.DIALOG
        }
        Overlay(opening.open, onDismiss = { opening.close() }, kind = kind, title = title, trigger = trigger) {
            val close = { opening.close() }
            val recipe = recipe("Modal", null, setOf("open"))
            val container = recipe.part("container")
            if (side) {
                val sheet = recipe.part("containerSide")
                val titleStyle = recipe.part("titleFullScreen")
                val content = recipe.part("content")
                // Material's modal side sheet: the large shape on its leading corners only, as tall as the window.
                Surface(
                    Modifier.fillMaxHeight().widthIn(max = sheet.width).fillMaxWidth().overlayPanel().reportLooks {
                        listOf(container.surfaceLook("container", shadowed = false).with(PartLook("container", radius = sheet.radius.takeIf { it.value > 0f }, source = sheet.ref("radius")?.let { mapOf("radius" to it) }.orEmpty())))
                    },
                    shape = RoundedCornerShape(topStart = sheet.corner, bottomStart = sheet.corner, topEnd = ZeroCornerSize, bottomEnd = ZeroCornerSize),
                    color = container.background,
                ) {
                    Column(Modifier.padding(start = container.paddingX, end = recipe.part("containerClose").paddingX, top = container.paddingY, bottom = container.paddingY)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            if (title != null) Text(title, Modifier.weight(1f).semantics { heading() }.reportLooks { listOf(titleStyle.textLook("title")) }, style = titleStyle.text) else Box(Modifier.weight(1f))
                            CatalogIconButton(iconRole("close"), G3Strings.CLOSE, close, Modifier.reportLooks { listOf(container.glyphLook("close", iconRole("close"), ink = null)) })
                        }
                        Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).reportLooks { listOf(content.surfaceLook("content")) }.padding(end = content.paddingX, top = content.paddingY)) { G3Child(contentId) }
                    }
                }
            } else if (fullScreen) {
                val titleStyle = recipe.part("titleFullScreen")
                val content = recipe.part("contentFullScreen")
                Surface(Modifier.fillMaxSize().overlayPanel().reportLooks { listOf(container.surfaceLook("container", shadowed = false)) }, color = container.background) {
                    Column(Modifier.safeDrawingPadding()) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = titleStyle.paddingX, vertical = titleStyle.paddingY), verticalAlignment = Alignment.CenterVertically) {
                            CatalogIconButton(iconRole("close"), G3Strings.CLOSE, close, Modifier.reportLooks { listOf(container.glyphLook("close", iconRole("close"), ink = null)) })
                            if (title != null) Text(title, Modifier.weight(1f).semantics { heading() }.reportLooks { listOf(titleStyle.textLook("title")) }, style = titleStyle.text)
                        }
                        Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).reportLooks { listOf(content.surfaceLook("content", inset = true)) }.padding(horizontal = content.paddingX, vertical = content.paddingY)) { G3Child(contentId) }
                    }
                }
            } else {
                val outer = recipe.part("containerOuter")
                val corner = recipe.part("containerClose")
                val titleStyle = recipe.part("title")
                val content = recipe.part("content")
                Surface(
                    // Its inset is uneven (the close button takes the top and end corner), so, as on the `orchel` pack, the panel reports no padding.
                    Modifier.padding(horizontal = outer.paddingX, vertical = outer.paddingY).widthIn(min = container.minWidth, max = container.width).overlayPanel().reportLooks {
                        listOf(materialPanelLook("container", container, AlertDialogDefaults.shape))
                    },
                    shape = AlertDialogDefaults.shape,
                    color = container.background,
                ) {
                    // `paddingX` is the start and `paddingY` the bottom; the close button takes the top and end corner.
                    Column(Modifier.padding(start = container.paddingX, end = corner.paddingX, top = corner.paddingY, bottom = container.paddingY)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            if (title != null) {
                                Text(title, Modifier.weight(1f).semantics { heading() }.reportLooks { listOf(titleStyle.textLook("title")) }, style = titleStyle.text)
                            } else {
                                Box(Modifier.weight(1f))
                            }
                            CatalogIconButton(iconRole("close"), G3Strings.CLOSE, close, Modifier.reportLooks { listOf(container.glyphLook("close", iconRole("close"), ink = null)) })
                        }
                        Box(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).reportLooks { listOf(content.surfaceLook("content")) }.padding(end = content.paddingX, top = content.paddingY)) { G3Child(contentId) }
                    }
                }
            }
        }
    }
}
