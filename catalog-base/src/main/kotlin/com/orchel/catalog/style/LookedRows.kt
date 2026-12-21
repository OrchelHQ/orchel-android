package com.orchel.catalog.style

import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.drawnAt
import com.orchel.catalog.drawnHere
import com.orchel.catalog.g1.ListItemSpec
import com.orchel.catalog.g1.ownSize
import com.orchel.catalog.g4.G4Strings
import com.orchel.catalog.g4.SearchBarModel
import com.orchel.catalog.g4.rememberEchoedTextState
import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.orchel.Draw
import com.orchel.catalog.rememberDrawnBox
import com.orchel.catalog.unstyled.UnstyledButton

/*
 * census-batch-4: ListItem and SearchBar drawn by their `look`, as looked-controls draws the toggles: the
 * behaviour, what is spoken and the touch area kept, the look's values in place of the pack's, what the
 * look does not say absent. The same under every drawer set.
 */

/** The test tags of census-batch-4's looked parts (with [LookParts]), which a ruler finds under the control's node. */
object RowLookParts {
    const val OVERLINE = "look.overline"
    const val HEADLINE = "look.headline"
    const val SUPPORTING = "look.supporting"
    const val TILE = "look.tile"
    const val CHEVRON = "look.chevron"
    const val FIELD = "look.field"
    const val QUERY = "look.query"
    const val PLACEHOLDER = "look.placeholder"
    const val CLEAR = "look.clear"
}

/** A glyph's look with its own `glyph` (census-batch-4: a chevron, a search or clear glyph). */
private class GlyphLook(raw: Map<*, *>?, reader: StyleReader) {
    val glyph = raw?.get("glyph") as? String
    val size = StyleReader.number(raw?.get("size"))
    val color = reader.names.colour(raw?.get("color"))
}

/** A ListItem's look, read once: the row's box, its words, the tile, the chevron and its partners. */
private class ListItemLook(raw: Map<*, *>, reader: StyleReader) {
    val box = BoxSpec(
        // The row spans its parent, as every pack's row does; the look has no width.
        width = StyleLength.Fill,
        minHeight = StyleReader.number(raw["minHeight"]) ?: 0f,
        padding = StyleReader.edges(raw["padding"]) ?: Edges.ZERO,
        gap = StyleReader.number(raw["gap"]) ?: 0f,
        align = if (raw["align"] == "start") CrossAlign.START else CrossAlign.CENTER,
        fill = reader.names.colour(raw["fill"]),
        fillSource = raw["fill"]?.let(reader::fillPaint),
        radius = Corners.of(StyleReader.number(raw["radius"]) ?: 0f),
        border = reader.border(raw["border"]),
        shadow = reader.names.shadow(raw["shadow"]),
    )
    val overline = reader.type(raw["overline"] as? Map<*, *>)
    val headline = reader.type(raw["headline"] as? Map<*, *>)
    val supporting = reader.type(raw["supporting"] as? Map<*, *>)
    val textGap = StyleReader.number(raw["textGap"]) ?: 0f
    private val tile = raw["tile"] as? Map<*, *>
    val tileSize = StyleReader.number(tile?.get("size"))
    val tileRadius = StyleReader.number(tile?.get("radius")) ?: 0f
    val tileFill = reader.names.colour(tile?.get("fill"))
    val tileFillSource = tile?.get("fill")?.let(reader::fillPaint)
    val tileIcon = reader.icon(tile?.get("icon") as? Map<*, *>)
    val chevron = GlyphLook(raw["chevron"] as? Map<*, *>, reader)
    private val selected = raw["selected"] as? Map<*, *>
    val selectedFill = reader.names.colour(selected?.get("fill"))
    val selectedFillSource = selected?.get("fill")?.let(reader::fillPaint)
    val selectedBorder = if (selected?.containsKey("border") == true) reader.border(selected["border"]) else null
    val selectedShadow = if (selected?.containsKey("shadow") == true) reader.names.shadow(selected["shadow"] ?: "none") ?: ShadowSpec.NONE else null
    val selectedOverline = reader.names.colour(selected?.get("overline"))
    val selectedHeadline = reader.names.colour(selected?.get("headline"))
    val selectedSupporting = reader.names.colour(selected?.get("supporting"))
    val selectedIcon = reader.names.colour(selected?.get("icon"))
    val pressed = reader.state(raw["pressed"])
    val disabled = reader.state(raw["disabled"])
}

/** The words of a looked row take what the row leaves. */
private val ROW_WORDS = ChildBox(1f, false, false)

/**
 * A looked row's swipe (census-batch-4): the pack's own swipe drawing round the row ([cell], given the
 * modifier the row's node takes and the long press that opens the pack's menu of the actions, or null).
 * [shape] is the row's, which the swipe clips to.
 */
