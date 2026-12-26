package com.orchel.core.plugin

import com.orchel.core.files.FileNames
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * [DeviceFiles] in one private [directory] (Android: `noBackupFilesDir/orchel-files`): `<uuid>.<extension>` each,
 * with a document's name beside it in `<uuid>.name`; at most [DeviceFiles.MAX_FILES], the oldest removed
 * first when another is kept, but never one [inUse] names, whose upload still reads it. The directory is
 * the app's own, so no other app reads it.
 */
class DirectoryDeviceFiles(
    private val directory: File,
    /** The ids an unfinished upload still reads ([com.orchel.core.files.picksInUse]). */
    private val inUse: () -> Set<String> = { emptySet() },
    private val newId: () -> String = { UUID.randomUUID().toString() },
) : DeviceFiles {
    /** The ids being written now: a file half there that is none of these was left by a process that ended. */
    private val writing = mutableSetOf<String>()

    override fun put(jpeg: ByteArray): String = keep(null, "jpg") { it.writeBytes(jpeg) }

    override fun put(name: String, extension: String, write: (path: String) -> Unit): String {
        require(EXTENSION.matches(extension)) { "an extension is letters and digits" }
        return keep(FileNames.clean(name), extension) { write(it.path) }
    }

    private fun keep(name: String?, extension: String, write: (File) -> Unit): String {
        val id = newId()
        require(DeviceFiles.isId(id)) { "a file id is a lower-case UUID" }
        val incoming = File(directory, "$id$INCOMING")
        synchronized(this) {
            directory.mkdirs()
            directory.listFiles { file -> file.name.endsWith(INCOMING) && idOf(file) !in writing }?.forEach { it.delete() }
            writing += id
        }
        try {
            // Not under the lock: a long document would hold up every picture being drawn.
            write(incoming)
            synchronized(this) {
                if (name != null) File(directory, "$id$NAME").writeText(name)
                if (!incoming.renameTo(File(directory, "$id.$extension"))) throw IOException("the file could not be kept")
                prune(id)
            }
            return id
        } catch (failure: Throwable) {
            incoming.delete()
            File(directory, "$id$NAME").delete()
            throw failure
        } finally {
            synchronized(this) { writing -= id }
        }
    }

    /** Under the lock. The one just kept is never the one removed, whatever the clock's resolution. */
    private fun prune(kept: String) {
        val files = files()
        val over = files.size - DeviceFiles.MAX_FILES
        if (over <= 0) return
        val held = inUse() + kept
        files.sortedWith(compareBy<File> { it.lastModified() }.thenBy { it.name }).filter { idOf(it) !in held }.take(over).forEach(::remove)
    }

    private fun remove(file: File) {
        file.delete()
        File(directory, "${idOf(file)}$NAME").delete()
    }

    override fun pathOf(id: String): String? {
        if (!DeviceFiles.isId(id)) return null
        return files { idOf(it) == id }.firstOrNull()?.path
    }

    override fun nameOf(id: String): String? {
        if (pathOf(id) == null) return null
        return try {
            File(directory, "$id$NAME").takeIf { it.isFile }?.readText()
        } catch (_: IOException) {
            null
        }
    }

    @Synchronized
    override fun clear() {
        directory.listFiles()?.forEach { it.delete() }
    }

    private fun files(which: (File) -> Boolean = { true }): List<File> =
        directory.listFiles { file -> !file.name.endsWith(INCOMING) && !file.name.endsWith(NAME) && DeviceFiles.isId(idOf(file)) && which(file) && file.isFile }?.toList().orEmpty()

    private fun idOf(file: File): String = file.name.substringBefore('.')

    companion object {
        private const val INCOMING = ".incoming"
        private const val NAME = ".name"
        private val EXTENSION = Regex("[a-z0-9]{1,5}")
        /** The folder under an app's private files directory. */
        const val FOLDER = "orchel-files"
    }
}
