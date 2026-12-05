package com.orchel.catalog.g3

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.orchel.catalog.currentWidthClass
import com.orchel.core.state.SizeClass
import kotlin.math.roundToInt

/**
 * A BottomSheet's height and drag, the same in every pack (catalog-base-components): it opens at its
 * `detent` (small, a quarter of the window (catalog-range); medium, half; large, nine tenths) and can
 * be expanded to large or collapsed to where it opened (medium, for a large one); a drag on the sheet's handle follows the finger downwards, and released past a
 * threshold dismisses (up past it expands). Every drag has a single-tap or action alternative
 * (contract `dragAlternative`): a tap on the handle dismisses, and the handle carries the dismiss,
 * expand and collapse actions.
 */
@Stable
internal class SheetState(detent: String?, private val onDismiss: () -> Unit) {
    private val startsLarge = detent == "large"
    private val collapsedFraction = if (detent == "small") SMALL else MEDIUM
    var expanded by mutableStateOf(startsLarge)
        private set
    var drag by mutableFloatStateOf(0f)
        private set

    val fraction: Float get() = if (expanded) LARGE else collapsedFraction

    fun expand() { expanded = true }

    fun collapse() { expanded = false }

    fun dismiss() = onDismiss()

    internal fun dragBy(delta: Float) { drag = (drag + delta).coerceAtLeast(-THRESHOLD_PX_CAP) }

    internal fun release(thresholdPx: Float) {
        when {
            drag > thresholdPx -> onDismiss()
            drag < -thresholdPx -> expanded = true
        }
        drag = 0f
    }

    companion object {
        /** catalog-range `detent: small`, the smallest height: a quarter of the window. */
        const val SMALL = 0.25f
        const val MEDIUM = 0.5f
        const val LARGE = 0.9f
        private const val THRESHOLD_PX_CAP = 400f
    }
}

@Composable
internal fun rememberSheetState(detent: String?, onDismiss: () -> Unit): SheetState = remember(detent) { SheetState(detent, onDismiss) }

/** The sheet's own size and position: its detent's share of the window's height, moved down while dragged. */
internal fun Modifier.sheetFrame(state: SheetState): Modifier =
    fillMaxHeight(state.fraction).offset { IntOffset(0, state.drag.coerceAtLeast(0f).roundToInt()) }

/** The most a BottomSheet drawn as a dialog takes across (window-size); the Studio's preview draws the same. */
val SheetDialogMaxWidth = 560.dp

/** The space a BottomSheet drawn as a dialog keeps from the window's edges. */
internal val SheetDialogMargin = 24.dp

/**
 * Whether a BottomSheet draws as a centred dialog (window-size): at expanded width, as Material's
 * sheets do on a wide window; the same scrim, title, content and dismissal, no handle and no drag.
 */
@Composable
internal fun sheetAsDialog(): Boolean = currentWidthClass() == SizeClass.EXPANDED

/** The dialog form's frame: away from the window's edges, at most [SheetDialogMaxWidth] wide, its detent's share of the height. */
internal fun Modifier.sheetDialogFrame(state: SheetState): Modifier =
    padding(SheetDialogMargin).widthIn(max = SheetDialogMaxWidth).fillMaxWidth().fillMaxHeight(state.fraction)

/** The handle's behaviour: a drag that follows and releases, a tap that dismisses, and the three actions, named for a screen reader. */
@Composable
internal fun Modifier.sheetHandle(state: SheetState): Modifier {
    val threshold = with(LocalDensity.current) { 96.dp.toPx() }
    val draggable = rememberDraggableState { state.dragBy(it) }
    return this
        .draggable(draggable, Orientation.Vertical, onDragStopped = { state.release(threshold) })
        .semantics(mergeDescendants = true) {
            contentDescription = G3Strings.DRAG_HANDLE
            onClick(label = G3Strings.DISMISS) { state.dismiss(); true }
            dismiss { state.dismiss(); true }
            if (state.expanded) collapse { state.collapse(); true } else expand { state.expand(); true }
            customActions = listOf(
                CustomAccessibilityAction(G3Strings.DISMISS) { state.dismiss(); true },
                if (state.expanded) CustomAccessibilityAction(G3Strings.COLLAPSE) { state.collapse(); true } else CustomAccessibilityAction(G3Strings.EXPAND) { state.expand(); true },
            )
        }
}

/**
 * An ActionSheet's swipe down (catalog-range): the sheet follows the finger downwards and, released
 * more than 96 dp down, calls [onDismiss]; back, the scrim and its cancel row are the alternatives.
 */
@Composable
internal fun Modifier.swipeDownToDismiss(onDismiss: () -> Unit): Modifier {
    val dismiss by rememberUpdatedState(onDismiss)
    var offset by remember { mutableFloatStateOf(0f) }
    val threshold = with(LocalDensity.current) { 96.dp.toPx() }
    val draggable = rememberDraggableState { offset = (offset + it).coerceAtLeast(0f) }
    return this
        .offset { IntOffset(0, offset.roundToInt()) }
        .draggable(draggable, Orientation.Vertical, onDragStopped = {
            if (offset > threshold) dismiss()
            offset = 0f
        })
}
