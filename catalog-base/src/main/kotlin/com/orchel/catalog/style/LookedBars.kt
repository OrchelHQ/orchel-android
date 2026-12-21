package com.orchel.catalog.style

import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.runtime.observeA2uiComponentState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.LocalOrchelTokens
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.orchel.catalog.drawnAt
import com.orchel.catalog.drawnHere
import com.orchel.catalog.g1.LocalTopBarInset
import com.orchel.catalog.g4.ChildById
import com.orchel.catalog.g4.LeadingPart
import com.orchel.catalog.g4.TabsModel
import com.orchel.catalog.g4.TopAppBarModel
import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.orchel.Draw
import com.orchel.catalog.partSurface
import com.orchel.catalog.recipe
import com.orchel.catalog.rememberDrawnBox
import com.orchel.catalog.unstyled.g4.Tab
import com.orchel.catalog.unstyled.g4.TabList
import com.orchel.catalog.unstyled.g4.TabPanel
import com.orchel.catalog.unstyled.g4.UnstyledTabGroup
import kotlin.math.max
import kotlin.math.roundToInt

/*
 * looked-controls: Tabs and TopAppBar drawn by their `look`. Tabs keep the headless tab group's
 * behaviour (a selectable group, arrow keys, each tab a tab with its position, activated by tap or
 * Enter) and the TopAppBar its title read first as a heading, its navigation's action and its actions,
 * each a Button with its own look. Neither bleeds through a gutter: they draw only what they say.
 */

/** A Tabs' look, read once: the list's box and each tab's, the selected tab's partner over it. */
private class TabsLook(raw: Map<*, *>, reader: StyleReader) {
    private val tab = raw["tab"] as? Map<*, *>
    private val selected = tab?.get("selected") as? Map<*, *>
    val grow = StyleReader.number(tab?.get("grow"))?.takeIf { it > 0f }
    val list = BoxSpec(
        width = StyleLength.Fill,
        padding = StyleReader.edges(raw["padding"]) ?: Edges.ZERO,
        gap = StyleReader.number(raw["gap"]) ?: 0f,
        align = CrossAlign.CENTER,
        fill = reader.names.colour(raw["fill"]),
        border = reader.border(raw["border"]),
        shadow = reader.names.shadow(raw["shadow"]),
        fillSource = raw["fill"]?.let(reader::fillPaint),
    )
    val beside = tab?.get("layout") == "beside"
    val box = BoxSpec(
        width = if (grow != null) StyleLength.Fill else null,
        minWidth = StyleReader.number(tab?.get("minWidth")) ?: 0f,
        minHeight = StyleReader.number(tab?.get("minHeight")) ?: 0f,
        padding = StyleReader.edges(tab?.get("padding")) ?: Edges.ZERO,
        gap = StyleReader.number(tab?.get("gap")) ?: 0f,
        justify = Justify.CENTER,
        align = CrossAlign.CENTER,
        fill = reader.names.colour(tab?.get("fill")),
        radius = Corners.of(StyleReader.number(tab?.get("radius")) ?: 0f),
        border = reader.border(tab?.get("border")),
        shadow = reader.names.shadow(tab?.get("shadow")),
        fillSource = tab?.get("fill")?.let(reader::fillPaint),
    )
    val boxSelected = box.copy(
        fill = reader.names.colour(selected?.get("fill")) ?: box.fill,
        fillSource = selected?.get("fill")?.let(reader::fillPaint) ?: box.fillSource,
        border = if (selected?.containsKey("border") == true) reader.border(selected["border"]) else box.border,
        shadow = if (selected?.containsKey("shadow") == true) reader.names.shadow(selected["shadow"]) ?: ShadowSpec.NONE else box.shadow,
    )
    val label = reader.type(tab?.get("label") as? Map<*, *>)
    val labelSelected = reader.type(selected?.get("label") as? Map<*, *>, tab?.get("label") as? Map<*, *>)
    val icon = reader.icon(tab?.get("icon") as? Map<*, *>)
    val iconSelected = reader.names.colour((selected?.get("icon") as? Map<*, *>)?.get("color")) ?: icon.color

