package com.orchel.catalog.style

import com.orchel.catalog.g1.ExactSize
import com.orchel.catalog.g1.exactSize
import com.orchel.catalog.g1.feedsExact
import com.orchel.catalog.g1.reportsExact
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.drawnAt
import com.orchel.catalog.drawnHere
import com.orchel.catalog.g1.LocalNavigationInset
import com.orchel.catalog.g1.LocalNavigationPlacement
import com.orchel.catalog.g1.NavigationPlacement
import com.orchel.catalog.g1.ownSize
import com.orchel.catalog.g2.ButtonModel
import com.orchel.catalog.g2.ErrorLine
import com.orchel.catalog.g2.PasswordStrings
import com.orchel.catalog.g2.TextFieldModel
import com.orchel.catalog.g2.TextFieldVariant
import com.orchel.catalog.g2.counterText
import com.orchel.catalog.g2.keyboard
import com.orchel.catalog.g2.lineLimits
import com.orchel.catalog.g2.passwordMask
import com.orchel.catalog.g2.isPrivate
import com.orchel.catalog.g2.rememberEchoingTextFieldState
import com.orchel.catalog.g2.textFieldContentType
import com.orchel.catalog.g4.NavigationBarModel
import com.orchel.catalog.g4.NavigationItem
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.orchel.Draw
import com.orchel.catalog.orchel.g3.OrchelBusyRing
import com.orchel.catalog.partSurface
import com.orchel.catalog.recipe
import com.orchel.catalog.rememberDrawnBox
import com.orchel.catalog.unstyled.TextInput
import com.orchel.catalog.unstyled.UnstyledButton
import com.orchel.catalog.unstyled.UnstyledTextField

/*
 * sdk-style: the three controls a `look` draws (style-vocabulary, D5's first wave). Each keeps all its
 * behaviour from the headless layer the pack drawers use (Compose foundation's clickable, selectable
 * tabs in a selectable group, the unstyled text field) and takes its whole look from `look`; what the
 * look does not say is absent. Its touch area is Compose's own: a clickable smaller than the
 * platform's minimum (48 dp) is hit and reported over that size, centred, taking no layout space and
 * never moving the drawn box. The same under every drawer set.
 */

/** The busy indicator's size inside a looked Button. */
private val BUSY_RING = 20.dp

/**
 * A Button drawn by its [raw] look: the box round its one child (`justify` and `align` centred unless
 * the look says), the child in `content`'s colour; pressed, the `pressed` partner's fill and opacity
 * (absent, a veil of `content` at the pack's pressed opacity, clipped to the box); disabled, the
 * `disabled` partner's (absent, the whole button at the pack's disabled opacity). Busy, the child
 * keeps its place unseen and the indicator turns at its centre, the box keeping its size. Its node is
 * the drawn box, which the render map also reports as `drawn`.
 */
@Composable
internal fun LookButton(model: ButtonModel, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val face = remember(raw, names) { ButtonFace(raw, StyleReader(names)) }
    // census-batch-6: inside a looked ButtonGroup, the group's inner corners, words' colour and selected partner.
    val group = LocalButtonGroupFace.current
    val shown = group?.over(face, model.selected == true) ?: face
    LookedButtonFrame(shown, model.enabled, model.onClick, modifier.semantics { if (model.busy) stateDescription = ButtonModel.BUSY }) { ink ->
        Box {
            AutoLayout(StackAxis.ROW, shown.box.copy(fill = null, border = null, shadow = null)) {
                Draw(model.label, Modifier.autoChild(ChildBox.of(model.label)).then(if (model.busy) Modifier.alpha(0f) else Modifier))
            }
            if (model.busy) Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) { OrchelBusyRing(ink, BUSY_RING) }
        }
    }
}

/** A ButtonLook read once (census-batch-6: a Button's, a SplitButton part's): its box, its content colour and its two partners. */
internal class ButtonFace(val box: BoxSpec, val content: Color?, val pressed: StateSpec?, val disabled: StateSpec?) {
    constructor(raw: Map<*, *>, reader: StyleReader) : this(
        reader.box(raw, Justify.CENTER, CrossAlign.CENTER),
        reader.names.colour(raw["content"]),
        reader.state(raw["pressed"]),
        reader.state(raw["disabled"]),
    )

