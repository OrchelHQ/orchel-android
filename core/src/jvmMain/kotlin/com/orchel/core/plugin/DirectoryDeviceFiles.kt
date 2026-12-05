package com.orchel.core.plugin

import java.io.File
import java.util.UUID

/**
 * [DeviceFiles] in one private [directory] (Android: `filesDir/orchel-files`): `<uuid>.jpg` each, at
 * most [DeviceFiles.MAX_FILES], the oldest removed first when another is kept. The directory is the
 * app's own, so no other app reads it and nothing in it is sent anywhere.
 */
class DirectoryDeviceFiles(private val directory: File, private val newId: () -> String = { UUID.randomUUID().toString() }) : DeviceFiles {
    @Synchronized
    override fun put(jpeg: ByteArray): String {
        directory.mkdirs()
        val id = newId()
        require(DeviceFiles.isId(id)) { "a file id is a lower-case UUID" }
        File(directory, "$id$SUFFIX").writeBytes(jpeg)
        val kept = files().sortedWith(compareBy<File> { it.lastModified() }.thenBy { it.name })
        // The one just kept is never the one removed, whatever the clock's resolution.
        kept.filter { it.name != "$id$SUFFIX" }.take((kept.size - DeviceFiles.MAX_FILES).coerceAtLeast(0)).forEach { it.delete() }
        return id
    }

    override fun pathOf(id: String): String? {
        if (!DeviceFiles.isId(id)) return null
        return File(directory, "$id$SUFFIX").takeIf { it.isFile }?.path
    }

    @Synchronized
    override fun clear() {
        files().forEach { it.delete() }
    }

    private fun files(): List<File> = directory.listFiles { file -> file.isFile && file.name.endsWith(SUFFIX) }?.toList().orEmpty()

    companion object {
        private const val SUFFIX = ".jpg"
        /** The folder under an app's private files directory. */
        const val FOLDER = "orchel-files"
    }
}
