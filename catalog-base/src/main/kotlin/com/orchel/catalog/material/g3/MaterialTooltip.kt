package com.orchel.catalog.material.g3

import com.orchel.catalog.style.LookTooltip
import com.orchel.catalog.style.lookObject
import com.orchel.catalog.material.materialTextLook
import com.orchel.catalog.material.materialPanelLook
import com.orchel.catalog.ref
import com.orchel.catalog.with
import com.orchel.catalog.PartLook
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.glyphLook
import com.orchel.catalog.textLook
import com.orchel.catalog.reportLooks
import com.orchel.catalog.overlay.overlayPanel
import com.orchel.catalog.overlay.OpensWhenDrawnOpen
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.orchel.catalog.g3.G3Child
import com.orchel.catalog.g3.G3Properties
import com.orchel.catalog.g3.TipTimer
import com.orchel.catalog.g3.TooltipAnchor
import com.orchel.catalog.overlay.Overlay
import com.orchel.catalog.overlay.OverlayKind
import com.orchel.catalog.overlay.rememberOverlayTrigger
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `Tooltip` (parts `anchor`, `tip`): the anchor in a
 * long-press target of the recipe's size ([TooltipAnchor]); a long press shows a plain tooltip drawn as Material's is (a
 * `Surface` in the recipe's shape, `bodySmall` text, the inverse of the surface's colours) above the anchor through the overlay host's non-focusable tooltip layer, rather than
 * `TooltipBox`, whose text Material's own sample notes is not announced (b/496338253). Its text is
 * also the anchor's description.
 */
internal object MaterialTooltip : A2uiComponent {
    override val name = "Tooltip"
    override val description = "A short tip on its anchor, shown on long press."
    override val properties = G3Properties.tooltip

    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val anchorId = properties.get(G3Properties.anchor) ?: return
        // census-batch-6: a looked Tooltip draws its bubble by its look under every drawer set; where and when it shows stay the platform's.
        properties.lookObject()?.let { return LookTooltip(properties, anchorId, it, modifier) }
        val tip = properties.bind(G3Properties.tipText).orEmpty()
        val recipe = recipe("Tooltip", null, setOf("open"))
        val anchor = recipe.part("anchor")
        var open by remember { mutableStateOf(false) }
        OpensWhenDrawnOpen { open = true }
        val trigger = rememberOverlayTrigger()
        TooltipAnchor(tip, trigger, anchor.minWidth, anchor.minHeight, onShow = { open = true }, modifier = modifier) { G3Child(anchorId) }
        TipTimer(open) { open = false }

        Overlay(open, onDismiss = { open = false }, kind = OverlayKind.TOOLTIP, trigger = trigger) {
            val bubble = recipe.part("tip")
            val outer = recipe.part("tipOuter")
            Surface(
                Modifier.padding(horizontal = outer.paddingX, vertical = outer.paddingY).widthIn(max = bubble.width).overlayPanel().reportLooks {
                    listOf(bubble.surfaceLook("tip", inset = true, shadowed = false).with(bubble.materialTextLook("tip", MaterialTheme.typography.bodySmall, "platform.material.bodySmall")))
                },
                shape = bubble.shape,
                color = bubble.background,
                contentColor = bubble.content,
            ) {
                // Material's bodySmall, which the pack's type scale doesn't hold; the Material pack declares it fixed.
                Text(tip, Modifier.padding(horizontal = bubble.paddingX, vertical = bubble.paddingY), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