    /** census-batch-2: a tab's `pressed` partner (its fill and shadow, its opacity); absent, the veil. */
    val pressed = reader.state(tab?.get("pressed"))
}

/**
 * A Tabs drawn by its [raw] look: the tab list (its padding, gap, fill and edge) spanning its parent,
 * each tab its box holding its icon and title (stacked, or `beside`), the tabs sharing the list's
 * width by `grow` or, without it, each hugging its title in a row that scrolls; the selected tab in
 * its partner's fill, edge, title style and icon colour; the selected tab's panel right under the
 * list, at its width. A tab's badge is the pack's dot (the look does not style it), read as "new".
 */
@Composable
internal fun A2uiComponentScope.LookTabs(model: TabsModel, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { TabsLook(raw, StyleReader(names)) }
    val count = model.tabs.size
    val keys = remember(count) { List(count) { it } }
    val selected = model.selection.index
    // census-batch-2: `scrollable` (the Tabs' own) hugs each tab to its label in a row that scrolls, whatever the look's `grow`.
    val shares = look.grow != null && !model.scrollable
    val ring = packFocusRing("Tabs", "tabs")
    val opacity = LocalOrchelTokens.current.opacity
    UnstyledTabGroup(selectedTab = selected, onSelectedTabChange = { model.selection.select(it) }, tabs = keys, modifier = modifier.fillRoom()) {
        Column(Modifier.fillRoom()) {
            TabList(Modifier.fillRoom().semantics { collectionInfo = CollectionInfo(1, count) }) {
                val tabs: @Composable () -> Unit = {
                    model.tabs.forEachIndexed { i, tab ->
                        val isSelected = i == selected
                        val interactions = remember { MutableInteractionSource() }
                        val pressed by interactions.collectIsPressedAsState()
                        val pressedLook = look.pressed
                        val resting = if (isSelected) look.boxSelected else look.box
                        val box = if (pressed && pressedLook != null) {
                            resting.copy(
                                fill = pressedLook.fill ?: resting.fill,
                                fillSource = if (pressedLook.fill != null) pressedLook.fillSource else resting.fillSource,
                                shadow = pressedLook.shadow ?: resting.shadow,
                            )
                        } else resting
                        val labelType = if (isSelected) look.labelSelected else look.label
                        val drawn = rememberDrawnBox()
                        Tab(
                            key = i,
                            modifier = Modifier
                                .autoChild(ChildBox(if (shares) look.grow else null, false, false))
                                .semantics {
                                    collectionItemInfo = CollectionItemInfo(0, 1, i, 1)
                                    if (tab.badge) contentDescription = model.name(i)
                                }
                                .drawnAt(drawn),
                            activateOnFocus = false,
                            interactionSource = interactions,
                            // Its title on its own node, so TalkBack is handed the tab's role ([SpokenWords]).
                            inner = Modifier.speaksAsOne(tab.title),
                        ) {
                            // Reported once as `tabs`, by the first tab's drawing.
                            AutoLayout(
                                if (look.beside) StackAxis.ROW else StackAxis.COLUMN,
                                if (shares) box else box.copy(width = null),
                                Modifier.testTag(LookParts.TAB)
                                    .lookFocusRing(focusVisible(interactions), ring, box.radius)
                                    .lookOpacity(if (pressed && pressedLook != null) pressedLook.opacity ?: 1f else 1f)
                                    .styledBox(if (shares) box else box.copy(width = null), if (i == 0) "tabs" else null)
                                    .pressVeil(pressed && pressedLook == null, box.radius.shape(), labelType.color ?: LocalOrchelContentColor.current, opacity.pressed)
                                    .drawnHere(drawn),
                            ) {
                                tab.icon?.let { name ->
                                    Box {
                                        LookGlyph(name, look.icon.size, if (isSelected) look.iconSelected else look.icon.color, Modifier.testTag(LookParts.ICON))
                                        if (tab.badge) Badge(Modifier.align(Alignment.TopEnd))
                                    }
                                }
                                StyledWords(tab.title, labelType, Modifier.testTag(LookParts.LABEL))
                                if (tab.badge && tab.icon == null) Badge(Modifier)
                            }
                        }
                    }
                }
                val list = look.list
                if (shares) {
                    AutoLayout(StackAxis.ROW, list, Modifier.testTag(LookParts.LIST).styledBox(list, "tabList")) { tabs() }
                } else {
                    // Each tab hugs its title: the row scrolls inside the list's fill and edge, its padding scrolling with
                    // the tabs (as a scrolling row), cut at the list's sides by the scroll (the list has no corners to clip to).
                    val ground = list.copy(padding = Edges.ZERO, gap = 0f)
                    Box(Modifier.testTag(LookParts.LIST).fillRoom().styledBox(ground, "tabList")) {
                        AutoLayout(StackAxis.ROW, list.copy(width = null, fill = null, border = null, shadow = null), Modifier.horizontalScroll(rememberScrollState())) { tabs() }
                    }
                }
            }
            TabPanel(selected, Modifier.fillRoom()) { ChildById(model.tabs[selected].panel) }
        }
    }
}

