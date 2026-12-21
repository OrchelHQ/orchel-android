package com.orchel.catalog.style

import com.orchel.catalog.g1.ExactSize
import com.orchel.catalog.g1.exactSize
import com.orchel.catalog.g1.feedsExact
import com.orchel.catalog.g1.reportsExact
import androidx.compose.foundation.Image
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.PartLook
import com.orchel.catalog.drawnAt
import com.orchel.catalog.drawnHere
import com.orchel.catalog.g1.ownSize
import com.orchel.catalog.g2.ChoicePickerModel
import com.orchel.catalog.g2.ErrorLine
import com.orchel.catalog.g2.RatingModel
import com.orchel.catalog.g2.StepperModel
import com.orchel.catalog.g2.choiceCollection
import com.orchel.catalog.g2.choiceItem
import com.orchel.catalog.g2.pickerGroup
import com.orchel.catalog.g2.ratingValue
import com.orchel.catalog.g2.stepperValue
import com.orchel.catalog.g4.Selection
import com.orchel.catalog.g4.pageIndicatorInput
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.icons.iconKeyName
import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.recipe
import com.orchel.catalog.rememberDrawnBox
import com.orchel.catalog.reportLooks
import com.orchel.catalog.unstyled.UnstyledButton
import kotlin.math.roundToInt

/*
 * census-batch-5: the segmented ChoicePicker, the Stepper, the PageIndicator and the Rating drawn by their
 * `look`, as census-batch-4 draws its controls: each keeps its behaviour and what is spoken from the same
 * helpers its packs use (a selectable or toggleable segment in a collection; the stepper's adjustable value
 * and its two named buttons; the indicator's and the rating's one adjustable element), takes its sizes and
 * colours from the look, and leaves out what the look does not say. The same under every drawer set.
 */

/** The test tags of census-batch-5's looked parts (with [LookParts]), which a ruler finds under the control's node. */
object PickerLookParts {
    const val CONTAINER = "look.container"
    const val SEGMENT = "look.segment"
    const val INDICATOR = "look.indicator"
    const val DIVIDER = "look.divider"
    const val DECREMENT = "look.decrement"
    const val INCREMENT = "look.increment"
    const val VALUE = "look.value"
    const val DOT = "look.dot"
    const val CURRENT = "look.current"
    const val STAR = "look.star"
    const val HALF = "look.half"
}

/** A text or glyph part's look for the render map: its colour and, for a glyph, its name. */
internal fun Modifier.inkLook(part: String?, ink: Color?, glyph: String? = null): Modifier =
    if (part == null) this else reportLooks {
        listOf(
            PartLook(
                part = part,
                ink = ink,
                glyph = glyph?.let(::iconKeyName),
                source = buildMap {
                    if (ink != null) put("ink", PROPERTY)
                    if (glyph != null) put("glyph", PROPERTY)
                },
            ),
        )
    }

/** A looked part's box in a state ([BoxLookState]): each key given replaces the part's; `opacity` over the part. */
internal fun BoxSpec.under(state: StateSpec?): BoxSpec =
    if (state == null) this else copy(
        fill = state.fill ?: fill,
        fillSource = if (state.fill != null) state.fillSource else fillSource,
        shadow = state.shadow ?: shadow,
    )

// -- ChoicePicker (segmented) --------------------------------------------------------------------------

