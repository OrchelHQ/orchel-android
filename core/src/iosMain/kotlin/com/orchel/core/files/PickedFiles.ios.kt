@file:OptIn(ExperimentalForeignApi::class)

package com.orchel.core.files

import com.orchel.core.platform.PlatformFile
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.posix.SEEK_SET
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.fseeko
import platform.posix.fwrite

internal actual fun fileAt(path: String): PlatformFile = PlatformFile(path)

internal actual fun pathOf(file: PlatformFile): String = file.path

internal actual fun PlatformFile.readRange(offset: Long, length: Int): ByteArray? {
    val file = fopen(path, "rb") ?: return null
    try {
        if (fseeko(file, offset, SEEK_SET) != 0) return null
        val bytes = ByteArray(length)
        if (length == 0) return bytes
        val read = bytes.usePinned { fread(it.addressOf(0), 1u, length.convert(), file) }
        return bytes.takeIf { read.toLong() == length.toLong() }
    } finally {
        fclose(file)
    }
}

internal actual fun PlatformFile.writeRange(offset: Long, bytes: ByteArray): Boolean {
    if (bytes.isEmpty()) return true
    val file = fopen(path, "r+b") ?: return false
    val written = fseeko(file, offset, SEEK_SET) == 0 &&
        bytes.usePinned { fwrite(it.addressOf(0), 1u, bytes.size.convert(), file) }.toLong() == bytes.size.toLong()
    return fclose(file) == 0 && written
}
