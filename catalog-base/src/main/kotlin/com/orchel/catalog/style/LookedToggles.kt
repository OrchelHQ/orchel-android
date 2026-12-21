package com.orchel.catalog.style

import com.orchel.catalog.g1.exactSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.drawnAt
import com.orchel.catalog.drawnHere
import com.orchel.catalog.g2.CheckBoxModel
import com.orchel.catalog.g2.ChipModel
import com.orchel.catalog.g2.SwitchModel
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.rememberDrawnBox

/*
 * looked-controls: Switch, CheckBox and Chip drawn by their `look` (D5's second wave), on Compose
 * foundation's toggleable, tri-state toggleable and clickable, each keeping its behaviour and what it
 * reads; what the look does not say is absent. A drawn part smaller than the platform's touch minimum
 * (48 dp) is hit and reported over that size, centred, by Compose, taking no layout space.
 */

/** The test tags of a looked control's parts, which a ruler finds under the control's node. */
object LookParts {
    const val LABEL = "look.label"
    const val DESCRIPTION = "look.description"
    const val TRACK = "look.track"
    const val THUMB = "look.thumb"
    const val BOX = "look.box"
    const val MARK = "look.mark"
    const val ICON = "look.icon"
    const val TRAILING = "look.trailing"
    const val TAB = "look.tab"
    const val LIST = "look.list"
    const val NAVIGATION = "look.navigation"
    const val TITLE = "look.title"
    const val SUBTITLE = "look.subtitle"
}

/** A track or thumb with no size (the schema leaves them optional): Material's switch measures. */
private const val TRACK_WIDTH = 52f
private const val TRACK_HEIGHT = 32f
private const val THUMB_SIZE = 24f

/** A thumb's corner: a disc at any size (the render map reports it as the full radius the pack's `sys.radius.full` declares). */
private const val THUMB_ROUND = 9999f

/** A glyph with no `size`. */
private const val GLYPH_SIZE = 24f

/** How long a thumb takes to move to its other end. */
private const val THUMB_MOVE_MS = 150

/**
 * A Switch's or CheckBox's row: its box (`width`, `minWidth`, `minHeight`, `padding`, `gap`; its
 * `grow` is its parent's to read), which draws nothing, its parts centred across it; [trackFirst] the
 * track or box before the words; the words' styles.
 */
private class RowLook(raw: Map<*, *>, reader: StyleReader, startByDefault: Boolean) {
    val box = BoxSpec(
        width = StyleReader.length(raw["width"]),
        minWidth = StyleReader.number(raw["minWidth"]) ?: 0f,
        minHeight = StyleReader.number(raw["minHeight"]) ?: 0f,
        padding = StyleReader.edges(raw["padding"]) ?: Edges.ZERO,
        gap = StyleReader.number(raw["gap"]) ?: 0f,
        align = CrossAlign.CENTER,
    )
    val trackFirst = (raw["side"] as? String)?.let { it == "start" } ?: startByDefault
    val label = reader.type(raw["label"] as? Map<*, *>)
    val description = reader.type(raw["description"] as? Map<*, *>)
}

/** A label over its description, stacked with no gap, each wrapping in the width the row leaves it. */
@Composable
private fun Words(label: String, description: String?, look: RowLook, modifier: Modifier) {
    Column(modifier) {
        StyledWords(label, look.label, Modifier.testTag(LookParts.LABEL))
        if (description != null) StyledWords(description, look.description, Modifier.testTag(LookParts.DESCRIPTION))
    }
}

/** The words take what the row leaves when the row's width is known; else they hug. */
private val WORDS = ChildBox(1f, false, false)

/**
 * A disabled control's opacity: its look's `disabled` partner's (a partner giving none, 1); no
 * partner, the pack's disabled opacity, as a looked Button falls back. Enabled, 1.
 */
