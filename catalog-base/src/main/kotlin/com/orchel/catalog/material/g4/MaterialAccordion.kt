package com.orchel.catalog.material.g4

import com.orchel.catalog.icons.orBlank
import androidx.compose.ui.unit.dp
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import com.orchel.catalog.g4.AccordionComponent
import com.orchel.catalog.g4.AccordionModel
import com.orchel.catalog.style.lookOpacity
import com.orchel.catalog.g4.ChildById
import com.orchel.catalog.g4.accordionHeader
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `Accordion` (parts `headers`, `panels`): each header a Material
 * `ListItem` with a chevron, one node that is a heading and a button, expanded or collapsed; its
 * panel shown below while expanded; Material dividers between items.
 */
internal object MaterialAccordion : AccordionComponent() {
    @Composable
    override fun A2uiComponentScope.DrawAccordion(model: AccordionModel, modifier: Modifier) {
        // Bleeds like a Material list row (design-foundations): Material's ListItem keeps its own inset,
        // so the header gains what the gutter adds past it, and the panels sit on the title's keyline.
        com.orchel.catalog.g1.Bleeding(modifier) { bled ->
        val gutter = com.orchel.catalog.g1.LocalBled.current
        val align = (gutter - com.orchel.catalog.material.g1.MaterialListItem.MATERIAL_INSET).coerceAtLeast(0.dp) // layout: the gutter's arithmetic, no size of its own
        Column(bled.fillMaxWidth()) {
            model.items.forEachIndexed { i, item ->
                val open = i in model.expanded
                val toggle = { model.toggle(i) }
                val recipe = recipe("Accordion", states = setOf(if (open) "expanded" else "collapsed"))
                val header = recipe.part("headers")
                val panel = recipe.part("panels")
                val rule = recipe.part("panelsRule")
                ListItem(
                    headlineContent = { Text(item.title, style = header.type) },
                    trailingContent = { Icon(catalogIcon(iconRole(if (open) "expandLess" else "expandMore")).orBlank(), contentDescription = null) },
                    modifier = Modifier
                        .heightIn(min = header.minHeight)
                        .padding(horizontal = align)
                        .accordionHeader(open, toggle, model.enabled)
                        .clickable(enabled = model.enabled, role = Role.Button, onClick = toggle)
                        // census-batch-6 `enabled`: a disabled header at the pack's disabled opacity.
                        .then(if (model.enabled) Modifier else Modifier.lookOpacity(com.orchel.catalog.LocalOrchelTokens.current.opacity.disabled)),
                    colors = ListItemDefaults.colors(containerColor = header.background),
                )
                AnimatedVisibility(open) {
                    Box(Modifier.fillMaxWidth().padding(start = panel.paddingX + align, end = panel.paddingX + align, bottom = panel.paddingY)) { ChildById(item.panel) }
                }
                if (i < model.items.lastIndex) HorizontalDivider(thickness = rule.height, color = rule.background)
            }
        }
        }
    }
}
