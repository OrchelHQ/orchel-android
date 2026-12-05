package com.orchel.core.countdown

import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/**
 * The `Countdown` component's clock (catalog-range): time to or since an instant, kept by the device's
 * own clock, as pure common code with the clock and the zone injected, so both platforms and a test
 * read the same thing. A drawer only asks [read] at each [CountdownReading.nextTickMillis] and draws
 * the result with the component's type `step`, `emphasized` and `tone` (as `Text`); it puts the
 * [CountdownReading.units] into the platform's own words for the `units` format.
 *
 * - `to` is an ISO 8601 date, date-time or time with no offset (the catalog's `IsoDateTime`), read in
 *   the device's [zone]: a date is its midnight, a time is today's.
 * - `down` (the default) shows the time left, whole seconds rounded up, so it reads zero only once the
 *   instant has come; from then on it is done and shows `doneText` when one is given, zero when not.
 *   `up` shows the time since, rounded down, zero before the instant, and is never done.
 * - `clock` (the default) is `M:SS`, or `H:MM:SS` from an hour, hours counting on past a day;
 *   `units` is the two largest units from the first that is not zero (`2d 3h`, `3h 4m`, `4m 5s`, `5s`).
 * - Nothing is raised at zero (the proposal: no automatic action); the reading is announced only on the
 *   tick it becomes done, never every second.
 */
class Countdown(
    private val clock: Clock = Clock.System,
    private val zone: TimeZone = TimeZone.currentSystemDefault(),
) {
    /** The reading of a Countdown to [to] (null or unreadable: nothing to count, drawn as zero) at this clock's now. */
    fun read(
        to: String?,
        direction: CountdownDirection = CountdownDirection.DOWN,
        format: CountdownFormat = CountdownFormat.CLOCK,
        doneText: String? = null,
        wasDone: Boolean = false,
    ): CountdownReading {
        val now = clock.now()
        val target = to?.let { instantOf(it, now) }
        val millis = when {
            target == null -> 0L
            direction == CountdownDirection.DOWN -> (target - now).inWholeMilliseconds.coerceAtLeast(0)
            else -> (now - target).inWholeMilliseconds.coerceAtLeast(0)
        }
        // Down rounds up, so the last second shows 0:01 until it is over; up rounds down.
        val seconds = if (direction == CountdownDirection.DOWN) (millis + 999) / 1000 else millis / 1000
        val done = direction == CountdownDirection.DOWN && target != null && millis == 0L
        val units = CountdownUnits.of(seconds)
        val shown = if (done && !doneText.isNullOrEmpty()) doneText else units.format(format)
        return CountdownReading(
            text = shown,
            units = units,
            done = done,
            announce = done && !wasDone,
            nextTickMillis = when {
                target == null || done -> null
                direction == CountdownDirection.UP && now < target -> (target - now).inWholeMilliseconds
                else -> nextTick(millis, seconds, units.finest(format), down = direction == CountdownDirection.DOWN)
            },
        )
    }

    /** [to] as an instant in [zone]; null when it is no `IsoDateTime`. */
    fun instantOf(to: String, now: Instant = clock.now()): Instant? = runCatching {
        when {
            'T' in to -> LocalDateTime.parse(to).toInstant(zone)
            ':' in to -> {
                val today = now.toLocalDateTime(zone).date
                LocalDateTime(today, LocalTime.parse(to)).toInstant(zone)
            }
            else -> LocalDateTime(LocalDate.parse(to), LocalTime(0, 0)).toInstant(zone)
        }
    }.getOrNull()

    /**
     * Milliseconds to the next change of what is shown, [seconds] (from [millis]) shown at a granularity
     * of [unit] seconds: counting down, when the rounded-up seconds fall below the shown multiple (at
     * zero, when it is done); counting up, when they reach the next multiple.
     */
    private fun nextTick(millis: Long, seconds: Long, unit: Long, down: Boolean): Long {
        val shown = seconds / unit * unit
        return if (down) {
            if (shown == 0L) millis else millis - (shown - 1) * 1000
        } else {
            (shown + unit) * 1000 - millis
        }
    }

    companion object {
        /** The catalog's `doneText` bound. */
        const val DONE_TEXT_MAX = 80
    }
}

enum class CountdownDirection(val wire: String) {
    DOWN("down"),
    UP("up"),
    ;

    companion object {
        fun of(wire: String?): CountdownDirection = entries.firstOrNull { it.wire == wire } ?: DOWN
    }
}

enum class CountdownFormat(val wire: String) {
    CLOCK("clock"),
    UNITS("units"),
    ;

    companion object {
        fun of(wire: String?): CountdownFormat = entries.firstOrNull { it.wire == wire } ?: CLOCK
    }
}

/** A duration in whole days, hours, minutes and seconds; [totalSeconds] whole. */
data class CountdownUnits(val totalSeconds: Long, val days: Long, val hours: Long, val minutes: Long, val seconds: Long) {
    /** The two largest units from the first that is not zero, as (unit, value); `[seconds 0]` at zero. */
    val leading: List<Pair<CountdownUnit, Long>>
        get() {
            val all = listOf(CountdownUnit.DAYS to days, CountdownUnit.HOURS to hours, CountdownUnit.MINUTES to minutes, CountdownUnit.SECONDS to seconds)
            val first = all.indexOfFirst { it.second != 0L }.takeIf { it >= 0 } ?: return listOf(CountdownUnit.SECONDS to 0L)
            return all.subList(first, minOf(first + 2, all.size))
        }

    /** The language-neutral form: `clock` digits, or `units` with the one-letter symbols a drawer replaces with the platform's words. */
    fun format(format: CountdownFormat): String = when (format) {
        CountdownFormat.CLOCK -> {
            val totalHours = totalSeconds / 3600
            if (totalHours > 0) "$totalHours:${two(minutes)}:${two(seconds)}" else "$minutes:${two(seconds)}"
        }
        CountdownFormat.UNITS -> leading.joinToString(" ") { (unit, value) -> "$value${unit.symbol}" }
    }

    /** The smallest unit shown, in seconds: what a tick waits for. */
    fun finest(format: CountdownFormat): Long = when (format) {
        CountdownFormat.CLOCK -> 1
        CountdownFormat.UNITS -> leading.last().first.seconds
    }

    private fun two(value: Long) = value.toString().padStart(2, '0')

    companion object {
        fun of(totalSeconds: Long): CountdownUnits = CountdownUnits(
            totalSeconds,
            days = totalSeconds / 86_400,
            hours = totalSeconds % 86_400 / 3600,
            minutes = totalSeconds % 3600 / 60,
            seconds = totalSeconds % 60,
        )
    }
}

enum class CountdownUnit(val symbol: String, val seconds: Long) {
    DAYS("d", 86_400),
    HOURS("h", 3600),
    MINUTES("m", 60),
    SECONDS("s", 1),
}

/**
 * What a Countdown shows now: its [text] (the `doneText` once done, else [units] in the format), whether
 * it is [done], whether this reading is to be [announce]d (only the tick it became done, given the
 * previous reading's `done` as `wasDone`), and how long until what is shown changes ([nextTickMillis];
 * null when nothing will: done, or no instant).
 */
data class CountdownReading(
    val text: String,
    val units: CountdownUnits,
    val done: Boolean,
    val announce: Boolean,
    val nextTickMillis: Long?,
)
