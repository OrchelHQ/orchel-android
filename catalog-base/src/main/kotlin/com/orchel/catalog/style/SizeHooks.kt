package com.orchel.catalog.style

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import com.orchel.catalog.LocalOrchelContentColor
import kotlin.math.ceil

/*
 * one-layout-engine: the pieces a drawer's size hook ([SizeHook], [sizesItself]) is written from: its
 * words measured by the platform's text measurer at the room offered, outside any layout pass.
 */

/** [text] in [type] at a room in dp (infinite: one line): its width and height in dp, the height its lines at the type's line height. */
@Composable
internal fun rememberWords(text: String, type: TypeSpec): (Float) -> FloatArray {
    val measurer = rememberTextMeasurer(cacheSize = 2)
    val density = LocalDensity.current
    val ink = LocalOrchelContentColor.current
    val direction = LocalLayoutDirection.current
    return remember(text, type, density, measurer, direction) {
        val style = styledTextStyle(type, Justify.START, density, ink, direction)
        val size = type.size ?: 16f
        val line = type.lineHeight?.let { with(density) { size.sp.toPx() } * it / size }
        val words = cased(text, type.case)
        val measure: (Float) -> FloatArray = { room ->
            val most = if (room.isInfinite()) Constraints.Infinity else ceil(room * density.density - 0.01f).toInt().coerceAtLeast(0)
            val laid = measurer.measure(words, style, constraints = Constraints(maxWidth = most), density = density)
            floatArrayOf(laid.size.width / density.density, (if (line != null) laid.lineCount * line else laid.size.height.toFloat()) / density.density)
        }
        measure
    }
}
