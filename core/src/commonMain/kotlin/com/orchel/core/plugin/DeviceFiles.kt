package com.orchel.core.plugin

/**
 * The app's own store of the photos a `device.photo` took and the documents a `device.file` picked
 * (device-capabilities, app-files): `orchel-files/` in the app's private storage, in no backup, `<uuid>` and an
 * extension each, at most [MAX_FILES], the oldest removed first but never one an upload still reads. A
 * scope holds only the handle `orchel-file://<id>` ([handle]). An Image asks this store for a photo, and
 * an action's file argument sends the file to the app's own backend; nothing fetches it or logs it.
 */
interface DeviceFiles {
    /** Keeps [jpeg] (already a JPEG whose longest side is at most [MAX_SIDE]) and answers its id. */
    fun put(jpeg: ByteArray): String

    /**
     * Keeps a document under the [name] the phone gives it, with [extension] (lower-case letters and
     * digits), and answers its id. [write] puts it at the path it is given, in as many pieces as it likes:
     * nothing of the file is held in memory. When [write] throws, nothing is kept and it is thrown on.
     */
    fun put(name: String, extension: String, write: (path: String) -> Unit): String

    /** The local path of the file [id] names, or null when this store holds none. */
    fun pathOf(id: String): String?

    /** The name the document [id] was picked by; null for a photo, and for a file this store does not hold. */
    fun nameOf(id: String): String?

    /** Removes every file: a fresh start, a preview started fresh, or the person signed out. */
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
