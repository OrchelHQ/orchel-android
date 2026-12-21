package com.orchel.catalog.style

import com.orchel.catalog.g1.exactSize
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.orchel.catalog.drawnAt
import com.orchel.catalog.drawnHere
import com.orchel.catalog.g1.BadgeSpec
import com.orchel.catalog.g1.BadgeVariant
import com.orchel.catalog.g1.badgeAnchor
import com.orchel.catalog.g1.screenGutter
import com.orchel.catalog.g3.G3Properties
import com.orchel.catalog.g3.G3Strings
import com.orchel.catalog.g3.Tone
import com.orchel.catalog.g3.ToastTimer
import com.orchel.catalog.g3.boundItemAction
import com.orchel.catalog.g3.dismissActions
import com.orchel.catalog.g3.rememberDismissible
import com.orchel.catalog.g3.swipeToDismiss
import com.orchel.catalog.g3.toastTimeoutMillis
import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.orchel.Child
import com.orchel.catalog.overlay.Overlay
import com.orchel.catalog.overlay.OverlayKind
import com.orchel.catalog.overlay.overlayPanel
import com.orchel.catalog.PartLook
import com.orchel.catalog.recipe
import com.orchel.catalog.reportLooks
import com.orchel.catalog.rememberDrawnBox
import com.orchel.catalog.unstyled.UnstyledButton

/*
 * census-batch-5: Badge, Banner and Toast drawn by their `look`. Each keeps what it says and how (a badge
 * merged into its child's name; a banner's announcement, its action and dismissal; a toast's timer, swipe,
 * dismissal and polite announcement), takes its box, words and glyph from the look, and leaves out what
 * the look does not say. Where a Toast appears and how long it stays are the platform's, never the look's.
 */

/** The test tags of census-batch-5's looked message parts (with [LookParts]). */
object MessageLookParts {
    const val BADGE = "look.badge"
    const val BOX = "look.message"
    const val TEXT = "look.text"
    const val ACTION = "look.action"
    const val DISMISS = "look.dismiss"
}


// -- Badge ---------------------------------------------------------------------------------------------

/** A Badge's look, read once. */
private class BadgeLook(raw: Map<*, *>, reader: StyleReader) {
    val box = reader.box(raw, Justify.CENTER, CrossAlign.CENTER)
    val text = reader.type(raw["text"] as? Map<*, *>)
    val icon = reader.icon(raw["icon"] as? Map<*, *>)
    private val dot = raw["dot"] as? Map<*, *>
    val dotSize = StyleReader.number(dot?.get("size")) ?: 8f
    val dotFill = reader.names.colour(dot?.get("fill"))
    val dotFillSource = dot?.get("fill")?.let(reader::fillPaint)
    val dotBorder = reader.border(dot?.get("border"))
    private val offset = raw["offset"] as? Map<*, *>
    val placed = offset != null
    val offsetX = StyleReader.number(offset?.get("x")) ?: 0f
    val offsetY = StyleReader.number(offset?.get("y")) ?: 0f
}

/**
 * A Badge drawn by its [raw] look, whatever its `variant`: a dot (`dot`'s diameter, fill and edge; absent
 * fill, the look's), or the box (its least size, padding, gap, fill, radius, edge and shadow) round a tag's
 * glyph (`icon`) and the count or label (`text`). On its `child`, the badge's top start corner sits `offset`
 * from the child's top end corner (`x` toward the end, `y` down), so it grows toward the end as its words
 * grow; absent, the pack's placement; either way it overhangs and the layout takes the child's box. What
 * is spoken is the pack's: the child's name, then the count or label.
 */
