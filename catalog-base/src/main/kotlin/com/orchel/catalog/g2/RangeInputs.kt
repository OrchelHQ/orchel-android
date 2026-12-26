package com.orchel.catalog.g2

import androidx.compose.foundation.Indication
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import com.orchel.catalog.PartStyle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * What the catalog-range inputs draw the same way in every pack, from the parts a pack passes in: the
 * Chip's remove target, the ChoicePicker's wheel, a TextField's boxes, and the announced error line.
 * Foundation only, no Material and no values of its own: every size and colour is a recipe part's.
 */

// -- Chip remove ------------------------------------------------------------------------------------

/**
 * Where a chip's trailing close glyph sits inside the frame its remove target is placed in: the glyph
 * is drawn inside the chip (its pill clips), and the target, the remove part's full size, is centred on
 * it over the chip, so it is its own 48 dp target without making the chip taller.
 */
@Stable
class TrailingSpot {
    private var frame: LayoutCoordinates? = null
    private var glyph: LayoutCoordinates? = null

    /** The glyph's centre in the frame's coordinates; unspecified until both are placed. */
    var center by mutableStateOf(Offset.Unspecified)
        private set

    internal fun placeFrame(coordinates: LayoutCoordinates) {
        frame = coordinates
        update()
    }

    internal fun placeGlyph(coordinates: LayoutCoordinates) {
        glyph = coordinates
        update()
    }

    private fun update() {
        val f = frame?.takeIf { it.isAttached } ?: return
        val g = glyph?.takeIf { it.isAttached } ?: return
        val next = f.localPositionOf(g, Offset(g.size.width / 2f, g.size.height / 2f))
        if (next != center) center = next
    }
}

/** The frame a [TrailingSpot]'s target is placed in: the chip's outer box. */
fun Modifier.trailingFrame(spot: TrailingSpot): Modifier = onGloballyPositioned(spot::placeFrame)

/** The glyph a [TrailingSpot]'s target is centred on. */
fun Modifier.trailingGlyph(spot: TrailingSpot): Modifier = onGloballyPositioned(spot::placeGlyph)

/**
 * A chip's remove button (catalog-range, [com.orchel.core.contract.ChipRemoveContract]): a [width] by
 * [height] target centred on [spot]'s glyph, a Button named [name] raising [onRemove] and never the
 * chip's action. Drawn nothing itself; [indication] is the pack's pressed feedback, in [shape].
 */
@Composable
fun RemoveTarget(spot: TrailingSpot, width: Dp, height: Dp, name: String, onRemove: () -> Unit, indication: Indication?, shape: Shape, enabled: Boolean = true) {
    val center = spot.center
    if (!center.isSpecified) return
    val density = LocalDensity.current
    val w = with(density) { width.toPx() }
    val h = with(density) { height.toPx() }
    val interactions = remember { MutableInteractionSource() }
    Box(
        Modifier
            .offset { IntOffset((center.x - w / 2).roundToInt(), (center.y - h / 2).roundToInt()) }
            .size(width, height)
            .clip(shape)
            .semantics { contentDescription = name }
            .clickable(interactionSource = interactions, indication = indication, enabled = enabled, role = Role.Button, onClick = onRemove),
    )
}

// -- error line -------------------------------------------------------------------------------------

/**
 * An input's error text (catalog-range `error`) in [style]: a polite live region, so it is announced
 * when it appears and when it changes, never on a redraw that leaves it as it was. [drawn] is the text
 * as its glyphs are drawn (a looked field's supporting style in a letter case, t3-gaps).
 */
@Composable
fun ErrorLine(text: String, style: TextStyle, modifier: Modifier = Modifier, drawn: String = text) {
    BasicText(drawn, modifier.semantics { liveRegion = LiveRegionMode.Polite; error(text) }, style = style)
}

// -- ChoicePicker wheel -----------------------------------------------------------------------------

/** How many rows a wheel shows: the chosen one centred, one above and one below. */
private const val WHEEL_ROWS = 3

/**
 * A ChoicePicker's `wheel` (catalog-range): one choice on a list that snaps each option to the centre,
 * [rowHeight] per row with [WHEEL_ROWS] showing. The option settled in the centre is chosen (written
 * once the scroll rests); a tap on a row, or a screen reader's selection, chooses it too and the wheel
 * turns to it. The chosen row is in [chosen], the others in [other]; two [rule]s of [ruleWidth] mark
 * the centre. A selectable group of radio-button options, each announcing n of m.
 */
