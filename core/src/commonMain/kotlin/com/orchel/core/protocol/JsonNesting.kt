package com.orchel.core.protocol

/**
 * How deep a JSON document nests, read from its bytes without parsing it (sdk-hardening), so a document
 * past [MOST] is refused before anything recurses over it. Brackets inside strings do not count; bytes
 * that are not JSON are the parser's to refuse.
 */
object JsonNesting {
    /** The objects and arrays one document of a release may nest; the deepest the platform makes is 18 (26 December 2026). */
    const val MOST = 100

    fun of(bytes: ByteArray): Int {
        var depth = 0
        var deepest = 0
        var quoted = false
        var i = 0
        while (i < bytes.size) {
            when (bytes[i]) {
                QUOTE -> quoted = !quoted
                ESCAPE -> if (quoted) i++
                OPEN, OPEN_LIST -> if (!quoted) { depth++; if (depth > deepest) deepest = depth }
                CLOSE, CLOSE_LIST -> if (!quoted) depth--
                else -> Unit
            }
            i++
        }
        return deepest
    }

    private const val QUOTE = '"'.code.toByte()
    private const val ESCAPE = '\\'.code.toByte()
    private const val OPEN = '{'.code.toByte()
    private const val OPEN_LIST = '['.code.toByte()
    private const val CLOSE = '}'.code.toByte()
    private const val CLOSE_LIST = ']'.code.toByte()
}