@Composable
internal fun A2uiComponentScope.LookBadge(spec: BadgeSpec, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { BadgeLook(raw, StyleReader(names)) }
    val spoken = spec.spoken
    val badge = @Composable { placed: Modifier ->
        val shown = spec.shown
        val dot = spec.variant == BadgeVariant.Dot || shown == null
        val tag = spec.icon?.takeIf { spec.variant == BadgeVariant.Tag && !dot }
        val iconInk = look.icon.color ?: look.text.color
        val side = look.dotSize
        val dotFill = look.dotFill ?: look.box.fill
        val dotSource = if (look.dotFill != null) look.dotFillSource else look.box.fillSource
        // The looks before the clearing, which drops the semantics under and after it on its node (as the packs' badge).
        val node = placed.testTag(MessageLookParts.BADGE)
            .reportLooks {
                listOfNotNull(
                    if (dot) partLookOf("badge", Corners.of(side / 2f), dotFill, dotSource, look.dotBorder, look.box.shadow)
                    else partLookOf("badge", look.box.radius, look.box.fill, look.box.fillSource, look.box.border, look.box.shadow),
                    if (!dot) PartLook("text", ink = look.text.color, source = if (look.text.color != null) mapOf("ink" to PROPERTY) else emptyMap()) else null,
                    tag?.let { PartLook("icon", ink = iconInk, glyph = com.orchel.catalog.icons.iconKeyName(it), source = mapOf("glyph" to PROPERTY)) },
                )
            }
            .clearAndSetSemantics { if (spoken != null) contentDescription = spoken }
        if (dot) {
            Box(node.size(side.dp).designedBox(null, Corners.of(side / 2f), dotFill, dotSource, look.dotBorder, look.box.shadow))
        } else {
            AutoLayout(StackAxis.ROW, look.box, node.styledBox(look.box, null)) {
                tag?.let { LookGlyph(it, look.icon.size, iconInk, Modifier.testTag(LookParts.ICON)) }
                StyledWords(shown.orEmpty(), look.text, Modifier.testTag(MessageLookParts.TEXT), maxLines = 1)
            }
        }
    }
    val child = spec.child
    if (child == null) {
        // In an exact box, so the badge's exact size reaches what holds it (a Box round it said only its px).
        ExactBox(modifier) { badge(Modifier) }
        return
    }
    val scope = this
    // The pack's placement where the look gives none: its top end corner `anchor.gap` out from the child's.
    val inset = if (look.placed) 0.dp else recipe("Badge", spec.variant.wire).part("anchor").gap
    Layout(
        content = {
            scope.Child(child)
            badge(Modifier)
        },
        modifier = modifier.badgeAnchor(spec),
    ) { measurables, constraints ->
        val held = measurables[0].measure(constraints)
        val mark = measurables[1].measure(Constraints())
        val x = if (look.placed) held.width + look.offsetX.dp.roundToPx() else held.width - mark.width + inset.roundToPx()
        val y = if (look.placed) look.offsetY.dp.roundToPx() else -inset.roundToPx()
        layout(held.width, held.height) {
            held.placeRelative(0, 0)
            mark.placeRelative(x, y)
        }
    }
}

// -- Banner and Toast ----------------------------------------------------------------------------------

/** A message's colours in one tone (`tones.<family>`): each key given replaces the look's. */
private class ToneLook(raw: Map<*, *>, reader: StyleReader) {
    val fill = reader.names.colour(raw["fill"])
    val fillSource = raw["fill"]?.let(reader::fillPaint)
    val border = reader.border(raw["border"])
    val title = reader.names.colour(raw["title"])
    val text = reader.names.colour(raw["text"])
    val icon = reader.names.colour(raw["icon"])
    val tile = reader.names.colour(raw["tile"])
    val action = reader.names.colour(raw["action"])
    val dismiss = reader.names.colour(raw["dismiss"])
}