    fun copy(box: BoxSpec = this.box, content: Color? = this.content) = ButtonFace(box, content, pressed, disabled)
}

/**
 * A looked button's frame ([face]): the box round [inner] (given the ink it draws in); pressed, the
 * `pressed` partner's fill, shadow and opacity (absent, a veil of the content at the pack's pressed
 * opacity, clipped to the box); disabled, the `disabled` partner's (absent, the whole button at the
 * pack's disabled opacity). Its node is the drawn box, reported as [part] and as `drawn`.
 */
@Composable
internal fun LookedButtonFrame(
    face: ButtonFace,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    part: String? = "container",
    interactions: MutableInteractionSource = remember { MutableInteractionSource() },
    inner: @Composable (ink: Color) -> Unit,
) {
    val box = face.box
    val pressedLook = face.pressed
    val disabledLook = face.disabled
    val pressed by interactions.collectIsPressedAsState()
    val opacity = LocalOrchelTokens.current.opacity
    val ink = face.content ?: LocalOrchelContentColor.current
    val fill = when {
        !enabled -> disabledLook?.fill ?: box.fill
        pressed && pressedLook != null -> pressedLook.fill ?: box.fill
        else -> box.fill
    }
    val fillSource = when {
        !enabled && disabledLook?.fill != null -> disabledLook.fillSource
        pressed && pressedLook?.fill != null -> pressedLook.fillSource
        else -> box.fillSource
    }
    // census-batch-1: a state's shadow in its place (a pressed button that sinks, a disabled one that is flat).
    val shadow = when {
        !enabled -> disabledLook?.shadow ?: box.shadow
        pressed && pressedLook != null -> pressedLook.shadow ?: box.shadow
        else -> box.shadow
    }
    val alpha = when {
        !enabled -> disabledLook?.opacity ?: if (disabledLook == null) opacity.disabled else 1f
        pressed && pressedLook != null -> pressedLook.opacity ?: 1f
        else -> 1f
    }
    val shape = box.radius.shape()
    val veil = pressed && pressedLook == null && enabled
    val drawn = rememberDrawnBox()
    val ring = packFocusRing("Button", "container")
    val exact = remember { ExactSize() }
    // Its parts' words said on the button's own node, so TalkBack is handed its role ([SpokenWords]).
    val words = remember { SpokenWords() }
    UnstyledButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            // census-batch-2: the pack's focus ring outside the box, on keyboard or switch-access focus only.
            .lookFocusRing(focusVisible(interactions), ring, box.radius)
            .lookOpacity(alpha)
            .styledBox(box.copy(fill = fill, fillSource = fillSource, shadow = shadow), part)
            .drawWithContent {
                drawContent()
                if (veil) drawOutline(shape.createOutline(size, layoutDirection, this), ink.copy(alpha = opacity.pressed))
            }
            .drawnHere(drawn)
            .drawnAt(drawn)
            .reportsExact(exact),
        interactionSource = interactions,
        inner = Modifier.speaksAsOne(words.texts, words.descriptions),
    ) {
        // The content's exact size handed to the frame's parent (the proof gate): the frame hugs it.
        ExactCentred(Modifier.feedsExact(exact)) {
            CompositionLocalProvider(LocalOrchelContentColor provides ink, LocalContentColor provides ink, LocalSpokenWords provides words) { inner(ink) }
        }
    }
}

/** One item's indicator box: its size, padding inside, radius, fill and (census-batch-1) shadow. */
private class IndicatorSpec(val width: Float?, val height: Float?, val padding: Edges, val radius: Float, val fill: Color?, val fillSource: FillPaint?, val shadow: ShadowSpec?)

/**
 * A looked NavigationBar's rail (census-batch-2, `rail`): its [width], the [gap] between its items and
 * its [padding]; absent, 80 dp, the look's `gap` and 12 dp at the top.
 */
private class RailSpec(val width: Float, val gap: Float, val padding: Edges)

