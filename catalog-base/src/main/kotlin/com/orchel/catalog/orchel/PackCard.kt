package com.orchel.catalog.orchel

import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.orchel.catalog.g1.SurfaceCorners
import com.orchel.catalog.g1.edgeBleedPadding
import com.orchel.catalog.g1.reachEdges
import com.orchel.catalog.g1.withCorners

import com.orchel.catalog.partSize
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.catalog.A2uiBasicCatalogV1
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.g1.CardContract
import com.orchel.catalog.g1.CardLook
import com.orchel.catalog.g1.CardVariant
import com.orchel.catalog.partSurface
import com.orchel.catalog.recipe
import com.orchel.catalog.ref
import com.orchel.catalog.reportLooks
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.unstyled.focusRing

/**
 * [OrchelPack]'s `Card` (parts `container`, `body`): a Box in the variant's recipe, its body padded
 * inside by the `padding`'s detail (`containerPaddingCompact`; catalog-range), read as one group; a
 * `container` with an elevation casts that shadow. A `tone` replaces the variant's fill and its edge
 * (no border is drawn or reported; the elevation's shadow stays) and gives the body its content colour. With an `action` the whole card is one button: the recipe's pressed
 * overlay and focus ring, its name merged from its body.
 */
internal object PackCard : CardContract() {
    @Composable
    override fun A2uiComponentScope.Draw(
        childId: String,
        variant: CardVariant,
        accessibility: A2uiBasicCatalogV1.AccessibilityAttributes?,
        look: CardLook,
        modifier: Modifier,
    ) {
        val recipe = recipe("Card", variant.wire)
        val container = recipe.part("container", look.padding.detail)
        // catalog-reach: the corners the radius rounds, the tone's gradient, and the reach to the window's edges.
        val reach = look.reach
        val shape = container.shape.withCorners(reach.corners)
        val edges = reach.edges
        val gradient = if (look.tone != null) reach.gradient else null
        val body = recipe.part("body")
        val onClick = look.onClick
        val interactions = remember { MutableInteractionSource() }
        val target = if (onClick == null) {
            Modifier.a2uiAccessibility(accessibility, clickable = false).semantics { isTraversalGroup = true }
        } else {
            val focused = recipe.with("focused").part("container", look.padding.detail)
            Modifier
                .focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing, shape = shape)
                .a2uiAccessibility(accessibility, clickable = true)
        }
        val press = if (onClick == null) Modifier else Modifier.clickable(interactionSource = interactions, indication = recipe.indication("container"), role = Role.Button, onClick = onClick)
        Box(
            modifier
                .then(if (edges != null) Modifier.reachEdges(edges) else Modifier)
                .partSize(container)
                .then(target)
                // A sheet rounded at the top casts its shadow upward (catalog-reach).
                .packShadow(container.elevation, shape, upward = reach.corners == SurfaceCorners.Top)
                .then(if (gradient != null) Modifier.clip(shape).background(gradient, shape) else Modifier)
                .partSurface(container, shape, fill = if (gradient != null) Color.Transparent else look.tone?.fill ?: container.background, edged = look.tone == null)
                .reportLooks {
                    val tone = look.tone
                    val ink = tone?.content ?: body.content
                    listOf(
                        container.surfaceLook(
                            "container",
                            fill = tone?.fill ?: container.background,
                            fillSource = if (tone != null) "tones.${tone.name}.${if (gradient != null) "fill+fillEnd" else "fill"}" else container.ref("background"),
                            ink = ink,
                            inkSource = if (tone != null) "tones.${tone.name}.content" else body.ref("content"),
                            inset = true,
                            edged = tone == null,
                        ),
                    )
                }
                .then(press)
                .then(if (edges != null) Modifier.edgeBleedPadding(edges) else Modifier)
                .padding(horizontal = container.paddingX, vertical = container.paddingY),
        ) {
            val content = look.tone?.content ?: body.content.takeOrElse { LocalOrchelContentColor.current }
            CompositionLocalProvider(LocalOrchelContentColor provides content) { Child(childId) }
        }
    }
}