/** A Banner's or a Toast's look, read once. */
private class MessageLook(raw: Map<*, *>, reader: StyleReader) {
    val box = reader.box(raw, Justify.START, if (raw["align"] == "start") CrossAlign.START else CrossAlign.CENTER)
    val title = reader.type(raw["title"] as? Map<*, *>)
    val text = reader.type(raw["text"] as? Map<*, *>)
    val textGap = StyleReader.number(raw["textGap"]) ?: 0f
    private val iconRaw = raw["icon"] as? Map<*, *>
    val glyph = iconRaw?.get("glyph") as? String
    val icon = reader.icon(iconRaw)
    private val tileRaw = raw["tile"] as? Map<*, *>
    val tileSize = StyleReader.number(tileRaw?.get("size"))
    val tileRadius = StyleReader.number(tileRaw?.get("radius")) ?: 0f
    val tileFill = reader.names.colour(tileRaw?.get("fill"))
    val action = reader.type(raw["action"] as? Map<*, *>)
    val actionBelow = raw["actionSide"] == "below"
    /** A Toast's distance from the screen's start and end edges (the contract's fourth commit); absent, the platform's gutter. */
    val inset = StyleReader.number(raw["inset"])
    private val dismissRaw = raw["dismiss"] as? Map<*, *>
    val dismissGlyph = dismissRaw?.get("glyph") as? String
    val dismiss = reader.icon(dismissRaw)
    val tones: Map<String, ToneLook> = (raw["tones"] as? Map<*, *>).orEmpty().mapNotNull { (k, v) ->
        val name = k as? String ?: return@mapNotNull null
        val m = v as? Map<*, *> ?: return@mapNotNull null
        name to ToneLook(m, reader)
    }.toMap()
}

/** A message's look in its tone: the box, words, glyph, tile, action and dismiss colours with the tone's keys over them. */
private class TonedMessage(look: MessageLook, tone: Tone?) {
    private val t = tone?.let { look.tones[it.family.wire] }
    val box = look.box.copy(
        fill = t?.fill ?: look.box.fill,
        fillSource = if (t?.fill != null) t.fillSource else look.box.fillSource,
        border = t?.border ?: look.box.border,
    )
    val title = t?.title?.let { look.title.copy(color = it) } ?: look.title
    val text = t?.text?.let { look.text.copy(color = it) } ?: look.text
    val action = t?.action?.let { look.action.copy(color = it) } ?: look.action
    val icon = t?.icon ?: look.icon.color
    val tile = t?.tile ?: look.tileFill
    val dismiss = t?.dismiss ?: look.dismiss.color
}

/** The words of a message take what its row leaves. */
private val WORDS = ChildBox(1f, false, false)

/** A message's leading glyph, bare or centred in the look's tile. */
@Composable
private fun MessageGlyph(name: String, look: MessageLook, toned: TonedMessage, description: String?) {
    val glyph = @Composable { m: Modifier ->
        LookGlyph(name, look.icon.size, toned.icon, m.testTag(LookParts.ICON).inkLook("icon", toned.icon, name).then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier))
    }
    val side = look.tileSize
    if (side == null) return glyph(Modifier)
    ExactCentred(Modifier.testTag(RowLookParts.TILE).exactSize(side, side).designedBox("tile", Corners.of(look.tileRadius), toned.tile, null, null, null)) { glyph(Modifier) }
}

/** A message's words: the title over the text, `textGap` apart, as one column. */
@Composable
private fun MessageWords(title: String?, text: String, look: MessageLook, toned: TonedMessage, modifier: Modifier) {
    ExactColumn(modifier, gap = look.textGap) {
        title?.let { StyledWords(it, toned.title, Modifier.fillRoom().testTag(LookParts.TITLE).inkLook("title", toned.title.color)) }
        StyledWords(text, toned.text, Modifier.fillRoom().testTag(MessageLookParts.TEXT).inkLook("text", toned.text.color))
    }
}

/** A message's action: its label as text in the look's `action` style, its touch area at least the platform's. */
@Composable
private fun MessageAction(label: String, toned: TonedMessage, onClick: () -> Unit, modifier: Modifier = Modifier) {
    UnstyledButton(onClick = onClick, modifier = modifier, inner = Modifier.speaksAsOne(label)) {
        StyledWords(label, toned.action, Modifier.testTag(MessageLookParts.ACTION).inkLook("action", toned.action.color), maxLines = 1)
    }
}

/**
 * The row of a looked message: its box ([toned]'s, at least `minHeight`), the leading glyph (in its tile),
 * the words taking the rest with the action under them (`actionSide: below`) or after them, then [trailing].
 */
