package com.orchel.core.expr

import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/**
 * The dates an expression reads (base-reach): a day (`YYYY-MM-DD`), a moment (ISO 8601 with `Z` or an
 * offset) or a date and time with no offset, read in the phone's zone. A day is never a moment: it has
 * no hour, and beside one both are read as days. Calendar units count on the phone's wall clock, minutes
 * and hours on real time, as a clock change makes the two differ. The Studio preview's `dates.ts` agrees.
 */
internal object PhoneDates {
    private const val MAX_AMOUNT = 10_000_000
    private val DAY = Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$")
    private val TIMED = Regex("^([0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2})(:[0-9]{2})?(?:\\.[0-9]{1,9})?(Z|[+-][0-9]{2}:[0-9]{2})?$")

    enum class Unit(val wire: String) {
        MINUTES("minutes"), HOURS("hours"), DAYS("days"), WEEKS("weeks"), MONTHS("months"), YEARS("years");

        val timed: Boolean get() = this == MINUTES || this == HOURS

        companion object {
            fun of(wire: String?): Unit? = entries.firstOrNull { it.wire == wire }
        }
    }

    private sealed interface Read {
        data class Day(val date: LocalDate) : Read
        /** [offset]: it was written with one, so it is answered in UTC. */
        data class Moment(val instant: Instant, val local: LocalDateTime, val offset: Boolean) : Read
    }

    private fun read(text: String, zone: TimeZone): Read? = runCatching {
        if (DAY.matches(text)) return@runCatching Read.Day(LocalDate.parse(text)).takeIf { it.date.year in 1..9999 }
        // To the second: a fraction is dropped, as `now` has none.
        val (minute, second, offset) = TIMED.matchEntire(text)?.destructured ?: return@runCatching null
        val clock = minute + second.ifEmpty { ":00" }
        if (clock.startsWith("0000")) return@runCatching null
        val instant = if (offset.isEmpty()) LocalDateTime.parse(clock).toInstant(zone) else Instant.parse(clock + offset)
        Read.Moment(instant, instant.toLocalDateTime(zone), offset.isNotEmpty())
    }.getOrNull()

    fun today(world: PhoneWorld): String = world.clock.now().toLocalDateTime(world.zone).date.toString()

    fun now(world: PhoneWorld): String = utc(world.clock.now())

    private fun utc(instant: Instant): String = Instant.fromEpochSeconds(instant.epochSeconds).toString()

    fun add(text: String, amount: Int, unit: Unit, zone: TimeZone): String? = runCatching {
        if (amount !in -MAX_AMOUNT..MAX_AMOUNT) return@runCatching null
        when (val at = read(text, zone)) {
            null -> null
            is Read.Day -> if (unit.timed) null else moved(at.date, amount, unit)?.toString()
            is Read.Moment -> {
                val instant = if (unit.timed) {
                    Instant.fromEpochSeconds(at.instant.epochSeconds + amount.toLong() * (if (unit == Unit.HOURS) 3600 else 60))
                } else {
                    LocalDateTime(moved(at.local.date, amount, unit) ?: return@runCatching null, at.local.time).toInstant(zone)
                }
                val local = instant.toLocalDateTime(zone)
                when {
                    local.year !in 1..9999 -> null
                    at.offset -> utc(instant)
                    else -> written(local)
                }
            }
        }
    }.getOrNull()

    private fun moved(date: LocalDate, amount: Int, unit: Unit): LocalDate? = when (unit) {
        Unit.WEEKS -> date.plus(amount.toLong() * 7, DateTimeUnit.DAY)
        Unit.MONTHS -> date.plus(amount, DateTimeUnit.MONTH)
        Unit.YEARS -> date.plus(amount, DateTimeUnit.YEAR)
        else -> date.plus(amount, DateTimeUnit.DAY)
    }.takeIf { it.year in 1..9999 }

    private fun written(local: LocalDateTime): String = "${local.date}T${two(local.hour)}:${two(local.minute)}:${two(local.second)}"

    private fun two(n: Int): String = n.toString().padStart(2, '0')

    /** Whole [unit]s from [from] to [to], cut towards zero. */
    fun between(from: String, to: String, unit: Unit, zone: TimeZone): Long? {
        val a = read(from, zone) ?: return null
        val b = read(to, zone) ?: return null
        if (a is Read.Day || b is Read.Day) return if (unit.timed) null else whole(day(a), 0, day(b), 0, unit)
        a as Read.Moment
        b as Read.Moment
        if (unit.timed) return (b.instant.epochSeconds - a.instant.epochSeconds) / (if (unit == Unit.HOURS) 3600 else 60)
        return whole(a.local.date, a.local.time.toSecondOfDay(), b.local.date, b.local.time.toSecondOfDay(), unit)
    }

    private fun whole(a: LocalDate, aSecond: Int, b: LocalDate, bSecond: Int, unit: Unit): Long {
        val forward = a < b || a == b && aSecond <= bSecond
        return if (forward) counted(a, aSecond, b, bSecond, unit) else -counted(b, bSecond, a, aSecond, unit)
    }

    /** Whole units from the earlier to the later. */
    private fun counted(a: LocalDate, aSecond: Int, b: LocalDate, bSecond: Int, unit: Unit): Long = when (unit) {
        Unit.MONTHS, Unit.YEARS -> {
            val short = b.day < a.day || b.day == a.day && bSecond < aSecond
            val months = (b.year - a.year) * 12L + (b.month.ordinal - a.month.ordinal) - (if (short) 1 else 0)
            if (unit == Unit.YEARS) months / 12 else months
        }
        else -> (a.daysUntil(b) - (if (bSecond < aSecond) 1 else 0)).toLong() / (if (unit == Unit.WEEKS) 7 else 1)
    }

    private fun day(at: Read): LocalDate = when (at) {
        is Read.Day -> at.date
        is Read.Moment -> at.local.date
    }

    /** The order of [a] and [b], or null when either is no date. */
    fun order(a: String, b: String, zone: TimeZone): Int? {
        val x = read(a, zone) ?: return null
        val y = read(b, zone) ?: return null
        if (x is Read.Moment && y is Read.Moment) return x.instant.epochSeconds.compareTo(y.instant.epochSeconds)
        return day(x).compareTo(day(y))
    }

    fun format(text: String, style: DateStyle, world: PhoneWorld): String? {
        val at = read(text, world.zone) ?: return null
        if (at is Read.Day && style == DateStyle.TIME) return null
        val date = day(at)
        val time = (at as? Read.Moment)?.local?.time
        return dateSpaces(PhoneLanguage.date(date.year, date.month.ordinal + 1, date.day, time?.hour ?: 12, time?.minute ?: 0, style, world.language))
    }
}
