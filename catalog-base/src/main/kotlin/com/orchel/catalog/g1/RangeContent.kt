package com.orchel.catalog.g1

import com.orchel.catalog.style.lookObject
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.runtime.A2uiProperty
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import com.orchel.catalog.LocalCatalogClock
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.LocalOrchelTextAlign
import com.orchel.catalog.PartStyle
import com.orchel.catalog.Recipe
import com.orchel.catalog.g2.ExternalLinks
import com.orchel.catalog.recipe
import com.orchel.core.contract.RichTextContract
import com.orchel.core.countdown.Countdown
import com.orchel.core.countdown.CountdownDirection
import com.orchel.core.countdown.CountdownFormat
import com.orchel.core.countdown.CountdownReading
import com.orchel.core.countdown.CountdownUnit
import com.orchel.core.countdown.CountdownUnits
import com.orchel.core.media.MediaPolicy
import com.orchel.core.media.MediaRef
import com.orchel.core.media.MediaSource
import com.orchel.core.richtext.RichBlock
import com.orchel.core.richtext.RichDocument
import com.orchel.core.richtext.RichInline
import com.orchel.core.richtext.RichText
import java.util.Locale
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.coroutines.delay
import kotlinx.datetime.TimeZone

/*
 * The two content components catalog-range adds to G1, shared by every pack: `RichText` (Orchel's
 * Markdown subset, parsed once in core) and `Countdown` (time to or since an instant, kept by the
 * device's clock in core). A pack's drawer gives only its text (BasicText or Material's Text) and its
 * rule; the layout, the spans and the clock are here, every value from the component's recipe.
 */

/** How a pack draws one text of a RichText or a Countdown: [text] in [style], at most [maxLines] (null: all), reporting its layout. */
typealias PackTextDrawer = @Composable (text: AnnotatedString, style: TextStyle, modifier: Modifier, maxLines: Int?, onLayout: (TextLayoutResult) -> Unit) -> Unit

/**
 * `RichText` (parts `label`, `heading`, `list`, `quote`, `rule`, `code`, `link`, `more`): `text` in
 * Orchel's Markdown subset ([RichText.parse]), in the recipe's body style and its `tone` (as Text's),
 * clamped at `maxLines` (1 to 40) across its blocks, with a More and Less control when `expandable`
 * ([Expandable]). Headings announce as headings, a list as a collection of its items, and a link as a
 * link that opens in the browser only when [MediaPolicy] admits it; a refused link is its label.
 */
abstract class RichTextComponent : A2uiComponent {
    final override val name = "RichText"
    final override val description = "Formatted text: paragraphs, headings, strong, emphasis, code, lists, quotes, rules and links."
    final override val properties: List<A2uiProperty<*>> get() = listOf(Text, TextContract.Tone, MaxLines, TextContract.Expandable, Weight)

    @Composable
    override fun A2uiComponentScope.isReady(properties: A2uiComponentProperties): Boolean = properties.bind(Text) != null

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val source = properties.bind(Text) ?: return
        val document = remember(source) { RichText.parse(source) }
        val tone = properties.get(TextContract.Tone)?.let { wire -> TextTone.entries.firstOrNull { it.wire == wire } }
        val clamp = RichTextContract(properties.get(MaxLines)?.toInt()?.coerceIn(1, 40), properties.get(TextContract.Expandable) == true)
        // census-batch-8: a looked rich text is drawn by its look under every drawer set.
        properties.lookObject()?.let { return com.orchel.catalog.style.LookRichText(document, tone, clamp, it, modifier) }
        Draw(
            document = document,
            tone = properties.get(TextContract.Tone)?.let { wire -> TextTone.entries.firstOrNull { it.wire == wire } },
            contract = RichTextContract(properties.get(MaxLines)?.toInt()?.coerceIn(1, 40), properties.get(TextContract.Expandable) == true),
            modifier = modifier,
        )
    }

    /** [document] in [tone], clamped and expanded as [contract] says. */
    @Composable
    abstract fun A2uiComponentScope.Draw(document: RichDocument, tone: TextTone?, contract: RichTextContract, modifier: Modifier)

    companion object {
        val Text = A2uiProperty.dynamicString("text", true, "Formatted text in Orchel's Markdown subset.")
        val MaxLines = A2uiProperty.number("maxLines", false, "At most this many lines, 1 to 40, across the blocks.")
    }
}