@Composable
private fun MessageRow(
    look: MessageLook,
    toned: TonedMessage,
    glyph: String?,
    glyphName: String?,
    title: String?,
    text: String,
    action: (@Composable (Modifier) -> Unit)?,
    modifier: Modifier,
    trailing: @Composable () -> Unit = {},
) {
    val box = toned.box
    AutoLayout(StackAxis.ROW, box, modifier.styledBox(box)) {
        // The glyph and the words are one node; the buttons stay their own.
        AutoLayout(
            StackAxis.ROW,
            BoxSpec(gap = box.gap, align = box.align),
            Modifier.autoChild(WORDS).semantics(mergeDescendants = true) {},
        ) {
            glyph?.let { MessageGlyph(it, look, toned, glyphName) }
            if (action != null && look.actionBelow) {
                // `actionSide: below`: the action under the words at their start (a button, so its own node).
                ExactColumn(Modifier.autoChild(WORDS), gap = box.gap) {
                    MessageWords(title, text, look, toned, Modifier.fillRoom())
                    action(Modifier)
                }
            } else {
                MessageWords(title, text, look, toned, Modifier.autoChild(WORDS))
            }
        }
        if (action != null && !look.actionBelow) action(Modifier)
        trailing()
    }
}

/**
 * A Banner drawn by its [raw] look: its box (width, spanning its parent unless the look gives one; least
 * height, padding, gap, fill, radius, edge and shadow; its tone's keys from `tones` over the look's) holding
 * the leading glyph (`icon.glyph`, absent the tone's, bare or in its `tile`; a look with no `icon` on a
 * Banner with no tone, none), the words (the title over the text, `textGap` apart), the action as text
 * (`actionSide`: after the words, or under them at their start) and, when it can be dismissed (its `open`
 * bound), the dismiss glyph; the glyph and the action across the box by `align`.
 * It keeps the pack's behaviour: shown while `open` holds, announced once (assertively only for the error
 * tone), the tone's glyph named by the tone, the glyph and words one node, the action and the dismissal
 * their own buttons, dismissal also an accessibility action.
 */
@Composable
internal fun A2uiComponentScope.LookBanner(properties: A2uiComponentProperties, raw: Map<*, *>, modifier: Modifier) {
    val state = rememberDismissible(properties, alwaysWhenAbsent = true)
    if (!state.shown) return
    val names = currentStyleNames()
    val look = remember(raw, names) { MessageLook(raw, StyleReader(names)) }
    val tone = Tone.of(properties.get(G3Properties.tone))
    val toned = remember(look, tone) { TonedMessage(look, tone) }
    val title = properties.bind(G3Properties.title)?.takeIf { it.isNotBlank() }
    val text = properties.bind(G3Properties.bannerText).orEmpty()
    val actionLabel = properties.get(G3Properties.actionLabel)
    val action = boundItemAction(properties)?.takeIf { actionLabel != null }
    val scope = this
    val width = look.box.width ?: StyleLength.Fill
    val drawn = rememberDrawnBox()
    val pressAction: (@Composable (Modifier) -> Unit)? = if (action != null && actionLabel != null) {
        { m -> MessageAction(actionLabel, toned, { scope.dispatchAction(action) }, m) }
    } else null
    val row = @Composable { outer: Modifier ->
        MessageRow(
            look, toned,
            look.glyph ?: iconRole(tone.icon).takeIf { raw["icon"] != null || properties.get(G3Properties.tone) != null },
            tone.spoken, title, text,
            pressAction,
            outer,
        ) {
            if (state.dismissible) {
                val glyph = look.dismissGlyph ?: iconRole("close")
                // Its touch area toward the banner's end, so the action's before it is whole (TouchReach).
                val reach = remember { TouchReach() }
                UnstyledButton(onClick = { state.dismiss() }, modifier = reach.outer.semantics { contentDescription = G3Strings.DISMISS }, inner = reach.inner.speaksAsOne("")) {
                    LookGlyph(glyph, look.dismiss.size ?: look.icon.size, toned.dismiss ?: toned.icon, Modifier.testTag(MessageLookParts.DISMISS).inkLook("dismiss", toned.dismiss ?: toned.icon, glyph))
                }
            }
        }
    }
    val outer = modifier
        .then(if (width == StyleLength.Fill) Modifier.fillRoom() else Modifier)
        .testTag(MessageLookParts.BOX)
        .semantics { liveRegion = if (tone == Tone.ERROR) LiveRegionMode.Assertive else LiveRegionMode.Polite }
        .then(if (state.dismissible) Modifier.dismissActions { state.dismiss() } else Modifier)
        .drawnHere(drawn)
        .drawnAt(drawn)
    row(outer)
}