/** A segmented ChoicePicker's look, read once. */
private class SegmentedLook(raw: Map<*, *>, reader: StyleReader) {
    val container = reader.box(raw, Justify.START, CrossAlign.CENTER).let { it.copy(width = it.width ?: if (it.grow == null) StyleLength.Fill else null) }
    private val segment = raw["segment"] as? Map<*, *>
    private val selected = raw["selected"] as? Map<*, *>
    val segmentBox = BoxSpec(
        width = StyleLength.Fill,
        height = StyleLength.Fill,
        padding = StyleReader.edges(segment?.get("padding")) ?: Edges.ZERO,
        gap = StyleReader.number(segment?.get("gap")) ?: 0f,
        justify = Justify.CENTER,
        align = CrossAlign.CENTER,
    )
    val label = reader.type(segment?.get("label") as? Map<*, *>)
    val labelSelected = reader.type(selected?.get("label") as? Map<*, *>, segment?.get("label") as? Map<*, *>)
    val icon = reader.icon(segment?.get("icon") as? Map<*, *>)
    val iconSelected = reader.names.colour(selected?.get("icon")) ?: icon.color
    private val indicatorRaw = raw["indicator"] as? Map<*, *>
    val indicator: BoxSpec? = indicatorRaw?.let {
        BoxSpec(
            fill = reader.names.colour(it["fill"]),
            fillSource = it["fill"]?.let(reader::fillPaint),
            radius = StyleReader.corners(it["radius"]),
            border = reader.border(it["border"]),
            shadow = reader.names.shadow(it["shadow"]),
        )
    }
    val inset = StyleReader.number(indicatorRaw?.get("inset")) ?: 0f
    private val dividerRaw = raw["divider"] as? Map<*, *>
    val dividerColour = reader.names.colour(dividerRaw?.get("color"))
    val dividerThickness = StyleReader.number(dividerRaw?.get("thickness")) ?: 1f
    val dividerInset = StyleReader.number(dividerRaw?.get("inset")) ?: 0f
    val pressed = reader.state(raw["pressed"])
    val disabled = reader.state(raw["disabled"])
}

private const val SEGMENT_SLOT = "segment"
private const val DIVIDER_SLOT = "divider"

/**
 * A segmented ChoicePicker drawn by its [raw] look: the container (its width, least height, padding, fill,
 * radius, edge and shadow) holding the options as segments that share its inner width equally, `gap`
 * apart, each its padding round its glyph and label (`segment.gap` apart, centred); under each selected
 * segment the `indicator` (its fill, radius, edge and shadow, `inset` in from the segment), its words in
 * the `selected` label style and glyph colour; a `divider` between every two segments taking its
 * thickness in the row, `gap` on each side, not painted beside a selected segment. Pressed, a segment draws the `pressed` partner in the indicator's shape (absent, a veil of its
 * label's colour, clipped to that shape); disabled, the `disabled` partner over the container (absent, the
 * whole control at the pack's disabled opacity). The group's `label` is not drawn: it is what is spoken.
 * It keeps the pack's behaviour: one option (each a radio button in a selectable group) or several (each
 * a checkbox), "n of m", the error line under it in the pack's look.
 */
