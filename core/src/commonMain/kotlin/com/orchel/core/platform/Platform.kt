package com.orchel.core.platform

import kotlin.io.encoding.Base64
import kotlinx.coroutines.CoroutineDispatcher

/**
 * What differs between the core's targets (kmp-core): the JVM target is what Android consumes, the
 * iOS targets ship as OrchelCoreKit.xcframework. Everything here is small on purpose; the rules that
 * decide stay in common code.
 */

/** The platform the client advertises and the transport names: `android` on the JVM target, `ios` on iOS. */
internal expect val PLATFORM_NAME: String

/** The dispatcher for blocking storage and network work: `Dispatchers.IO` on both targets. */
internal expect val IoDispatcher: CoroutineDispatcher

/** Standard base64 (RFC 4648 section 4) that, like `java.util.Base64.getDecoder()`, takes padding or none. */
internal val Base64Standard: Base64 = Base64.Default.withPadding(Base64.PaddingOption.PRESENT_OPTIONAL)

/** URL-safe base64 with no padding, as `java.util.Base64.getUrlEncoder().withoutPadding()` wrote it. */
internal val Base64UrlNoPadding: Base64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

/** Lowercase hex, two characters a byte. */
internal fun ByteArray.toLowerHex(): String {
    val digits = "0123456789abcdef"
    val out = StringBuilder(size * 2)
    for (byte in this) {
        val value = byte.toInt() and 0xff
        out.append(digits[value ushr 4]).append(digits[value and 0x0f])
    }
    return out.toString()
}

/** The number of Unicode code points in [text], as `String.codePointCount(0, length)` counted it. */
internal fun codePointCount(text: CharSequence): Int {
    var count = 0
    var i = 0
    while (i < text.length) {
        val c = text[i]
        i += if (c.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()) 2 else 1
        count++
    }
    return count
}

/** The Unicode code points of [text] in order, as `String.codePoints()` gave them. */
internal fun codePoints(text: CharSequence): IntArray {
    val out = IntArray(codePointCount(text))
    var i = 0
    var n = 0
    while (i < text.length) {
        val c = text[i]
        if (c.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()) {
            out[n++] = 0x10000 + ((c.code - 0xD800) shl 10) + (text[i + 1].code - 0xDC00)
            i += 2
        } else {
            out[n++] = c.code
            i++
        }
    }
    return out
}
