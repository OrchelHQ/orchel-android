@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.orchel.core.platform

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.Foundation.NSRecursiveLock
import platform.Security.SecRandomCopyBytes
import platform.Security.errSecSuccess
import platform.Security.kSecRandomDefault
import platform.posix.F_OK
import platform.posix.S_IFDIR
import platform.posix.S_IFREG
import platform.posix.S_IFMT
import platform.posix.access
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.fseek
import platform.posix.ftell
import platform.posix.fwrite
import platform.posix.mkdir
import platform.posix.remove
import platform.posix.rename
import platform.posix.rewind
import platform.posix.stat
import platform.posix.SEEK_END

internal actual const val PLATFORM_NAME: String = "ios"

internal actual val IoDispatcher: CoroutineDispatcher get() = Dispatchers.IO

actual class CoreLock actual constructor() {
    private val lock = NSRecursiveLock()

    actual fun lock() = lock.lock()

    actual fun unlock() = lock.unlock()
}

/** A POSIX path. On a device the SDK keeps its files under `OrchelStorage.directory`. */
actual open class IOException : Exception {
    actual constructor() : super()
    actual constructor(message: String?) : super(message)
}

actual class PlatformFile(val path: String) {
    override fun equals(other: Any?): Boolean = other is PlatformFile && other.path == path
    override fun hashCode(): Int = path.hashCode()
    override fun toString(): String = path
}

internal actual fun PlatformFile.child(name: String): PlatformFile =
    PlatformFile(if (path.endsWith("/")) path + name else "$path/$name")

internal actual fun PlatformFile.fileExists(): Boolean = access(path, F_OK) == 0

internal actual fun PlatformFile.isDirectoryNow(): Boolean = memScoped {
    val info = alloc<stat>()
    stat(path, info.ptr) == 0 && (info.st_mode.toInt() and S_IFMT) == S_IFDIR
}

internal actual fun PlatformFile.makeDirectories(): Boolean {
    if (isDirectoryNow()) return false
    val parent = path.trimEnd('/').substringBeforeLast('/', "")
    if (parent.isNotEmpty() && !PlatformFile(parent).isDirectoryNow()) PlatformFile(parent).makeDirectories()
    return mkdir(path, 0b111_000_000u.convert()) == 0
}

internal actual fun PlatformFile.deleteFile(): Boolean = remove(path) == 0

internal actual fun PlatformFile.renameFileTo(to: PlatformFile): Boolean = rename(path, to.path) == 0

internal actual fun PlatformFile.fileSize(): Long? = memScoped {
    val info = alloc<stat>()
    if (stat(path, info.ptr) != 0 || (info.st_mode.toInt() and S_IFMT) != S_IFREG) null else info.st_size
}

internal actual fun PlatformFile.readFileBytes(): ByteArray {
    val file = fopen(path, "rb") ?: throw IOException("cannot read $path")
    try {
        fseek(file, 0, SEEK_END)
        val size = ftell(file)
        if (size < 0) throw IOException("cannot read $path")
        rewind(file)
        val bytes = ByteArray(size.toInt())
        if (bytes.isEmpty()) return bytes
        val read = bytes.usePinned { fread(it.addressOf(0), 1u, bytes.size.convert(), file) }
        if (read.toLong() != size) throw IOException("cannot read $path")
        return bytes
    } finally {
        fclose(file)
    }
}

internal actual fun PlatformFile.writeFileBytes(bytes: ByteArray) {
    val file = fopen(path, "wb") ?: throw IOException("cannot write $path")
    try {
        if (bytes.isEmpty()) return
        val written = bytes.usePinned { fwrite(it.addressOf(0), 1u, bytes.size.convert(), file) }
        if (written.toLong() != bytes.size.toLong()) throw IOException("cannot write $path")
    } finally {
        fclose(file)
    }
}

internal actual fun PlatformFile.listFileNames(): List<String> =
    platform.Foundation.NSFileManager.defaultManager.contentsOfDirectoryAtPath(path, null)?.map { it as String }.orEmpty()

internal actual fun PlatformFile.freeBytes(): Long? {
    val attributes = platform.Foundation.NSFileManager.defaultManager.attributesOfFileSystemForPath(path, null) ?: return null
    return (attributes[platform.Foundation.NSFileSystemFreeSize] as? platform.Foundation.NSNumber)?.longLongValue
}

/** An IP address as its bytes in network order: 4 for IPv4, 16 for IPv6 (sealed, as `InetAddress` is). */
actual sealed class IpAddress(bytes: ByteArray) {
    internal val bytes: ByteArray = bytes.copyOf()

    init {
        require(bytes.size == 4 || bytes.size == 16) { "an IP address is 4 or 16 bytes" }
    }

    private class Of(bytes: ByteArray) : IpAddress(bytes)

    companion object {
        fun of(bytes: ByteArray): IpAddress = Of(bytes)
    }
}

internal actual fun IpAddress.addressBytes(): ByteArray = bytes.copyOf()

internal actual fun sha256(bytes: ByteArray): ByteArray {
    val digest = UByteArray(CC_SHA256_DIGEST_LENGTH)
    bytes.usePinned { input ->
        digest.usePinned { output ->
            CC_SHA256(if (bytes.isEmpty()) null else input.addressOf(0), bytes.size.convert(), output.addressOf(0))
        }
    }
    return digest.asByteArray()
}

internal actual fun fillSecureRandom(bytes: ByteArray) {
    if (bytes.isEmpty()) return
    val status = bytes.usePinned { SecRandomCopyBytes(kSecRandomDefault, bytes.size.convert(), it.addressOf(0)) }
    check(status == errSecSuccess) { "no secure random source" }
}

internal actual fun verifyEcdsaP256Sha256(spki: ByteArray, message: ByteArray, signature: ByteArray): Boolean =
    EcdsaP256.verify(spki, message, signature)