@Composable
internal fun LookChoicePicker(model: ChoicePickerModel, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { SegmentedLook(raw, StyleReader(names)) }
    val options = model.options
    val enabled = model.enabled
    val container = if (enabled) look.container else look.container.under(look.disabled)
    val alpha = if (enabled) 1f else look.disabled?.opacity ?: if (look.disabled == null) LocalOrchelTokens.current.opacity.disabled else 1f
    val veil = LocalOrchelTokens.current.opacity.pressed
    val ring = packFocusRing("ChoicePicker", "optionsSegment")
    val drawn = rememberDrawnBox()
    val firstSelected = options.indexOfFirst(model::isSelected)
    val segmentShape = Corners.ZERO
    val outer = modifier.pickerGroup(model)
        .ownSize(width = container.width != StyleLength.Fill, height = true)
        .then(
            when (val w = container.width) {
                is StyleLength.Fixed -> Modifier.widthIn(min = w.dp.dp, max = w.dp.dp)
                // Its segments share the width it is given: with none of its own it fills its place.
                StyleLength.Fill, null -> Modifier.fillRoom()
            },
        )
        .then(model.label?.let { Modifier.semantics { contentDescription = it } } ?: Modifier)
    ExactColumn(outer) {
        Box(
            Modifier
                // Under the canvas's engine its box fills the picker, which fills its place (the segments share it).
                .fillRoom()
                .testTag(PickerLookParts.CONTAINER)
                .lookOpacity(alpha)
                .styledBox(container)
                .drawnHere(drawn)
                .drawnAt(drawn)
                // The padding in exact px round the segments (the proof gate), reported to the column.
                .exactPadding(container.padding)
                .choiceCollection(options.size, horizontal = true)
                .then(if (model.multiple) Modifier else Modifier.selectableGroup()),
        ) {
            val inner = (container.minHeight - container.padding.top - container.padding.bottom).coerceAtLeast(0f)
            Layout(
                content = {
                    options.forEachIndexed { index, option ->
                        val selected = model.isSelected(option)
                        val interactions = remember { MutableInteractionSource() }
                        val pressedNow by interactions.collectIsPressedAsState()
                        val pressed = pressedNow && enabled
                        val type = if (selected) look.labelSelected else look.label
                        val ink = type.color ?: LocalOrchelContentColor.current
                        val activation = if (model.multiple) {
                            Modifier.toggleable(value = selected, interactionSource = interactions, indication = null, enabled = enabled, role = Role.Checkbox, onValueChange = { model.onSelect(option.value) })
                        } else {
                            Modifier.selectable(selected = selected, interactionSource = interactions, indication = null, enabled = enabled, role = Role.RadioButton, onClick = { model.onSelect(option.value) })
                        }
                        val indicator = look.indicator
                        val shape = indicator?.radius ?: segmentShape
                        val pressedBox = if (pressed && look.pressed != null) (if (selected && indicator != null) indicator else BoxSpec(radius = shape)).under(look.pressed) else null
                        Box(
                            Modifier
                                .layoutId(SEGMENT_SLOT)
                                .then(activation)
                                .choiceItem(index, horizontal = true)
                                .lookFocusRing(focusVisible(interactions), ring, shape)
                                .lookOpacity(if (pressed) look.pressed?.opacity ?: 1f else 1f)
                                // Its words on its own node, so TalkBack is handed the segment's role ([SpokenWords]).
                                .speaksAsOne(option.label),
                        ) {
                            val mark = pressedBox ?: indicator?.takeIf { selected }
                            if (mark != null) {
                                Box(
                                    Modifier.matchParentSize()
                                        .padding(look.inset.dp)
                                        .testTag(PickerLookParts.INDICATOR)
                                        .designedBox(if (selected && index == firstSelected) "indicator" else null, mark.radius, mark.fill, mark.fillSource, mark.border, mark.shadow),
                                )
                            }
                            // No `pressed` partner: a veil of the label's colour in the indicator's shape.
                            if (pressed && look.pressed == null) Box(Modifier.matchParentSize().padding(look.inset.dp).pressVeil(true, shape.shape(), ink, veil))
                            AutoLayout(
                                StackAxis.ROW,
                                look.segmentBox,
                                Modifier.testTag(PickerLookParts.SEGMENT)
                                    .then(if (index == 0) Modifier.reportLooks { listOf(PartLook("segment", padding = look.segmentBox.padding.let { listOf(it.top.dp, it.right.dp, it.bottom.dp, it.left.dp) }, gap = look.segmentBox.gap.dp)) } else Modifier),
                            ) {
                                option.icon?.let {
                                    val glyph = if (selected) look.iconSelected else look.icon.color
                                    LookGlyph(it, look.icon.size, glyph ?: ink, Modifier.testTag(LookParts.ICON))
                                }
                                StyledWords(option.label, type, Modifier.testTag(LookParts.LABEL).inkLook(if (index == 0) "label" else null, ink), maxLines = 1)
                            }
                        }
                    }
                    val colour = look.dividerColour
                    if (colour != null) {
                        // Reported once, by the first divider drawn (none is drawn beside a selected segment).
                        val reported = (0 until options.size - 1).firstOrNull { !model.isSelected(options[it]) && !model.isSelected(options[it + 1]) }
                        repeat((options.size - 1).coerceAtLeast(0)) { i ->
                            val beside = model.isSelected(options[i]) || model.isSelected(options[i + 1])
                            Box(
                                Modifier.layoutId(DIVIDER_SLOT)
                                    .testTag(PickerLookParts.DIVIDER)
                                    .semantics { hideFromAccessibility() }
                                    .then(if (beside) Modifier else Modifier.designedBox(if (i == reported) "divider" else null, Corners.ZERO, colour, null, null, null)),
                            )
                        }
                    }
                },
            ) { measurables, constraints ->
                val segments = measurables.filter { it.layoutId == SEGMENT_SLOT }
                val dividers = measurables.filter { it.layoutId == DIVIDER_SLOT }
                val n = segments.size.coerceAtLeast(1)
                val gap = container.gap.dp.roundToPx()
                // A divider takes its thickness in the row, the gap on each side of it (the contract's second commit).
                val rule = if (look.dividerColour != null) look.dividerThickness.dp.roundToPx().coerceAtLeast(1) else 0
                val between = if (rule > 0) 2 * gap + rule else gap
                val width = if (constraints.hasBoundedWidth) constraints.maxWidth else segments.sumOf { it.maxIntrinsicWidth(constraints.maxHeight) } + between * (n - 1)
                val share = ((width - between * (n - 1)).coerceAtLeast(0)) / n.toFloat()
                val tallest = segments.maxOfOrNull { it.maxIntrinsicHeight(share.roundToInt()) } ?: 0
                val height = maxOf(tallest, (inner * density).roundToInt(), constraints.minHeight)
                val starts = IntArray(n) { (it * (share + between)).roundToInt() }
                val placed = segments.mapIndexed { i, m ->
                    val end = if (i == n - 1) width else (i * (share + between) + share).roundToInt()
                    m.measure(Constraints.fixed((end - starts[i]).coerceAtLeast(0), height))
                }
                val ruleInset = look.dividerInset.dp.roundToPx()
                val rules = dividers.map { it.measure(Constraints.fixed(rule, (height - 2 * ruleInset).coerceAtLeast(0))) }
                layout(width, height) {
                    placed.forEachIndexed { i, p -> p.placeRelative(starts[i], 0) }
                    rules.forEachIndexed { i, p -> p.placeRelative((i * (share + between) + share).roundToInt() + gap, ruleInset) }
                }
            }
        }
        model.error?.let { ErrorLine(it, recipe("ChoicePicker", states = setOf("invalid")).part("error").text) }
    }
}

