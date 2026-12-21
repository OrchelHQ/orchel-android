package com.orchel.catalog.material.g4

import com.orchel.catalog.icons.orBlank
import androidx.compose.foundation.layout.padding
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.g1.LocalBled
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import com.orchel.catalog.g4.BarAlign
import com.orchel.catalog.g4.BarSize
import com.orchel.catalog.g4.ChildRef
import com.orchel.catalog.g4.LeadingPart
import com.orchel.catalog.g4.TopAppBarComponent
import com.orchel.catalog.g4.TopAppBarModel
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `TopAppBar` (parts `container`, `navigation`, `title`,
 * `subtitle`, `actions`): Material's `TopAppBar` (`CenterAlignedTopAppBar` when `align` is `center`), or for `medium` and `large` its two rows (below),
 * with no window insets and the recipe's fill (by default none: it sits in a surface, not the
 * window's top, and takes the surface's colour) and heights that grow with the font scale so a title
 * is never cut; the title a heading read first, the subtitle under it, the back or close `IconButton`
 * raising `flow.back` or the menu one opening the Scaffold's drawer (or in its slot the leading part,
 * t3-gaps), the actions as drawn by their own components.
 *
 * A medium or large bar is Material's `TopAppBar` row of navigation and actions at the collapsed
 * height over the title block: the expanded bar's height less that row, the title (two lines at
 * most) in Material's medium or large title style on its bottom padding, as `MediumTopAppBar` and
 * `LargeTopAppBar` draw a bar that does not scroll. Those hand one title to both their rows, and the
 * hidden collapsed row grew to fit a title that wraps (a 64 dp row measured 97, the bar 29 dp too
 * tall) and was read a second time. With no navigation and no actions only the title block is drawn:
 * an empty 64 dp row above the title would read as a band of nothing on a list's root screen. A
 * surface at the window's top clears the status bar itself.
 */
