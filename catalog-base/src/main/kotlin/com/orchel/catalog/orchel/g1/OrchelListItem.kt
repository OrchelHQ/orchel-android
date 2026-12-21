package com.orchel.catalog.orchel.g1

import com.orchel.catalog.icons.iconRole
import androidx.compose.ui.graphics.isSpecified

import androidx.compose.ui.draw.drawWithContent

import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.PartStyle
import com.orchel.catalog.g1.ListItemContract
import com.orchel.catalog.g1.ListItemSpec
import com.orchel.catalog.g1.ListSegment
import com.orchel.catalog.g1.LocalListSegment
import com.orchel.catalog.g1.SwipeAction
import com.orchel.catalog.g1.SwipeRow
import com.orchel.catalog.g1.SwipeSpec
import com.orchel.catalog.g1.splitSemantics
import com.orchel.catalog.orchel.Child
import com.orchel.catalog.orchel.g2.Glyph
import com.orchel.catalog.orchel.g3.OrchelIcon
import com.orchel.catalog.orchel.g3.OrchelTarget
import com.orchel.catalog.orchel.g3.OrchelText
import com.orchel.catalog.orchel.g3.partPanel
import com.orchel.catalog.overlay.Overlay
import com.orchel.catalog.overlay.OverlayKind
import com.orchel.catalog.overlay.overlayTrigger
import com.orchel.catalog.overlay.rememberOverlayTrigger
import com.orchel.catalog.orchel.packShadow
import com.orchel.catalog.partSurface
import com.orchel.catalog.recipe
import com.orchel.catalog.glyphLook
import com.orchel.catalog.ref
import com.orchel.catalog.reportLooks
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.textLook
import com.orchel.catalog.unstyled.UnstyledButton
import com.orchel.catalog.unstyled.focusRing

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `ListItem` (parts `container`, `containerHighlight`,
 * `leading`, `leadingIcon`, `overline`, `headline`, `supporting`, `trailing`, `trailingChevron`): a
 * foundation row at least the interactive size tall, its texts in the pack's styles, its leading and
 * trailing parts the A2UI children named by id, or a glyph in a tile (`icon`) and a chevron
 * (`chevron`; core-components). On a surface it is a rounded cell on the gutter in the recipe's
 * fill, edge and shape, its press a highlight inset inside it (`containerHighlight`, the design
 * brief's 4); inside a container it draws no cell and takes no inset of its own, and the highlight
 * is the row. With an action the row is Compose Unstyled's `UnstyledButton` (one button node, tap,
 * Enter and Space, focus ring) whose name merges its texts; without one its texts still read as one.
 * A trailing Button's own action is a custom action of the row.
 *
 * catalog-range: selected, it draws the recipe's `selected` state; its texts stop at `headlineLines`
 * and `supportingLines`; in a grouped or inset List it is a cell of the group, the `List` recipe's
 * `items` radius at the group's outer corners, its fill with no edge of its own (the list draws the
 * group's one edge) and a single hairline of the container's edge above every row but the first; with `swipe` it follows the finger over its actions,
 * each a pressable panel in `swipeActions` (`swipeActionsDestructive`), and a long press opens them as
 * a menu in the `Menu` recipe, anchored to the row.
 */
