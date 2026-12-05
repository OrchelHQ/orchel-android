@file:OptIn(ExperimentalForeignApi::class)

package com.orchel.core.platform

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Security.SecKeyCreateWithData
import platform.Security.SecKeyVerifySignature
import platform.Security.kSecAttrKeyClass
import platform.Security.kSecAttrKeyClassPublic
import platform.Security.kSecAttrKeyType
import platform.Security.kSecAttrKeyTypeECSECPrimeRandom
import platform.Security.kSecKeyAlgorithmECDSASignatureMessageX962SHA256

/**
 * ECDSA P-256 with SHA-256 on Security.framework. The manifest's key is a SubjectPublicKeyInfo
 * (`id-ecPublicKey`, `prime256v1`); Security takes the bare X9.63 point, so the SPKI is unwrapped
 * here, and only an uncompressed point (`04 || X || Y`) is taken, as every Orchel key is written. The
 * DER signature is X9.62's, which `kSecKeyAlgorithmECDSASignatureMessageX962SHA256` verifies after
 * hashing the message itself.
 */
internal object EcdsaP256 {
    // 1.2.840.10045.2.1 and 1.2.840.10045.3.1.7, as DER contents.
    private val EC_PUBLIC_KEY = byteArrayOf(0x2a, 0x86.toByte(), 0x48, 0xce.toByte(), 0x3d, 0x02, 0x01)
    private val PRIME256V1 = byteArrayOf(0x2a, 0x86.toByte(), 0x48, 0xce.toByte(), 0x3d, 0x03, 0x01, 0x07)

    fun verify(spki: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
        val point = pointOf(spki) ?: return false
        if (signature.isEmpty()) return false
        val keyData = data(point)
        val attributes = CFDictionaryCreateMutable(null, 2, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        CFDictionaryAddValue(attributes, kSecAttrKeyType, kSecAttrKeyTypeECSECPrimeRandom)
        CFDictionaryAddValue(attributes, kSecAttrKeyClass, kSecAttrKeyClassPublic)
        val key = SecKeyCreateWithData(keyData, attributes, null)
        CFRelease(attributes)
        CFRelease(keyData)
        if (key == null) return false
        val messageData = data(message)
        val signatureData = data(signature)
        try {
            return SecKeyVerifySignature(key, kSecKeyAlgorithmECDSASignatureMessageX962SHA256, messageData, signatureData, null)
        } finally {
            CFRelease(signatureData)
            CFRelease(messageData)
            CFRelease(key)
        }
    }

    private fun data(bytes: ByteArray): CFDataRef? = bytes.usePinned {
        CFDataCreate(null, if (bytes.isEmpty()) null else it.addressOf(0).reinterpret<UByteVar>(), bytes.size.convert())
    }

    /** The uncompressed point inside a P-256 SubjectPublicKeyInfo, or null when [spki] is not exactly one. */
    internal fun pointOf(spki: ByteArray): ByteArray? {
        val outer = DerReader(spki).takeIf { it.remaining > 0 }?.next(0x30) ?: return null
        if (outer.end != spki.size) return null
        val body = DerReader(spki, outer.start, outer.end)
        val algorithm = body.next(0x30) ?: return null
        val ids = DerReader(spki, algorithm.start, algorithm.end)
        val kind = ids.next(0x06) ?: return null
        val curve = ids.next(0x06) ?: return null
        if (ids.remaining != 0) return null
        if (!spki.copyOfRange(kind.start, kind.end).contentEquals(EC_PUBLIC_KEY)) return null
        if (!spki.copyOfRange(curve.start, curve.end).contentEquals(PRIME256V1)) return null
        val bits = body.next(0x03) ?: return null
        if (body.remaining != 0) return null
        // One leading byte of unused bits (0), then 04 || X || Y.
        if (bits.end - bits.start != 66 || spki[bits.start].toInt() != 0 || spki[bits.start + 1].toInt() != 0x04) return null
        return spki.copyOfRange(bits.start + 1, bits.end)
    }
}

internal class DerElement(val start: Int, val end: Int)

/** A minimal DER reader: definite lengths only, as SPKI and PKCS#8 are always written. */
internal class DerReader(private val bytes: ByteArray, private var at: Int = 0, private val limit: Int = bytes.size) {
    val remaining: Int get() = limit - at

    fun next(tag: Int): DerElement? {
        if (remaining < 2 || (bytes[at].toInt() and 0xff) != tag) return null
        var length = bytes[at + 1].toInt() and 0xff
        var start = at + 2
        if (length >= 0x80) {
            val count = length and 0x7f
            if (count == 0 || count > 2 || start + count > limit) return null
            length = 0
            repeat(count) { length = (length shl 8) or (bytes[start + it].toInt() and 0xff) }
            start += count
        }
        val end = start + length
        if (end > limit) return null
        at = end
        return DerElement(start, end)
    }
}
