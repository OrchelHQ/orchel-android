package com.orchel.catalog.g3

import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.orchel.catalog.booleanInput
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * What a Toast or a Banner does with its two-way `open` (catalog-base-components): it shows while
 * the bound path holds `true`, and dismissing writes `false` through the seam's two-way helper, which
 * the shell writes as the person and hydrates back. A Banner whose `open` is absent always shows
 * and cannot be dismissed; a toast's `open` is required. Until the shell hydrates the write back the
 * component hides at once, so a dismissal is immediate (focus, back and dismiss are local).
 */
@Stable
internal class Dismissible(val shown: Boolean, val dismissible: Boolean, private val onDismiss: () -> Unit) {
    fun dismiss() = onDismiss()
}

@Composable
internal fun A2uiComponentScope.rememberDismissible(properties: A2uiComponentProperties, alwaysWhenAbsent: Boolean): Dismissible {
    val input = booleanInput(properties, "open")
    val bound = input.path != null || input.value != null
    // Hidden at once on dismissal, until the hydrated value is no longer true (the write landed).
    var hidden by remember { mutableStateOf(false) }
    LaunchedEffect(input.value) { if (input.value != true) hidden = false }
    val shown = if (bound) input.value == true && !hidden else alwaysWhenAbsent
    val write by rememberUpdatedState(input)
    return Dismissible(shown, dismissible = input.writable) {
        hidden = true
        write.write(false)
    }
}

/** A toast's horizontal swipe: it follows the finger and, released more than 96 dp across, dismisses. */
@Stable
internal class SwipeState {
    var offset by mutableFloatStateOf(0f)
}

@Composable
internal fun Modifier.swipeToDismiss(onDismiss: () -> Unit): Modifier {
    val dismiss by rememberUpdatedState(onDismiss)
    val state = remember { SwipeState() }
    val threshold = with(LocalDensity.current) { 96.dp.toPx() }
    val draggable = rememberDraggableState { state.offset += it }
    return this
        .offset { IntOffset(state.offset.roundToInt(), 0) }
        .draggable(draggable, Orientation.Horizontal, onDragStopped = {
            if (abs(state.offset) > threshold) dismiss()
            state.offset = 0f
        })
}

/** The dismiss action a toast or a dismissible banner offers a screen reader, in place of the swipe. */
internal fun Modifier.dismissActions(onDismiss: () -> Unit): Modifier = semantics {
    dismiss { onDismiss(); true }
    customActions = listOf(CustomAccessibilityAction(G3Strings.DISMISS) { onDismiss(); true })
}
