package com.orchel.catalog.material.g1

import com.orchel.catalog.icons.iconRole
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orchel.catalog.g1.ListItemContract
import com.orchel.catalog.g1.ListItemSpec
import com.orchel.catalog.g1.LocalListSegment
import com.orchel.catalog.g1.SwipeSpec
import com.orchel.catalog.g1.bleed
import com.orchel.catalog.g1.splitSemantics
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.orchel.Child
import com.orchel.catalog.overlay.Overlay
import com.orchel.catalog.overlay.OverlayKind
import com.orchel.catalog.overlay.overlayTrigger
import com.orchel.catalog.overlay.rememberOverlayTrigger
import com.orchel.catalog.recipe
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.clip

/**
 * [com.orchel.catalog.Material3Pack]'s `ListItem` (parts `container`, `leading`, `overline`,
 * `headline`, `supporting`, `trailing`): Material's `ListItem` (56 dp and up) on the recipe's
 * container, its leading and trailing parts the A2UI children named by id. With an action it is
 * one clickable button node whose name merges its texts; without one its texts still read as one.
 * On a surface it bleeds through the gutter, as Material's rows do; inside a container it reaches out
 * by its own inset, so its text sits on the container's content edge.
 * A trailing Button's own action is a custom action of the row.
 *
 * catalog-range: selected, the recipe's `selected` state's container colour; `headlineLines` and
 * `supportingLines` clamp Material's texts; in a grouped or inset List it is Material's
 * `SegmentedListItem` with `ListItemDefaults.segmentedShapes` for its place, not bled; with `swipe` it
 * sits in Material's `SwipeToDismissBox`: a swipe shows the edge's outermost action in `swipeActions`
 * (`swipeActionsDestructive`) and a full swipe raises it, the row settling back (Material's swipe box
 * dismisses, it does not hold a row open), while every action is a custom accessibility action and an
 * entry of the long-press menu, Material's `DropdownMenuItem`s in the overlay host's anchored layer.
 */