/** A NavigationBar's look, read once; each `selected` partner replaces the keys it gives. */
private class BarLook(raw: Map<*, *>, reader: StyleReader) {
    /** census-batch-8: a background blur behind the bar's fill. */
    val backdrop = reader.backdrop(raw["backdrop"])
    val height = StyleReader.number(raw["height"])
    val padding = StyleReader.edges(raw["padding"]) ?: Edges.ZERO
    val fill = reader.names.colour(raw["fill"])
    val fillSource = raw["fill"]?.let(reader::fillPaint)
    val border = reader.border(raw["border"])
    val shadow = reader.names.shadow(raw["shadow"])
    val align = StyleReader.crossAlign(raw["align"]) ?: CrossAlign.CENTER
    val gap = StyleReader.number(raw["gap"]) ?: 0f
    private val item = raw["item"] as? Map<*, *>
    private val besideItem = item?.get("layout") == "beside"
    private val besideSelected = ((item?.get("selected") as? Map<*, *>)?.get("layout") as? String)?.let { it == "beside" } ?: besideItem
    fun beside(selected: Boolean) = if (selected) besideSelected else besideItem

    /** census-batch-2: an item's `pressed` partner (its indicator's fill and shadow, the item's opacity); absent, the veil. */
    val pressed = reader.state(item?.get("pressed"))
    private val railRaw = raw["rail"] as? Map<*, *>
    val rail = RailSpec(
        width = StyleReader.number(railRaw?.get("width")) ?: RAIL_WIDTH,
        gap = StyleReader.number(railRaw?.get("gap")) ?: gap,
        padding = StyleReader.edges(railRaw?.get("padding")) ?: Edges(RAIL_TOP, 0f, 0f, 0f),
    )
    private val indicatorRaw = raw["indicator"] as? Map<*, *>
    private val indicatorSelectedRaw = indicatorRaw?.get("selected") as? Map<*, *>
    val indicator = indicator(indicatorRaw, null, reader)
    val indicatorSelected = indicator(indicatorSelectedRaw, indicator, reader)
    private val iconRaw = raw["icon"] as? Map<*, *>
    private val iconSelectedRaw = iconRaw?.get("selected") as? Map<*, *>
    val iconSize = StyleReader.number(iconRaw?.get("size")) ?: 24f
    val iconColor = reader.names.colour(iconRaw?.get("color"))
    val iconSelectedColor = reader.names.colour(iconSelectedRaw?.get("color")) ?: iconColor
    val iconSelectedFilled = iconSelectedRaw?.get("filled") == true
    private val labelRaw = raw["label"] as? Map<*, *>
    val label = reader.type(labelRaw)
    val labelSelected = reader.type(labelRaw?.get("selected") as? Map<*, *>, labelRaw)

    private fun indicator(raw: Map<*, *>?, over: IndicatorSpec?, reader: StyleReader): IndicatorSpec = IndicatorSpec(
        width = StyleReader.number(raw?.get("width")) ?: over?.width,
        height = StyleReader.number(raw?.get("height")) ?: over?.height,
        padding = StyleReader.edges(raw?.get("padding")) ?: over?.padding ?: Edges.ZERO,
        radius = StyleReader.number(raw?.get("radius")) ?: over?.radius ?: 0f,
        fill = reader.names.colour(raw?.get("fill")) ?: over?.fill,
        fillSource = raw?.get("fill")?.let(reader::fillPaint) ?: over?.fillSource,
        shadow = reader.names.shadow(raw?.get("shadow")) ?: over?.shadow,
    )
}

/** A looked rail with no `rail.width` (Material's navigation rail) and its top padding with no `rail.padding`. */
private const val RAIL_WIDTH = 80f
private const val RAIL_TOP = 12f

/**
 * A NavigationBar drawn by its [raw] look. At compact width the bar: its ground (`fill`, `border`)
 * runs under the bottom inset ([LocalNavigationInset]); above it the bar's `height` (its least: a larger
 * text size grows it, as it grows an indicator past its `width` and `height`) with its `padding` inside,
 * the items sharing the padded width ([shareByNeed]), each a tab of the padded height with its
 * indicator, icon and label placed by its `layout` (`beside`: the label beside the icon inside the
 * indicator). census-batch-2: as a Scaffold's navigation where the pack's own bar becomes a rail
 * (medium width and wider), the rail ([LookNavigationRail]).
 */
