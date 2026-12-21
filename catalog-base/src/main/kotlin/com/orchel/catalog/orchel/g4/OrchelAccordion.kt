package com.orchel.catalog.orchel.g4

import com.orchel.catalog.icons.iconRole
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.orchel.catalog.g1.LocalGutter
import androidx.compose.ui.graphics.takeOrElse
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.g4.AccordionComponent
import com.orchel.catalog.g4.AccordionModel
import com.orchel.catalog.style.lookOpacity
import com.orchel.catalog.g4.ChildById
import com.orchel.catalog.g4.accordionHeader
import com.orchel.catalog.recipe
import com.orchel.catalog.unstyled.UnstyledButton
import com.orchel.catalog.unstyled.focusRing

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Accordion` (parts `headers`, `panels`): each header an
 * `UnstyledButton` that is also a heading, expanded or collapsed, with its expand or collapse
 * action, its title (in the surroundings' colour unless the recipe says) and a chevron; the panel
 * shown below while expanded; rules between items.
 */
internal object OrchelAccordion : AccordionComponent() {
    @Composable
    override fun A2uiComponentScope.DrawAccordion(model: AccordionModel, modifier: Modifier) {
        // ListItem anatomy (design-foundations): the accordion sits on the gutter as rows do, its headers'
        // titles at the header's own inset; the panels sit on that keyline.
        // Inside a container (a Card, a sheet) the container's inset rules: no side inset of its own.
        val keyline = if (LocalGutter.current > 0.dp) recipe("Accordion").part("headers").paddingX else 0.dp // layout: inside a container its inset rules
        Column(modifier.fillMaxWidth()) {
            model.items.forEachIndexed { i, item ->
                val open = i in model.expanded
                val toggle = { model.toggle(i) }
                val recipe = recipe("Accordion", states = setOf(if (open) "expanded" else "collapsed"))
                val header = recipe.part("headers")
                val chevron = recipe.part("headersIcon")
                val panel = recipe.part("panels")
                val rule = recipe.part("panelsRule")
                val focused = recipe.with("focused").part("headers")
                val interactions = remember { MutableInteractionSource() }
                UnstyledButton(
                    onClick = toggle,
                    enabled = model.enabled,
                    contentPadding = PaddingValues(horizontal = keyline, vertical = header.paddingY),
                    modifier = Modifier
                        .fillMaxWidth()
                        .accordionHeader(open, toggle, model.enabled)
                        // census-batch-6 `enabled`: a disabled header at the pack's disabled opacity.
                        .then(if (model.enabled) Modifier else Modifier.lookOpacity(com.orchel.catalog.LocalOrchelTokens.current.opacity.disabled))
                        .focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing)
                        .heightIn(min = header.minHeight),
                    indication = recipe.indication("headers"),
                    interactionSource = interactions,
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(header.gap)) {
                        OrchelG4Text(item.title, header.type, header.content.takeOrElse { LocalOrchelContentColor.current }, Modifier.weight(1f))
                        OrchelG4Icon(iconRole(if (open) "expandLess" else "expandMore"), chevron.content, chevron.iconSize)
                    }
                }
                AnimatedVisibility(open) {
                    Box(Modifier.fillMaxWidth().padding(start = keyline, end = keyline, bottom = panel.paddingY)) { ChildById(item.panel) }
                }
                if (i < model.items.lastIndex) Box(Modifier.fillMaxWidth().height(rule.height).background(rule.background))
            }
        }
    }
}
