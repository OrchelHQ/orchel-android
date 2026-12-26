package com.orchel.core.expr

/** Numbers as a language writes and reads them (base-reach). */
internal object PhoneNumbers {
    /** The zero of each script's digits the reader takes: Arabic-Indic, its extended form, Devanagari, Bengali. */
    private const val ZEROS = "\u0660\u06F0\u0966\u09E6"
    private const val MAX_TEXT = 40
    private val CURRENCY = Regex("^[A-Z]{3}$")

    /**
     * The number [text] plainly writes in [language]: its decimal mark, and its grouping mark only where
     * groups fall (three digits, or two before the last three as in India). A mark out of place is null
     * and not a guess: `12.50` typed on a German phone could mean two things.
     */
    fun read(text: String, language: String?): Decimal? {
        if (text.length > MAX_TEXT) return null
        val marks = PhoneLanguage.marks(language)
        var plain = text.trim().map(::ascii).joinToString("")
        val negative = plain.startsWith('-') || plain.startsWith('\u2212')
        if (negative) plain = plain.drop(1)
        val parts = plain.split(marks.decimal)
        if (parts.size > 2) return null
        val fraction = parts.getOrElse(1) { "" }
        val groups = parts[0].split(marks.grouping, *(if (marks.grouping.isWhitespace()) charArrayOf(' ', '\u00A0', '\u202F') else charArrayOf()))
        if (groups.size > 1) {
            if (groups[0].isEmpty() || groups.last().length != 3 || groups[0].length > 3) return null
            val middle = groups.drop(1).dropLast(1)
            if (!middle.all { it.length == 3 } && !(middle.all { it.length == 2 } && groups[0].length <= 2)) return null
        }
        val whole = groups.joinToString("")
        if (whole.isEmpty() && fraction.isEmpty() || !(whole + fraction).all { it in '0'..'9' }) return null
        val value = Decimal.parse(whole.ifEmpty { "0" } + if (fraction.isEmpty()) "" else ".$fraction") ?: return null
        return if (negative) -value else value
    }

    private fun ascii(c: Char): Char = ZEROS.firstOrNull { c - it in 0..9 }?.let { '0' + (c - it) } ?: c

    fun format(value: Decimal, places: Int?, percent: Boolean, language: String?): String? {
        val shown = if (percent) value * HUNDRED ?: return null else value
        val rounded = if (places == null) shown else shown.rounded(places)
        val decimals = places ?: rounded.scale
        return numberSpaces(PhoneLanguage.number(rounded.toString(), decimals, percent, language))
    }

    fun currency(value: Decimal, currency: String, language: String?): String? {
        if (!CURRENCY.matches(currency)) return null
        val places = PhoneLanguage.currencyPlaces(currency) ?: return null
        return numberSpaces(PhoneLanguage.currency(value.rounded(places).toString(), places, currency, language))
    }

    private val HUNDRED = checkNotNull(Decimal.parse("100"))
}