/**
 * [document] laid out as blocks in [recipe] (`RichText`): paragraphs in `label` (its `gap` between
 * blocks), headings in `heading` and `heading1` to `heading3` (`paddingTop` above one that follows a
 * block), lists with one marker column as wide as the widest bullet or number (at least `list`'s
 * `paddingX` with the gap), `gap` after it and between items, quotes after a `quote` bar of its `borderWidth` and inset `paddingX`, rules drawn by
 * [rule], code on `code`'s fill and links in `link`'s colour, underlined. Each text is drawn by [text];
 * [lines] clamps the whole document: each text takes what the ones before it left, a text with none
 * left is not drawn, and [overflowed] hears whether anything was cut.
 */
@Composable
fun RichTextLayout(
    document: RichDocument,
    tone: TextTone?,
    recipe: Recipe,
    lines: Int?,
    overflowed: (Boolean) -> Unit,
    modifier: Modifier,
    text: PackTextDrawer,
    /** census-batch-8: a looked RichText's paragraphs, their gap and their runs, over the recipe's. */
    looked: LookedRich? = null,
    rule: @Composable (PartStyle) -> Unit,
) {
    val label = recipe.part("label", tone?.detail.orEmpty())
    val color = looked?.body?.color ?: tonedContent(tone?.wire, label.content, LocalOrchelContentColor.current)
    val body = looked?.body ?: label.type.copy(color = color)
    val packSpans = RichSpans(recipe, label)
    val spans: @Composable (List<RichInline>) -> AnnotatedString = if (looked != null) { inlines -> remember(inlines, looked) { looked.spans(inlines) } } else { inlines -> packSpans.of(inlines) }
    val budget = remember(document, lines) { LineBudget(lines) }
    var index = 0
    val listPart = recipe.part("list")
    val quote = recipe.part("quote")
    LaunchedEffect(budget.cut) { overflowed(budget.cut) }
    // A looked RichText stacks its blocks in exact pixels, rounded once (the proof gate at a fractional density).
    val stack: @Composable (@Composable () -> Unit) -> Unit = if (looked != null) {
        { blocks -> com.orchel.catalog.style.ExactColumn(modifier, gap = looked.gap.value) { blocks() } }
    } else {
        { blocks -> Column(modifier, verticalArrangement = Arrangement.spacedBy(label.gap)) { blocks() } }
    }
    stack {
        document.blocks.forEachIndexed { position, block ->
            val at = index
            when (block) {
                is RichBlock.Paragraph -> {
                    index++
                    budget.Text(at, text, spans(block.inlines), body, Modifier)
                }
                is RichBlock.Heading -> {
                    index++
                    val heading = recipe.part("heading", block.level.coerceIn(1, 3).toString())
                    val above = if (position == 0) Modifier else Modifier.padding(top = heading.paddingTop)
                    budget.Text(at, text, spans(block.inlines), heading.type.copy(color = tonedContent(tone?.wire, heading.content, color)), above.semantics { heading() })
                }
                is RichBlock.ListBlock -> {
                    index += block.items.size
                    if (budget.left(at) != 0) {
                        Column(
                            Modifier.semantics { collectionInfo = CollectionInfo(rowCount = block.items.size, columnCount = 1) },
                            verticalArrangement = Arrangement.spacedBy(listPart.gap),
                        ) {
                            val markers = block.items.indices.map { if (block.ordered) "${(block.start ?: 1) + it}." else "•" }
                            // One marker column for the whole list: as wide as its widest marker (and the recipe's
                            // indent less the gap, so a bullet still indents by `paddingX`), then the list's gap.
                            val measurer = rememberTextMeasurer()
                            val density = LocalDensity.current
                            val widest = markers.maxOf { with(density) { measurer.measure(it, body, softWrap = false).size.width.toDp() } }
                            val column = maxOf(widest, listPart.paddingX - listPart.gap)
                            block.items.forEachIndexed { item, inlines ->
                                if (budget.left(at + item) == 0) return@forEachIndexed
                                Row(Modifier.semantics(mergeDescendants = true) { collectionItemInfo = CollectionItemInfo(item, 1, 0, 1) }) {
                                    // Numbers end-aligned in their column, whatever the stack around aligns text to.
                                    CompositionLocalProvider(LocalOrchelTextAlign provides TextAlign.End) {
                                        text(AnnotatedString(markers[item]), body, Modifier.width(column), null) {}
                                    }
                                    Spacer(Modifier.width(listPart.gap))
                                    budget.Text(at + item, text, spans(inlines), body, Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
                is RichBlock.Quote -> {
                    index++
                    if (budget.left(at) != 0) {
                        Row(Modifier.height(IntrinsicSize.Min)) {
                            Box(Modifier.width(quote.borderWidth).fillMaxHeight().background(quote.border))
                            budget.Text(at, text, spans(block.inlines), body, Modifier.padding(start = quote.paddingX).weight(1f))
                        }
                    }
                }
                RichBlock.Rule -> if (budget.left(at) != 0) rule(recipe.part("rule"))
            }
        }
    }
}

/** census-batch-8: what a looked RichText lays over the recipe's: its paragraphs' style, the gap between blocks and its runs' spans. */
class LookedRich(val body: TextStyle, val gap: androidx.compose.ui.unit.Dp, val spans: (List<RichInline>) -> AnnotatedString)

/** The inline spans of a RichText in [recipe]: strong in the body's emphasized weight, emphasis italic, code on `code`'s fill, links in `link`'s colour. */
private class RichSpans(recipe: Recipe, label: PartStyle) {
    private val strong = recipe.part("label", "BaseEmphasized").type.fontWeight ?: FontWeight.Bold
    private val code = recipe.part("code")
    private val link = recipe.part("link")
    private val body = label

    @Composable
    fun of(inlines: List<RichInline>): AnnotatedString {
        val context = LocalContext.current
        return remember(inlines, body, code, link) {
            buildAnnotatedString {
                inlines.forEach { run ->
                    when (run) {
                        is RichInline.Text -> append(run.text)
                        is RichInline.Strong -> withStyle(SpanStyle(fontWeight = strong)) { append(run.text) }
                        is RichInline.Emphasis -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(run.text) }
                        // The pack names no mono family of its own: the platform's monospace.
                        is RichInline.Code -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = code.background)) { append(run.text) }
                        is RichInline.Link -> {
                            val admitted = MediaPolicy.DEFAULT.admit(run.url, setOf(MediaSource.LINK)) as? MediaRef.Remote
                            if (admitted == null) {
                                append(run.text)
                            } else {
                                val style = TextLinkStyles(SpanStyle(color = link.content, textDecoration = TextDecoration.Underline))
                                withLink(LinkAnnotation.Clickable(RICH_LINK_TAG, style) { ExternalLinks.open(context, admitted) }) { append(run.text) }
                            }
                        }
                    }
                }
            }
        }
    }
}

const val RICH_LINK_TAG = "orchel-rich-link"

/**
 * The lines a clamped RichText has left: text [index] takes [left] of them (null: no clamp), what is
 * left after the texts before it, and reports what it drew; [cut] is whether any text was cut short
 * or left out.
 */
private class LineBudget(private val lines: Int?) {
    private val used = mutableStateMapOf<Int, Int>()
    private val overflow = mutableStateMapOf<Int, Boolean>()

    fun left(index: Int): Int? = lines?.let { max -> (max - (0 until index).sumOf { used[it] ?: 0 }).coerceAtLeast(0) }

    val cut: Boolean get() = lines != null && overflow.values.any { it }

    @Composable
    fun Text(index: Int, drawer: PackTextDrawer, text: AnnotatedString, style: TextStyle, modifier: Modifier) {
        val left = left(index)
        if (left == 0) {
            SideEffect { overflow[index] = true }
            return
        }
        drawer(text, style, modifier, left) { layout ->
            used[index] = layout.lineCount
            overflow[index] = layout.hasVisualOverflow
        }
    }
}

// -- Countdown --------------------------------------------------------------------------------------

/**
 * `Countdown` (part `label`): the time to or since `to` ([Countdown]), kept by the device's clock
 * ([LocalCatalogClock]) and redrawn only when what it shows changes, in Text's `step`, `emphasized`,
 * `bold` and `tone` on the recipe's `label` ([TextLook]); `units` in the platform's own unit words. Its
 * accessible name is its time in words; it is no live region (the contract's `liveRegion: off`), and
 * reaching zero raises nothing.
 */
abstract class CountdownComponent : A2uiComponent {
    final override val name = "Countdown"
    final override val description = "The time to or since an instant, kept by the device's clock."
    final override val properties: List<A2uiProperty<*>>
        get() = listOf(To, Direction, Format, TextContract.Step, TextContract.Emphasized, TextContract.Bold, TextContract.Tone, DoneText, Weight)

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val to = properties.bind(To)
        val done = properties.bind(DoneText)
        val direction = CountdownDirection.of(properties.get(Direction))
        val format = CountdownFormat.of(properties.get(Format))
        val reading = rememberCountdown(to, direction, format, done)
        val look = TextLook(
            step = properties.get(TextContract.Step)?.let { wire -> TextStep.entries.firstOrNull { it.wire == wire } },
            emphasized = properties.get(TextContract.Emphasized) == true,
            tone = properties.get(TextContract.Tone)?.let { wire -> TextTone.entries.firstOrNull { it.wire == wire } },
            bold = properties.get(TextContract.Bold) == true,
        )
        val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
        val shown = if (format == CountdownFormat.UNITS && !(reading.done && !done.isNullOrEmpty())) unitWords(reading.units, locale, MeasureFormat.FormatWidth.NARROW) else reading.text
        val spoken = if (reading.done && !done.isNullOrEmpty()) done else unitWords(reading.units, locale, MeasureFormat.FormatWidth.WIDE, all = format == CountdownFormat.CLOCK)
        // census-batch-6: a looked countdown draws its figures, unit words and boxes by its look under every drawer set.
        properties.lookObject()?.let { raw ->
            val doneShown = (reading.done && !done.isNullOrEmpty()).takeIf { it }?.let { done }
            // The look's written form (the contract's fourth commit): `pad`, `fields` and `unitWords`.
            val pad = raw["pad"] == true
            val fields = (raw["fields"] as? Number)?.toInt()
            val width = when (raw["unitWords"]) {
                "long" -> MeasureFormat.FormatWidth.WIDE
                "narrow" -> MeasureFormat.FormatWidth.NARROW
                else -> MeasureFormat.FormatWidth.SHORT
            }
            val units = if (format == CountdownFormat.UNITS) lookUnits(reading.units, fields ?: 2).mapIndexed { i, (unit, value) -> figures(value, pad && i == 0) to unitWord(unit, value, locale, width) } else emptyList()
            val clock = lookClock(reading.units, fields ?: 3, pad)
            // What is spoken is what is shown: a units look's own units, in the platform's long words.
            val said = if (format == CountdownFormat.UNITS && doneShown == null) wideWords(lookUnits(reading.units, fields ?: 2), locale) else spoken
            return com.orchel.catalog.style.LookCountdown(clock, format == CountdownFormat.CLOCK, units, doneShown, raw, modifier.semantics { contentDescription = said })
        }
        Draw(shown, look, modifier.semantics { contentDescription = spoken })
    }

    /** [text], the reading in its format, in [look] over the recipe's `label`. */
    @Composable
    abstract fun A2uiComponentScope.Draw(text: String, look: TextLook, modifier: Modifier)

    companion object {
        val To = A2uiProperty.dynamicString("to", true, "The instant, an ISO 8601 date, date-time or time in the device's zone.")
        val Direction = A2uiProperty.stringEnum("direction", CountdownDirection.entries.map { it.wire }, false, "down to the instant, up since it.")
        val Format = A2uiProperty.stringEnum("format", CountdownFormat.entries.map { it.wire }, false, "clock (1:05:09) or units (1 h 5 min).")
        val DoneText = A2uiProperty.dynamicString("doneText", false, "Shown from zero when counting down.")
    }
}

/**
 * The reading of a Countdown at the catalog's clock, read again at each [CountdownReading.nextTickMillis]
 * until it is done; a clock that does not move (a gallery's fixed one) is read once.
 */
@OptIn(ExperimentalTime::class)
@Composable
private fun rememberCountdown(to: String?, direction: CountdownDirection, format: CountdownFormat, doneText: String?): CountdownReading {
    val clock = LocalCatalogClock.current
    val countdown = remember(clock) {
        Countdown(
            clock = object : kotlin.time.Clock {
                override fun now(): Instant = Instant.fromEpochMilliseconds(clock.millis())
            },
            zone = TimeZone.of(clock.zone.id),
        )
    }
    var reading by remember(countdown, to, direction, format, doneText) { mutableStateOf(countdown.read(to, direction, format, doneText)) }
    LaunchedEffect(countdown, to, direction, format, doneText) {
        while (true) {
            val wait = reading.nextTickMillis ?: break
            val before = clock.millis()
            delay(wait)
            if (clock.millis() == before) break
            reading = countdown.read(to, direction, format, doneText, wasDone = reading.done)
        }
    }
    return reading
}

/** A looked clock's groups: the last [fields] (2 to 4) of days, hours, minutes and seconds, the first holding what is above it; its figures two with [pad]. */
private fun lookClock(units: CountdownUnits, fields: Int, pad: Boolean): String {
    val groups = when (fields.coerceIn(2, 4)) {
        2 -> listOf(units.totalSeconds / 60, units.seconds)
        3 -> listOf(units.totalSeconds / 3600, units.minutes, units.seconds)
        else -> listOf(units.days, units.hours, units.minutes, units.seconds)
    }
    return groups.mapIndexed { i, v -> figures(v, pad || i > 0) }.joinToString(":")
}

/** A looked countdown's units: [fields] of them from the largest that is not zero, each next written even when zero. */
private fun lookUnits(units: CountdownUnits, fields: Int): List<Pair<CountdownUnit, Long>> {
    val all = listOf(CountdownUnit.DAYS to units.days, CountdownUnit.HOURS to units.hours, CountdownUnit.MINUTES to units.minutes, CountdownUnit.SECONDS to units.seconds)
    val first = all.indexOfFirst { it.second != 0L }.takeIf { it >= 0 } ?: return listOf(CountdownUnit.SECONDS to 0L)
    return all.subList(first, minOf(first + fields.coerceIn(1, 4), all.size))
}

private fun wideWords(shown: List<Pair<CountdownUnit, Long>>, locale: Locale): String =
    MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE).formatMeasures(
        *shown.map { (unit, value) ->
            Measure(value, when (unit) {
                CountdownUnit.DAYS -> MeasureUnit.DAY
                CountdownUnit.HOURS -> MeasureUnit.HOUR
                CountdownUnit.MINUTES -> MeasureUnit.MINUTE
                CountdownUnit.SECONDS -> MeasureUnit.SECOND
            })
        }.toTypedArray(),
    )

private fun figures(value: Long, two: Boolean): String = if (two) value.toString().padStart(2, '0') else value.toString()

/** census-batch-6: [unit]'s own word for [value] at [width] (h, min, s narrow; hours, minutes wide) as the platform writes them, its figures left out. */
private fun unitWord(unit: CountdownUnit, value: Long, locale: Locale, width: MeasureFormat.FormatWidth = MeasureFormat.FormatWidth.NARROW): String {
    val measure = Measure(value, when (unit) {
        CountdownUnit.DAYS -> MeasureUnit.DAY
        CountdownUnit.HOURS -> MeasureUnit.HOUR
        CountdownUnit.MINUTES -> MeasureUnit.MINUTE
        CountdownUnit.SECONDS -> MeasureUnit.SECOND
    })
    val written = MeasureFormat.getInstance(locale, width).format(measure)
    val shown = java.text.NumberFormat.getInstance(locale).format(value)
    return written.replace(shown, "").trim()
}

/** [units] in the platform's unit words at [width]: the two leading units, or with [all] every unit from the first not zero. */
private fun unitWords(units: CountdownUnits, locale: Locale, width: MeasureFormat.FormatWidth, all: Boolean = false): String {
    val shown = if (!all) units.leading else {
        val every = listOf(CountdownUnit.DAYS to units.days, CountdownUnit.HOURS to units.hours, CountdownUnit.MINUTES to units.minutes, CountdownUnit.SECONDS to units.seconds)
        every.dropWhile { it.second == 0L }.filter { it.second != 0L }.ifEmpty { listOf(CountdownUnit.SECONDS to 0L) }
    }
    val measures = shown.map { (unit, value) ->
        Measure(
            value,
            when (unit) {
                CountdownUnit.DAYS -> MeasureUnit.DAY
                CountdownUnit.HOURS -> MeasureUnit.HOUR
                CountdownUnit.MINUTES -> MeasureUnit.MINUTE
                CountdownUnit.SECONDS -> MeasureUnit.SECOND
            },
        )
    }
    return MeasureFormat.getInstance(locale, width).formatMeasures(*measures.toTypedArray())
}

/** A rule in a pack without Material's: [style]'s `height` in its fill, the full width. */
@Composable
fun PlainRule(style: PartStyle) {
    Box(Modifier.fillMaxWidth().height(style.height).background(style.background))
}
