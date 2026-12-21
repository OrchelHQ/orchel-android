package com.orchel.catalog.orchel.g3

import com.orchel.catalog.overlay.overlayPanel
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.reportLooks
import com.orchel.catalog.overlay.OpensWhenDrawnOpen
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.g3.G3Child
import com.orchel.catalog.g3.G3Properties
import com.orchel.catalog.g3.TriggerChild
import com.orchel.catalog.overlay.Overlay
import com.orchel.catalog.overlay.OverlayKind
import com.orchel.catalog.overlay.rememberOverlayTrigger
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Popover` (parts `trigger`, `container`, `content`): opened
 * by its trigger's action, an anchored, bordered panel in the pack's recipe drawn by the overlay host
 * below the trigger (above when there is no room). The trigger announces expanded or collapsed;
 * back, Escape and a tap outside close it, and focus returns to the trigger. On Compose foundation.
 */
internal object OrchelPopover : A2uiComponent {
    override val name = "Popover"
    override val description = "An anchored panel opened from its trigger."
    override val properties = G3Properties.popover

    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val triggerId = properties.get(G3Properties.trigger) ?: return
        val contentId = properties.get(G3Properties.content) ?: return
        var open by rememberSaveable { mutableStateOf(false) }
        OpensWhenDrawnOpen { open = true }
        val trigger = rememberOverlayTrigger()
        TriggerChild(triggerId, trigger, onActivate = { open = true }, expanded = open, onCollapse = { open = false }, modifier = modifier)

        Overlay(open, onDismiss = { open = false }, kind = OverlayKind.ANCHORED, trigger = trigger) {
            val recipe = recipe("Popover", null, setOf("open"))
            val container = recipe.part("container")
            CompositionLocalProvider(LocalOrchelContentColor provides container.content) {
                Box(
                    Modifier
                        .padding(vertical = recipe.part("containerOuter").paddingY)
                        .widthIn(max = container.width)
                        .partPanel(container)
                        .overlayPanel()
                        .reportLooks { listOf(container.surfaceLook("container", inset = true)) }
                        .padding(horizontal = container.paddingX, vertical = container.paddingY),
                ) { G3Child(contentId) }
            }
        }
    }
}
