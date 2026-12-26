package com.orchel.core.files

import com.orchel.core.platform.PlatformFile
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

internal actual fun fileAt(path: String): PlatformFile = File(path)

internal actual fun pathOf(file: PlatformFile): String = file.path

internal actual fun PlatformFile.readRange(offset: Long, length: Int): ByteArray? = try {
    RandomAccessFile(this, "r").use { file ->
        file.seek(offset)
        ByteArray(length).also(file::readFully)
    }
} catch (_: IOException) {
    null
}

internal actual fun PlatformFile.writeRange(offset: Long, bytes: ByteArray): Boolean = try {
    RandomAccessFile(this, "rw").use { file ->
        file.seek(offset)
        file.write(bytes)
    }
    true
} catch (_: IOException) {
    false
}