// -- Stepper -------------------------------------------------------------------------------------------

/** A Stepper's look, read once. */
private class StepperLook(raw: Map<*, *>, reader: StyleReader) {
    val container = reader.box(raw, Justify.CENTER, CrossAlign.CENTER)
    val label = reader.type(raw["label"] as? Map<*, *>)
    val value = reader.type(raw["value"] as? Map<*, *>)
    val valueWidth = StyleReader.number(raw["valueWidth"])
    private val button = raw["button"] as? Map<*, *>
    val size = StyleReader.number(button?.get("size")) ?: 32f
    val buttonBox = BoxSpec(
        width = StyleLength.Fixed(size),
        height = StyleLength.Fixed(size),
        fill = reader.names.colour(button?.get("fill")),
        fillSource = button?.get("fill")?.let(reader::fillPaint),
        radius = StyleReader.corners(button?.get("radius")),
        border = reader.border(button?.get("border")),
        shadow = reader.names.shadow(button?.get("shadow")),
        justify = Justify.CENTER,
        align = CrossAlign.CENTER,
    )
    val icon = reader.icon(button?.get("icon") as? Map<*, *>)
    val decrement = button?.get("decrement") as? String
    val increment = button?.get("increment") as? String
    val pressed = reader.state(raw["pressed"])
    private val disabledRaw = raw["disabled"] as? Map<*, *>
    val disabled = reader.state(disabledRaw)
    val disabledBorder = disabledRaw?.get("border")?.let(reader::border)
    val disabledIcon = reader.names.colour(disabledRaw?.get("icon"))
    /** The value's colour while disabled (the contract's third commit); absent, the value unchanged. */
    val disabledValue = reader.names.colour(disabledRaw?.get("value"))
    /** The visible label's colour while disabled (the fourth commit); absent, unchanged, never faded. */
    val disabledLabel = reader.names.colour(disabledRaw?.get("label"))
    /** Between the visible label and the container (the fourth commit); absent, `gap`. */
    val labelGap = StyleReader.number(raw["labelGap"])
}

/**
 * A Stepper drawn by its [raw] look: the container (its least height, padding, fill, radius, edge and
 * shadow; no fill, no container drawn) holding the minus button, the value (at least `valueWidth`, centred)
 * and the plus button, `gap` apart; each button the `button` square (fill, radius, edge, shadow) round its
 * glyph (`icon`'s size and colour; `decrement` and `increment` name other glyphs). A button that cannot act
 * (the minus at `min`, the plus at `max`, both while disabled) draws the `disabled` partner (absent, at the
 * pack's disabled opacity), the value then in `disabled.value`'s colour while disabled (absent, unchanged,
 * never faded); a pressed one the
 * `pressed` partner (absent, a veil of its glyph's colour). Not `compact`, the label is drawn before it in
 * `label`'s style, taking the row's rest, `labelGap` apart (absent, `gap`), in `disabled.label`'s colour
 * while disabled (absent, unchanged, never faded). At the minimum with an `emptyLabel`, one button in the container's
 * box and the value's style stands in for the three. It keeps the pack's behaviour: the value one adjustable
 * element (its range, set, increase and decrease, a polite live region, arrow keys), each button named
 * "Decrease"/"Increase" with the label, raising its action or writing the value.
 */
