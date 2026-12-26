package com.orchel.core.icons

/**
 * Whether an icon's `d` is SVG path data both platforms' parsers read to its end (sdk-hardening): it
 * starts with a moveto, every command has its arguments in whole groups, an arc's two flags are `0` or
 * `1`, and no coordinate is past [MOST]. Checked once with the release, so a drawing never fails while
 * a screen is drawn. Mirrors `path_data_problem` in `orchel_contracts/bundle_icons.py`.
 */
internal object IconPathText {
    /** Far past any set's box (the largest is 1,024 units), and well inside what a float holds. */
    const val MOST = 1_000_000.0

    private fun arguments(command: Char): Int? = when (command.lowercaseChar()) {
        'm', 'l', 't' -> 2
        'h', 'v' -> 1
        'c' -> 6
        's', 'q' -> 4
        'a' -> 7
        'z' -> 0
        else -> null
    }

    fun wellFormed(d: String): Boolean {
        var at = blanks(d, 0)
        if (at == d.length) return false
        var first = true
        while (at < d.length) {
            val want = arguments(d[at]) ?: return false
            if (first && d[at] != 'M' && d[at] != 'm') return false
            first = false
            at = separator(d, at + 1)
            var got = 0
            while (want > 0 && at < d.length) {
                val end = if (want == 7 && (got % 7 == 3 || got % 7 == 4)) flag(d, at) else number(d, at)
                if (end == null) break
                if (end < 0) return false
                got++
                at = separator(d, end)
            }
            if (want > 0 && (got == 0 || got % want != 0)) return false
        }
        return true
    }

    private fun flag(d: String, at: Int): Int? = if (d[at] == '0' || d[at] == '1') at + 1 else null

    /** Where the number at [at] ends; null when there is none, -1 when it is past [MOST]. */
    private fun number(d: String, at: Int): Int? {
        var i = at
        if (i < d.length && (d[i] == '+' || d[i] == '-')) i++
        val whole = digits(d, i)
        var end = whole
        if (end < d.length && d[end] == '.') end = digits(d, end + 1)
        // A digit somewhere: before the point or after it.
        if (whole == i && end <= i + 1) return null
        if (end < d.length && (d[end] == 'e' || d[end] == 'E')) {
            val sign = if (end + 1 < d.length && (d[end + 1] == '+' || d[end + 1] == '-')) end + 2 else end + 1
            digits(d, sign).takeIf { it > sign }?.let { end = it }
        }
        val value = d.substring(at, end).toDoubleOrNull() ?: return null
        return if (value in -MOST..MOST) end else -1
    }

    private fun digits(d: String, from: Int): Int {
        var i = from
        while (i < d.length && d[i] in '0'..'9') i++
        return i
    }

    private fun blanks(d: String, from: Int): Int {
        var i = from
        while (i < d.length && (d[i] == ' ' || d[i] == '\t' || d[i] == '\r' || d[i] == '\n')) i++
        return i
    }

    /** Past blanks and at most one comma. */
    private fun separator(d: String, from: Int): Int {
        val i = blanks(d, from)
        return if (i < d.length && d[i] == ',') blanks(d, i + 1) else i
    }
}