@Composable
internal fun disabledAlpha(enabled: Boolean, disabled: StateSpec?): Float =
    if (enabled) 1f else disabled?.opacity ?: if (disabled == null) LocalOrchelTokens.current.opacity.disabled else 1f

/**
 * What a disabled control is in place of its press: one target read as its [role] and [state],
 * announced disabled, with no click action, so nothing it would write or raise can run.
 */
internal fun Modifier.disabledTarget(role: Role, state: ToggleableState?): Modifier = semantics(mergeDescendants = true) {
    this.role = role
    if (state != null) toggleableState = state
    disabled()
}

/** A Switch's look, read once: the row, the track and the thumb, each `on` partner replacing what it gives. */
private class SwitchLook(raw: Map<*, *>, reader: StyleReader) {
    val row = RowLook(raw, reader, startByDefault = false)
    private val track = raw["track"] as? Map<*, *>
    private val trackOn = track?.get("on") as? Map<*, *>
    private val thumb = raw["thumb"] as? Map<*, *>
    private val thumbOn = thumb?.get("on") as? Map<*, *>
    val width = StyleReader.number(track?.get("width")) ?: TRACK_WIDTH
    val height = StyleReader.number(track?.get("height")) ?: TRACK_HEIGHT
    val radius = StyleReader.number(track?.get("radius")) ?: 0f
    val fill = reader.names.colour(track?.get("fill"))
    val fillSource = track?.get("fill")?.let(reader::fillPaint)
    val fillOn = reader.names.colour(trackOn?.get("fill")) ?: fill
    val fillOnSource = trackOn?.get("fill")?.let(reader::fillPaint) ?: fillSource
    val border = reader.border(track?.get("border"))
    val borderOn = if (trackOn?.containsKey("border") == true) reader.border(trackOn["border"]) else border
    val trackShadow = reader.names.shadow(track?.get("shadow"))
    val size = StyleReader.number(thumb?.get("size")) ?: THUMB_SIZE
    val sizeOn = StyleReader.number(thumbOn?.get("size")) ?: size
    val thumbFill = reader.names.colour(thumb?.get("fill"))
    val thumbFillSource = thumb?.get("fill")?.let(reader::fillPaint)
    val thumbFillOn = reader.names.colour(thumbOn?.get("fill")) ?: thumbFill
    val thumbFillOnSource = thumbOn?.get("fill")?.let(reader::fillPaint) ?: thumbFillSource
    val shadow = reader.names.shadow(thumb?.get("shadow"))
    val disabled = reader.state(raw["disabled"])

    /** census-batch-2: the `pressed` partner: the track's fill and shadow, the whole row's opacity; absent, the veil. */
    val pressed = reader.state(raw["pressed"])
}

/**
 * A Switch drawn by its [raw] look: its words and its track in a row that draws nothing, the whole row
 * toggling (role switch, on or off, read with its label and description). The track's fill and edge
 * and the thumb's size and fill are the `on` partner's when on; the thumb is centred across the track
 * and set in from the end it rests at by half the track's height less its size, moving there.
 * Disabled (`enabled` false), it takes no press and is announced disabled; the track takes the
 * `disabled` partner's fill and the whole row its opacity ([disabledAlpha]).
 */
@Composable
internal fun LookSwitch(model: SwitchModel, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { SwitchLook(raw, StyleReader(names)) }
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val press = Press(pressed && model.enabled, look.pressed, look.row.label.color ?: LocalOrchelContentColor.current, focusVisible(interactions), packFocusRing("Switch", "track"))
    val drawn = rememberDrawnBox()
    val box = look.row.box
    AutoLayout(
        StackAxis.ROW,
        box,
        modifier
            .styledBox(box)
            .then(
                if (model.enabled) Modifier.toggleable(value = model.checked, interactionSource = interactions, indication = null, role = Role.Switch, onValueChange = model.onChange)
                else Modifier.disabledTarget(Role.Switch, ToggleableState(model.checked)),
            )
            .lookOpacity(if (!model.enabled) disabledAlpha(false, look.disabled) else press.alpha)
            .drawnHere(drawn)
            .drawnAt(drawn)
            // Its words on its own node, so TalkBack is handed the switch's role ([SpokenWords]).
            .speaksAsOne(model.label, model.description),
    ) {
        if (look.row.trackFirst) SwitchTrack(look, model.checked, model.enabled, press)
        Words(model.label, model.description, look.row, Modifier.autoChild(WORDS))
        if (!look.row.trackFirst) SwitchTrack(look, model.checked, model.enabled, press)
    }
}

