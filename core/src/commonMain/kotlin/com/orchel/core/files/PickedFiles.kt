package com.orchel.core.files

import com.orchel.core.platform.PlatformFile
import com.orchel.core.plugin.DeviceFiles

/** A file the person picked, as the phone keeps it: where it is, and the [name] it is sent under. */
class PickedFile(val file: PlatformFile, val name: String) {
    override fun toString(): String = "PickedFile"
}

/** The files behind the `orchel-file://<uuid>` handles a scope holds. */
interface PickedFiles {
    /** The file [id] names, or null when the phone no longer has it. Reads the disk. */
    fun find(id: String): PickedFile?

    /** Whoever picked them is gone, and every screen that held one with them. */
    fun signedOut() = Unit

    companion object {
        /** The app's own store. A photo has no name a person gave, so it is sent as `file` with its extension. */
        fun of(files: DeviceFiles): PickedFiles = object : PickedFiles {
            override fun find(id: String): PickedFile? = files.pathOf(id)?.let { PickedFile(fileAt(it), nameOf(it, files.nameOf(id))) }
            override fun signedOut() = files.clear()
        }

        /** The name the file at [path] is sent under: the one it was picked by, or `file` with its extension. */
        internal fun nameOf(path: String, picked: String?): String =
            FileNames.clean(picked) ?: path.substringAfterLast('/').substringAfterLast('.', "").let { if (it.isEmpty()) "file" else "file.$it" }
    }
}

internal expect fun fileAt(path: String): PlatformFile

internal expect fun pathOf(file: PlatformFile): String

/** Exactly [length] bytes from [offset], the rest of the file unread; null when it cannot be read or is shorter. */
internal expect fun PlatformFile.readRange(offset: Long, length: Int): ByteArray?

/** Writes [bytes] over the file's own from [offset], its length and the rest as they were; false when it cannot. */
internal expect fun PlatformFile.writeRange(offset: Long, bytes: ByteArray): Boolean