@Composable
internal fun LookStepper(model: StepperModel, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { StepperLook(raw, StyleReader(names)) }
    val drawn = rememberDrawnBox()
    val stepper: @Composable (Modifier) -> Unit = { outer ->
        if (model.showsEmpty) {
            StepButton(look, look.container, "container", null, model.emptyName, model.canIncrement, { model.increment() }, outer.drawnHere(drawn)) { glyph ->
                StyledWords(model.emptyLabel.orEmpty(), look.value.copy(color = look.value.color ?: glyph), Modifier.testTag(PickerLookParts.VALUE).inkLook("value", look.value.color), maxLines = 1)
            }
        } else {
            AutoLayout(StackAxis.ROW, look.container, outer.testTag(PickerLookParts.CONTAINER).styledBox(look.container).drawnHere(drawn)) {
                StepButton(look, look.buttonBox, "decrement", look.decrement ?: iconRole("remove"), "Decrease ${model.label}", model.canDecrement, { model.decrement() })
                val interactions = remember { MutableInteractionSource() }
                val value = if (!model.enabled && look.disabledValue != null) look.value.copy(color = look.disabledValue) else look.value
                AutoLayout(
                    StackAxis.STACK,
                    remember(look.valueWidth) { BoxSpec(minWidth = look.valueWidth ?: 0f, justify = Justify.CENTER, align = CrossAlign.CENTER) },
                    Modifier.testTag(PickerLookParts.VALUE)
                        .inkLook("value", value.color)
                        .focusable(interactionSource = interactions)
                        .stepperValue(model),
                ) { StyledWords(model.shown, value, align = Justify.CENTER, maxLines = 1) }
                StepButton(look, look.buttonBox, "increment", look.increment ?: iconRole("add"), "Increase ${model.label}", model.canIncrement, { model.increment() })
            }
        }
    }
    if (model.compact) {
        ExactBox(modifier.ownSize().drawnAt(drawn), align = CrossAlign.CENTER) { stepper(Modifier) }
        return
    }
    val label = if (!model.enabled && look.disabledLabel != null) look.label.copy(color = look.disabledLabel) else look.label
    ExactRow(modifier.fillRoom().drawnAt(drawn), gap = look.labelGap ?: look.container.gap, align = CrossAlign.CENTER) {
        StyledWords(model.label, label, Modifier.autoChild(ChildBox(1f, false, false)).testTag(LookParts.LABEL).inkLook("label", label.color).clearAndSetSemantics {})
        stepper(Modifier)
    }
}

/** One of a looked stepper's buttons, its box [base] reported as [part]: its glyph, or [content] for the empty button. */
@Composable
private fun StepButton(
    look: StepperLook,
    base: BoxSpec,
    part: String,
    icon: String?,
    name: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: (@Composable (Color) -> Unit)? = null,
) {
    val interactions = remember { MutableInteractionSource() }
    val pressedNow by interactions.collectIsPressedAsState()
    val pressed = pressedNow && enabled
    val box = when {
        !enabled -> base.under(look.disabled).let { b -> look.disabledBorder?.let { b.copy(border = it) } ?: b }
        pressed -> base.under(look.pressed)
        else -> base
    }
    val glyph = (if (!enabled) look.disabledIcon else null) ?: look.icon.color ?: LocalOrchelContentColor.current
    val alpha = when {
        !enabled -> look.disabled?.opacity ?: if (look.disabled == null && look.disabledIcon == null && look.disabledBorder == null) LocalOrchelTokens.current.opacity.disabled else 1f
        pressed -> look.pressed?.opacity ?: 1f
        else -> 1f
    }
    val ring = packFocusRing("Stepper", if (part == "decrement") "decrement" else "increment")
    val relay = remember { ExactSize() }
    UnstyledButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.semantics { contentDescription = name }.reportsExact(relay),
        interactionSource = interactions,
        // Its name on its own node, so TalkBack is handed the button's role ([SpokenWords]).
        inner = Modifier.speaksAsOne(""),
    ) {
        AutoLayout(
            StackAxis.ROW,
            box,
            Modifier.feedsExact(relay).testTag(if (part == "container") PickerLookParts.CONTAINER else "look.$part")
                .lookFocusRing(focusVisible(interactions), ring, box.radius)
                .lookOpacity(alpha)
                .styledBox(box, part)
                .pressVeil(pressed && look.pressed == null, box.radius.shape(), glyph, LocalOrchelTokens.current.opacity.pressed),
        ) {
            if (content != null) content(glyph) else if (icon != null) LookGlyph(icon, look.icon.size, glyph, Modifier.testTag(LookParts.ICON))
        }
    }
}

