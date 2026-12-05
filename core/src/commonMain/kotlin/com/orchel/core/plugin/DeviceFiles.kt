package com.orchel.core.plugin

/**
 * The app's own store of the photos a `device.photo` took (device-capabilities): `orchel-files/` in the
 * app's private files directory, `<uuid>.jpg` each, at most [MAX_FILES], the oldest removed first. A
 * scope holds only the handle `orchel-file://<id>` ([handle]); the Image component asks this store for
 * the file, and nothing ever fetches, sends or logs it.
 */
interface DeviceFiles {
    /** Keeps [jpeg] (already a JPEG whose longest side is at most [MAX_SIDE]) and answers its id. */
    fun put(jpeg: ByteArray): String

    /** The local path of the file [id] names, or null when this store holds none. */
    fun pathOf(id: String): String?

    /** Removes every file: a fresh start, or a preview started fresh. */
    fun clear()

    companion object {
        const val SCHEME = "orchel-file"
        const val MAX_FILES = 20
        const val MAX_SIDE = 2048
        private val ID = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")

        /** The handle a scope holds for [id]. */
        fun handle(id: String): String = "$SCHEME://$id"

        /** The id [url] names, or null when it is not exactly an `orchel-file://<uuid>` handle. */
        fun idOf(url: String?): String? = url?.takeIf { it.startsWith("$SCHEME://") }?.removePrefix("$SCHEME://")?.takeIf(ID::matches)

        /** Whether [id] is one this store could have made. */
        fun isId(id: String): Boolean = ID.matches(id)
    }
}
