package com.orchel.core.expr

import java.math.BigDecimal
import java.text.DateFormat
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Currency
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone

/**
 * java.text, which Android runs on its own language data (ICU), and follows the phone's 24-hour setting
 * for a time. A plain JVM (the render worker, a test) has the same data but writes no Indian grouping
 * and no space after a currency's letters, so both are put in here.
 */
internal actual object PhoneLanguage {
    private val android = System.getProperty("java.vendor").orEmpty().contains("Android")

    /** Countries whose number groups are two digits after the first three. */
    private val pairs = setOf("IN", "BD", "NP", "PK", "BT")

    private fun locale(language: String?): Locale = language?.let(Locale::forLanguageTag) ?: Locale.getDefault(Locale.Category.FORMAT)

    actual fun marks(language: String?): NumberMarks =
        DecimalFormatSymbols.getInstance(locale(language)).let { NumberMarks(it.decimalSeparator, it.groupingSeparator) }

    actual fun number(value: String, places: Int, percent: Boolean, language: String?): String {
        val locale = locale(language)
        val format = if (percent) NumberFormat.getPercentInstance(locale) else NumberFormat.getNumberInstance(locale)
        // A percent's value comes in hundredths already.
        if (percent) (format as? DecimalFormat)?.multiplier = 1
        return write(format, value, places, locale)
    }

    actual fun currencyPlaces(currency: String): Int? =
        runCatching { Currency.getInstance(currency).defaultFractionDigits }.getOrNull()?.takeIf { it >= 0 }

    actual fun currency(value: String, places: Int, currency: String, language: String?): String {
        val locale = locale(language)
        val format = NumberFormat.getCurrencyInstance(locale)
        format.currency = Currency.getInstance(currency)
        return write(format, value, places, locale)
    }

    private fun write(format: NumberFormat, value: String, places: Int, locale: Locale): String {
        format.minimumFractionDigits = places
        format.maximumFractionDigits = places
        val text = format.format(BigDecimal(value))
        if (android) return text
        val spaced = LETTERS.replace(text, "$1\u00A0")
        if (locale.country !in pairs) return spaced
        // The whole part as the JVM groups it, in threes.
        val mark = DecimalFormatSymbols.getInstance(locale).groupingSeparator
        return Regex("\\p{Nd}{1,3}(?:${Regex.escape(mark.toString())}\\p{Nd}{3})+").replace(spaced) { found -> inPairs(found.value.filter(Char::isDigit), mark) }
    }

    /** A currency's letters straight before its amount. */
    private val LETTERS = Regex("([A-Z]{3})(?=\\p{Nd})")

    private fun inPairs(digits: String, mark: Char): String =
        (digits.dropLast(3).reversed().chunked(2).joinToString(mark.toString()).reversed() + mark + digits.takeLast(3)).trimStart(mark)

    actual fun date(year: Int, month: Int, day: Int, hour: Int, minute: Int, style: DateStyle, language: String?): String {
        val locale = locale(language)
        val format = when (style) {
            DateStyle.SHORT -> DateFormat.getDateInstance(DateFormat.SHORT, locale)
            DateStyle.MEDIUM -> DateFormat.getDateInstance(DateFormat.MEDIUM, locale)
            DateStyle.LONG -> DateFormat.getDateInstance(DateFormat.LONG, locale)
            DateStyle.FULL -> DateFormat.getDateInstance(DateFormat.FULL, locale)
            DateStyle.TIME -> DateFormat.getTimeInstance(DateFormat.SHORT, locale)
            DateStyle.WEEKDAY -> SimpleDateFormat("EEEE", locale)
            DateStyle.MONTH -> SimpleDateFormat("LLLL", locale)
        }
        // The wall clock given is written as it is, whatever the phone's zone does on that day.
        val utc = TimeZone.getTimeZone("UTC")
        format.timeZone = utc
        val at = GregorianCalendar(utc, Locale.ROOT).apply { clear(); set(Calendar.YEAR, year); set(Calendar.MONTH, month - 1); set(Calendar.DAY_OF_MONTH, day); set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute) }
        return format.format(at.time)
    }
}