// -- PageIndicator -------------------------------------------------------------------------------------

/** A PageIndicator's look, read once. */
private class DotsLook(raw: Map<*, *>, reader: StyleReader) {
    private val dot = raw["dot"] as? Map<*, *>
    private val current = raw["current"] as? Map<*, *>
    val dotSize = StyleReader.number(dot?.get("size")) ?: 8f
    val dotColour = reader.names.colour(dot?.get("color"))
    val currentWidth = StyleReader.number(current?.get("width")) ?: dotSize
    val currentHeight = StyleReader.number(current?.get("height")) ?: dotSize
    val currentRadius = StyleReader.number(current?.get("radius")) ?: (currentHeight / 2f)
    val currentColour = reader.names.colour(current?.get("color"))
    val gap = StyleReader.number(raw["gap"]) ?: 8f
}

/**
 * A PageIndicator drawn by its [raw] look: one dot per page (`dot`'s diameter and colour), the current one
 * the `current` mark (its width, height, radius and colour: a pill or a larger dot), `gap` apart between
 * their edges, on one centre line. It keeps the pack's behaviour: one adjustable element, "Page n of m", a
 * tap on a dot, the next and previous page actions and the arrow keys, the pack's focus ring round it.
 */
@Composable
internal fun LookPageIndicator(selection: Selection, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { DotsLook(raw, StyleReader(names)) }
    val interactions = remember { MutableInteractionSource() }
    val ring = packFocusRing("PageIndicator", "dots")
    val drawn = rememberDrawnBox()
    LookDots(
        look,
        selection.count,
        selection.index,
        modifier.ownSize()
            .lookFocusRing(focusVisible(interactions), ring, Corners.of(maxOf(look.dotSize, look.currentHeight) / 2f))
            .focusable(interactionSource = interactions)
            .pageIndicatorInput(selection, interactions)
            .drawnHere(drawn)
            .drawnAt(drawn),
    )
}

/** census-batch-6: a Carousel's dots by its `indicator` look ([raw], a PageIndicatorLook), drawn only (the carousel says the slide). */
@Composable
internal fun LookDots(raw: Map<*, *>, count: Int, index: Int, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { DotsLook(raw, StyleReader(names)) }
    LookDots(look, count, index, modifier)
}

@Composable
private fun LookDots(look: DotsLook, count: Int, index: Int, modifier: Modifier) {
    val firstDot = if (index == 0) 1 else 0
    ExactRow(modifier, gap = look.gap, align = CrossAlign.CENTER) {
        repeat(count) { i ->
            val current = i == index
            Box(
                if (current) {
                    Modifier.exactSize(look.currentWidth, look.currentHeight).testTag(PickerLookParts.CURRENT)
                        .designedBox("current", Corners.of(look.currentRadius), look.currentColour, null, null, null)
                } else {
                    Modifier.exactSize(look.dotSize, look.dotSize).testTag(PickerLookParts.DOT)
                        .designedBox(if (i == firstDot) "dot" else null, Corners.of(look.dotSize / 2f), look.dotColour, null, null, null)
                },
            )
        }
    }
}

// -- Rating --------------------------------------------------------------------------------------------

/** A Rating's look, read once. */
private class RatingLook(raw: Map<*, *>, reader: StyleReader) {
    val size = StyleReader.number(raw["size"]) ?: 24f
    val gap = StyleReader.number(raw["gap"]) ?: 0f
    val glyph = raw["glyph"] as? String
    val emptyGlyph = raw["emptyGlyph"] as? String
    val filled = reader.names.colour(raw["filled"])
    val half = reader.names.colour(raw["half"]) ?: filled
    val empty = reader.names.colour(raw["empty"])
    /** The visible label's style; absent, the label is not drawn and stays only the spoken name (as on iOS). */
    val label = (raw["label"] as? Map<*, *>)?.let { reader.type(it) }
    val labelGap = StyleReader.number(raw["labelGap"]) ?: 0f
}