@Composable
internal fun LookNavigationBar(model: NavigationBarModel, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { BarLook(raw, StyleReader(names)) }
    if (LocalNavigationPlacement.current != NavigationPlacement.BAR) return LookNavigationRail(model, look, modifier)
    val count = model.items.size
    val inset = LocalNavigationInset.current
    val p = look.padding
    Layout(
        content = {
            model.items.forEachIndexed { i, item ->
                LookNavigationItem(model, i, item, look, Modifier.semantics { collectionItemInfo = CollectionItemInfo(0, 1, i, 1) })
            }
        },
        modifier = modifier.fillRoom()
            .designedBox("container", Corners.ZERO, look.fill, look.fillSource, look.border, look.shadow, backdrop = look.backdrop, behind = LocalBackdrop.current)
            .padding(bottom = inset)
            // Its `height` is its least: labels a larger text size makes taller grow the bar, never clipped.
            .then(if (look.height != null) Modifier.heightIn(min = look.height.dp) else Modifier)
            // The padding in exact px, rounded once with the items' height (the proof gate).
            .exactPadding(p)
            .selectableGroup()
            .semantics { collectionInfo = CollectionInfo(1, count) },
    ) { items, constraints ->
        val total = constraints.maxWidth
        val widths = shareByNeed(total, IntArray(items.size) { items[it].minIntrinsicWidth(constraints.maxHeight) })
        val tallest = items.indices.maxOfOrNull { items[it].minIntrinsicHeight(widths[it]) } ?: 0
        val height = tallest.coerceIn(constraints.minHeight, constraints.maxHeight)
        val placed = items.mapIndexed { i, item -> item.measure(Constraints.fixed(widths[i], height)) }
        layout(total, height) {
            var x = 0
            for (p in placed) {
                p.placeRelative(x, 0)
                x += p.width
            }
        }
    }
}

/**
 * census-batch-2: a looked NavigationBar as a rail at the window's start, as tall as the Scaffold gives
 * it: the bar's fill, edge and shadow on a column `rail.width` wide (its edge turned with it: the bar's
 * top edge, facing the content, is the rail's end edge), `rail.padding` inside, the items stacked from
 * the top `rail.gap` apart, each the rail's inner width and as tall as it needs, with the look's item,
 * indicator, icon and label values (one column of one item per row to the screen reader).
 */
@Composable
private fun LookNavigationRail(model: NavigationBarModel, look: BarLook, modifier: Modifier) {
    val count = model.items.size
    val rail = look.rail
    val p = rail.padding
    val edge = look.border?.let { b -> b.copy(widths = Edges(top = b.widths.left, right = b.widths.top, bottom = b.widths.right, left = b.widths.bottom)) }
    ExactColumn(
        modifier
            .width(rail.width.dp)
            .designedBox("container", Corners.ZERO, look.fill, look.fillSource, edge, look.shadow)
            .exactPadding(p)
            .selectableGroup()
            .semantics { collectionInfo = CollectionInfo(count, 1) },
        gap = rail.gap,
        align = CrossAlign.CENTER,
    ) {
        model.items.forEachIndexed { i, item ->
            LookNavigationItem(model, i, item, look, Modifier.fillRoom().semantics { collectionItemInfo = CollectionItemInfo(i, 1, 0, 1) })
        }
    }
}

/**
 * The bar's [total] width shared among its items: equal shares while every item's [needs] (its least
 * width, its longest word and its indicator) fit one; else each item that needs more than an equal
 * share of what is left takes what it needs and the others share the rest equally, as iOS lets a
 * selected item's indicator grow to hold its label. Where the needs together pass [total], equal shares.
 */
internal fun shareByNeed(total: Int, needs: IntArray): IntArray {
    val n = needs.size
    if (n == 0) return IntArray(0)
    val equal = IntArray(n) { total / n + if (it < total % n) 1 else 0 }
    val taken = BooleanArray(n)
    var left = total
    var free = n
    while (free > 0) {
        val share = left / free
        val over = (0 until n).filter { !taken[it] && needs[it] > share }
        if (over.isEmpty()) break
        for (i in over) {
            taken[i] = true
            left -= needs[i]
            free--
        }
    }
    if (left < 0 || free == 0 || (0 until n).none { taken[it] }) return equal
    val shared = (0 until n).filter { !taken[it] }
    return IntArray(n) { i ->
        if (taken[i]) needs[i] else shared.indexOf(i).let { at -> left / free + if (at < left % free) 1 else 0 }
    }
}