typealias LookSwipe = @Composable (swipe: com.orchel.catalog.g1.SwipeSpec, shape: androidx.compose.ui.graphics.Shape, modifier: Modifier, cell: @Composable (Modifier, (() -> Unit)?) -> Unit) -> Unit

/**
 * A ListItem drawn by its [raw] look: a row spanning its parent (the look's least height, padding, gap,
 * fill, radius, edge and shadow) holding its leading part (the `leading` component, or the `icon` glyph
 * in the look's tile), its words in a column taking the rest (overline, headline and supporting text,
 * `textGap` apart, the headline and supporting text clamped to `headlineLines` and `supportingLines`
 * with an ellipsis) and its trailing part (the `trailing` component, or the look's chevron), the parts
 * centred across the row or at its top (`align: start`). Selected, the `selected` partner's fill, edge,
 * shadow and colours; pressed, the `pressed` partner (absent, a veil of the headline's colour at the
 * pack's pressed opacity, clipped to the row); on keyboard focus the pack's ring outside it. It keeps its
 * action (one button whose name merges its words; Enter too), the trailing Button's action and the
 * swipe actions as custom actions, the swipe itself in the pack's own drawing ([swiped]), `selected` as
 * read. Disabled, it takes no press, raises nothing, is announced disabled, and draws the `disabled`
 * partner (absent, the whole row at the pack's disabled opacity).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun A2uiComponentScope.LookListItem(spec: ListItemSpec, raw: Map<*, *>, modifier: Modifier, swiped: LookSwipe) {
    val names = currentStyleNames()
    val look = remember(raw, names) { ListItemLook(raw, StyleReader(names)) }
    val interactions = remember { MutableInteractionSource() }
    val pressedNow by interactions.collectIsPressedAsState()
    val enabled = spec.enabled
    val pressed = pressedNow && enabled
    val selected = spec.selected
    val pressedLook = look.pressed
    val disabledLook = look.disabled
    val fill = when {
        !enabled && disabledLook?.fill != null -> disabledLook.fill
        pressed && pressedLook?.fill != null -> pressedLook.fill
        selected && look.selectedFill != null -> look.selectedFill
        else -> look.box.fill
    }
    val fillSource = when {
        !enabled && disabledLook?.fill != null -> disabledLook.fillSource
        pressed && pressedLook?.fill != null -> pressedLook.fillSource
        selected && look.selectedFill != null -> look.selectedFillSource
        else -> look.box.fillSource
    }
    val baseShadow = if (selected) look.selectedShadow ?: look.box.shadow else look.box.shadow
    val shadow = when {
        !enabled -> disabledLook?.shadow ?: baseShadow
        pressed && pressedLook != null -> pressedLook.shadow ?: baseShadow
        else -> baseShadow
    }
    val border = if (selected) look.selectedBorder ?: look.box.border else look.box.border
    val box = look.box.copy(fill = fill, fillSource = fillSource, shadow = shadow, border = border)
    val headline = look.headline.copy(color = (if (selected) look.selectedHeadline else null) ?: look.headline.color)
    val overline = look.overline.copy(color = (if (selected) look.selectedOverline else null) ?: look.overline.color)
    val supporting = look.supporting.copy(color = (if (selected) look.selectedSupporting else null) ?: look.supporting.color)
    val iconColour = (if (selected) look.selectedIcon else null)
    val ink = headline.color ?: LocalOrchelContentColor.current
    val alpha = when {
        !enabled -> disabledAlpha(false, disabledLook)
        pressed && pressedLook != null -> pressedLook.opacity ?: 1f
        else -> 1f
    }
    val shape = box.radius.shape()
    val ring = packFocusRing("ListItem", "container")
    val ringShown = focusVisible(interactions)
    val drawn = rememberDrawnBox()
    val onClick = spec.onClick?.takeIf { enabled }
    val actions = if (enabled) spec.customActions else emptyList()
    val scope = this
    val region = LocalRegionNode.current?.takeIf { it.type == "ListItem" }
    val cell: @Composable (Modifier, (() -> Unit)?) -> Unit = { outer, longPress ->
        val target = when {
            !enabled -> Modifier.semantics(mergeDescendants = true) {
                if (spec.onClick != null) role = Role.Button
                disabled()
            }
            onClick != null -> Modifier.combinedClickable(interactionSource = interactions, indication = null, role = Role.Button, onLongClick = longPress, onClick = onClick)
            longPress != null -> Modifier.semantics(mergeDescendants = true) {}.combinedClickable(interactionSource = interactions, indication = null, onLongClick = longPress, onClick = {})
            else -> Modifier.semantics(mergeDescendants = true) {}
        }
        AutoLayout(
            StackAxis.ROW,
            box,
            outer
                .then(target)
                .then(if (actions.isNotEmpty()) Modifier.semantics { customActions = actions } else Modifier)
                // census-batch-2: the pack's focus ring outside the row, on keyboard or switch-access focus only.
                .lookFocusRing(ringShown, ring, box.radius)
                .lookOpacity(alpha)
                .styledBox(box)
                .pressVeil(pressed && pressedLook == null, shape, ink, LocalOrchelTokens.current.opacity.pressed)
                .drawnHere(drawn)
                .drawnAt(drawn),
            // one-layout-engine: the item's row is its own node in its region, laid out with it.
            node = region,
        ) {
            val leading = spec.leading
            val icon = spec.icon
            when {
                leading != null -> observeA2uiComponentState(leading).let { Draw(it, Modifier.autoChild(ChildBox.of(it))) }
                icon != null -> ListTile(icon, look, iconColour)
            }
            Column(Modifier.autoChild(ROW_WORDS), verticalArrangement = Arrangement.spacedBy(look.textGap.dp)) {
                // Each line spans the words' column, as the canvas draws a row's text boxes.
                spec.overline?.let { StyledWords(it, overline, Modifier.fillRoom().testTag(RowLookParts.OVERLINE)) }
                StyledWords(spec.headline, headline, Modifier.fillRoom().testTag(RowLookParts.HEADLINE), maxLines = spec.headlineLines)
                spec.supporting?.let { StyledWords(it, supporting, Modifier.fillRoom().testTag(RowLookParts.SUPPORTING), maxLines = spec.supportingLines) }
            }
            val trailing = spec.trailing
            when {
                trailing != null -> scope.observeA2uiComponentState(trailing).let { Draw(it, Modifier.autoChild(ChildBox.of(it))) }
                spec.chevron -> LookGlyph(look.chevron.glyph ?: iconRole("chevronRight"), look.chevron.size, iconColour ?: look.chevron.color, Modifier.testTag(RowLookParts.CHEVRON))
            }
        }
    }
    val swipe = spec.swipe
    if (swipe == null || !enabled) return cell(modifier, null)
    swiped(swipe, shape, modifier, cell)
}

/** The row's `icon` in the look's tile: its square, radius and fill (none: the bare glyph), the glyph centred in it. */
@Composable
private fun ListTile(icon: String, look: ListItemLook, selectedColour: Color?) {
    val glyph = look.tileIcon.size ?: 24f
    val side = look.tileSize ?: glyph
    val corners = Corners.of(look.tileRadius)
    Box(
        Modifier.testTag(RowLookParts.TILE).size(side.dp).designedBox("leading", corners, look.tileFill, look.tileFillSource, null, null),
        contentAlignment = Alignment.Center,
    ) {
        LookGlyph(icon, glyph, selectedColour ?: look.tileIcon.color, Modifier.testTag(LookParts.ICON))
    }
}

