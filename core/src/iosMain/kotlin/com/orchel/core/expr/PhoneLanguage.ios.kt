package com.orchel.core.expr

import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarIdentifierGregorian
import platform.Foundation.NSDateComponents
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterFullStyle
import platform.Foundation.NSDateFormatterLongStyle
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSDateFormatterShortStyle
import platform.Foundation.NSDecimalNumber
import platform.Foundation.NSLocale
import platform.Foundation.NSLocaleCurrencyCode
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterCurrencyStyle
import platform.Foundation.NSNumberFormatterDecimalStyle
import platform.Foundation.NSNumberFormatterPercentStyle
import platform.Foundation.NSTimeZone
import platform.Foundation.ISOCurrencyCodes
import platform.Foundation.autoupdatingCurrentLocale
import platform.Foundation.localeWithLocaleIdentifier
import platform.Foundation.timeZoneForSecondsFromGMT

/** Foundation's formatters: the phone's own locale carries its settings, a 24-hour clock among them. */
internal actual object PhoneLanguage {
    private fun locale(language: String?): NSLocale =
        language?.let { NSLocale.localeWithLocaleIdentifier(it) } ?: NSLocale.autoupdatingCurrentLocale

    private fun formatter(language: String?, style: ULong, places: Int): NSNumberFormatter = NSNumberFormatter().apply {
        locale = locale(language)
        numberStyle = style
        minimumFractionDigits = places.toULong()
        maximumFractionDigits = places.toULong()
    }

    actual fun marks(language: String?): NumberMarks = formatter(language, NSNumberFormatterDecimalStyle, 0).let {
        NumberMarks(it.decimalSeparator.firstOrNull() ?: '.', it.groupingSeparator.firstOrNull() ?: ',')
    }

    actual fun number(value: String, places: Int, percent: Boolean, language: String?): String {
        val format = formatter(language, if (percent) NSNumberFormatterPercentStyle else NSNumberFormatterDecimalStyle, places)
        // A percent's value comes in hundredths already.
        if (percent) format.multiplier = NSDecimalNumber("1")
        return write(format, value)
    }

    actual fun currencyPlaces(currency: String): Int? {
        if (currency !in NSLocale.ISOCurrencyCodes) return null
        return NSNumberFormatter().apply { numberStyle = NSNumberFormatterCurrencyStyle; currencyCode = currency }.maximumFractionDigits.toInt()
    }

    actual fun currency(value: String, places: Int, currency: String, language: String?): String {
        val format = formatter(language, NSNumberFormatterCurrencyStyle, places)
        format.currencyCode = currency
        format.minimumFractionDigits = places.toULong()
        format.maximumFractionDigits = places.toULong()
        return write(format, value)
    }

    // The value is plain digits with a point, whatever the phone's language: read with none.
    private fun write(format: NSNumberFormatter, value: String): String {
        val text = format.stringFromNumber(NSDecimalNumber(string = value, locale = NSLocale.localeWithLocaleIdentifier("en_US_POSIX"))) ?: return value
        if (!format.usesGroupingSeparator || format.groupingSize.toInt() != 3) return text
        val mark = if (format.numberStyle == NSNumberFormatterCurrencyStyle) format.currencyGroupingSeparator else format.groupingSeparator
        return grouped(text, mark)
    }

    /** Foundation leaves four whole digits ungrouped in some languages (Spanish, Polish); Android groups them, and so do we. */
    private fun grouped(text: String, mark: String): String {
        val start = text.indexOfFirst(Char::isDigit)
        if (start < 0 || text.drop(start).takeWhile(Char::isDigit).length != 4) return text
        return text.take(start + 1) + mark + text.drop(start + 1)
    }

    actual fun date(year: Int, month: Int, day: Int, hour: Int, minute: Int, style: DateStyle, language: String?): String {
        val utc = NSTimeZone.timeZoneForSecondsFromGMT(0)
        val format = NSDateFormatter().apply {
            locale = locale(language)
            // The wall clock given is written as it is, whatever the phone's zone does on that day.
            timeZone = utc
            timeStyle = NSDateFormatterNoStyle
            when (style) {
                DateStyle.SHORT -> dateStyle = NSDateFormatterShortStyle
                DateStyle.MEDIUM -> dateStyle = NSDateFormatterMediumStyle
                DateStyle.LONG -> dateStyle = NSDateFormatterLongStyle
                DateStyle.FULL -> dateStyle = NSDateFormatterFullStyle
                DateStyle.TIME -> { dateStyle = NSDateFormatterNoStyle; timeStyle = NSDateFormatterShortStyle }
                DateStyle.WEEKDAY -> dateFormat = "EEEE"
                DateStyle.MONTH -> dateFormat = "LLLL"
            }
        }
        val calendar = NSCalendar(calendarIdentifier = checkNotNull(NSCalendarIdentifierGregorian)).apply { timeZone = utc }
        val at = NSDateComponents().apply {
            this.year = year.toLong(); this.month = month.toLong(); this.day = day.toLong(); this.hour = hour.toLong(); this.minute = minute.toLong()
        }
        return calendar.dateFromComponents(at)?.let(format::stringFromDate).orEmpty()
    }
}
