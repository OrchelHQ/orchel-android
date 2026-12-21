package com.orchel.catalog.style

import android.icu.text.BreakIterator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.LayoutModifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import kotlin.math.ceil
import kotlin.math.roundToInt

/*
 * design-run-fixes: words at a large text size are never split across lines, nor a countdown cut. A
 * word wider than the width its text is given is broken by the platform wherever it falls
 * ("Ophthalmolo / gy"): such a text draws instead at the largest size at which its longest word fits,
 * never under its size at the usual text size, and wraps between words only. iOS keeps the same rule.
 *
 * A hyphenated word may break after its hyphen, on the canvas and on iOS. Android's line layout lets it
 * only with hyphenation on, which would cut plain words too ("Alexan / dra"), so a break of no width is
 * written after the hyphen (text-conformance: in every text, not only one whose word was split, or its
 * lines end elsewhere than the canvas's).
 */

/**
 * The text size a text draws at so that none of its words is split ([scale], the person's own unless a
 * word is too long for its room), found from the text's own layouts.
 */
internal class WordsFit(private val person: Density) {
    var scale by mutableFloatStateOf(person.fontScale)
        private set

    /** The width [scale] was found for. */
    private var room = 0

    fun laid(layout: TextLayoutResult) {
        val width = layout.layoutInput.constraints.maxWidth
        if (width == Constraints.Infinity || width <= 0) return
        val text = layout.layoutInput.text.text
        val breaks = LineBreaks(text)
        // A line may begin where the language lets one: after a space or a hyphen, between most Chinese or Japanese characters.
        val split = (1 until layout.lineCount).any { line -> layout.getLineStart(line).let { it in 1 until text.length && !breaks.before(it) } }
        if (person.fontScale <= 1f) return
        // Drawn larger again only in a room clearly wider: the row it stands in shares its own by what this text takes.
        if (!split && (scale == person.fontScale || width <= room * WIDER)) return
        val size = layout.layoutInput.style.fontSize.takeIf { it.isSp } ?: return
        val wanted = px(size, scale) * (width - 1) / layout.multiParagraph.minIntrinsicWidth
        val fits = largest(size, wanted)
        room = width
        // Split although its measure said it fits (a face's own rounding): a step smaller.
        scale = if (split && fits >= scale) (scale * STEP).coerceAtLeast(1f) else fits
    }

    /** How much wider a text of [size] is at the [asked] size than as drawn. */
    fun wider(size: TextUnit, asked: WordsSize): Float = when {
        !size.isSp -> 1f
        asked == WordsSize.PERSON -> px(size, person.fontScale) / px(size, scale)
        else -> px(size, person.fontScale.coerceAtMost(1f)) / px(size, scale)
    }

    private fun px(size: TextUnit, scale: Float): Float = with(Density(person.density, scale)) { size.toPx() }

    /** The largest scale, from the usual one to the person's, at which [size] is at most [wanted] px (Android scales large text less than small). */
    private fun largest(size: TextUnit, wanted: Float): Float {
        if (px(size, person.fontScale) <= wanted) return person.fontScale
        var low = 1f
        var high = person.fontScale
        repeat(SEARCH) {
            val middle = (low + high) / 2f
            if (px(size, middle) <= wanted) low = middle else high = middle
        }
        return low
    }

    private companion object {
        const val STEP = 0.95f
        const val WIDER = 1.1f
        const val SEARCH = 12
    }
}

/** The text size a row short of room asks its children's longest words at: the usual one, or the person's. */
internal enum class WordsSize { USUAL, PERSON }

/** The size a least width is asked at while a row shares its room ([AutoLayoutPolicy]), on the layout's own thread; null: as drawn. */
internal object LeastWords {
    private val asked = ThreadLocal<WordsSize?>()
    val size: WordsSize? get() = asked.get()

    inline fun <T> at(size: WordsSize, ask: () -> T): T {
        val before = asked.get()
        asked.set(size)
        try {
            return ask()
        } finally {
            asked.set(before)
        }
    }
}

/**
 * [text], whose least width is its longest word's at the size asked ([LeastWords]), whatever size [fit]
 * draws it at now. A text no line may part ([LineBreaks]) is as wide as all of it: off a device Compose
 * measures its words by Java's line rules alone.
 */
