package com.orchel.catalog.orchel.g4

import com.orchel.catalog.icons.iconRole
import androidx.compose.ui.unit.dp
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.g1.LocalBled
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import com.orchel.catalog.g4.BarAlign
import com.orchel.catalog.g4.BarSize
import com.orchel.catalog.g4.ChildRef
import com.orchel.catalog.g4.LeadingPart
import com.orchel.catalog.g4.TopAppBarComponent
import com.orchel.catalog.g4.TopAppBarModel
import com.orchel.catalog.orchel.packShadow
import com.orchel.catalog.recipe
import com.orchel.catalog.glyphLook
import com.orchel.catalog.reportLooks
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.textLook
import com.orchel.catalog.with
import androidx.compose.ui.unit.takeOrElse

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `TopAppBar` (parts `container`, `navigation`, `title`,
 * `subtitle`, `actions`) on Compose foundation: a bar in the recipe's fill (by default none, so it
 * takes its surface's colour), at least the recipe's height by `size` and growing with its text; the
 * back or close icon button raising `flow.back` or the menu one opening the Scaffold's drawer (or in
 * its place the leading part, t3-gaps), the
 * actions at the end, and the title (a heading, read first) beside the button when small (centred on
 * the bar when `align` is `center`) or under the row when medium or large, with the subtitle under it.
 *
 * The bar's content is on the gutter (brief 6, TopAppBar): the back button is the standard's round
 * button, the recipe's `navigation` (44, `surface.raised` with a hairline edge; core-components), its
 * edge on the gutter and the title `gap` after it. Its
 * touch frame stays the recipe's (`sys.size.target`, 48 on Android) and overhangs the circle by half
 * the difference on each side, into the gutter and into the gap.
 */
internal object OrchelTopAppBar : TopAppBarComponent() {
    @Composable
    override fun A2uiComponentScope.DrawTopAppBar(model: TopAppBarModel, modifier: Modifier) {
        val recipe = recipe("TopAppBar")
        val scope = this
        val (container, titleStyle) = when (model.size) {
            BarSize.SMALL -> recipe.part("container") to recipe.part("title")
            BarSize.MEDIUM -> recipe.part("containerMedium") to recipe.part("titleMedium")
            BarSize.LARGE -> recipe.part("containerLarge") to recipe.part("titleLarge")
        }
        val subtitle = recipe.part("subtitle")
        // A small bar's title and subtitle keep to one line each, ending in an ellipsis (as the Studio's and iOS's).
        val lines = if (model.size == BarSize.SMALL) 1 else Int.MAX_VALUE
        val title: @Composable (Modifier) -> Unit = { m ->
            // A title block of its own height (a large bar's `titleLarge`) holds the text at its foot.
            Column(m, verticalArrangement = Arrangement.Bottom) {
                OrchelG4Text(model.title, titleStyle.type, titleStyle.content, Modifier.semantics { heading(); traversalIndex = -1f }, maxLines = lines)
                model.subtitle?.let { OrchelG4Text(it, subtitle.type, subtitle.content, maxLines = lines) }
            }
        }
        // The bar is outside the gutter and aligns to it once (design-foundations): the recipe's container
        // `paddingX` is `sys.layout.gutter`; at medium and expanded width only the difference to `gutterWide`
        // is added (0 at compact), so the bar's content sits on the gutter in effect, never on it twice.
        val align = (LocalBled.current - LocalOrchelTokens.current.layout.gutter).coerceAtLeast(0.dp) // layout: the gutter's arithmetic, no size of its own
        Column(
            // The container's `elevation` in its shape, cast over what is below the bar (orchel-drawer-fidelity).
            modifier.fillMaxWidth().semantics { isTraversalGroup = true }.packShadow(container.elevation, container.shape)
                .background(container.background).heightIn(min = container.minHeight)
                .reportLooks {
                    val navigation = recipe.part("navigation")
                    listOfNotNull(
                        // The bar fills without a corner of its own: its container's radius is not drawn.
                        container.surfaceLook("container", inset = true).let { com.orchel.catalog.PartLook("container", fill = it.fill, shadow = it.shadow, padding = it.padding, gap = it.gap, source = it.source - "radius" - "border.width" - "border.colour") },
                        if (model.hasNavigation) navigation.surfaceLook("navigation").with(navigation.glyphLook("navigation", model.navigationIcon)) else null,
                        titleStyle.textLook("title"),
                        model.subtitle?.let { subtitle.textLook("subtitle") },
                    )
                }
                .padding(horizontal = container.paddingX + align, vertical = container.paddingY),
            // A small bar's one row is centred in the bar's height; a medium or large bar's row is on top, its title block below.
            verticalArrangement = if (model.size == BarSize.SMALL) Arrangement.Center else Arrangement.SpaceBetween,
        ) {
            val navigation = recipe.part("navigation")
            // The touch frame's overhang round the 44 circle: half of what the frame adds to it.
            val overhang = ((navigation.minWidth - navigation.width.takeOrElse { navigation.minWidth }) / 2).coerceAtLeast(0.dp) // layout: the target's arithmetic, no size of its own
            // The container's `gap` keeps the title off the back button's circle and the actions apart.
            // `align: center` (catalog-range) on a small bar: the title centred on the bar, clear of the wider of the two ends.
            val centred = model.size == BarSize.SMALL && model.align == BarAlign.CENTER
            var ends by remember { mutableIntStateOf(0) }
            val density = LocalDensity.current
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Row(Modifier.fillMaxWidth().heightIn(min = navigation.minHeight), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(container.gap)) {
                    // Laid out as the circle alone: the circle's edge on the gutter, the title `gap` after it.
                    // Back and close raise flow.back; menu opens the Scaffold's drawer (catalog-range).
                    if (model.hasNavigation) {
                        OrchelG4IconButton(
                            iconRole(model.navigationIcon), model.navigationName, model::navigate, recipe, "navigation",
                            // The end it takes is the circle's, not its overhanging touch frame's.
                            Modifier.onSizeChanged { ends = maxOf(ends, it.width) }.overhang(overhang).then(model.navigationTrigger()),
                        )
                    } else {
                        // t3-gaps: or the leading part in its place, at its own size, `gap` before the title.
                        model.leading?.let { scope.LeadingPart(it, Modifier.onSizeChanged { ends = maxOf(ends, it.width) }) }
                    }
                    if (model.size == BarSize.SMALL && !centred) title(Modifier.weight(1f).padding(horizontal = titleStyle.paddingX)) else Box(Modifier.weight(1f))
                    Row(Modifier.onSizeChanged { ends = maxOf(ends, it.width) }, verticalAlignment = Alignment.CenterVertically) {
                        for (action in model.actions) key(action.id, action.baseDataPath) { scope.ChildRef(action) }
                    }
                }
                if (centred) {
                    val clear = with(density) { ends.toDp() } + container.gap
                    title(Modifier.padding(horizontal = clear + titleStyle.paddingX))
                }
            }
            if (model.size != BarSize.SMALL) title(Modifier.heightIn(min = titleStyle.height).padding(horizontal = titleStyle.paddingX, vertical = titleStyle.paddingY))
        }
    }
}

/** Lays the element out [by] narrower at each side than it measures: its frame overhangs its neighbours by that much (the circle inside lines up). */
private fun Modifier.overhang(by: androidx.compose.ui.unit.Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val trim = by.roundToPx()
    layout((placeable.width - 2 * trim).coerceAtLeast(0), placeable.height) { placeable.place(-trim, 0) }
}