/**
 * census-batch-2: a looked toggle's press and focus, handed to the part that draws its shape (the
 * track, the box): [pressed] with its [partner] (fill, shadow; the whole control's opacity) or, with
 * none, a veil of [ink] at the pack's pressed opacity on the shape; and the pack's focus [ring] outside
 * the shape while [focused] by keyboard or switch access.
 */
private class Press(val pressed: Boolean, val partner: StateSpec?, val ink: Color, val focused: Boolean, val ring: FocusRingSpec?) {
    val alpha: Float get() = if (pressed && partner != null) partner.opacity ?: 1f else 1f
    val veil: Boolean get() = pressed && partner == null
    val fill: Color? get() = if (pressed) partner?.fill else null
    val fillSource: FillPaint? get() = if (pressed && partner?.fill != null) partner.fillSource else null
    val shadow: ShadowSpec? get() = if (pressed) partner?.shadow else null
}

@Composable
private fun SwitchTrack(look: SwitchLook, on: Boolean, enabled: Boolean, press: Press) {
    val size = if (on) look.sizeOn else look.size
    val inset = (look.height - size) / 2f
    val x by animateFloatAsState(if (on) look.width - inset - size else inset, tween(THUMB_MOVE_MS), label = "thumb")
    val d by animateFloatAsState(size, tween(THUMB_MOVE_MS), label = "thumb size")
    val disabledFill = if (enabled) null else look.disabled?.fill
    val fill = disabledFill ?: press.fill ?: if (on) look.fillOn else look.fill
    val fillSource = if (disabledFill != null) look.disabled?.fillSource else press.fillSource ?: if (on) look.fillOnSource else look.fillSource
    val border = if (on) look.borderOn else look.border
    val trackShadow = (if (enabled) null else look.disabled?.shadow) ?: press.shadow ?: look.trackShadow
    val thumbFill = if (on) look.thumbFillOn else look.thumbFill
    val corners = Corners.of(look.radius)
    Box(
        Modifier
            .testTag(LookParts.TRACK)
            .lookFocusRing(press.focused, press.ring, corners)
            .size(look.width.dp, look.height.dp)
            .designedBox("track", corners, fill, fillSource, border, trackShadow)
            .pressVeil(press.veil, corners.shape(), press.ink, LocalOrchelTokens.current.opacity.pressed),
    ) {
        Box(
            Modifier
                .offset(x.dp, ((look.height - d) / 2f).dp)
                .testTag(LookParts.THUMB)
                .size(d.dp)
                // A disc: its radius is half its side, which a 9999 corner draws at any size.
                .designedBox("thumb", Corners.of(THUMB_ROUND), thumbFill, if (on) look.thumbFillOnSource else look.thumbFillSource, null, look.shadow),
        )
    }
}

