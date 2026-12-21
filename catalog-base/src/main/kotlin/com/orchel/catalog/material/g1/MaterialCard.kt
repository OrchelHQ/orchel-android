package com.orchel.catalog.material.g1

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.toSize
import com.orchel.catalog.g1.edgeBleedPadding
import com.orchel.catalog.g1.reachEdges
import com.orchel.catalog.g1.withCorners

import com.orchel.catalog.DrawnLooks
import com.orchel.catalog.PartLook
import com.orchel.catalog.ref
import com.orchel.catalog.paddingSources
import com.orchel.catalog.reportLooks
import androidx.compose.ui.unit.dp
import com.orchel.catalog.partSize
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
 * card; catalog-range). A `tone` replaces the variant's container colour and its edge (a toned
 * `outlined` card draws and reports no outline; the elevated card's shadow stays) and gives the body
 * its content colour. With an `action` it is Material's clickable card: one button with Material's
 * ripple, named by its body. Otherwise read as one group.
 */
internal object MaterialCard : CardContract() {
    @Composable
    override fun A2uiComponentScope.Draw(childId: String, variant: CardVariant, accessibility: A2uiBasicCatalogV1.AccessibilityAttributes?, look: CardLook, modifier: Modifier) {
        val scope = this
        val inner = recipe("Card", variant.wire).part("container", look.padding.detail)
        val onClick = look.onClick
        val tone = look.tone
        // catalog-reach: the corners the radius rounds, the tone's gradient, and the reach to the window's edges.
        val reach = look.reach
        val edges = reach.edges
        val gradient = if (tone != null) reach.gradient else null
        val shape = when (variant) { CardVariant.Outlined -> CardDefaults.outlinedShape; CardVariant.Elevated -> CardDefaults.elevatedShape; CardVariant.Filled -> CardDefaults.shape }.withCorners(reach.corners)
        // Material's card takes one colour; a gradient is drawn under the body across the whole card, whose size it reads here.
        var cardSize by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(androidx.compose.ui.geometry.Size.Zero) }
        val reached = (if (edges != null) modifier.reachEdges(edges) else modifier)
            .then(if (gradient != null) Modifier.onSizeChanged { cardSize = it.toSize() } else Modifier)
        val looked = Modifier.reportLooks {
            val density = androidx.compose.ui.platform.LocalDensity.current
            val cardShape = when (variant) { CardVariant.Outlined -> CardDefaults.outlinedShape; CardVariant.Elevated -> CardDefaults.elevatedShape; CardVariant.Filled -> CardDefaults.shape }
            val defaultFill = when (variant) { CardVariant.Outlined -> CardDefaults.outlinedCardColors(); CardVariant.Elevated -> CardDefaults.elevatedCardColors(); CardVariant.Filled -> CardDefaults.cardColors() }
            val outline = if (variant == CardVariant.Outlined && tone == null) CardDefaults.outlinedCardBorder() else null
            // Material draws the card from its own defaults: their public values, named by the Material role behind them.
            val role = when (variant) { CardVariant.Outlined -> "surface"; CardVariant.Elevated -> "surfaceContainerLow"; CardVariant.Filled -> "surfaceContainerHighest" }
            val corner = (cardShape as? androidx.compose.foundation.shape.CornerBasedShape)?.topStart?.toPx(androidx.compose.ui.geometry.Size(1f, 1f), density)?.let { with(density) { it.toDp() } }
            val edge = (outline?.brush as? androidx.compose.ui.graphics.SolidColor)?.value
            listOf(
                PartLook(
                    part = "container",
                    fill = tone?.fill ?: defaultFill.containerColor,
                    ink = tone?.content ?: defaultFill.contentColor,
                    radius = corner,
                    borderWidth = outline?.width,
                    borderColor = edge,
                    elevation = if (variant == CardVariant.Elevated) DrawnLooks.MATERIAL_LEVEL1 else null,
                    padding = listOf(inner.paddingY, inner.paddingX, inner.paddingY, inner.paddingX),
                    source = buildMap {
                        put("fill", if (tone != null) "tones.${tone.name}.${if (gradient != null) "fill+fillEnd" else "fill"}" else "platform.material.$role")
                        put("ink", if (tone != null) "tones.${tone.name}.content" else "platform.material.onSurface")
                        if (corner != null) put("radius", "platform.material.cornerMedium")
                        if (outline != null) { put("border.width", "platform.material.outlinedCardBorder"); put("border.colour", "platform.material.outlineVariant") }
                        if (variant == CardVariant.Elevated) put("shadow", "platform.material.elevationLevel1")
                        putAll(inner.paddingSources())
                    },
                ),
            )
        }
        val container = if (onClick == null) {
            reached.partSize(inner).then(looked).a2uiAccessibility(accessibility, clickable = false).semantics { isTraversalGroup = true }
        } else {
            reached.partSize(inner).then(looked).a2uiAccessibility(accessibility, clickable = true).semantics { role = Role.Button }
        }
        val gradientUnder = if (gradient != null) Modifier.drawBehind { drawRect(gradient, size = cardSize) } else Modifier
        val bled = if (edges != null) Modifier.edgeBleedPadding(edges) else Modifier
        val body: @Composable ColumnScope.() -> Unit = { Box(gradientUnder.then(bled).padding(horizontal = inner.paddingX, vertical = inner.paddingY)) { scope.Child(childId) } }
        when (variant) {
            CardVariant.Outlined -> {
                if (tone != null) {
                    // A tone replaces the outline too: Material's outlined card in its colours and elevation, with no border.
                    val colors = CardDefaults.outlinedCardColors(containerColor = tone.fill, contentColor = tone.content)
                    val elevation = CardDefaults.outlinedCardElevation()
                    if (onClick != null) Card(onClick, container, shape = shape, colors = colors, elevation = elevation, border = null, content = body) else Card(container, shape = shape, colors = colors, elevation = elevation, border = null, content = body)
                } else {
                    val colors = CardDefaults.outlinedCardColors()
                    if (onClick != null) OutlinedCard(onClick, container, shape = shape, colors = colors, content = body) else OutlinedCard(container, shape = shape, colors = colors, content = body)
                }
            }
            CardVariant.Elevated -> {
                val colors = if (tone != null) CardDefaults.elevatedCardColors(containerColor = tone.fill, contentColor = tone.content) else CardDefaults.elevatedCardColors()
                if (onClick != null) ElevatedCard(onClick, container, shape = shape, colors = colors, content = body) else ElevatedCard(container, shape = shape, colors = colors, content = body)
            }
            CardVariant.Filled -> {
                val colors = if (tone != null) CardDefaults.cardColors(containerColor = tone.fill, contentColor = tone.content) else CardDefaults.cardColors()
                if (onClick != null) Card(onClick, container, shape = shape, colors = colors, content = body) else Card(container, shape = shape, colors = colors, content = body)
            }
        }
    }
}
