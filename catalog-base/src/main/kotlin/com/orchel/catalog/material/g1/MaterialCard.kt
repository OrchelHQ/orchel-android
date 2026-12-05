package com.orchel.catalog.material.g1

import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.catalog.A2uiBasicCatalogV1
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.OutlinedCard
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.g1.CardContract
import com.orchel.catalog.g1.CardLook
import com.orchel.catalog.g1.CardVariant
import com.orchel.catalog.orchel.Child
import com.orchel.catalog.orchel.a2uiAccessibility
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `Card` (parts `container`, `body`): Material's `OutlinedCard`
 * (the default), `ElevatedCard` or `Card` (`filled`) in Material's colours, border and shape, the body
 * padded by the `padding`'s detail of the recipe (`containerPaddingDefault`, 16 dp as AndroidX's A2UI
 * card; catalog-range). A `tone` replaces the variant's container colour and gives the body its
 * content colour. With an `action` it is Material's clickable card: one button with Material's
 * ripple, named by its body. Otherwise read as one group.
 */
internal object MaterialCard : CardContract() {
    @Composable
    override fun A2uiComponentScope.Draw(childId: String, variant: CardVariant, accessibility: A2uiBasicCatalogV1.AccessibilityAttributes?, look: CardLook, modifier: Modifier) {
        val scope = this
        val inner = recipe("Card", variant.wire).part("container", look.padding.detail)
        val onClick = look.onClick
        val container = if (onClick == null) {
            modifier.a2uiAccessibility(accessibility, clickable = false).semantics { isTraversalGroup = true }
        } else {
            modifier.a2uiAccessibility(accessibility, clickable = true).semantics { role = Role.Button }
        }
        val tone = look.tone
        val body: @Composable ColumnScope.() -> Unit = { Box(Modifier.padding(horizontal = inner.paddingX, vertical = inner.paddingY)) { scope.Child(childId) } }
        when (variant) {
            CardVariant.Outlined -> {
                val colors = if (tone != null) CardDefaults.outlinedCardColors(containerColor = tone.fill, contentColor = tone.content) else CardDefaults.outlinedCardColors()
                if (onClick != null) OutlinedCard(onClick, container, colors = colors, content = body) else OutlinedCard(container, colors = colors, content = body)
            }
            CardVariant.Elevated -> {
                val colors = if (tone != null) CardDefaults.elevatedCardColors(containerColor = tone.fill, contentColor = tone.content) else CardDefaults.elevatedCardColors()
                if (onClick != null) ElevatedCard(onClick, container, colors = colors, content = body) else ElevatedCard(container, colors = colors, content = body)
            }
            CardVariant.Filled -> {
                val colors = if (tone != null) CardDefaults.cardColors(containerColor = tone.fill, contentColor = tone.content) else CardDefaults.cardColors()
                if (onClick != null) Card(onClick, container, colors = colors, content = body) else Card(container, colors = colors, content = body)
            }
        }
    }
}