/** A SearchBar look's partner in one state (`focused`, `disabled`): each key given replaces the field's. */
private class SearchPartner(
    val fill: Color?,
    val fillSource: FillPaint?,
    val border: BorderSpec?,
    val shadow: ShadowSpec?,
    val text: Color?,
    val placeholder: Color?,
    val icon: Color?,
    val opacity: Float?,
) {
    companion object {
        fun of(raw: Any?, reader: StyleReader): SearchPartner? {
            val map = raw as? Map<*, *> ?: return null
            val n = reader.names
            return SearchPartner(
                n.colour(map["fill"]),
                map["fill"]?.let(reader::fillPaint),
                reader.border(map["border"]),
                if (map.containsKey("shadow")) n.shadow(map["shadow"] ?: "none") ?: ShadowSpec.NONE else null,
                n.colour(map["text"]),
                n.colour(map["placeholder"]),
                n.colour(map["icon"]),
                StyleReader.number(map["opacity"]),
            )
        }
    }
}

/** A SearchBar's look, read once. */
private class SearchBarLook(raw: Map<*, *>, reader: StyleReader) {
    val box = BoxSpec(
        width = StyleReader.length(raw["width"]),
        minHeight = StyleReader.number(raw["minHeight"]) ?: 0f,
        padding = StyleReader.edges(raw["padding"]) ?: Edges.ZERO,
        gap = StyleReader.number(raw["gap"]) ?: 0f,
        align = CrossAlign.CENTER,
        fill = reader.names.colour(raw["fill"]),
        fillSource = raw["fill"]?.let(reader::fillPaint),
        radius = Corners.of(StyleReader.number(raw["radius"]) ?: 0f),
        border = reader.border(raw["border"]),
        shadow = reader.names.shadow(raw["shadow"]),
    )
    val text = reader.type(raw["text"] as? Map<*, *>)
    val placeholder = reader.type(raw["placeholder"] as? Map<*, *>)
    val icon = GlyphLook(raw["icon"] as? Map<*, *>, reader)
    val clear = GlyphLook(raw["clear"] as? Map<*, *>, reader)
    val focused = SearchPartner.of(raw["focused"], reader)
    val disabled = SearchPartner.of(raw["disabled"], reader)
}