/**
 * How glyph [index] (0-based) of a looked rating is drawn: 1 whole, 0.5 half, 0 empty. A value's fraction
 * from .25 to below .75 is one half glyph; from .75, the next glyph whole (the look's rule; the packs keep
 * their own).
 */
internal fun lookedFill(value: Double, index: Int): Float {
    val f = value - index
    return when {
        f >= 0.75 -> 1f
        f >= 0.25 -> 0.5f
        else -> 0f
    }
}

/**
 * A Rating drawn by its [raw] look: `max` glyphs (the look's `glyph`, any icon of the project's set; absent,
 * the star; an empty place `emptyGlyph`, absent the glyph) of `size`, `gap` apart, filled up to the value in
 * `filled`, a half one with its start half in `half` over the empty glyph, the rest in `empty`; the label
 * above in `label`'s style, `labelGap` over the glyphs, only when the look styles one (otherwise the label
 * is only what is spoken). It keeps the pack's behaviour: one adjustable element
 * ("3 of 5") with set, increase and decrease and arrow keys, a tap on a glyph rating that many; read-only,
 * it takes no input.
 */
@Composable
internal fun LookRating(model: RatingModel, raw: Map<*, *>, modifier: Modifier) {
    val names = currentStyleNames()
    val look = remember(raw, names) { RatingLook(raw, StyleReader(names)) }
    val interactions = remember { MutableInteractionSource() }
    val ring = packFocusRing("Rating", "stars")
    val glyph = look.glyph ?: iconRole("star")
    val emptyGlyph = look.emptyGlyph ?: glyph
    val side = look.size.dp
    val full = catalogIcon(glyph, side, filled = true)
    val hollow = catalogIcon(emptyGlyph, side, filled = look.emptyGlyph == null)
    val ink = LocalOrchelContentColor.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val drawn = rememberDrawnBox()
    val firstHalf = (0 until model.max).firstOrNull { lookedFill(model.value, it) == 0.5f }
    ExactColumn(modifier.ownSize(), gap = look.labelGap) {
        // proof-rating: the label is drawn only where the look styles one (a drawn label over the glyphs on
        // the Canvas); a compiled Rating always carries `label` as its accessible name.
        val words = model.label?.takeIf { it.isNotEmpty() }
        val type = look.label
        if (words != null && type != null) {
            StyledWords(words, type, Modifier.testTag(LookParts.LABEL).inkLook("label", type.color).clearAndSetSemantics {})
        }
        ExactRow(
            Modifier
                .lookFocusRing(focusVisible(interactions), ring, Corners.ZERO)
                .focusable(enabled = !model.readOnly, interactionSource = interactions)
                .ratingValue(model)
                .drawnHere(drawn)
                .drawnAt(drawn),
            gap = look.gap,
        ) {
            repeat(model.max) { index ->
                val fill = lookedFill(model.value, index)
                val whole = fill >= 1f
                val colour = if (whole) look.filled else look.empty
                val part = when {
                    fill == 0.5f -> if (index == firstHalf) "half" else null
                    index == 0 -> "star"
                    else -> null
                }
                Box(
                    Modifier.exactSize(look.size, look.size)
                        .testTag(if (fill == 0.5f) PickerLookParts.HALF else PickerLookParts.STAR)
                        .inkLook(part, if (fill == 0.5f) look.half else colour, if (whole) glyph else emptyGlyph)
                        .then(if (model.readOnly) Modifier else Modifier.pointerInput(model) { detectTapGestures { model.rate(index + 1) } }),
                ) {
                    val base = if (whole) full else hollow
                    base?.let { Image(it, null, Modifier.size(side), colorFilter = ColorFilter.tint(colour ?: ink)) }
                    if (fill == 0.5f && full != null) {
                        // The start half in `half` over the empty glyph (the right half where the layout runs right to left).
                        Image(
                            full, null,
                            Modifier.size(side).drawWithContent {
                                val w = size.width / 2f
                                clipRect(left = if (rtl) w else 0f, right = if (rtl) size.width else w) { this@drawWithContent.drawContent() }
                            },
                            colorFilter = ColorFilter.tint(look.half ?: ink),
                        )
                    }
                }
            }
        }
    }
}
