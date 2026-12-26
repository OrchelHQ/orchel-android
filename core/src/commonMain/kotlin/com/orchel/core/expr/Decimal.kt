package com.orchel.core.expr

import kotlin.math.abs
import kotlinx.serialization.json.JsonPrimitive

/**
 * A number as its decimal digits (base-reach), so an expression's arithmetic is never floating point:
 * [digits] / 10^[scale], with no trailing zero after the point. At most [MAX_DIGITS] significant
 * digits, what a JSON number carries exactly to a double and back on every platform; anything over is
 * null, never an approximation. The Studio preview's `decimal.ts` gives the same answers.
 */
internal class Decimal private constructor(val digits: Long, val scale: Int) {
    val negative: Boolean get() = digits < 0

    /** The number in plain digits, as `-1234.5`. */
    override fun toString(): String {
        val text = abs(digits).toString().padStart(scale + 1, '0')
        val whole = text.dropLast(scale)
        return (if (negative) "-" else "") + if (scale == 0) whole else "$whole.${text.takeLast(scale)}"
    }

    fun toJson(): JsonPrimitive = if (scale == 0) JsonPrimitive(digits) else JsonPrimitive(toString().toDouble())

    fun toInt(range: IntRange): Int? = digits.takeIf { scale == 0 && it in range.first.toLong()..range.last.toLong() }?.toInt()

    operator fun unaryMinus(): Decimal = Decimal(-digits, scale)

    operator fun plus(other: Decimal): Decimal? {
        val (fine, coarse) = if (scale >= other.scale) this to other else other to this
        var raised = coarse.digits
        // Past 18 digits the sum has more than 15: the finer number's last digit is not zero.
        repeat(fine.scale - coarse.scale) { if (abs(raised) >= LIMIT_18) return null else raised *= 10 }
        return if (abs(raised) >= LIMIT_18) null else of(raised + fine.digits, fine.scale)
    }

    operator fun times(other: Decimal): Decimal? {
        // In two halves of eight digits, so nothing overflows; the answer's digits as text.
        val a = abs(digits)
        val b = abs(other.digits)
        val low = (a % HALF) * (b % HALF)
        val middle = (a / HALF) * (b % HALF) + (a % HALF) * (b / HALF) + low / HALF
        val high = (a / HALF) * (b / HALF) + middle / HALF
        val text = high.toString() + pad(middle % HALF) + pad(low % HALF)
        return ofText(text, scale + other.scale, negative != other.negative)
    }

    /** This over [other], rounded to [places], halves away from zero; null over zero. */
    fun over(other: Decimal, places: Int): Decimal? {
        if (other.digits == 0L) return null
        val divisor = abs(other.digits)
        // digits / divisor x 10^(other.scale - scale), long division one digit at a time.
        val shift = places + other.scale - scale
        var quotient = abs(digits) / divisor
        var rest = abs(digits) % divisor
        if (shift < 0) {
            // The quotient has more places than were asked for: it is cut, and what is cut decides the rounding.
            var cut = quotient
            var last = 0L
            repeat(-shift) { last = cut % 10; cut /= 10 }
            // Half or more rounds up; what lies below a five changes nothing.
            return of((if (last >= 5) cut + 1 else cut) * sign(other), places)
        }
        repeat(shift) { done ->
            // Divided out: what is left of the shift only adds zeros.
            if (rest == 0L) return ofText(quotient.toString(), places - (shift - done), negative != other.negative)
            if (quotient >= LIMIT_17) return null
            rest *= 10
            quotient = quotient * 10 + rest / divisor
            rest %= divisor
        }
        if (rest * 2 >= divisor) quotient++
        return of(quotient * sign(other), places)
    }

    /** This rounded to [places], halves away from zero. */
    fun rounded(places: Int): Decimal {
        if (places >= scale) return this
        var cut = abs(digits)
        var last = 0L
        repeat(scale - places) { last = cut % 10; cut /= 10 }
        // Never longer than it was, so never null.
        return checkNotNull(of((if (last >= 5) cut + 1 else cut) * (if (negative) -1 else 1), places))
    }

    private fun sign(other: Decimal): Int = if (negative != other.negative) -1 else 1

    companion object {
        const val MAX_DIGITS = 15
        /** Decimal places `divide`, `round` and the formats take. */
        const val MAX_PLACES = 9
        private const val LIMIT_15 = 1_000_000_000_000_000L
        private const val LIMIT_17 = 100_000_000_000_000_000L
        private const val LIMIT_18 = 1_000_000_000_000_000_000L
        private const val HALF = 100_000_000L
        private val NUMBER = Regex("^(-?)([0-9]+)(?:\\.([0-9]+))?(?:[eE]([+-]?[0-9]{1,4}))?$")

        val ZERO = Decimal(0, 0)

        private fun pad(half: Long): String = half.toString().padStart(8, '0')

        private fun of(digits: Long, scale: Int): Decimal? {
            var d = digits
            var s = scale
            while (s > 0 && d % 10 == 0L) { d /= 10; s-- }
            return if (abs(d) >= LIMIT_15 || s > MAX_DIGITS) null else Decimal(d, s)
        }

        private fun ofText(digits: String, scale: Int, negative: Boolean): Decimal? {
            var text = digits.trimStart('0')
            // The zeros after the point that say nothing, dropped in one cut however many there are.
            val spare = if (scale > 0) minOf(text.length - text.trimEnd('0').length, scale) else 0
            text = text.dropLast(spare)
            var s = scale - spare
            if (text.isEmpty()) return ZERO
            if (s < 0) { if (text.length - s > MAX_DIGITS) return null; text = text.padEnd(text.length - s, '0'); s = 0 }
            if (text.length > MAX_DIGITS || s > MAX_DIGITS) return null
            return Decimal(if (negative) -text.toLong() else text.toLong(), s)
        }

        /**
         * The finite [value] at no more than [MAX_DIGITS] significant digits, halves away from zero on
         * the digits it is written in (native-reach): the answer an app's own function gives, the same
         * whichever platform's arithmetic made it. Zero has no sign.
         */
        fun significant(value: Double): Double {
            val (sign, whole, fraction, exponent) = NUMBER.matchEntire(value.toString())?.destructured ?: return value
            val digits = (whole + fraction).trimStart('0')
            if (digits.isEmpty()) return 0.0
            if (digits.length <= MAX_DIGITS) return value
            val kept = digits.take(MAX_DIGITS).toLong() + if (digits[MAX_DIGITS] >= '5') 1 else 0
            val power = (exponent.ifEmpty { "0" }.toInt()) - fraction.length + digits.length - MAX_DIGITS
            return "$sign${kept}E$power".toDouble()
        }

        /** The number [text] writes in JSON's form, or null when it is not one this holds exactly. */
        fun parse(text: String): Decimal? {
            val (sign, whole, fraction, exponent) = NUMBER.matchEntire(text)?.destructured ?: return null
            return ofText(whole + fraction, fraction.length - (exponent.ifEmpty { "0" }.toInt()), sign == "-")
        }
    }
}