/** The query takes what the field leaves. */
private val QUERY = ChildBox(1f, false, false)

/**
 * A SearchBar drawn by its [raw] look: the field's box (its width, least height, padding, gap, fill,
 * radius, edge and shadow) holding the search glyph, the query (or, while empty, the placeholder) taking
 * the rest, and while filled the clear glyph, its own button ("Clear search") at least the platform's
 * touch size. Focused, the `focused` partner; disabled, the `disabled` partner (absent, the whole field at
 * the pack's disabled opacity), each key replacing the field's. The caret is the query's colour. It keeps
 * the bound value it writes, the IME's search key raising `action`, single-line input, focus and its
 * keyboard focus ring (the pack's, beside the `focused` partner, census-batch-2); disabled it takes no
 * input and is announced disabled.
 */
@Composable
internal fun LookSearchBar(model: SearchBarModel, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { SearchBarLook(raw, StyleReader(names)) }
    val state = rememberEchoedTextState(model.value, model::change)
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val partner = when {
        !model.enabled -> look.disabled
        focused -> look.focused
        else -> null
    }
    val box = look.box.copy(
        fill = partner?.fill ?: look.box.fill,
        fillSource = if (partner?.fill != null) partner.fillSource else look.box.fillSource,
        border = partner?.border ?: look.box.border,
        shadow = partner?.shadow ?: look.box.shadow,
        // The field's own width is the whole bar's; the box fills it.
        width = if (look.box.width != null) StyleLength.Fill else null,
    )
    val fallback = LocalOrchelContentColor.current
    val textType = look.text.copy(color = partner?.text ?: look.text.color)
    val placeholderType = look.placeholder.copy(color = partner?.placeholder ?: look.placeholder.color)
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val textStyle = remember(textType, density, fallback, direction) { styledTextStyle(textType, Justify.START, density, fallback, direction) }
    val caret = textStyle.color.takeIf { it != Color.Unspecified } ?: fallback
    val alpha = if (model.enabled) 1f else look.disabled?.opacity ?: if (look.disabled == null) LocalOrchelTokens.current.opacity.disabled else 1f
    val ring = packFocusRing("SearchBar", "container")
    val outer = modifier
        .ownSize(width = look.box.width != StyleLength.Fill, height = true)
        .then(
            when (val w = look.box.width) {
                is StyleLength.Fixed -> Modifier.width(w.dp.dp)
                StyleLength.Fill -> Modifier.fillRoom()
                null -> Modifier
            },
        )
        .lookOpacity(alpha)
    CompositionLocalProvider(LocalTextSelectionColors provides TextSelectionColors(handleColor = caret, backgroundColor = caret.copy(alpha = 0.4f))) {
        BasicTextField(
            state = state,
            modifier = outer,
            enabled = model.enabled,
            textStyle = textStyle,
            cursorBrush = SolidColor(caret),
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            onKeyboardAction = { if (model.enabled) model.submit() },
            interactionSource = interactions,
            decorator = { field ->
                AutoLayout(
                    StackAxis.ROW,
                    box,
                    Modifier.testTag(RowLookParts.FIELD).lookFocusRing(focusVisible(interactions), ring, box.radius).styledBox(box),
                ) {
                    val iconColour = partner?.icon
                    LookGlyph(look.icon.glyph ?: iconRole("search"), look.icon.size, iconColour ?: look.icon.color, Modifier.testTag(LookParts.ICON))
                    Box(Modifier.autoChild(QUERY), contentAlignment = Alignment.CenterStart) {
                        if (state.text.isEmpty()) StyledWords(model.placeholder, placeholderType, Modifier.fillRoom().testTag(RowLookParts.PLACEHOLDER), maxLines = 1)
                        Box(Modifier.fillRoom().testTag(RowLookParts.QUERY)) { field() }
                    }
                    if (state.text.isNotEmpty()) {
                        UnstyledButton(
                            onClick = { state.clearText() },
                            enabled = model.enabled,
                            modifier = Modifier.testTag(RowLookParts.CLEAR).semantics { contentDescription = G4Strings.CLEAR_SEARCH },
                            inner = Modifier.speaksAsOne(""),
                        ) {
                            LookGlyph(look.clear.glyph ?: iconRole("close"), look.clear.size, iconColour ?: look.clear.color)
                        }
                    }
                }
            },
        )
    }
}