/** A CheckBox's look, read once: the row, the box with its `checked` partner and the mark. */
private class CheckLook(raw: Map<*, *>, reader: StyleReader) {
    val row = RowLook(raw, reader, startByDefault = true)
    private val box = raw["box"] as? Map<*, *>
    private val checked = box?.get("checked") as? Map<*, *>
    private val mark = raw["mark"] as? Map<*, *>
    val size = StyleReader.number(box?.get("size")) ?: 20f
    val radius = StyleReader.number(box?.get("radius")) ?: 0f
    val fill = reader.names.colour(box?.get("fill"))
    val fillSource = box?.get("fill")?.let(reader::fillPaint)
    val fillChecked = reader.names.colour(checked?.get("fill")) ?: fill
    val fillCheckedSource = checked?.get("fill")?.let(reader::fillPaint) ?: fillSource
    val shadow = reader.names.shadow(box?.get("shadow"))
    val border = reader.border(box?.get("border"))
    val borderChecked = if (checked?.containsKey("border") == true) reader.border(checked["border"]) else border
    val glyph = mark?.get("glyph") as? String
    val mixed = mark?.get("mixed") as? String
    val markSize = StyleReader.number(mark?.get("size")) ?: size
    val markColor = reader.names.colour(mark?.get("color"))
    val disabled = reader.state(raw["disabled"])

    /** census-batch-2: the `pressed` partner: the box's fill and shadow, the whole row's opacity; absent, the veil. */
    val pressed = reader.state(raw["pressed"])
}

/**
 * A CheckBox drawn by its [raw] look: its box and its words in a row that draws nothing, the whole row
 * toggling (role checkbox; checked, unchecked or mixed). Checked or mixed, the box takes its `checked`
 * partner and holds the mark centred: `mark.glyph` checked, `mark.mixed` mixed (absent, no glyph).
 * Disabled, it takes no press and is announced disabled; the box takes the `disabled` partner's fill
 * and the whole row its opacity.
 */
@Composable
internal fun LookCheckBox(model: CheckBoxModel, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { CheckLook(raw, StyleReader(names)) }
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val press = Press(pressed && model.enabled, look.pressed, look.row.label.color ?: LocalOrchelContentColor.current, focusVisible(interactions), packFocusRing("CheckBox", "box"))
    val drawn = rememberDrawnBox()
    val box = look.row.box
    AutoLayout(
        StackAxis.ROW,
        box,
        modifier
            .styledBox(box)
            .then(
                if (model.enabled) Modifier.triStateToggleable(state = model.state, interactionSource = interactions, indication = null, role = Role.Checkbox, onClick = model.onToggle)
                else Modifier.disabledTarget(Role.Checkbox, model.state),
            )
            .lookOpacity(if (!model.enabled) disabledAlpha(false, look.disabled) else press.alpha)
            .drawnHere(drawn)
            .drawnAt(drawn)
            // Its words on its own node, so TalkBack is handed the check box's role ([SpokenWords]).
            .speaksAsOne(model.label, model.description),
    ) {
        if (look.row.trackFirst) CheckSquare(look, model.state, model.enabled, press)
        Words(model.label, model.description, look.row, Modifier.autoChild(WORDS))
        if (!look.row.trackFirst) CheckSquare(look, model.state, model.enabled, press)
    }
}

@Composable
private fun CheckSquare(look: CheckLook, state: ToggleableState, enabled: Boolean, press: Press) {
    val checked = state != ToggleableState.Off
    val disabledFill = if (enabled) null else look.disabled?.fill
    val fill = disabledFill ?: press.fill ?: if (checked) look.fillChecked else look.fill
    val fillSource = if (disabledFill != null) look.disabled?.fillSource else press.fillSource ?: if (checked) look.fillCheckedSource else look.fillSource
    val border = if (checked) look.borderChecked else look.border
    val shadow = (if (enabled) null else look.disabled?.shadow) ?: press.shadow ?: look.shadow
    val corners = Corners.of(look.radius)
    Box(
        Modifier
            .testTag(LookParts.BOX)
            .lookFocusRing(press.focused, press.ring, corners)
            .size(look.size.dp)
            .designedBox("box", corners, fill, fillSource, border, shadow)
            .pressVeil(press.veil, corners.shape(), press.ink, LocalOrchelTokens.current.opacity.pressed),
        contentAlignment = Alignment.Center,
    ) {
        val glyph = when (state) {
            ToggleableState.On -> look.glyph
            ToggleableState.Indeterminate -> look.mixed
            ToggleableState.Off -> null
        }
        if (glyph != null) LookGlyph(glyph, look.markSize, look.markColor, Modifier.testTag(LookParts.MARK))
    }
}