/**
 * A Toast drawn by its [raw] look: its box (least height, padding, gap, fill, radius, edge and shadow; its
 * tone's keys from `tones` over the look's) holding the leading glyph (`icon.glyph`, absent the tone's; no
 * tone and no glyph, none), the words, the action as text and, for an indefinite toast, the pack's dismiss
 * glyph. Where it appears and how wide on a wide window are the platform's (the overlay's toast layer, on
 * the gutter, above the navigation bar, at most the pack's width), and how long it stays (its timeout, a
 * swipe, the dismiss action); it is a polite live region that never takes focus, its glyph decorative.
 */
@Composable
internal fun A2uiComponentScope.LookToast(properties: A2uiComponentProperties, raw: Map<*, *>) {
    val text = properties.bind(G3Properties.toastText).orEmpty()
    val title = properties.bind(G3Properties.toastTitle)?.takeIf { it.isNotBlank() }
    val state = rememberDismissible(properties, alwaysWhenAbsent = false)
    val actionLabel = properties.get(G3Properties.actionLabel)
    val action = boundItemAction(properties)?.takeIf { actionLabel != null }
    val duration = properties.get(G3Properties.duration)
    val tone = Tone.orNull(properties.get(G3Properties.toastTone))
    ToastTimer(state.shown, toastTimeoutMillis(duration, hasAction = action != null)) { state.dismiss() }
    val scope = this
    Overlay(state.shown, onDismiss = { state.dismiss() }, kind = OverlayKind.TOAST) {
        val names = currentStyleNames()
        val look = remember(raw, names) { MessageLook(raw, StyleReader(names)) }
        val toned = remember(look, tone) { TonedMessage(look, tone) }
        val toast = recipe("Toast", null, setOf("open"))
        val outer = toast.part("containerOuter")
        val widest = toast.part("container").width
        val pressAction: (@Composable (Modifier) -> Unit)? = if (action != null && actionLabel != null) {
            { m -> MessageAction(actionLabel, toned, { state.dismiss(); scope.dispatchAction(action) }, m) }
        } else null
        val place = Modifier
            // The platform's place: the host's toast layer, rising above it on a short surface rather than crushing its text.
            .wrapContentHeight(Alignment.Bottom, unbounded = true)
            .navigationBarsPadding()
            .padding(horizontal = look.inset?.dp ?: screenGutter(), vertical = outer.paddingY)
            .widthIn(max = widest)
            .fillRoom()
            .swipeToDismiss { state.dismiss() }
            .dismissActions { state.dismiss() }
            .testTag(MessageLookParts.BOX)
            .overlayPanel()
        val row = @Composable { m: Modifier ->
            MessageRow(look, toned, look.glyph ?: tone?.let { iconRole(it.icon) }, null, title, text, pressAction, m) {
                if (duration == "indefinite") {
                    val reach = remember { TouchReach() }
                    UnstyledButton(onClick = { state.dismiss() }, modifier = reach.outer.semantics { contentDescription = G3Strings.DISMISS }, inner = reach.inner.speaksAsOne("")) {
                        LookGlyph(iconRole("close"), look.icon.size, toned.text.color ?: toned.icon, Modifier.testTag(MessageLookParts.DISMISS))
                    }
                }
            }
        }
        row(place)
    }
}
