package com.orchel.core.files

import com.orchel.core.platform.codePoints

/**
 * What a file is called (app-files): one name with no folder in it, no control character and at most
 * [MAX] characters, its extension kept, whoever gave it.
 */
object FileNames {
    /** The most characters of a name that is kept, shown or sent. */
    const val MAX = 200

    /** The extension each kind of file the backend serves is known by. */
    private val EXTENSIONS = mapOf(
        "image/jpeg" to "jpg",
        "image/png" to "png",
        "image/webp" to "webp",
        "application/pdf" to "pdf",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx",
        "text/plain" to "txt",
        "text/csv" to "csv",
    )

    /** The extension of [contentType], or null for a type no file field takes. */
    fun extensionOf(contentType: String?): String? = EXTENSIONS[contentType?.lowercase()]

    /** The type of a file named [name], by its extension, or null for one no file field takes. */
    fun typeOf(name: String): String? {
        val extension = name.substringAfterLast('.', "").lowercase().let { if (it == "jpeg") "jpg" else it }
        return EXTENSIONS.entries.firstOrNull { it.value == extension }?.key
    }

    /** [name] as it may be shown and sent, or null when nothing of it is left. */
    fun clean(name: String?): String? {
        val bare = name?.substringAfterLast('/')?.substringAfterLast('\\')?.filterNot { it.isISOControl() || it in DIRECTIONS }?.trim().orEmpty()
        if (bare.isEmpty() || bare == "." || bare == "..") return null
        val points = codePoints(bare)
        if (points.size <= MAX) return bare
        val extension = bare.substringAfterLast('.', "").takeIf { it.length in 1..MAX_EXTENSION }?.let { ".$it" }.orEmpty()
        return points.take(MAX - extension.length).joinToString("", transform = ::text) + extension
    }

    /** [name] cleaned, or `file` with [contentType]'s extension when there is none. */
    fun of(name: String?, contentType: String?): String = clean(name) ?: extensionOf(contentType)?.let { "file.$it" } ?: "file"

    /** The name a `Content-Disposition` gives in its `filename*` (RFC 8187, UTF-8), or null. */
    fun ofDisposition(header: String): String? {
        val encoded = FILE_NAME.find(header)?.groupValues?.get(1) ?: return null
        val bytes = ArrayList<Byte>(encoded.length)
        var at = 0
        while (at < encoded.length) {
            if (encoded[at] == '%') {
                bytes += (encoded.substring(at + 1, minOf(at + 3, encoded.length)).takeIf { it.length == 2 }?.toIntOrNull(16) ?: return null).toByte()
                at += 3
            } else {
                bytes += encoded[at++].code.toByte()
            }
        }
        return clean(bytes.toByteArray().decodeToString())
    }

    private fun text(point: Int): String =
        if (point < 0x10000) point.toChar().toString() else charArrayOf(((point - 0x10000) shr 10 or 0xD800).toChar(), ((point - 0x10000) and 0x3FF or 0xDC00).toChar()).concatToString()

    private const val MAX_EXTENSION = 8

    /** Marks that turn the reading direction, with which `gpj.exe` reads as another kind of file. */
    private val DIRECTIONS = ('\u202A'..'\u202E') + ('\u2066'..'\u2069') + '\u200E' + '\u200F'
    private val FILE_NAME = Regex("(?:^|;)\\s*filename\\*\\s*=\\s*UTF-8'[^']*'([A-Za-z0-9!#$&+.^_`|~%-]+)", RegexOption.IGNORE_CASE)
}