internal class LeastWordsModifier(private val fit: WordsFit, private val type: TextUnit, private val text: String) : LayoutModifier {
    private val whole by lazy { LineBreaks(text).let { breaks -> (1 until text.length).none(breaks::before) } }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int {
        val drawn = if (whole) measurable.maxIntrinsicWidth(height) else measurable.minIntrinsicWidth(height)
        val size = LeastWords.size ?: return drawn
        return ceil(drawn * fit.wider(type, size)).toInt()
    }

    override fun equals(other: Any?): Boolean = other is LeastWordsModifier && other.fit === fit && other.type == type && other.text == text
    override fun hashCode(): Int = (System.identityHashCode(fit) * 31 + type.hashCode()) * 31 + text.hashCode()
}

/**
 * Where the language lets a line of [words] begin, by the rules Android lays lines out with: Java's, which
 * the Studio's preview and the tests would run on, also part "10:30" after its colon.
 */
internal class LineBreaks(words: String) {
    private val breaks = BreakIterator.getLineInstance().apply { setText(words) }

    fun before(index: Int): Boolean = breaks.isBoundary(index)
}

/**
 * After a hyphen inside a word: a letter or digit before it and a letter after. Not before a digit, where
 * the language's rule lets no line end ("21-12", "Covid-19"). After an en or em dash before either
 * (larger-text: "09:30–10:15"), where the language's rule, the canvas and iOS end a line and Android's layout does not.
 */
private val OPENS = Regex("(?<=[\\p{L}\\p{N}][-\u2010])(?=\\p{L})|(?<=[\\p{L}\\p{N}][\u2013\u2014])(?=[\\p{L}\\p{N}])")

/** A place a line may break, of no width (a zero width space). */
private const val BREAK = "\u200B"

/** [text] with a break after each hyphen inside a word. */
internal fun opened(text: String): String = text.replace(OPENS, BREAK)

/** [runs] of [text] over the same words of [opened]'s. */
internal fun opened(text: String, runs: List<RunSpec>): List<RunSpec> {
    fun at(index: Int) = index + OPENS.findAll(text).count { it.range.first < index }
    return runs.map { it.copy(start = at(it.start), length = at(it.start + it.length) - at(it.start)) }
}

/** [content]'s text, whose layouts it hands to the [WordsFit], at the text size at which none of its words is split. */
@Composable
internal fun WholeWords(text: String, type: Any?, content: @Composable (WordsFit) -> Unit) {
    val density = LocalDensity.current
    val fit = remember(text, type, density) { WordsFit(density) }
    if (fit.scale == density.fontScale) content(fit) else CompositionLocalProvider(LocalDensity provides Density(density.density, fit.scale)) { content(fit) }
}

/**
 * One line that cannot wrap (a countdown's figures and their words) whole in the width it is given:
 * where it is wider, drawn smaller as one, its box as wide as the width and as much shorter.
 */
internal fun Modifier.wholeLine(): Modifier = this then WholeLine

private object WholeLine : LayoutModifier {
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val line = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
        if (!constraints.hasBoundedWidth || line.width <= constraints.maxWidth + 1) {
            val width = line.width.coerceIn(constraints.minWidth, constraints.maxWidth)
            return layout(width, line.height) { line.placeRelative(0, 0) }
        }
        val factor = constraints.maxWidth / line.width.toFloat()
        val height = (line.height * factor).roundToInt().coerceIn(constraints.minHeight, constraints.maxHeight)
        return layout(constraints.maxWidth, height) {
            line.placeWithLayer(0, 0) {
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = factor
                scaleY = factor
            }
        }
    }

    // one-layout-engine: its intrinsics are the line's, as wide as it is (it is never wrapped), and as
    // much shorter as it is drawn smaller in a narrower width.
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = measurable.maxIntrinsicWidth(Constraints.Infinity)
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = measurable.maxIntrinsicWidth(Constraints.Infinity)
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = scaledHeight(measurable, width)
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = scaledHeight(measurable, width)
    private fun scaledHeight(measurable: IntrinsicMeasurable, width: Int): Int {
        val wide = measurable.maxIntrinsicWidth(Constraints.Infinity)
        val tall = measurable.maxIntrinsicHeight(wide)
        return if (width == Constraints.Infinity || wide <= width + 1) tall else (tall * width / wide.toFloat()).roundToInt()
    }
}
