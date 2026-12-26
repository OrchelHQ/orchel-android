package com.orchel.core.expr

import kotlin.time.Clock
import kotlinx.datetime.TimeZone

/**
 * The phone an expression runs on (base-reach): its clock, its time zone and its language. A device
 * reads its own each time ([DEVICE]); a test gives them. [language] is a BCP 47 tag, null for the
 * phone's own, which then also follows its settings (a 24-hour clock).
 */
class PhoneWorld(
    val clock: Clock = Clock.System,
    private val fixedZone: TimeZone? = null,
    val language: String? = null,
) {
    val zone: TimeZone get() = fixedZone ?: TimeZone.currentSystemDefault()

    companion object {
        val DEVICE = PhoneWorld()
    }
}

/** How a date is written: [wire] is `formatDate`'s `style`. */
internal enum class DateStyle(val wire: String) {
    SHORT("short"),
    MEDIUM("medium"),
    LONG("long"),
    FULL("full"),
    TIME("time"),
    WEEKDAY("weekday"),
    MONTH("month"),
}

/** The marks a language writes a number with. */
internal data class NumberMarks(val decimal: Char, val grouping: Char)

/**
 * The platform's own words for numbers, amounts and dates in a language (null: the phone's), so a
 * screen reads as the rest of the phone does. The value handed over is already rounded and exact.
 */
internal expect object PhoneLanguage {
    fun marks(language: String?): NumberMarks

    /** [value], plain digits, with exactly [places] decimals; as a percent, [value] is already in hundredths. */
    fun number(value: String, places: Int, percent: Boolean, language: String?): String

    /** The decimals [currency] is written with, or null for a code that is no currency. */
    fun currencyPlaces(currency: String): Int?

    fun currency(value: String, places: Int, currency: String, language: String?): String

    /** The local date and time given, written in [style]. */
    fun date(year: Int, month: Int, day: Int, hour: Int, minute: Int, style: DateStyle, language: String?): String
}

/** Every space a platform puts inside a number is U+00A0, so an amount never breaks over two lines and every platform writes one text. */
internal fun numberSpaces(text: String): String = text.map { if (it == ' ' || it == '\u202F' || it == '\u2009') '\u00A0' else it }.filterNot { it == '\u200E' || it == '\u200F' || it == '\u061C' }.joinToString("")

/** A date breaks where its words do: its narrow and hard spaces are plain ones. */
internal fun dateSpaces(text: String): String = text.map { if (it == '\u202F' || it == '\u00A0' || it == '\u2009') ' ' else it }.joinToString("")
