package com.orchel.catalog.material.g1

import com.orchel.catalog.g1.LocalGutter
import com.orchel.catalog.g1.bleed
import com.orchel.catalog.g1.dividerStart
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiProperty
import androidx.compose.ui.Alignment
import com.orchel.catalog.g1.DividerLabel
import com.orchel.catalog.g1.DividerInset
import com.orchel.catalog.g1.DividerLabel.Provide
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.catalog.A2uiBasicCatalogV1
import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.g1.g1Tag
import com.orchel.catalog.g1.verticalDividerHeight
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `Divider` (part `line`): Material's `HorizontalDivider` or
 * `VerticalDivider` in Material's divider colour (`outlineVariant`, the pack's `border.divider`: a
 * decorative hairline, as Material 3 draws it), hidden from accessibility. A vertical divider fills a row of bounded height, and in a
 * row that wraps (no child weighted) its line's height. In a row whose children share its width (a
 * `weight`, a filling spacer, a stretched justify) and whose height is open, it is the recipe's
 * `minHeight`: that row cannot give a child its height without intrinsics ([verticalDividerHeight],
 * the rule both drawer sets share).
 * With a `label` (core-components), two `HorizontalDivider`s either side of a Material `Text` in
 * `lineLabel`'s style, on the gutter.
 */
internal object MaterialDivider : A2uiBasicCatalogV1.Divider {
    override val properties: List<A2uiProperty<*>> get() = DividerInset.properties(super.properties)

    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) = Provide(this@MaterialDivider, properties, modifier)

    @Composable
    override fun A2uiComponentScope.TypedContent(axis: A2uiBasicCatalogV1.Divider.Axis, accessibility: A2uiBasicCatalogV1.AccessibilityAttributes?, modifier: Modifier) {
        val line = modifier.testTag(g1Tag("Divider")).semantics { hideFromAccessibility() }
        val label = DividerLabel.Local.current
        when {
            axis == A2uiBasicCatalogV1.Divider.Axis.Vertical -> VerticalDivider(line.verticalDividerHeight(recipe("Divider").part("lineVertical").minHeight), color = DividerDefaults.color)
            label != null -> {
                val text = recipe("Divider").part("lineLabel")
                Row(modifier.testTag(g1Tag("Divider")).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(text.gap), verticalAlignment = Alignment.CenterVertically) {
                    HorizontalDivider(Modifier.weight(1f).semantics { hideFromAccessibility() }, color = DividerDefaults.color)
                    Text(label, style = text.text, maxLines = 1)
                    HorizontalDivider(Modifier.weight(1f).semantics { hideFromAccessibility() }, color = DividerDefaults.color)
                }
            }
            // A horizontal divider bleeds (design-foundations): full width between sections, from the rows' text keyline between rows.
            else -> {
                // `inset` (catalog-range): the rule stops at the page margin, the `line` part's inset detail's `paddingX`.
                val inset = DividerInset.Local.current
                val margin = if (inset == DividerInset.None) 0.dp else recipe("Divider").part("line", inset.detail).paddingX // layout: no inset
                val end = if (inset == DividerInset.Both) margin else 0.dp // layout: an inset at the start only
                HorizontalDivider(line.bleed(LocalGutter.current).padding(start = maxOf(dividerStart(), margin), end = end), color = DividerDefaults.color)
            }
        }
    }
}
