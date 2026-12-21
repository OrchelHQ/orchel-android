package com.orchel.catalog.material.g1

import androidx.compose.ui.unit.isSpecified
import com.orchel.catalog.g1.ownSize
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import com.orchel.catalog.g1.SkeletonContract
import com.orchel.catalog.g1.SkeletonShape
import com.orchel.catalog.g1.skeletonFill
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `Skeleton` (part `placeholder`): Material has none, so foundation
 * shapes in the recipe's fill with its `overlay` as a sweep (static when motion is reduced): lines
 * the height of the recipe's type (the last at 60%, rounded by a quarter of it, which the pack
 * declares fixed), a rounded rectangle or a circle. Hidden from accessibility.
 */
internal object MaterialSkeleton : SkeletonContract() {
    @Composable
    override fun A2uiComponentScope.Draw(shape: SkeletonShape, lines: Int, modifier: Modifier) {
        val recipe = recipe("Skeleton", states = setOf("busy"))
        val hidden = modifier.clearAndSetSemantics { hideFromAccessibility() }
        // A shape the pack sizes keeps its size in a stretching Row or Column (renderer-parity).
        when (shape) {
            SkeletonShape.Text -> {
                val style = recipe.part("placeholderText")
                val lineHeight = with(LocalDensity.current) { style.type.lineHeight.toDp() }
                val textShape = RoundedCornerShape(lineHeight / 4)
                Column(hidden.ownSize(width = style.width.isSpecified, height = false).width(style.width), verticalArrangement = Arrangement.spacedBy(lineHeight / 3)) {
                    for (line in 0 until lines) {
                        val width = if (line == lines - 1 && lines > 1) 0.6f else 1f
                        Box(Modifier.fillMaxWidth(width).height(lineHeight * 0.66f).skeletonFill(style.background, style.overlay, textShape))
                    }
                }
            }
            SkeletonShape.Rect -> {
                val style = recipe.part("placeholderRect")
                Box(hidden.ownSize(style.width.isSpecified, style.height.isSpecified).size(style.width, style.height).skeletonFill(style.background, style.overlay, style.shape))
            }
            SkeletonShape.Circle -> {
                val style = recipe.part("placeholderCircle")
                Box(hidden.ownSize(style.width.isSpecified, style.height.isSpecified).size(style.width, style.height).skeletonFill(style.background, style.overlay, style.shape))
            }
        }
    }
}
