package com.orchel.core.platform

/**
 * A path on the device's file system: `java.io.File` on the JVM target, so Android code passes its
 * `File` as before; a POSIX path on iOS (see `OrchelStorage` there for the app's folder).
 */
expect class PlatformFile

internal expect fun PlatformFile.child(name: String): PlatformFile
internal expect fun PlatformFile.fileExists(): Boolean
internal expect fun PlatformFile.isDirectoryNow(): Boolean

/** Creates this folder and its parents; true when it was created. */
internal expect fun PlatformFile.makeDirectories(): Boolean

/** Deletes the file; true when it was deleted. */
internal expect fun PlatformFile.deleteFile(): Boolean

/** Renames this file to [to] in one step, replacing it; true when it was renamed. */
internal expect fun PlatformFile.renameFileTo(to: PlatformFile): Boolean
internal expect fun PlatformFile.readFileBytes(): ByteArray
internal expect fun PlatformFile.writeFileBytes(bytes: ByteArray)

internal fun PlatformFile.readFileText(): String = readFileBytes().decodeToString()
internal fun PlatformFile.writeFileText(text: String) = writeFileBytes(text.encodeToByteArray())

/** The file's lines as `File.readLines()` read them: split at `\n`, `\r\n` or `\r`, no empty last line. */
internal fun PlatformFile.readFileLines(): List<String> {
    val lines = readFileText().lines()
    return if (lines.isNotEmpty() && lines.last().isEmpty()) lines.dropLast(1) else lines
}
