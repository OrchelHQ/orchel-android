package com.orchel.catalog.style

import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.roundToInt
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.orchel.catalog.PartLook
import com.orchel.catalog.recipe
import com.orchel.catalog.ref
import com.orchel.catalog.reportLooks

/*
 * census-batch-2: what every looked control owes whatever was drawn: a focus ring for keyboard and switch
 * access (item 6) and press feedback (item 7). Both are the SDK's rules, never drawn on the Canvas.
 */

/**
 * A look's opacity over the whole part (a disabled or pressed partner's `opacity`), drawn as one group as
 * the Canvas draws a layer's opacity, without clipping anything the part draws past its bounds: its drop
 * shadow. `Modifier.alpha` is a layer clipped to the part's box, which cut a disabled control's shadow
 * off at its edge; this group's bounds are the canvas's own clip. Nothing is added at full opacity.
 */
fun Modifier.lookOpacity(alpha: Float): Modifier {
    if (alpha >= 1f) return this
    val a = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()
    return drawWithContent {
        val canvas = drawContext.canvas.nativeCanvas
        val saved = canvas.saveLayerAlpha(null, a)
        drawContent()
        canvas.restoreToCount(saved)
    }
}

/** The anatomy part the render map reports a drawn focus ring as. */
const val FOCUS_RING_PART = "focusRing"

/** The pack's focus ring: its colour and width, and the tokens they came from. */
class FocusRingSpec(val color: Color, val width: Dp, val colorSource: String, val widthSource: String)

/**
 * The pack's focus ring for [component]'s [part]: the recipe's `focused` state's `focusRing` and
 * `focusRingWidth` on that part; where the pack gives the part none (Material 3 rings only its Button),
 * the pack's Button container's, which every pack gives. Null where neither draws one.
 */
@Composable
internal fun packFocusRing(component: String, part: String): FocusRingSpec? =
    ringOf(recipe(component).with("focused").part(part)) ?: ringOf(recipe("Button").with("focused").part("container"))

private fun ringOf(focused: com.orchel.catalog.PartStyle): FocusRingSpec? {
    val color = focused.focusRing
    val width = focused.focusRingWidth
    if (!color.isSpecified || color.alpha == 0f || width.value <= 0f) return null
    return FocusRingSpec(color, width, focused.ref("focusRing") ?: PROPERTY, focused.ref("focusRingWidth") ?: PROPERTY)
}

/**
 * Whether [interactions] holds focus that came by keyboard or switch access (the window's input mode is
 * the keyboard's), never focus that followed a touch (a text field tapped into).
 */
@Composable
internal fun focusVisible(interactions: InteractionSource): Boolean {
    val focused by interactions.collectIsFocusedAsState()
    return focused && LocalInputModeManager.current.inputMode == InputMode.Keyboard
}

/**
 * The pack's focus ring ([ring]) drawn outside [corners]'s shape while [shown]: a band [FocusRingSpec.width]
 * wide whose inner edge is the shape's edge and whose corners are the shape's grown by the width (a
 * square corner stays square), so it follows the radius or the four corners. It takes no layout space;
 * a clipping parent cuts it as it cuts a shadow. While drawn it is reported to the render map as the look
 * part `focusRing` (its colour as `border.colour`, its width as `border.width`, the corners it follows).
 */
internal fun Modifier.lookFocusRing(shown: Boolean, ring: FocusRingSpec?, corners: Corners): Modifier {
    if (!shown || ring == null) return this
    val shape = corners.shape()
    // Over the part's own drawing (its shadow included), outside its shape, so it covers nothing of it.
    return reportLooks { listOf(focusRingLook(ring, corners)) }.drawWithContent {
        drawContent()
        val outline = shape.createOutline(size, layoutDirection, this)
        val inner = when (outline) {
            is androidx.compose.ui.graphics.Outline.Rounded -> outline.roundRect
            is androidx.compose.ui.graphics.Outline.Rectangle -> RoundRect(outline.rect)
            is androidx.compose.ui.graphics.Outline.Generic -> RoundRect(outline.path.getBounds())
        }
        val w = ring.width.toPx()
        val rounded = listOf(inner.topLeftCornerRadius, inner.topRightCornerRadius, inner.bottomRightCornerRadius, inner.bottomLeftCornerRadius).any { it.x > 0f }
        fun grow(r: CornerRadius) = if (!rounded || r.x <= 0f) CornerRadius.Zero else CornerRadius(r.x + w, r.y + w)
        val outer = RoundRect(
            inner.left - w, inner.top - w, inner.right + w, inner.bottom + w,
            grow(inner.topLeftCornerRadius), grow(inner.topRightCornerRadius), grow(inner.bottomRightCornerRadius), grow(inner.bottomLeftCornerRadius),
        )
        val band = Path().apply {
            fillType = PathFillType.EvenOdd
            addRoundRect(outer)
            addRoundRect(inner)
        }
        drawPath(band, ring.color)
    }
}

/** The look a drawn focus ring reports. */
internal fun focusRingLook(ring: FocusRingSpec, corners: Corners): PartLook = PartLook(
    part = FOCUS_RING_PART,
    borderWidth = ring.width,
    borderColor = ring.color,
    radius = if (corners.uniform && !corners.square) corners.topLeft.dp else null,
    corners = if (!corners.uniform) corners.list.map { it.dp } else null,
    source = buildMap {
        put("border.width", ring.widthSource)
        put("border.colour", ring.colorSource)
        if (!corners.square) put("radius", PROPERTY)
    },
)

/**
 * A looked part's press with no `pressed` partner ([veil]): a veil of [ink] at the pack's pressed
 * opacity over the part, clipped to [shape], as a looked Button draws it.
 */
internal fun Modifier.pressVeil(veil: Boolean, shape: Shape, ink: Color, opacity: Float): Modifier =
    if (!veil) this else drawWithContent {
        drawContent()
        drawOutline(shape.createOutline(size, layoutDirection, this), ink.copy(alpha = opacity))
    }