internal object MaterialListItem : ListItemContract() {
    @OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
    @Composable
    override fun A2uiComponentScope.Draw(spec: ListItemSpec, modifier: Modifier) {
        val recipe = recipe("ListItem", states = if (spec.selected) setOf("selected") else emptySet())
        val container = recipe.part("container")
        val segment = LocalListSegment.current
        val scope = this
        val onClick = spec.onClick
        val swipe = spec.swipe
        var menu by remember { mutableStateOf(false) }
        val trigger = rememberOverlayTrigger()
        val longPress: (() -> Unit)? = if (swipe != null && swipe.longPressMenu) ({ menu = true }) else null
        val actions = spec.customActions
        val press = when {
            onClick != null && longPress != null -> Modifier.combinedClickable(role = Role.Button, onLongClick = longPress, onClick = onClick)
            onClick != null -> Modifier.clickable(role = Role.Button, onClick = onClick)
            longPress != null -> Modifier.semantics(mergeDescendants = true) {}.pointerInput(longPress) { detectTapGestures(onLongPress = { longPress() }) }
            else -> Modifier.semantics(mergeDescendants = true) {}
        }
        val row = Modifier
            .fillMaxWidth()
            .heightIn(min = container.minHeight)
            .then(press)
            .then(if (actions.isNotEmpty()) Modifier.semantics { customActions = actions } else Modifier)
            // The row read as one node is the selected one (canonical-layouts): the contract's mark sits on the Box round it, outside this merge.
            .then(if (spec.selected) Modifier.semantics { selected = true } else Modifier)
        val headline: @Composable () -> Unit = {
            Text(spec.headline, maxLines = spec.headlineLines ?: Int.MAX_VALUE, overflow = if (spec.headlineLines != null) TextOverflow.Ellipsis else TextOverflow.Clip)
        }
        val supporting: (@Composable () -> Unit)? = spec.supporting?.let { text ->
            @Composable { Text(text, maxLines = spec.supportingLines ?: Int.MAX_VALUE, overflow = if (spec.supportingLines != null) TextOverflow.Ellipsis else TextOverflow.Clip) }
        }
        val overline: (@Composable () -> Unit)? = spec.overline?.let { text -> @Composable { Text(text) } }
        // A leading glyph and a trailing chevron (core-components) as Material's list item shows icons: plain, in the recipe's colour.
        val leadingIcon = recipe.part("leadingIcon")
        val trailingChevron = recipe.part("trailingChevron")
        val leading: (@Composable () -> Unit)? = spec.leading?.let { id -> @Composable { scope.Child(id) } }
            ?: spec.icon?.let { name -> @Composable { RowGlyph(name, leadingIcon) } }
        val trailing: (@Composable () -> Unit)? = spec.trailing?.let { id -> @Composable { scope.Child(id) } }
            ?: if (spec.chevron) chevron(trailingChevron) else null

        val item: @Composable (Modifier) -> Unit = { outer ->
            if (segment != null) {
                // A grouped or inset List (catalog-range): Material's segmented item for its place in the group, inside the list's box.
                val colors = if (spec.selected) ListItemDefaults.segmentedColors(containerColor = container.background) else ListItemDefaults.segmentedColors()
                SegmentedListItem(
                    shapes = ListItemDefaults.segmentedShapes(segment.index, segment.count),
                    modifier = outer.then(row),
                    leadingContent = leading,
                    trailingContent = trailing,
                    overlineContent = overline,
                    supportingContent = supporting,
                    colors = colors,
                    content = headline,
                )
            } else {
                // Under Material's drawers a row keeps Material's anatomy (design-foundations, brief section 5,
                // rule 2): on a surface it bleeds through the gutter to the screen's edge, so its container and
                // press highlight span the full width, and its own 16 dp inset puts its text on the gutter; a
                // wider gutter adds the rest. Inside a container (Card, sheet, dialog: gutter 0) the row draws
                // no side inset of its own: it reaches out by that inset, so its text lines up with the
                // container's content and its highlight meets a Card's edge (the card's body padding is the same 16 dp).
                val align = (spec.gutter - MATERIAL_INSET).coerceAtLeast(0.dp) // layout: the gutter's arithmetic, no size of its own
                val reach = if (spec.gutter > 0.dp) spec.gutter else MATERIAL_INSET // layout: the gutter's arithmetic, no size of its own
                // Material's ListItem merges its texts on its own node, inside the modifier it is given, so the
                // bleed and the contract's layout sit on this Box around it (the row's node and its touch are the
                // bled row's), and the contract's semantics (a trigger's actions, the selected mark) go on the
                // ListItem's node: one row a screen reader meets with its text and every action.
                val (semantics, layout) = outer.splitSemantics()
                Box(Modifier.bleed(reach).then(layout)) {
                    ListItem(
                        headlineContent = headline,
                        modifier = row.then(semantics).padding(horizontal = align),
                        overlineContent = overline,
                        supportingContent = supporting,
                        leadingContent = leading,
                        trailingContent = trailing,
                        colors = ListItemDefaults.colors(containerColor = container.background),
                        // On the gutter the row casts its recipe's elevation (pack-shadows); inside a container none.
                        shadowElevation = if (spec.gutter > 0.dp) container.elevationLevel else 0.dp, // layout: a gutter above 0 means the row sits on the surface; none casts nothing
                    )
                }
            }
        }
        if (swipe == null) return item(modifier)
        // The swipe box takes the layout; the row's own node the contract's semantics.
        val (semantics, layout) = modifier.splitSemantics()
        SwipeBox(swipe, recipe, layout.overlayTrigger(trigger)) { item(semantics) }
        Overlay(menu, onDismiss = { menu = false }, kind = OverlayKind.ANCHORED, trigger = trigger) { SwipeMenu(swipe) { menu = false } }
    }

    /** census-batch-4: a looked row's swipe in Material's `SwipeToDismissBox`, with the long-press menu of the actions. */
    @Composable
    override fun A2uiComponentScope.Swiped(swipe: SwipeSpec, shape: androidx.compose.ui.graphics.Shape, modifier: Modifier, cell: @Composable (Modifier, (() -> Unit)?) -> Unit) {
        val recipe = recipe("ListItem")
        var menu by remember { mutableStateOf(false) }
        val trigger = rememberOverlayTrigger()
        val (semantics, layout) = modifier.splitSemantics()
        SwipeBox(swipe, recipe, layout.overlayTrigger(trigger).clip(shape)) { cell(semantics, if (swipe.longPressMenu) ({ menu = true }) else null) }
        Overlay(menu, onDismiss = { menu = false }, kind = OverlayKind.ANCHORED, trigger = trigger) { SwipeMenu(swipe) { menu = false } }
    }