/** A tab's news: the pack's dot, as the pack's tabs draw it. */
@Composable
private fun Badge(modifier: Modifier) {
    val dot = recipe("Tabs").part("tabsBadge")
    Box(modifier.size(dot.width, dot.height).partSurface(dot))
}

/** A TopAppBar's look, read once. */
private class TopBarLook(raw: Map<*, *>, reader: StyleReader) {
    /** census-batch-8: a background blur behind the bar's fill. */
    val backdrop = reader.backdrop(raw["backdrop"])
    val height = StyleReader.number(raw["height"]) ?: 0f
    val padding = StyleReader.edges(raw["padding"]) ?: Edges.ZERO
    val gap = StyleReader.number(raw["gap"]) ?: 0f
    val fill = reader.names.colour(raw["fill"])
    val fillSource = raw["fill"]?.let(reader::fillPaint)
    val border = reader.border(raw["border"])
    val shadow = reader.names.shadow(raw["shadow"])
    val centred = raw["align"] == "center"
    val title = reader.type(raw["title"] as? Map<*, *>)
    val subtitle = reader.type(raw["subtitle"] as? Map<*, *>)
    private val navigation = raw["navigation"] as? Map<*, *>
    val glyph = navigation?.get("glyph") as? String
    val glyphSize = StyleReader.number(navigation?.get("size"))
    val glyphColor = reader.names.colour(navigation?.get("color"))
    val buttonWidth = StyleReader.number(navigation?.get("width"))
    val buttonHeight = StyleReader.number(navigation?.get("height"))
    val buttonRadius = StyleReader.number(navigation?.get("radius")) ?: 0f
    val buttonFill = reader.names.colour(navigation?.get("fill"))
    val buttonFillSource = navigation?.get("fill")?.let(reader::fillPaint)
}

/**
 * A TopAppBar drawn by its [raw] look: its fill and edge run up under the status bar
 * ([LocalTopBarInset], a looked Scaffold top's), and below it a row at least `height` tall with its
 * padding: the navigation button (its glyph centred in its drawn box) or the leading part (t3-gaps:
 * an Avatar, an Icon or a Button holding one, at its own size), the title over its subtitle
 * (stacked with no gap, wrapping, so a larger text size grows the bar) and the actions, each a
 * Button drawn by its own look, all centred down the row and `gap` apart. The title starts after the
 * navigation button, or with `align: center` is centred on the bar. Medium and large sizes are drawn
 * only without a look.
 */