/** [name] (a template's icon, or an [iconRole]) in a [size] square in [color] (else the colour of the text round it); nothing where the release lacks it. */
@Composable
internal fun LookGlyph(name: String, size: Float?, color: Color?, modifier: Modifier = Modifier) {
    val side = (size ?: GLYPH_SIZE).dp
    val painter = catalogIcon(name, side) ?: return
    // Its exact side reported, so a looked row places the parts after it in exact pixels (the proof gate).
    Image(painter, contentDescription = null, modifier = modifier.exactSize(size ?: GLYPH_SIZE, size ?: GLYPH_SIZE), colorFilter = ColorFilter.tint(color ?: LocalOrchelContentColor.current))
}

/** A Chip's look, read once: its box, its parts' styles and its `selected` and `pressed` partners. */
private class ChipLook(raw: Map<*, *>, reader: StyleReader) {
    val box = BoxSpec(
        minWidth = StyleReader.number(raw["minWidth"]) ?: 0f,
        minHeight = StyleReader.number(raw["minHeight"]) ?: 0f,
        padding = StyleReader.edges(raw["padding"]) ?: Edges.ZERO,
        gap = StyleReader.number(raw["gap"]) ?: 0f,
        justify = Justify.CENTER,
        align = CrossAlign.CENTER,
        fill = reader.names.colour(raw["fill"]),
        radius = Corners.of(StyleReader.number(raw["radius"]) ?: 0f),
        border = reader.border(raw["border"]),
        shadow = reader.names.shadow(raw["shadow"]),
        fillSource = raw["fill"]?.let(reader::fillPaint),
    )
    val label = reader.type(raw["label"] as? Map<*, *>)
    val icon = reader.icon(raw["icon"] as? Map<*, *>)
    val trailing = reader.icon(raw["trailing"] as? Map<*, *>)
    private val selected = raw["selected"] as? Map<*, *>
    val selectedFill = reader.names.colour(selected?.get("fill"))
    val selectedFillSource = selected?.get("fill")?.let(reader::fillPaint)
    val selectedBorder = if (selected?.containsKey("border") == true) reader.border(selected["border"]) else null
    val selectedLabel = reader.names.colour(selected?.get("label"))
    val selectedIcon = reader.names.colour(selected?.get("icon"))
    val selectedGlyph = selected?.get("glyph") as? String
    val pressed = reader.state(raw["pressed"])
    val disabled = reader.state(raw["disabled"])
}

/**
 * A Chip drawn by its [raw] look: its box hugging its leading glyph, its label and its trailing
 * glyph, its content centred where `minWidth` makes it wider. Selected (a filter chip), the `selected`
 * partner's fill, edge and colours, and its `glyph` leading in `icon`'s size in place of the chip's
 * icon; pressed, the `pressed` partner's fill and opacity (absent, a veil of the label's colour at the
 * pack's pressed opacity, clipped to the chip). It keeps its action, the selection it writes (read as
 * on or off), `dropdown` (a chevron, announced as opening a list) and `remove` (the close glyph its
 * own button, named "Remove" and the label, raising `remove` only). Disabled, neither the chip nor
 * its remove takes a press and both are announced disabled; the chip takes the `disabled` partner's
 * fill and its opacity.
 */