    internal val MATERIAL_INSET = 16.dp // layout: Material's ListItem start inset, which no recipe reaches (the pack's `fixed`)

    /**
     * Material's `SwipeToDismissBox` round the row: each edge enabled when it has actions, its outermost
     * action shown under the row as it moves, and raised when the row is swiped past Material's
     * threshold (the contract's full swipe), the row then settling back.
     */
    @Composable
    private fun SwipeBox(swipe: SwipeSpec, recipe: com.orchel.catalog.Recipe, modifier: Modifier, content: @Composable () -> Unit) {
        val state = rememberSwipeToDismissBoxState()
        val coroutines = rememberCoroutineScope()
        SwipeToDismissBox(
            state = state,
            modifier = modifier,
            enableDismissFromStartToEnd = swipe.leading.isNotEmpty(),
            enableDismissFromEndToStart = swipe.trailing.isNotEmpty(),
            onDismiss = { value ->
                swipe.fullSwipe(fromLeading = value == SwipeToDismissBoxValue.StartToEnd)
                coroutines.launch { state.reset() }
            },
            backgroundContent = {
                val leading = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
                val action = if (state.dismissDirection == SwipeToDismissBoxValue.Settled) null else swipe.outermost(leading)
                if (action != null) {
                    val style = recipe.part(if (action.destructive) "swipeActionsDestructive" else "swipeActions")
                    Row(
                        Modifier.fillMaxSize().background(style.background).padding(horizontal = style.paddingX),
                        horizontalArrangement = if (leading) Arrangement.Start else Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(style.gap)) {
                            action.icon?.let { name -> catalogIcon(name, style.iconSize)?.let { Icon(it, contentDescription = null, modifier = Modifier.size(style.iconSize), tint = style.content) } }
                            Text(action.label, style = style.type, color = style.content, maxLines = 1)
                        }
                    }
                }
            },
        ) { content() }
    }

    /** The long-press menu: every swipe action as Material's `DropdownMenuItem`, in the contract's order, in the `Menu` recipe. */
    @Composable
    private fun SwipeMenu(swipe: SwipeSpec, close: () -> Unit) {
        val recipe = recipe("Menu", null, setOf("open", "expanded"))
        val container = recipe.part("container")
        Surface(
            Modifier.padding(vertical = recipe.part("containerOuter").paddingY),
            shape = MenuDefaults.shape,
            color = container.background,
            shadowElevation = container.elevationLevel,
        ) {
            Column(
                Modifier
                    .width(IntrinsicSize.Max)
                    .widthIn(min = container.minWidth, max = container.width)
                    .padding(vertical = container.paddingY)
                    .semantics { collectionInfo = CollectionInfo(rowCount = swipe.all.size, columnCount = 1) },
            ) {
                swipe.all.forEachIndexed { index, action ->
                    val item = recipe.part(if (action.destructive) "itemsDestructive" else "items").content
                    DropdownMenuItem(
                        text = { Text(action.label) },
                        onClick = {
                            close()
                            action.raise()
                        },
                        modifier = Modifier.fillMaxWidth().semantics { collectionItemInfo = CollectionItemInfo(index, 1, 0, 1) },
                        leadingIcon = action.icon?.let { name -> { catalogIcon(name)?.let { Icon(it, contentDescription = null) } } },
                        colors = MenuDefaults.itemColors(textColor = item, leadingIconColor = item),
                    )
                }
            }
        }
    }
}

/** The row's trailing chevron in [style]. */
private fun chevron(style: com.orchel.catalog.PartStyle): @Composable () -> Unit = { RowGlyph(iconRole("chevronRight"), style) }

/** A list row's glyph: catalog icon [name] in [style]'s colour and size, decorative. */
@Composable
private fun RowGlyph(name: String, style: com.orchel.catalog.PartStyle) {
    catalogIcon(name, style.iconSize)?.let { Icon(it, contentDescription = null, modifier = Modifier.size(style.iconSize), tint = style.content) }
}