/**
 * One destination: its indicator holding its icon (and its label, `beside`), its label under it
 * otherwise. Pressed (census-batch-2), the item's `pressed` partner (the indicator's fill and shadow,
 * the item's opacity), else a veil of the label's colour at the pack's pressed opacity on the
 * indicator; on keyboard or switch-access focus the pack's focus ring outside the indicator.
 */
@Composable
private fun LookNavigationItem(model: NavigationBarModel, i: Int, item: NavigationItem, look: BarLook, modifier: Modifier) {
    val selected = i == model.selection.index
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val recipe = recipe("NavigationBar", states = setOf(if (selected) "selected" else "unselected"))
    val beside = look.beside(selected)
    val vertical = when (look.align) {
        CrossAlign.START, CrossAlign.BASELINE -> Justify.START
        CrossAlign.END -> Justify.END
        CrossAlign.CENTER -> Justify.CENTER
    }
    val base = if (selected) look.indicatorSelected else look.indicator
    val pressedLook = look.pressed
    val indicator = if (pressed && pressedLook != null) {
        IndicatorSpec(base.width, base.height, base.padding, base.radius, pressedLook.fill ?: base.fill, if (pressedLook.fill != null) pressedLook.fillSource else base.fillSource, pressedLook.shadow ?: base.shadow)
    } else base
    val label = if (selected) look.labelSelected else look.label
    val tint = (if (selected) look.iconSelectedColor else look.iconColor) ?: LocalOrchelContentColor.current
    val opacity = LocalOrchelTokens.current.opacity
    val corners = Corners.of(indicator.radius)
    val ring = packFocusRing("NavigationBar", "items")
    // The item's parts in exact px (the proof gate): its indicator, the gap and its label stack as the Canvas's.
    ExactColumn(
        modifier
            .lookOpacity(if (pressed && pressedLook != null) pressedLook.opacity ?: 1f else 1f)
            .selectable(
                selected = selected,
                onClick = { model.choose(i) },
                role = Role.Tab,
                interactionSource = interactions,
                // census-batch-2: the look's press (its partner or the veil), never the pack's overlay.
                indication = null,
            )
            // Its label on its own node, so TalkBack is handed the tab's role ([SpokenWords]).
            .speaksAsOne(item.label),
        gap = if (beside) 0f else look.gap,
        align = CrossAlign.CENTER,
        justify = vertical,
    ) {
        val sized = Modifier
            .lookFocusRing(focusVisible(interactions), ring, corners)
            // Reported once, by the first item's drawing, as the render map reports a part drawn more than once.
            .then(designedIndicator(indicator, report = i == 0))
            .pressVeil(pressed && pressedLook == null, corners.shape(), label.color ?: tint, opacity.pressed)
        // Its `width` and `height` are its least: a label a larger text size makes wider grows it, never cut.
        val box = remember(indicator) {
            BoxSpec(minWidth = indicator.width ?: 0f, minHeight = indicator.height ?: 0f, padding = indicator.padding, justify = Justify.CENTER, align = CrossAlign.CENTER)
        }
        AutoLayout(StackAxis.STACK, box, sized) {
            if (beside) {
                ExactRow(gap = look.gap, align = CrossAlign.CENTER) {
                    NavigationGlyph(item, look.iconSize, tint, selected && look.iconSelectedFilled, recipe)
                    StyledWords(item.label, label)
                }
            } else {
                NavigationGlyph(item, look.iconSize, tint, selected && look.iconSelectedFilled, recipe)
            }
        }
        if (!beside) StyledWords(item.label, label)
    }
}

/** An indicator's box (census-batch-1): its shadow, fill and shape, reported as `items` where [report]. */
private fun designedIndicator(indicator: IndicatorSpec, report: Boolean): Modifier {
    val corners = Corners.of(indicator.radius)
    return Modifier.designedBox(if (report) "items" else null, corners, indicator.fill, indicator.fillSource, null, indicator.shadow)
}