@Composable
internal fun LookChip(model: ChipModel, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { ChipLook(raw, StyleReader(names)) }
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val selected = model.selected == true
    val onClick = model.onClick
    val opacity = LocalOrchelTokens.current.opacity
    val labelType = look.label.copy(color = (if (selected) look.selectedLabel else null) ?: look.label.color)
    val ink = labelType.color ?: LocalOrchelContentColor.current
    val glyphColour = (if (selected) look.selectedIcon else null) ?: look.icon.color
    val trailingColour = (if (selected) look.selectedIcon else null) ?: look.trailing.color
    val pressedLook = look.pressed
    val fill = when {
        !model.enabled && look.disabled?.fill != null -> look.disabled.fill
        pressed && pressedLook?.fill != null -> pressedLook.fill
        selected -> look.selectedFill ?: look.box.fill
        else -> look.box.fill
    }
    val fillSource = when {
        !model.enabled && look.disabled?.fill != null -> look.disabled.fillSource
        pressed && pressedLook?.fill != null -> pressedLook.fillSource
        selected && look.selectedFill != null -> look.selectedFillSource
        else -> look.box.fillSource
    }
    // census-batch-1: a state's shadow in its place.
    val shadow = when {
        !model.enabled -> look.disabled?.shadow ?: look.box.shadow
        pressed && pressedLook != null -> pressedLook.shadow ?: look.box.shadow
        else -> look.box.shadow
    }
    val border = if (selected) look.selectedBorder ?: look.box.border else look.box.border
    val box = look.box.copy(fill = fill, border = border, shadow = shadow, fillSource = fillSource)
    val shape = box.radius.shape()
    val veil = pressed && pressedLook == null
    val leading = (if (selected) look.selectedGlyph else null) ?: model.icon
    val role = if (model.dropdown) Role.DropdownList else Role.Button
    val target = if (onClick != null && !model.enabled) {
        Modifier.disabledTarget(role, model.selected?.let { ToggleableState(it) })
    } else if (onClick != null) {
        Modifier
            .semantics { model.selected?.let { toggleableState = ToggleableState(it) } }
            .clickable(interactionSource = interactions, indication = null, role = role, onClick = onClick)
    } else {
        Modifier.semantics(mergeDescendants = true) { if (model.dropdown) this.role = Role.DropdownList }
    }
    val drawn = rememberDrawnBox()
    val ringShown = focusVisible(interactions)
    val ring = packFocusRing("Chip", "container")
    AutoLayout(
        StackAxis.ROW,
        box,
        modifier
            .then(target)
            // census-batch-2: the pack's focus ring outside the chip, on keyboard or switch-access focus only.
            .lookFocusRing(ringShown, ring, box.radius)
            .lookOpacity(if (!model.enabled) disabledAlpha(false, look.disabled) else if (pressed && pressedLook != null) pressedLook.opacity ?: 1f else 1f)
            .styledBox(box)
            .drawWithContent {
                drawContent()
                if (veil) drawOutline(shape.createOutline(size, layoutDirection, this), ink.copy(alpha = opacity.pressed))
            }
            .drawnHere(drawn)
            .drawnAt(drawn)
            // A chip that acts says its words on its own node, so TalkBack is handed its role ([SpokenWords]);
            // one with its own remove button keeps that button a node of its own.
            .then(if (onClick != null && model.onRemove == null) Modifier.speaksAsOne(model.label) else Modifier),
    ) {
        if (leading != null) LookGlyph(leading, look.icon.size, glyphColour, Modifier.testTag(LookParts.ICON))
        StyledWords(model.label, labelType, Modifier.testTag(LookParts.LABEL))
        if (model.dropdown) LookGlyph(iconRole("expandMore"), look.trailing.size, trailingColour, Modifier.testTag(LookParts.TRAILING))
        val onRemove = model.onRemove
        if (onRemove != null) {
            // Its own button over the glyph: the platform's touch size, centred, raising `remove`, never the chip's action.
            LookGlyph(
                iconRole("close"),
                look.trailing.size,
                trailingColour,
                Modifier
                    .testTag(LookParts.TRAILING)
                    .semantics { contentDescription = model.removeName }
                    .then(if (model.enabled) Modifier.clickable(role = Role.Button, onClick = onRemove) else Modifier.disabledTarget(Role.Button, null)),
            )
        }
    }
}