@Composable
internal fun A2uiComponentScope.LookTopAppBar(model: TopAppBarModel, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { TopBarLook(raw, StyleReader(names)) }
    val inset = LocalTopBarInset.current
    val align = if (look.centred) Justify.CENTER else Justify.START
    val p = look.padding
    Column(
        modifier
            .fillRoom()
            .designedBox("container", Corners.ZERO, look.fill, look.fillSource, look.border, look.shadow, backdrop = look.backdrop, behind = LocalBackdrop.current)
            .padding(top = inset)
            .semantics { isTraversalGroup = true },
    ) {
        BarRow(look, Modifier.fillRoom().padding(start = p.left.dp, top = p.top.dp, end = p.right.dp, bottom = p.bottom.dp)) {
            if (model.hasNavigation) NavigationButton(model, look, Modifier.layoutId(BarSlot.NAVIGATION))
            // t3-gaps: a leading part in the navigation button's place, `gap` before the title.
            else model.leading?.let { LeadingPart(it, Modifier.layoutId(BarSlot.NAVIGATION)) }
            Column(Modifier.layoutId(BarSlot.TITLE)) {
                StyledWords(model.title, look.title, Modifier.fillRoom().testTag(LookParts.TITLE).semantics { heading(); traversalIndex = -1f }, align)
                model.subtitle?.let { StyledWords(it, look.subtitle, Modifier.fillRoom().testTag(LookParts.SUBTITLE), align) }
            }
            for (action in model.actions) Draw(observeA2uiComponentState(action), Modifier.layoutId(BarSlot.ACTION))
        }
    }
}

@Composable
private fun NavigationButton(model: TopAppBarModel, look: TopBarLook, modifier: Modifier) {
    val size = look.glyphSize ?: 24f
    val drawn = rememberDrawnBox()
    Box(
        modifier
            .testTag(LookParts.NAVIGATION)
            .size((look.buttonWidth ?: size).dp, (look.buttonHeight ?: size).dp)
            .designedBox("navigation", Corners.of(look.buttonRadius), look.buttonFill, look.buttonFillSource, null, null)
            .then(model.navigationTrigger())
            .semantics { contentDescription = model.navigationName }
            .clickable(role = Role.Button, onClick = model::navigate)
            .drawnHere(drawn)
            .drawnAt(drawn)
            // Its name on its own node, so TalkBack is handed the button's role ([SpokenWords]).
            .speaksAsOne(""),
        contentAlignment = Alignment.Center,
    ) {
        LookGlyph(look.glyph ?: iconRole(model.navigationIcon), size, look.glyphColor)
    }
}

private enum class BarSlot { NAVIGATION, TITLE, ACTION }

/**
 * A top bar's row: the navigation at the start, the actions at the end, each at its own size, and the
 * title in the room between them `gap` apart (centred: in the widest room symmetric about the bar's
 * centre); the row at least `height` tall, each part centred down it.
 */
@Composable
private fun BarRow(look: TopBarLook, modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val gap = look.gap.dp.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        fun slot(m: Measurable) = m.layoutId as? BarSlot
        val navigation = measurables.firstOrNull { slot(it) == BarSlot.NAVIGATION }?.measure(loose)
        val actions = measurables.filter { slot(it) == BarSlot.ACTION }.map { it.measure(loose) }
        val width = constraints.maxWidth
        val lead = navigation?.width ?: 0
        val trail = actions.sumOf { it.width } + gap * (actions.size - 1).coerceAtLeast(0)
        val leadRoom = if (navigation != null) lead + gap else 0
        val trailRoom = if (actions.isNotEmpty()) trail + gap else 0
        val (titleStart, titleWidth) = if (look.centred) {
            val side = max(leadRoom, trailRoom)
            side to (width - side * 2).coerceAtLeast(0)
        } else {
            leadRoom to (width - leadRoom - trailRoom).coerceAtLeast(0)
        }
        val title = measurables.firstOrNull { slot(it) == BarSlot.TITLE }?.measure(Constraints(titleWidth, titleWidth, 0, constraints.maxHeight))
        val tallest = listOfNotNull(navigation, title).plus(actions).maxOfOrNull { it.height } ?: 0
        val padY = look.padding.top.dp.roundToPx() + look.padding.bottom.dp.roundToPx()
        val height = max(tallest, (look.height.dp.roundToPx() - padY).coerceAtLeast(0)).coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(width, height) {
            fun y(h: Int) = ((height - h) / 2f).roundToInt()
            navigation?.placeRelative(0, y(navigation.height))
            title?.placeRelative(titleStart, y(title.height))
            var x = width - trail
            for (a in actions) {
                a.placeRelative(x, y(a.height))
                x += a.width + gap
            }
        }
    }
}