@Composable
fun ChoiceWheel(model: ChoicePickerModel, chosen: TextStyle, other: TextStyle, rowHeight: Dp, rule: Color, ruleWidth: Dp, modifier: Modifier = Modifier) {
    val options = model.options
    val selectedIndex = options.indexOfFirst(model::isSelected)
    val state = rememberLazyListState(selectedIndex.coerceAtLeast(0))
    val fling = rememberSnapFlingBehavior(state, SnapPosition.Center)
    val select by rememberUpdatedState(model.onSelect)
    LaunchedEffect(state, options) {
        snapshotFlow { if (state.isScrollInProgress) null else centred(state) }
            .filterNotNull()
            .distinctUntilChanged()
            .drop(1) // what shows when it is drawn is not a choice
            .collect { index -> options.getOrNull(index)?.let { select(it.value) } }
    }
    LaunchedEffect(selectedIndex) {
        if (selectedIndex >= 0 && !state.isScrollInProgress && centred(state) != selectedIndex) state.animateScrollToItem(selectedIndex)
    }
    LazyColumn(
        modifier
            .fillMaxWidth()
            .height(rowHeight * WHEEL_ROWS)
            .drawWithContent {
                drawContent()
                val stroke = ruleWidth.toPx()
                val top = rowHeight.toPx() * (WHEEL_ROWS / 2)
                drawRect(rule, topLeft = Offset(0f, top), size = androidx.compose.ui.geometry.Size(size.width, stroke))
                drawRect(rule, topLeft = Offset(0f, top + rowHeight.toPx() - stroke), size = androidx.compose.ui.geometry.Size(size.width, stroke))
            }
            .selectableGroup()
            .choiceCollection(options.size),
        state = state,
        contentPadding = PaddingValues(vertical = rowHeight * (WHEEL_ROWS / 2)),
        flingBehavior = fling,
        userScrollEnabled = model.enabled,
    ) {
        itemsIndexed(options) { index, option ->
            val selected = model.isSelected(option)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(rowHeight)
                    .selectable(selected = selected, enabled = model.enabled, role = Role.RadioButton) { model.onSelect(option.value) }
                    .choiceItem(index),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(option.label, style = (if (selected) chosen else other).copy(textAlign = TextAlign.Center))
            }
        }
    }
}

/** The index of the row nearest the wheel's centre. */
private fun centred(state: LazyListState): Int? {
    val info = state.layoutInfo
    val middle = (info.viewportStartOffset + info.viewportEndOffset) / 2
    return info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - middle) }?.index
}

// -- TextField boxes --------------------------------------------------------------------------------

/**
 * A box field (catalog-range `boxes`): one [box] per character, [count] of them [gap] apart, the box
 * that takes the next character edged in [active] at [activeWidth] while the field has focus, every box
 * edged in [invalid] while the field is invalid, and each character masked when [masked]. One text
 * field underneath, named [name], so it is one input to a screen reader and to autofill; it takes at
 * most [count] characters, and [onFull] is raised when the person fills the last box.
 */
@Composable
fun CodeBoxes(
    state: TextFieldState,
    count: Int,
    box: PartStyle,
    gap: Dp,
    active: Color,
    activeWidth: Dp,
    invalid: Color?,
    masked: Boolean,
    name: String,
    enabled: Boolean,
    readOnly: Boolean,
    keyboard: KeyboardOptions,
    onKeyboardAction: KeyboardActionHandler?,
    onFull: () -> Unit,
    disabledAlpha: Float,
    modifier: Modifier = Modifier,
) {
    val full by rememberUpdatedState(onFull)
    // A field nobody may type in is filled by something else, which is not the person's last character.
    val open by rememberUpdatedState(enabled && !readOnly)
    LaunchedEffect(state, count) {
        snapshotFlow { state.text.length }
            .distinctUntilChanged()
            .drop(1) // a value already full when drawn is not the person filling it
            .collect { if (it == count && open) full() }
    }
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    BasicTextField(
        state = state,
        modifier = modifier.semantics { contentDescription = name },
        enabled = enabled,
        readOnly = readOnly,
        inputTransformation = InputTransformation.maxLength(count),
        // The text under the boxes is what is selected, copied and read out, so it is masked as they are.
        outputTransformation = PasswordMask.takeIf { masked },
        keyboardOptions = keyboard,
        onKeyboardAction = onKeyboardAction,
        lineLimits = TextFieldLineLimits.SingleLine,
        interactionSource = interactions,
        decorator = { inner ->
            Box(Modifier.alpha(if (enabled) 1f else disabledAlpha)) {
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    val text = state.text
                    repeat(count) { index ->
                        val next = focused && (index == text.length || (text.length == count && index == count - 1))
                        val edge = when {
                            next -> active
                            invalid != null -> invalid
                            else -> box.border
                        }
                        Box(
                            Modifier
                                .size(box.width, box.height)
                                .border(if (next) activeWidth else box.borderWidth, edge, box.shape),
                            contentAlignment = Alignment.Center,
                        ) {
                            val character = text.getOrNull(index)?.let { if (masked) BULLET else it.toString() }
                            if (character != null) BasicText(character, style = box.text.copy(textAlign = TextAlign.Center))
                        }
                    }
                }
                // The editable text, under the boxes and not drawn: it takes the focus, the keys and the cursor.
                Box(Modifier.matchParentSize().alpha(0f)) { inner() }
            }
        },
    )
}

private const val BULLET = "•"
