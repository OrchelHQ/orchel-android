package com.orchel.catalog.style

import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration

/*
 * census-batch-8: `decoration` and `decorationColor` on a text style and a run. A line in the words' own
 * colour is the platform's (a span's TextDecoration, drawn from the face's own metrics); a line in a
 * colour of its own, which Compose cannot give a span, is drawn here over the words at the same face's
 * metrics (Paint's underline and strike-through position and thickness), across the words and the
 * spaces between them on each line they run over.
 */

/** The platform's decoration for [line]. */
internal fun TextLine.decoration(): TextDecoration = when (this) {
    TextLine.UNDERLINE -> TextDecoration.Underline
    TextLine.STRIKETHROUGH -> TextDecoration.LineThrough
}

/** Whether a line in [lineColor] over words in [ink] is the platform's span (null, or the words' own colour). */
internal fun platformDrawn(lineColor: Color?, ink: Color?): Boolean = lineColor == null || lineColor == ink

/** A line of its own colour over [start] to [end] of a text, in [style]'s face at [style]'s size. */
internal class ColouredLine(val start: Int, val end: Int, val line: TextLine, val color: Color, val style: TextStyle)

/** A coloured line's offset from the baseline and thickness in px, from its face's metrics. */
private class LineMetrics(val offset: Float, val thickness: Float)

@Composable
private fun metricsOf(lines: List<ColouredLine>): List<LineMetrics> {
    val resolver = LocalFontFamilyResolver.current
    val density = LocalDensity.current
    return lines.map { l ->
        val face = runCatching {
            resolver.resolve(l.style.fontFamily, l.style.fontWeight ?: FontWeight.Normal, l.style.fontStyle ?: FontStyle.Normal).value as? Typeface
        }.getOrNull()
        val px = with(density) { l.style.fontSize.toPx() }
        val paint = Paint().apply {
            typeface = face
            textSize = px
        }
        val under = l.line == TextLine.UNDERLINE
        // Paint names the face's own line from API 29; below it, as for a face that names none, the platform's usual proportions.
        val named = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val offset = if (!named) null else if (under) paint.underlinePosition else paint.strikeThruPosition
        val thickness = if (!named) null else if (under) paint.underlineThickness else paint.strikeThruThickness
        LineMetrics(
            offset?.takeIf { it.isFinite() } ?: if (under) px / 9f else -px * 6f / 21f,
            thickness?.takeIf { it.isFinite() && it > 0f } ?: (px / 18f),
        )
    }
}

/**
 * [lines] drawn over the text whose layout [layout] holds once it is laid out: on each line a range runs
 * over, from its first character to its last visible one, at the baseline plus the face's offset.
 */
@Composable
internal fun Modifier.colouredLines(lines: List<ColouredLine>, layout: () -> TextLayoutResult?): Modifier {
    if (lines.isEmpty()) return this
    val metrics = metricsOf(lines)
    return drawWithContent {
        drawContent()
        val text = layout() ?: return@drawWithContent
        val length = text.layoutInput.text.length
        lines.forEachIndexed { i, l ->
            val start = l.start.coerceIn(0, length)
            val end = l.end.coerceIn(start, length)
            if (start == end) return@forEachIndexed
            val m = metrics[i]
            for (line in text.getLineForOffset(start)..text.getLineForOffset(end - 1)) {
                val visibleEnd = text.getLineEnd(line, visibleEnd = true)
                val s = maxOf(start, text.getLineStart(line))
                val e = minOf(end, visibleEnd)
                if (e <= s) continue
                val x1 = text.getHorizontalPosition(s, usePrimaryDirection = true)
                // The last character's far edge (a line's end offset is the next line's start).
                val last = text.getBoundingBox(e - 1)
                val x2 = if (x1 <= last.left) last.right else last.left
                val y = text.getLineBaseline(line) + m.offset
                drawRect(l.color, Offset(minOf(x1, x2), y), Size(kotlin.math.abs(x2 - x1), m.thickness))
            }
        }
    }
}
