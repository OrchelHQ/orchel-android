package com.orchel.catalog.orchel.g1

import com.orchel.catalog.g1.LocalGutter
import com.orchel.catalog.g1.bleed
import com.orchel.catalog.g1.dividerStart
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiProperty
import androidx.compose.ui.Alignment
import com.orchel.catalog.g1.DividerLabel
import com.orchel.catalog.g1.DividerInset
import com.orchel.catalog.g1.DividerLabel.Provide
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.catalog.A2uiBasicCatalogV1
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.g1.g1Tag
import com.orchel.catalog.g1.verticalDividerHeight
import com.orchel.catalog.recipe
import com.orchel.catalog.reportLooks
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.unstyled.g1.UnstyledHorizontalSeparator
import com.orchel.catalog.unstyled.g1.UnstyledVerticalSeparator

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Divider` (part `line`): Compose Unstyled's separators in the
 * recipe's colour and thickness with the line's room above and below (`paddingY`), hidden from
 * accessibility; a vertical one (`lineVertical`) fills a row of bounded height and, in a row that
 * wraps, its line's height; in a row whose children share its width or stretch and whose height is
 * open, it is the recipe's `minHeight` ([verticalDividerHeight], the rule both drawer sets share:
 * the separator is a canvas, 0 high unless its height is fixed, so a minimum reserved round it drew
 * nothing). With a `label` (core-components) the label sits in the
 * middle of the rule in `lineLabel`'s style, its `gap` either side, on the gutter, with the line's room above and
 * below, and is read.
 */
internal object OrchelDivider : A2uiBasicCatalogV1.Divider {
    override val properties: List<A2uiProperty<*>> get() = DividerInset.properties(super.properties)

    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) = Provide(this@OrchelDivider, properties, modifier)

    @Composable
    override fun A2uiComponentScope.TypedContent(axis: A2uiBasicCatalogV1.Divider.Axis, accessibility: A2uiBasicCatalogV1.AccessibilityAttributes?, modifier: Modifier) {
        val recipe = recipe("Divider")
        val tagged = modifier.testTag(g1Tag("Divider")).reportLooks {
            val part = when {
                axis == A2uiBasicCatalogV1.Divider.Axis.Vertical -> "lineVertical"
                DividerInset.Local.current == DividerInset.None || DividerLabel.Local.current != null -> "line"
                else -> null
            }
            val style = if (part != null) recipe.part(part) else recipe.part("line", DividerInset.Local.current.detail)
            listOf(style.surfaceLook("line", shadowed = false))
        }
        val line = tagged.semantics { hideFromAccessibility() }
        val label = DividerLabel.Local.current
        when {
            axis == A2uiBasicCatalogV1.Divider.Axis.Vertical -> {
                val style = recipe.part("lineVertical")
                UnstyledVerticalSeparator(style.background, line.verticalDividerHeight(style.minHeight), thickness = style.width)
            }
            label != null -> {
                val style = recipe.part("line")
                val text = recipe.part("lineLabel")
                // A labelled rule sits on the gutter, like the form it divides, with the line's room above and below as an
                // unlabelled rule has (and iOS's); the label is read, the rules are not.
                Row(tagged.fillMaxWidth().padding(vertical = style.paddingY), horizontalArrangement = Arrangement.spacedBy(text.gap), verticalAlignment = Alignment.CenterVertically) {
                    UnstyledHorizontalSeparator(style.background, Modifier.weight(1f).semantics { hideFromAccessibility() }, thickness = style.height)
                    BasicText(label, style = text.text, maxLines = 1)
                    UnstyledHorizontalSeparator(style.background, Modifier.weight(1f).semantics { hideFromAccessibility() }, thickness = style.height)
                }
            }
            else -> {
                // `inset` (catalog-range): the rule stops at the page margin, the `line` part's inset detail's `paddingX`;
                // the detail is the whole rule's part, so a pack's inset rule may differ in colour, weight and room too (renderer-parity).
                val inset = DividerInset.Local.current
                val style = if (inset == DividerInset.None) recipe.part("line") else recipe.part("line", inset.detail)
                // A horizontal divider bleeds (design-foundations): full width between sections, from the rows' text keyline between rows.
                val bleed = LocalGutter.current
                val start = dividerStart()
                val margin = if (inset == DividerInset.None) 0.dp else style.paddingX // layout: no inset
                val end = if (inset == DividerInset.Both) margin else 0.dp // layout: an inset at the start only
                UnstyledHorizontalSeparator(style.background, line.bleed(bleed).padding(vertical = style.paddingY).padding(start = maxOf(start, margin), end = end), thickness = style.height)
            }
        }
    }
}
