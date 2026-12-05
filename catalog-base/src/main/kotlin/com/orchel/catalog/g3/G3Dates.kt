package com.orchel.catalog.g3

import com.orchel.catalog.choiceInput

import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/** What a DateTimeInput picks: `enableDate` and `enableTime` as A2UI reads them (neither set: a date). */
internal enum class DateKind {
    DATE,
    TIME,
    DATE_TIME,
    ;

    val hasDate: Boolean get() = this != TIME
    val hasTime: Boolean get() = this != DATE

    companion object {
        fun of(enableDate: Boolean?, enableTime: Boolean?): DateKind = when {
            enableTime == true && enableDate == true -> DATE_TIME
            enableTime == true -> TIME
            else -> DATE
        }
    }
}

/**
 * The wire form of dates and times (catalog-base-components): a date is `YYYY-MM-DD`, a time
 * `HH:mm`, a date and time the local `YYYY-MM-DDTHH:mm` with no offset, so the device's zone never
 * enters the data model. Parsing accepts the catalog's `IsoDateTime` (seconds optional) and nothing
 * else; a value that does not parse is treated as empty. Display is in the device's locale.
 */
internal object IsoValues {
    fun date(text: String?): LocalDate? = text?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }

    fun time(text: String?): LocalTime? {
        val t = text?.substringAfter('T', text) ?: return null
        return runCatching { LocalTime.parse(t) }.getOrNull()
    }

    fun dateTime(text: String?): LocalDateTime? {
        val d = date(text) ?: return null
        return if (text!!.contains('T')) time(text)?.let { d.atTime(it) } else d.atStartOfDay()
    }

    fun write(date: LocalDate): String = date.toString()

    fun write(time: LocalTime): String = "%02d:%02d".format(time.hour, time.minute)

    fun write(dateTime: LocalDateTime): String = write(dateTime.toLocalDate()) + "T" + write(dateTime.toLocalTime())

    /** The value as the field shows it, in [locale]; null when it is empty or does not parse as [kind]. */
    fun display(text: String?, kind: DateKind, locale: Locale, is24Hour: Boolean): String? {
        val timePattern = DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm a", locale)
        val dates = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
        return when (kind) {
            DateKind.DATE -> date(text)?.format(dates)
            DateKind.TIME -> time(text)?.format(timePattern)
            DateKind.DATE_TIME -> dateTime(text)?.let { it.toLocalDate().format(dates) + ", " + it.toLocalTime().format(timePattern) }
        }
    }

    /** A day as a screen reader reads it: "Thursday, 12 November 2026" in [locale]. */
    fun spoken(date: LocalDate, locale: Locale): String = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale))

    /** "November 2026" in [locale]. */
    fun monthTitle(month: YearMonth, locale: Locale): String =
        month.month.getDisplayName(TextStyle.FULL_STANDALONE, locale).replaceFirstChar { it.titlecase(locale) } + " " + month.year

    /** The hour as a person reads it in their clock: "18" or "6 PM". */
    fun hour(hour: Int, locale: Locale, is24Hour: Boolean): String =
        LocalTime.of(hour, 0).format(DateTimeFormatter.ofPattern(if (is24Hour) "HH" else "h a", locale))

    /** [value] within [min] and [max] where they are set. */
    fun <T : Comparable<T>> clamp(value: T, min: T?, max: T?): T = when {
        min != null && value < min -> min
        max != null && value > max -> max
        else -> value
    }
}

/**
 * One month as a calendar grid draws it: the weeks, each seven days long and starting on the
 * locale's first day of the week, with null for the days of the neighbouring months.
 */
internal class MonthLayout(val month: YearMonth, locale: Locale) {
    val firstDayOfWeek: DayOfWeek = WeekFields.of(locale).firstDayOfWeek

    /** The weekdays in the order the columns show them. */
    val weekdays: List<DayOfWeek> = (0 until 7).map { firstDayOfWeek.plus(it.toLong()) }

    val weeks: List<List<LocalDate?>> = run {
        val first = month.atDay(1)
        val lead = (first.dayOfWeek.value - firstDayOfWeek.value + 7) % 7
        val cells = List(lead) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
        cells.chunked(7).map { week -> week + List(7 - week.size) { null } }
    }
}

/** How a Calendar selects: one day, a range of two ends, or any set of days. */
internal enum class CalendarSelection {
    SINGLE,
    RANGE,
    MULTIPLE,
    ;

    /**
     * The value after the person picks [day] with [current] selected: a single day replaces it; a
     * range takes a start, then an end (in either order), then starts again; multiple toggles the day.
     * Always sorted, so the data model holds a range as `[start, end]`.
     */
    fun pick(current: List<LocalDate>, day: LocalDate): List<LocalDate> = when (this) {
        SINGLE -> listOf(day)
        RANGE -> if (current.size == 1 && current[0] != day) (current + day).sorted() else listOf(day)
        MULTIPLE -> if (day in current) current - day else (current + day).sorted()
    }

    companion object {
        fun of(wire: String?): CalendarSelection = when (wire) {
            "range" -> RANGE
            "multiple" -> MULTIPLE
            else -> SINGLE
        }
    }
}

/** Where a day sits in a Calendar's selection, for its drawing and its state description. */
internal enum class DayMark { NONE, SELECTED, RANGE_START, RANGE_END, IN_RANGE }