/** An item's icon in its colour, with the pack's dot where the item has news (the look does not style the badge). */
@Composable
private fun NavigationGlyph(item: NavigationItem, size: Float, tint: Color, filled: Boolean, recipe: com.orchel.catalog.Recipe) {
    val relay = remember { ExactSize() }
    Box(Modifier.reportsExact(relay)) {
        val painter = if (item.icon.isNotEmpty()) catalogIcon(item.icon, size.dp, filled) else null
        if (painter != null) Image(painter, contentDescription = null, modifier = Modifier.exactSize(size, size).feedsExact(relay), colorFilter = ColorFilter.tint(tint))
        if (item.badge) {
            val dot = recipe.part("itemsBadge")
            Box(Modifier.align(Alignment.TopEnd).size(dot.width, dot.height).partSurface(dot))
        }
    }
}

/** A TextField look's partner in one state: its fill, border and the four text colours. */
private class FieldPartner(val fill: Color?, val border: BorderSpec?, val text: Color?, val placeholder: Color?, val label: Color?, val supporting: Color?, val fillSource: FillPaint?) {
    companion object {
        fun of(raw: Any?, reader: StyleReader): FieldPartner? {
            val map = raw as? Map<*, *> ?: return null
            val n = reader.names
            return FieldPartner(n.colour(map["fill"]), reader.border(map["border"]), n.colour(map["text"]), n.colour(map["placeholder"]), n.colour(map["label"]), n.colour(map["supporting"]), map["fill"]?.let(reader::fillPaint))
        }
    }
}

/** A TextField's look, read once. */
private class FieldLook(raw: Map<*, *>, reader: StyleReader) {
    val box = reader.box(raw)
    val text = reader.type(raw["text"] as? Map<*, *>)
    val placeholder = reader.type(raw["placeholder"] as? Map<*, *>)
    val label = reader.type(raw["label"] as? Map<*, *>)

    /** A look that says no `label` draws none: what it does not say is absent (the field still reads its label). */
    val labelled = raw["label"] is Map<*, *>
    val supporting = reader.type(raw["supporting"] as? Map<*, *>)
    val leading = reader.icon(raw["leading"] as? Map<*, *>)
    val trailing = reader.icon(raw["trailing"] as? Map<*, *>)
    val focused = FieldPartner.of(raw["focused"], reader)
    val error = FieldPartner.of(raw["error"], reader)
    val disabled = FieldPartner.of(raw["disabled"], reader)
}

/**
 * A TextField drawn by its [raw] look: the box (the container's keys) holding the leading icon, a
 * column of the label (when the look says `label`; else it is only spoken) over the input (or its
 * placeholder) taking the rest, and a password's show and hide control in the `trailing` style;
 * under the box at its width the supporting text (the error in its place, announced) and the
 * `maxLength` counter, with no space added. The partner in effect is
 * `disabled`, else `error` while invalid, else `focused` while focused, each giving the fill, border
 * and four text colours over the base. The caret is the focused border's colour, else the text's. It
 * keeps the field's input, focus, keyboard, `variant`, `error`, `action` and what is spoken: the label
 * names the field. A box field (`boxes`) keeps the pack's drawing.
 */
