package com.orchel.core.platform

import java.io.File
import java.net.InetAddress
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.locks.ReentrantLock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

// The JVM target is the one Android consumes.
internal actual const val PLATFORM_NAME: String = "android"

internal actual val IoDispatcher: CoroutineDispatcher get() = Dispatchers.IO

actual typealias CoreLock = ReentrantLock

actual typealias PlatformFile = File

internal actual fun PlatformFile.child(name: String): PlatformFile = File(this, name)
internal actual fun PlatformFile.fileExists(): Boolean = exists()
internal actual fun PlatformFile.isDirectoryNow(): Boolean = isDirectory
internal actual fun PlatformFile.makeDirectories(): Boolean = mkdirs()
internal actual fun PlatformFile.deleteFile(): Boolean = delete()
internal actual fun PlatformFile.renameFileTo(to: PlatformFile): Boolean = renameTo(to)
internal actual fun PlatformFile.readFileBytes(): ByteArray = readBytes()
internal actual fun PlatformFile.fileSize(): Long? = if (isFile) length() else null
internal actual fun PlatformFile.listFileNames(): List<String> = list()?.toList().orEmpty()
internal actual fun PlatformFile.freeBytes(): Long? = usableSpace.takeIf { it > 0 }
internal actual fun PlatformFile.writeFileBytes(bytes: ByteArray) = writeBytes(bytes)

actual typealias IpAddress = InetAddress

internal actual fun IpAddress.addressBytes(): ByteArray = address

internal actual fun verifyEcdsaP256Sha256(spki: ByteArray, message: ByteArray, signature: ByteArray): Boolean = try {
    val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(spki))
    Signature.getInstance("SHA256withECDSA").run {
        initVerify(key)
        update(message)
        verify(signature)
    }
} catch (_: GeneralSecurityException) {
    false
} catch (_: IllegalArgumentException) {
    false
}

internal actual fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

private val secureRandom = SecureRandom()

internal actual fun fillSecureRandom(bytes: ByteArray) = secureRandom.nextBytes(bytes)

actual typealias IOException = java.io.IOException