internal object MaterialTopAppBar : TopAppBarComponent() {
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun A2uiComponentScope.DrawTopAppBar(model: TopAppBarModel, modifier: Modifier) {
        val recipe = recipe("TopAppBar")
        val container = recipe.part("container")
        val subtitle = recipe.part("subtitle")
        val grow = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val title: @Composable () -> Unit = {
            Column {
                Text(model.title, Modifier.semantics { heading(); traversalIndex = -1f }, maxLines = 2, overflow = TextOverflow.Ellipsis)
                model.subtitle?.let { Text(it, style = subtitle.type, color = subtitle.content) }
            }
        }
        val scope = this
        val navigation: @Composable () -> Unit = {
            // Back and close raise flow.back; menu opens the Scaffold's drawer (catalog-range).
            if (model.hasNavigation) IconButton(onClick = model::navigate, modifier = model.navigationTrigger()) { Icon(catalogIcon(iconRole(model.navigationIcon)).orBlank(), contentDescription = model.navigationName) }
            // t3-gaps: or the leading part in the same slot, as its own component draws it.
            else model.leading?.let { scope.LeadingPart(it) }
        }
        val actions: @Composable RowScope.() -> Unit = { for (action in model.actions) scope.ChildRef(action) }
        // Outside the gutter, aligned to it (design-foundations): Material's own 16 dp title inset is the compact gutter; wider gutters add the rest.
        val align = (LocalBled.current - LocalOrchelTokens.current.layout.gutter).coerceAtLeast(0.dp) // layout: the gutter's arithmetic, no size of its own
        val bar = modifier.fillMaxWidth().semantics { isTraversalGroup = true }.padding(horizontal = align)
        val insets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp) // layout: the bar sits in a surface, not at the window's edge
        val colors = TopAppBarDefaults.topAppBarColors(
            containerColor = container.background,
            scrolledContainerColor = container.background,
            titleContentColor = recipe.part("title").content,
        )
        if (model.size == BarSize.SMALL) {
            val height = TopAppBarDefaults.TopAppBarExpandedHeight * grow + if (model.subtitle != null) 16.dp * grow else 0.dp // layout: room for the subtitle's line
            // `align` (catalog-range): Material's centre-aligned bar for `center`; its own start-aligned bar otherwise.
            if (model.align == BarAlign.CENTER) {
                CenterAlignedTopAppBar(title = title, modifier = bar, navigationIcon = navigation, actions = actions, expandedHeight = height, windowInsets = insets, colors = colors)
            } else {
                TopAppBar(title = title, modifier = bar, navigationIcon = navigation, actions = actions, expandedHeight = height, windowInsets = insets, colors = colors)
            }
            return
        }
        // Two rows: Material's top row (navigation and actions, at the collapsed height) over the title block.
        val row = model.hasNavigation || model.leading != null || model.actions.isNotEmpty()
        Column(if (container.background.isSpecified) bar.background(container.background) else bar) {
            if (row) {
                val collapsed = if (model.size == BarSize.LARGE) TopAppBarDefaults.LargeAppBarCollapsedHeight else TopAppBarDefaults.MediumAppBarCollapsedHeight
                TopAppBar(title = {}, navigationIcon = navigation, actions = actions, expandedHeight = collapsed * grow, windowInsets = insets, colors = colors)
            }
            TitleBlock(model, title, recipe.part("title").content, Modifier.fillMaxWidth(), grow, rise = if (row) RowClearance else 0.dp) // layout: no row to rise into
        }
    }

    /**
     * A medium or large bar's title block: the height Material gives the title under its top row (the
     * expanded height less the collapsed), growing with the font scale and the subtitle, the title on
     * Material's bottom padding and start inset. Under a top row it may [rise] into the row's room
     * below its buttons, as Material's expanded title does (a one-line medium title is 32 dp on a 24 dp
     * padding in a 48 dp row); a title that needs more grows the block downward, never into the buttons.
     */
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun TitleBlock(model: TopAppBarModel, title: @Composable () -> Unit, content: Color, modifier: Modifier, grow: Float, rise: Dp) {
        val large = model.size == BarSize.LARGE
        val expanded = if (large) TopAppBarDefaults.LargeAppBarExpandedHeight else TopAppBarDefaults.MediumAppBarExpandedHeight
        val collapsed = if (large) TopAppBarDefaults.LargeAppBarCollapsedHeight else TopAppBarDefaults.MediumAppBarCollapsedHeight
        val subtitle: Dp = if (model.subtitle != null) 20.dp else 0.dp // layout: room for the subtitle's line, as the two-row bar keeps
        Column(
            modifier.rise(rise).heightIn(min = (expanded - collapsed + subtitle) * grow + rise)
                .padding(start = TitleInset, end = TitleInset, bottom = if (large) LargeTitleBottom else MediumTitleBottom),
            verticalArrangement = Arrangement.Bottom,
        ) {
            CompositionLocalProvider(LocalContentColor provides content) {
                ProvideTextStyle(if (large) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineSmall) { title() }
            }
        }
    }
}

/** Lays this out [by] taller and places it that much higher, so it overlaps what is above by up to [by]. */
private fun Modifier.rise(by: Dp): Modifier = layout { measurable, constraints ->
    val up = by.roundToPx()
    val placeable = measurable.measure(constraints.offset(vertical = up))
    layout(placeable.width, (placeable.height - up).coerceAtLeast(0)) { placeable.place(0, -up) }
}

// Material 3's own top app bar measures (material3 AppBar.kt), which its bars keep internal.
private val TitleInset = 16.dp // layout: TopAppBarTitleInset
private val MediumTitleBottom = 24.dp // layout: MediumTitleBottomPadding
private val LargeTitleBottom = 28.dp // layout: LargeTitleBottomPadding
private val RowClearance = 8.dp // layout: a 64 dp row less its 48 dp buttons, halved: the room under them
