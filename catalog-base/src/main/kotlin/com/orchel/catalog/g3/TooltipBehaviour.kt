package com.orchel.catalog.g3

import com.orchel.catalog.g1.ownSize
import com.orchel.catalog.drawnHere
import com.orchel.catalog.drawnAt
import com.orchel.catalog.rememberDrawnBox
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.orchel.catalog.overlay.OverlayTrigger
import com.orchel.catalog.overlay.overlayTrigger
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A Tooltip's anchor, the same in every pack (catalog-base-components): [anchor] drawn in a box of
 * at least [minWidth] by [minHeight] (the contract's 48 dp floor, since the anchor is long-pressable), which shows the
 * tip on a long press without taking the press from the anchor (the anchor still gets its taps) and
 * offers the same as its click and long-click actions to a screen reader. The tip's text is merged into the
 * anchor's description after the anchor's own name, so a screen reader hears it without the bubble,
 * and the bubble never holds the only copy of the information; the tip never takes focus.
 */
@Composable
internal fun TooltipAnchor(tip: String, trigger: OverlayTrigger, minWidth: Dp, minHeight: Dp, onShow: () -> Unit, modifier: Modifier = Modifier, anchor: @Composable () -> Unit) {
    val show by rememberUpdatedState(onShow)
    // The anchor keeps its own size in a stretching Row or Column, at the start, as the preview draws it; the
    // box's bounds are the 48 dp floor round it, and the anchor is its drawn box (renderer-parity).
    val drawn = rememberDrawnBox()
    Box(
        modifier
            .ownSize()
            .drawnAt(drawn)
            .overlayTrigger(trigger)
            .sizeIn(minWidth = minWidth, minHeight = minHeight)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val released = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation(PointerEventPass.Initial) }
                    if (released == null) show()
                }
            }
            // A screen reader's activation shows the tip too: a pressable node, so accessibility is handed its
            // touch area grown to the platform's 48 dp round a smaller anchor (Compose grows only a clickable
            // node's), its drawn box and the layout unchanged.
            .semantics(mergeDescendants = true) {
                onClick(label = G3Strings.SHOW_TIP) { show(); true }
                onLongClick(label = G3Strings.SHOW_TIP) { show(); true }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.drawnHere(drawn)) { anchor() }
        // The tip, merged after the anchor's own name; not drawn.
        Box(Modifier.size(1.dp).semantics { contentDescription = tip })
    }
}

/** Hides a shown tip after a while (lengthened as the person's accessibility settings ask). */
@Composable
internal fun TipTimer(open: Boolean, onHide: () -> Unit) {
    // A tip drawn open (render-open) stays shown.
    if (com.orchel.catalog.overlay.isDrawnOpen) return
    val hide by rememberUpdatedState(onHide)
    val manager = LocalAccessibilityManager.current
    val millis = manager?.calculateRecommendedTimeoutMillis(TIP_MILLIS, containsIcons = false, containsText = true, containsControls = false) ?: TIP_MILLIS
    LaunchedEffect(open) {
        if (open) {
            delay(millis)
            hide()
        }
    }
}

private const val TIP_MILLIS = 2_500L