@Composable
internal fun LookTextField(model: TextFieldModel, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { FieldLook(raw, StyleReader(names)) }
    val focus = LocalFocusManager.current
    val state = rememberEchoingTextFieldState(model.value, model.variant.isPrivate, model.onChange)
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    // census-batch-2: the field keeps its own `focused` partner; the ring is beside it, on keyboard focus only.
    val ringShown = focusVisible(interactions)
    val ring = packFocusRing("TextField", "container")
    var revealed by rememberSaveable { mutableStateOf(false) }
    val invalid = model.contract.invalid
    val partner = when {
        !model.enabled -> look.disabled
        invalid -> look.error
        focused -> look.focused
        else -> null
    }
    val fallback = LocalOrchelContentColor.current
    val box = look.box.copy(
        fill = partner?.fill ?: look.box.fill,
        fillSource = if (partner?.fill != null) partner.fillSource else look.box.fillSource,
        border = partner?.border ?: look.box.border,
        // The field's own width keys are the whole field's; the box fills it.
        width = if (look.box.width != null) StyleLength.Fill else null,
        minWidth = 0f,
        grow = null,
    )
    val textType = look.text.copy(color = partner?.text ?: look.text.color)
    val placeholderType = look.placeholder.copy(color = partner?.placeholder ?: look.placeholder.color)
    val labelType = look.label.copy(color = partner?.label ?: look.label.color)
    val supportingType = look.supporting.copy(color = partner?.supporting ?: look.supporting.color)
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val textStyle = remember(textType, density, fallback, direction) { styledTextStyle(textType, Justify.START, density, fallback, direction) }
    val caret = (look.focused?.border?.color ?: textStyle.color).takeIf { it != Color.Unspecified } ?: fallback
    val glyph = model.icon ?: iconRole("search").takeIf { model.variant == TextFieldVariant.SEARCH }
    val max = model.maxLength
    val help = model.help
    val outer = modifier
        .ownSize(width = look.box.width != StyleLength.Fill, height = true)
        .then(
            when (val w = look.box.width) {
                is StyleLength.Fixed -> Modifier.width(maxOf(w.dp, look.box.minWidth).dp)
                StyleLength.Fill -> Modifier.fillRoom()
                null -> if (look.box.minWidth > 0f) Modifier.widthIn(min = look.box.minWidth.dp) else Modifier
            },
        )
        .textFieldContentType(model.variant)
        .then(if (look.labelled) Modifier else Modifier.semantics { contentDescription = model.label })
    UnstyledTextField(
        state = state,
        modifier = outer,
        enabled = model.enabled,
        readOnly = model.readOnly,
        cursorBrush = SolidColor(caret),
        selectionColors = TextSelectionColors(handleColor = caret, backgroundColor = caret.copy(alpha = 0.4f)),
        textStyle = textStyle,
        lineLimits = model.variant.lineLimits,
        inputTransformation = max?.let { InputTransformation.maxLength(it) },
        // t3-gaps: the typed words (and a read-only field's value) are drawn as typed, never in the text style's
        // case, as on iOS; the label, placeholder and supporting or error text take theirs.
        outputTransformation = passwordMask(model.variant, revealed),
        keyboardOptions = model.variant.keyboard,
        onKeyboardAction = { if (!model.submit() && model.variant != TextFieldVariant.LONG_TEXT) focus.clearFocus() },
        interactionSource = interactions,
    ) {
        Column(if (look.box.width == null) Modifier.width(IntrinsicSize.Max) else Modifier.fillRoom()) {
            AutoLayout(StackAxis.ROW, box, Modifier.lookFocusRing(ringShown, ring, box.radius).styledBox(box)) {
                if (glyph != null) FieldGlyph(glyph, look.leading, fallback)
                Column(Modifier.autoChild(ChildBox(1f, false, false))) {
                    if (look.labelled) StyledWords(model.label, labelType)
                    // The placeholder sizes the input with the text: one that wraps at a larger text size grows the box, never cut.
                    Box(Modifier.fillRoom()) {
                        val placeholder = model.placeholder
                        if (placeholder != null && state.text.isEmpty()) StyledWords(placeholder, placeholderType, Modifier.fillRoom())
                        TextInput(Modifier.fillRoom())
                    }
                }
                if (model.variant == TextFieldVariant.PASSWORD) {
                    UnstyledButton(
                        onClick = { revealed = !revealed },
                        modifier = Modifier.semantics { contentDescription = if (revealed) PasswordStrings.HIDE else PasswordStrings.SHOW },
                        inner = Modifier.speaksAsOne(""),
                    ) {
                        FieldGlyph(iconRole(if (revealed) "visibilityOff" else "visibility"), look.trailing, fallback)
                    }
                }
            }
            if (help != null || max != null) {
                Row(Modifier.fillRoom()) {
                    val helpModifier = Modifier.weight(1f)
                    if (invalid && help != null) {
                        val drawn = cased(help, supportingType.case)
                        ErrorLine(help, styledTextStyle(supportingType, Justify.START, density, fallback, direction), helpModifier.readAsWritten(help, drawn), drawn)
                    }
                    else StyledWords(help.orEmpty(), supportingType, helpModifier)
                    if (max != null) StyledWords(counterText(state.text.length, max), supportingType)
                }
            }
        }
    }
}

@Composable
private fun FieldGlyph(name: String, spec: IconSpec, fallback: Color) {
    val size = (spec.size ?: 24f).dp
    val painter = catalogIcon(name, size) ?: return
    Image(painter, contentDescription = null, modifier = Modifier.size(size), colorFilter = ColorFilter.tint(spec.color ?: fallback))
}