internal fun dayMark(day: LocalDate, selection: CalendarSelection, values: List<LocalDate>): DayMark {
    if (selection == CalendarSelection.RANGE && values.size == 2) {
        val (start, end) = values
        return when {
            day == start -> DayMark.RANGE_START
            day == end -> DayMark.RANGE_END
            day > start && day < end -> DayMark.IN_RANGE
            else -> DayMark.NONE
        }
    }
    return if (day in values) DayMark.SELECTED else DayMark.NONE
}

/**
 * A DateTimeInput's `min` and `max` as each part of the picker honours them: the dates bound the
 * date grid, the times (a time-only `min` or `max`) bound a time, and a date-time is bounded by both
 * (a date-only bound is the start or the end of its day). What the picker writes is clamped to them.
 */
internal class DateTimeBounds(minText: String?, maxText: String?) {
    val minDate: LocalDate? = IsoValues.date(minText)
    val maxDate: LocalDate? = IsoValues.date(maxText)
    private val minTime: LocalTime? = minText?.takeUnless { '-' in it }?.let(IsoValues::time)
    private val maxTime: LocalTime? = maxText?.takeUnless { '-' in it }?.let(IsoValues::time)
    private val minDateTime: LocalDateTime? = IsoValues.dateTime(minText)
    private val maxDateTime: LocalDateTime? = IsoValues.dateTime(maxText)?.let { if (maxText!!.contains('T')) it else it.toLocalDate().atTime(23, 59) }

    /** The value to write for [date] and [time] as [kind] picks them; null while a needed part is missing. */
    fun commit(kind: DateKind, date: LocalDate?, time: LocalTime?): String? = when (kind) {
        DateKind.DATE -> date?.let { IsoValues.write(IsoValues.clamp(it, minDate, maxDate)) }
        DateKind.TIME -> time?.let { IsoValues.write(IsoValues.clamp(it, minTime, maxTime)) }
        DateKind.DATE_TIME -> if (date != null && time != null) IsoValues.write(IsoValues.clamp(date.atTime(time), minDateTime, maxDateTime)) else null
    }

    /** Where the picker starts: the value's date, or today within the bounds. */
    fun startDate(value: String?, clock: Clock): LocalDate = IsoValues.clamp(IsoValues.date(value) ?: LocalDate.now(clock), minDate, maxDate)

    /** Where the time picker starts: the value's time, or the next whole hour within the bounds. */
    fun startTime(value: String?, kind: DateKind, clock: Clock): LocalTime {
        val parsed = if (kind == DateKind.TIME) IsoValues.time(value) else IsoValues.dateTime(value)?.takeIf { value!!.contains('T') }?.toLocalTime()
        return IsoValues.clamp(parsed ?: LocalTime.now(clock).withMinute(0).withSecond(0).withNano(0).plusHours(1), minTime, maxTime)
    }
}

/** Minutes step by five in a time selector, wrapping within the hour: up to the next multiple of five, down to the one before. */
internal fun LocalTime.minuteUp(): LocalTime = withMinute((minute / 5 + 1) * 5 % 60)

internal fun LocalTime.minuteDown(): LocalTime = withMinute(if (minute % 5 == 0) (minute + 55) % 60 else minute / 5 * 5)

/**
 * A Calendar's data as both packs draw it (catalog-gaps): the bound selection ([input], one string
 * for a single selection the scope declares so), the selected [values], the [available] days (null
 * when the document gives none, so every day in range can be picked; present and empty, or not yet
 * filled, none can) and the [marked] days, each read from a list of records by the leaf the
 * document names. Dates are `YYYY-MM-DD`; a record holding another form is ignored.
 */
internal class CalendarData(
    val input: com.orchel.catalog.InputState<List<String>>,
    val selection: CalendarSelection,
    val values: List<LocalDate>,
    val available: Set<LocalDate>?,
    val marked: Set<LocalDate>,
)

private val CALENDAR_DATE = Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$")

/**
 * The dates of a date list binding as the engine resolved it, `{"items": [records], "date": leaf}`:
 * each record's [leaf] when it is a `YYYY-MM-DD` string; a record whose leaf is missing, not a string
 * or of another form is ignored, and a list not yet filled holds none.
 */
internal fun calendarDates(resolved: Any?): Set<LocalDate> {
    val binding = resolved as? Map<*, *> ?: return emptySet()
    val leaf = binding["date"] as? String ?: return emptySet()
    return (binding["items"] as? List<*>).orEmpty().mapNotNull { record ->
        ((record as? Map<*, *>)?.get(leaf) as? String)?.takeIf(CALENDAR_DATE::matches)?.let(IsoValues::date)
    }.toSet()
}

@androidx.compose.runtime.Composable
internal fun androidx.a2ui.compose.runtime.A2uiComponentScope.calendarData(properties: androidx.a2ui.compose.runtime.A2uiComponentProperties): CalendarData {
    val selection = CalendarSelection.of(properties.get(G3Properties.selection))
    val input = choiceInput(properties, "value", singleChoice = selection == CalendarSelection.SINGLE)
    val available = if (properties.contains(G3Properties.available)) calendarDates(properties.bind(G3Properties.available)) else null
    val marked = if (properties.contains(G3Properties.marked)) calendarDates(properties.bind(G3Properties.marked)) else emptySet()
    return CalendarData(input, selection, input.value.orEmpty().mapNotNull(IsoValues::date), available, marked)
}
