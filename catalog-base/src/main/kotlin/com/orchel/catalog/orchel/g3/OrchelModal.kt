package com.orchel.catalog.orchel.g3

import com.orchel.catalog.icons.iconRole
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.PartLook
import com.orchel.catalog.overlay.overlayPanel
import com.orchel.catalog.paddingSources
import com.orchel.catalog.ref
import com.orchel.catalog.reportLooks
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.with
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
 * [com.orchel.catalog.orchel.OrchelPack]'s `Modal` (parts `trigger`, `scrim`, `container`, `title`,
 * `content`, `close`): opened by its trigger's action or from its two-way `open` (catalog-range; any
 * close writes false), drawn by the surface's overlay host as a
 * centred dialog over the window's scrim or, with `presentation` `fullScreen`, as a full-screen
 * sheet; a bordered surface in the pack's recipe (no corners or border when full-screen) with the title as a heading and a close button of
 * the interaction size. The pane is named by its title; back, Escape, a tap on the scrim (dialog
 * only) and the close button dismiss it, and focus returns to the trigger. `presentation: side`
 * (catalog-range) is a sheet from the trailing edge over the scrim, as tall as the window and
 * `containerSide`'s width, rounded on its leading edge; at compact width it is drawn full-screen. On
 * Compose foundation.
 */
internal object OrchelModal : A2uiComponent {
    override val name = "Modal"
    override val description = "A dialog or full-screen sheet opened from its trigger."
    override val properties = G3Properties.modal

    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val contentId = properties.get(G3Properties.content) ?: return
        val presentation = properties.get(G3Properties.presentation)
        // `side` (catalog-range): a sheet from the trailing edge beside the content; at compact width it covers the screen.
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
            val recipe = recipe("Modal", null, setOf("open"))
            val panel = recipe.part("container")
            val outer = recipe.part("containerOuter")
            val titleStyle = recipe.part("title")
            val content = recipe.part("content")
            val sheet = recipe.part("containerSide")
            // The panel is the overlay's drawn box; under a ruler it reports its look.
            val marked = Modifier.overlayPanel().reportLooks {
                listOf(
                    when {
                        // A full-screen sheet is the window's fill: no corner, no shadow.
                        fullScreen -> panel.surfaceLook("container", shadowed = false, edged = false).let { PartLook("container", fill = it.fill, source = it.source - "radius") }
                        // Rounded on its leading edge by the side sheet's corner.
                        side -> panel.surfaceLook("container").with(PartLook("container", radius = sheet.radius, source = buildMap { sheet.ref("radius")?.let { put("radius", it) } }))
                        else -> panel.surfaceLook("container")
                    }.with(PartLook("container", padding = listOf(panel.paddingY, panel.paddingX, panel.paddingY, panel.paddingX), source = panel.paddingSources())),
                )
            }
            val container = when {
                fullScreen -> Modifier.fillMaxSize().background(panel.background).then(marked).safeDrawingPadding()
                side -> {
                    // Rounded on its leading edge only: it meets the window's trailing edge.
                    val shape = RoundedCornerShape(topStart = sheet.corner, bottomStart = sheet.corner, topEnd = ZeroCornerSize, bottomEnd = ZeroCornerSize)
                    Modifier.fillMaxHeight().widthIn(max = sheet.width).fillMaxWidth().partPanel(panel, shape).then(marked)
                }
                else -> Modifier.padding(horizontal = outer.paddingX, vertical = outer.paddingY).widthIn(max = panel.width).partPanel(panel).then(marked)
            }
            val close = Modifier.targetLooks(recipe.part("close"), "close", glyph = iconRole("close"))
            CompositionLocalProvider(LocalOrchelContentColor provides panel.content) {
                Column(container.padding(horizontal = panel.paddingX, vertical = panel.paddingY)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(titleStyle.gap)) {
                        if (fullScreen) OrchelIconButton(iconRole("close"), G3Strings.CLOSE, recipe, "close", { opening.close() }, close)
                        if (title != null) {
                            OrchelText(
                                title,
                                titleStyle,
                                Modifier.weight(1f).then(if (fullScreen) Modifier else Modifier.padding(start = titleStyle.paddingX)).semantics { heading() }.textLooks(titleStyle, "title"),
                            )
                        } else {
                            Box(Modifier.weight(1f))
                        }
                        if (!fullScreen) OrchelIconButton(iconRole("close"), G3Strings.CLOSE, recipe, "close", { opening.close() }, close)
                    }
                    Box(Modifier.weight(1f, fill = fullScreen || side).verticalScroll(rememberScrollState()).reportLooks { listOf(content.surfaceLook("content", inset = true)) }.padding(horizontal = content.paddingX, vertical = content.paddingY)) {
                        G3Child(contentId)
                    }
                }
            }
        }
    }
}