internal object OrchelListItem : ListItemContract() {
    @Composable
    override fun A2uiComponentScope.Draw(spec: ListItemSpec, modifier: Modifier) {
        val recipe = recipe("ListItem", states = if (spec.selected) setOf("selected") else emptySet())
        val segment = LocalListSegment.current
        val container = recipe.part("container")
        val highlight = recipe.part("containerHighlight")
        val overline = recipe.part("overline")
        val headline = recipe.part("headline")
        val supporting = recipe.part("supporting")
        val contentColor = LocalOrchelContentColor.current
        val scope = this
        // A row is a rounded cell on the gutter (design-foundations; brief section 5, rule 2): its own
        // inset on a surface, none inside a container, whose inset rules. In a grouped list it is a cell of the group.
        val onGutter = spec.gutter > 0.dp || segment != null // layout: a gutter above 0 means the row sits on the surface
        val shape = segment?.let { segmentShape(it) } ?: container.shape
        // On the gutter the highlight sits inside the cell by its own inset and the content keeps the cell's
        // inset; inside a container the highlight is the row, and the row has no side inset at all.
        val ring = if (onGutter) PaddingValues(horizontal = highlight.paddingX, vertical = highlight.paddingY) else PaddingValues()
        // The inset less the highlight's is taken in whole pixels (pack-parity): two paddings each rounded
        // on their own can come to a pixel more than the one inset they split (4 and 12 dp at 2.625 are
        // 11 and 32 px, not 42), which made a cell a dp taller than the pack.
        val density = LocalDensity.current
        fun rest(inset: Dp, ring: Dp): Dp = with(density) { (inset.roundToPx() - ring.roundToPx()).coerceAtLeast(0).toDp() }
        val inner = if (onGutter) PaddingValues(horizontal = rest(container.paddingX, highlight.paddingX), vertical = rest(container.paddingY, highlight.paddingY))
        else PaddingValues(vertical = container.paddingY)
        val interactions = remember { MutableInteractionSource() }
        val live = recipe.live(interactions)
        val swipe = spec.swipe
        var menu by remember { mutableStateOf(false) }
        val trigger = rememberOverlayTrigger()
        val actions = spec.customActions
        val row = Modifier
            .fillMaxWidth()
            .heightIn(min = container.minHeight)
            .then(if (actions.isNotEmpty()) Modifier.semantics { customActions = actions } else Modifier)
            // On the gutter the row draws its cell (fill, edge and shape from the recipe); inside a container
            // none, but a selected row still shows its fill.
            .then(
                when {
                    // A segment of a grouped or inset List: the fill only, the group drawing the one edge round it
                    // and each row after the first a single hairline divider of the same edge above it.
                    segment != null -> Modifier.background(container.background, shape).then(if (segment.index > 0) Modifier.topRule(container.borderWidth, container.border) else Modifier)
                    onGutter -> Modifier.packShadow(container.elevation, shape).partSurface(container, shape)
                    spec.selected -> Modifier.background(container.background, shape)
                    else -> Modifier
                },
            )
            .reportLooks {
                val cell = segment != null || onGutter || spec.selected
                val look = container.surfaceLook("container", fill = if (cell) container.background else null, shadowed = onGutter)
                listOfNotNull(
                    // A segment draws its fill and a hairline above it, the group its one edge; off the gutter, no edge.
                    if (onGutter && segment == null) look else com.orchel.catalog.PartLook("container", fill = look.fill, radius = if (cell) look.radius else null, source = look.source.filterKeys { it == "fill" || (cell && it == "radius") }),
                    spec.icon?.let { recipe.part("leadingIcon").glyphLook("leading", it) },
                    spec.overline?.let { overline.textLook("overline") },
                    headline.textLook("headline", ink = headline.content.takeOrElse { contentColor }, inkSource = if (headline.content.isSpecified) headline.ref("content") else "inherited"),
                    spec.supporting?.let { supporting.textLook("supporting") },
                    if (spec.trailing == null && spec.chevron) recipe.part("trailingChevron").glyphLook("trailing", "chevronRight") else null,
                )
            }
        val content = @Composable {
            val lit = live.part("containerHighlight")
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(ring)
                    .clip(lit.shape)
                    .background(lit.background.takeOrElse { Color.Transparent }, lit.shape)
                    .padding(inner),
                horizontalArrangement = Arrangement.spacedBy(container.gap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when {
                    spec.leading != null -> scope.Child(spec.leading)
                    spec.icon != null -> IconTile(spec.icon, live.part("leadingIcon"))
                }
                Column(Modifier.weight(1f)) {
                    spec.overline?.let { BasicText(it, style = overline.text) }
                    BasicText(spec.headline, style = headline.type.copy(color = headline.content.takeOrElse { contentColor }), maxLines = spec.headlineLines ?: Int.MAX_VALUE, overflow = if (spec.headlineLines != null) TextOverflow.Ellipsis else TextOverflow.Clip)
                    spec.supporting?.let { BasicText(it, style = supporting.text, maxLines = spec.supportingLines ?: Int.MAX_VALUE, overflow = if (spec.supportingLines != null) TextOverflow.Ellipsis else TextOverflow.Clip) }
                }
                when {
                    spec.trailing != null -> scope.Child(spec.trailing)
                    spec.chevron -> recipe.part("trailingChevron").let { Glyph(iconRole("chevronRight"), it.content, size = it.iconSize) }
                }
            }
        }
        val onClick = spec.onClick
        val focused = recipe.with("focused").part("container")
        val longPress: (() -> Unit)? = if (swipe != null && swipe.longPressMenu) ({ menu = true }) else null
        val cell: @Composable (Modifier) -> Unit = { outer ->
            when {
                onClick != null && longPress != null -> Box(
                    row.then(outer)
                        .focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing, shape = shape, offset = -focused.focusRingWidth)
                        .combinedClickableRow(interactions, onClick, longPress),
                    contentAlignment = Alignment.CenterStart,
                ) { content() }
                onClick != null -> UnstyledButton(
                    onClick = onClick,
                    modifier = row.then(outer).focusRing(interactions, width = focused.focusRingWidth, color = focused.focusRing, shape = shape, offset = -focused.focusRingWidth),
                    // The pressed highlight is the recipe's own fill (`containerHighlight`), not a layer over the row.
                    indication = null,
                    interactionSource = interactions,
                    contentPadding = PaddingValues(),
                    contentAlignment = Alignment.CenterStart,
                ) { content() }
                else -> Box(
                    row.then(outer).semantics(mergeDescendants = true) {}.then(if (longPress != null) Modifier.pointerInput(longPress) { detectTapGestures(onLongPress = { longPress() }) } else Modifier),
                    contentAlignment = Alignment.CenterStart,
                ) { content() }
            }
        }
        if (swipe == null) return cell(modifier)
        // The swipe row takes the layout; the cell's own node (one merged button with the row's text) the contract's semantics.
        val (semantics, layout) = modifier.splitSemantics()
        SwipeRow(swipe, layout.overlayTrigger(trigger).clip(shape), actions = { leading, close -> SwipePanel(if (leading) swipe.leading else swipe.trailing, recipe, close) }) { cell(semantics) }
        Overlay(menu, onDismiss = { menu = false }, kind = OverlayKind.ANCHORED, trigger = trigger) { SwipeMenu(swipe) { menu = false } }
    }

    /** census-batch-4: a looked row's swipe in this pack's drawing: the row follows the finger over the action panels; a long press opens them as a menu. */
    @Composable
    override fun A2uiComponentScope.Swiped(swipe: SwipeSpec, shape: Shape, modifier: Modifier, cell: @Composable (Modifier, (() -> Unit)?) -> Unit) {
        val recipe = recipe("ListItem")
        var menu by remember { mutableStateOf(false) }
        val trigger = rememberOverlayTrigger()
        val (semantics, layout) = modifier.splitSemantics()
        SwipeRow(swipe, layout.overlayTrigger(trigger).clip(shape), actions = { leading, close -> SwipePanel(if (leading) swipe.leading else swipe.trailing, recipe, close) }) {
            cell(semantics, if (swipe.longPressMenu) ({ menu = true }) else null)
        }
        Overlay(menu, onDismiss = { menu = false }, kind = OverlayKind.ANCHORED, trigger = trigger) { SwipeMenu(swipe) { menu = false } }
    }

    /** A segment of a grouped list: the `List` recipe's `items` radius at the group's outer corners, square between rows. */
    @Composable
    private fun segmentShape(segment: ListSegment): Shape {
        val radius = recipe("List", segment.variant.wire).part("items").corner
        val none = androidx.compose.foundation.shape.CornerSize(0.dp) // layout: the square corner between two rows of a group
        return RoundedCornerShape(
            topStart = if (segment.first) radius else none,
            topEnd = if (segment.first) radius else none,
            bottomEnd = if (segment.last) radius else none,
            bottomStart = if (segment.last) radius else none,
        )
    }

    /** A leading glyph in its tile (`leadingIcon`): the tile's size, fill and shape, the glyph centred in it. */
    @Composable
    private fun IconTile(icon: String, tile: PartStyle) {
        Box(Modifier.size(tile.width, tile.height).partSurface(tile), contentAlignment = Alignment.Center) {
            Glyph(icon, tile.content, size = tile.iconSize)
        }
    }

    /** One edge's swipe actions: a pressable panel each in `swipeActions` (`swipeActionsDestructive`), its glyph over its label; pressing it raises it and closes the row. */
    @Composable
    private fun SwipePanel(actions: List<SwipeAction>, recipe: com.orchel.catalog.Recipe, close: () -> Unit) {
        Row(Modifier.fillMaxHeight().width(IntrinsicSize.Max)) {
            for (action in actions) {
                val part = if (action.destructive) "swipeActionsDestructive" else "swipeActions"
                val style = recipe.part(part)
                Box(
                    Modifier
                        .fillMaxHeight()
                        .sizeIn(minWidth = style.minWidth)
                        .background(style.background)
                        .combinedClickableRow(remember { MutableInteractionSource() }, onClick = { action.raise(); close() }, onLongClick = null)
                        .padding(horizontal = style.paddingX),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(style.gap)) {
                        action.icon?.let { Glyph(it, style.content, size = style.iconSize) }
                        BasicText(action.label, style = style.text, maxLines = 1)
                    }
                }
            }
        }
    }

    /** The long-press menu: every swipe action as a `Menu` item, in the contract's order; choosing one raises it and closes the menu. */
    @Composable
    private fun SwipeMenu(swipe: SwipeSpec, close: () -> Unit) {
        val recipe = recipe("Menu", null, setOf("open", "expanded"))
        val container = recipe.part("container")
        Column(
            Modifier
                .padding(vertical = recipe.part("containerOuter").paddingY)
                .width(IntrinsicSize.Max)
                .widthIn(min = container.minWidth, max = container.width)
                .partPanel(container)
                .padding(vertical = container.paddingY)
                .semantics { collectionInfo = CollectionInfo(rowCount = swipe.all.size, columnCount = 1) },
        ) {
            swipe.all.forEachIndexed { index, action ->
                val part = if (action.destructive) "itemsDestructive" else "items"
                val item = recipe.part(part)
                OrchelTarget(
                    recipe,
                    part,
                    onClick = {
                        close()
                        action.raise()
                    },
                    modifier = Modifier.fillMaxWidth().semantics { collectionItemInfo = CollectionItemInfo(index, 1, 0, 1) },
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(item.gap)) {
                        action.icon?.let { OrchelIcon(it, item) }
                        OrchelText(action.label, item)
                    }
                }
            }
        }
    }
}

/** A button-role target with a long press (no indication: the row's highlight is its recipe's fill). */
@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableRow(interactions: MutableInteractionSource, onClick: () -> Unit, onLongClick: (() -> Unit)?): Modifier =
    combinedClickable(interactionSource = interactions, indication = null, role = Role.Button, onLongClick = onLongClick, onClick = onClick)

/** A hairline of [width] in [color] along the top edge, over the content. */
private fun Modifier.topRule(width: androidx.compose.ui.unit.Dp, color: Color): Modifier =
    if (width <= 0.dp || !color.isSpecified) this else drawWithContent { // layout: no hairline to draw
        drawContent()
        drawRect(color, size = androidx.compose.ui.geometry.Size(size.width, width.toPx()))
    }
