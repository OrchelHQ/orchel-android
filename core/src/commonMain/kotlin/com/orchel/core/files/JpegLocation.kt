package com.orchel.core.files

import com.orchel.core.platform.PlatformFile
import com.orchel.core.platform.fileSize

/**
 * Takes the place a photo was taken out of a JPEG the person picked as a document (app-files), in the
 * file itself: the GPS block of its Exif is emptied and the GPS values of its XMP are blanked, every
 * other byte and the length as they were, so the picture is not made again and nothing in it moves.
 * One metadata segment is in memory at a time, at most 64 KB.
 */
object JpegLocation {
    /**
     * False when [file] could not be read to its picture, or not written: its location may still be there,
     * and it is not to be kept. True for one that is no JPEG, of which nothing is touched.
     */
    fun remove(file: PlatformFile): Boolean {
        val size = file.fileSize() ?: return false
        if (size < 2) return true
        val start = file.readRange(0, 2) ?: return false
        if (start[0] != MARK || start[1] != START) return true
        var at = 2L
        while (at + 4 <= size) {
            val head = file.readRange(at, 4) ?: return false
            if (head[0] != MARK) return false
            when (head[1]) {
                // A marker may be padded with any number of 0xFF.
                MARK -> {
                    at++
                    continue
                }
                SCAN, END -> return true
            }
            val length = (head[2].toInt() and 0xff shl 8) or (head[3].toInt() and 0xff)
            if (length < 2 || at + 2 + length > size) return false
            if (head[1] == APP1 && length > 2) {
                val segment = file.readRange(at + 4, length - 2) ?: return false
                val clean = when {
                    segment.startsWith(EXIF) -> segment.copyOf().also(::emptyGps)
                    segment.startsWith(XMP) || segment.startsWith(XMP_MORE) -> blankGps(segment)
                    else -> segment
                }
                if (!clean.contentEquals(segment) && !file.writeRange(at + 4, clean)) return false
            }
            at += 2 + length
        }
        return false
    }

    /** The GPS directory of [segment]'s Exif, with every value it points at, becomes one of no entries. */
    private fun emptyGps(segment: ByteArray) {
        val base = EXIF.size
        fun byte(at: Int) = segment[at].toInt() and 0xff
        if (segment.size < base + 8) return
        val little = byte(base) == 'I'.code
        fun short(at: Int): Int? = if (at < base || at + 2 > segment.size) null else if (little) byte(at) or (byte(at + 1) shl 8) else (byte(at) shl 8) or byte(at + 1)
        fun long(at: Int): Long? {
            val first = short(at)?.toLong() ?: return null
            val second = short(at + 2)?.toLong() ?: return null
            return if (little) first or (second shl 16) else (first shl 16) or second
        }
        fun place(at: Int): Int? = long(at)?.takeIf { it in 8L..segment.size.toLong() }?.let { base + it.toInt() }
        fun zero(from: Int, count: Long) = segment.fill(0, from.coerceAtMost(segment.size), minOf(segment.size.toLong(), from + count).toInt())

        var directory = place(base + 4)
        // The picture's directory and its thumbnail's; a third is not a camera's.
        repeat(2) {
            val start = directory ?: return
            val entries = short(start) ?: return
            for (entry in (0 until entries).map { start + 2 + it * ENTRY }) {
                if (short(entry) != GPS) continue
                val gps = place(entry + 8) ?: continue
                val inside = short(gps) ?: continue
                for (value in (0 until inside).map { gps + 2 + it * ENTRY }) {
                    val bytes = (short(value + 2)?.let { SIZES.getOrNull(it) } ?: 1) * (long(value + 4) ?: break)
                    if (bytes > 4) place(value + 8)?.let { zero(it, bytes) }
                }
                zero(gps, 2L + inside.toLong() * ENTRY)
            }
            directory = place(start + 2 + entries * ENTRY)
        }
    }

    /** [segment] with the value of every GPS property of its XMP, an attribute's or an element's, made of spaces. */
    private fun blankGps(segment: ByteArray): ByteArray {
        // One character for each byte, so a place in the text is the place in the file.
        val text = CharArray(segment.size) { (segment[it].toInt() and 0xff).toChar() }.concatToString()
        val out = segment.copyOf()
        for (found in XMP_GPS.findAll(text)) {
            val value = found.groups.drop(1).firstNotNullOfOrNull { it }?.value ?: continue
            val from = found.range.last - value.length
            out.fill(' '.code.toByte(), from, from + value.length)
        }
        return out
    }

    private fun ByteArray.startsWith(start: ByteArray) = size >= start.size && start.indices.all { this[it] == start[it] }

    private const val MARK = 0xFF.toByte()
    private const val START = 0xD8.toByte()
    private const val SCAN = 0xDA.toByte()
    private const val END = 0xD9.toByte()
    private const val APP1 = 0xE1.toByte()
    private const val GPS = 0x8825
    private const val ENTRY = 12

    /** The bytes of one value of each Exif type, by its number. */
    private val SIZES = listOf(1, 1, 1, 2, 4, 8, 1, 1, 2, 4, 8, 4, 8, 4)
    private val EXIF = "Exif\u0000\u0000".encodeToByteArray()
    private val XMP = "http://ns.adobe.com/xap/1.0/\u0000".encodeToByteArray()
    private val XMP_MORE = "http://ns.adobe.com/xmp/extension/\u0000".encodeToByteArray()

    /** Each alternative ends with one character after the value: its quote, or the `<` of what closes it. */
    private val XMP_GPS = Regex("GPS[A-Za-z]+\\s*=\\s*(?:\"([^\"]+)\"|'([^']+)')|<[A-Za-z]+:GPS[A-Za-z]+(?:\\s[^>]*)?>([^<]+)<")
}
