package com.orchel.core.bundle

import com.orchel.core.profile.BaseProfile
import com.orchel.core.protocol.BundleRef
import com.orchel.core.transport.SignedBundle
import com.orchel.core.platform.Base64Standard
import com.orchel.core.platform.CoreLock
import com.orchel.core.platform.PlatformFile
import com.orchel.core.platform.child
import com.orchel.core.platform.deleteFile
import com.orchel.core.platform.fileExists
import com.orchel.core.platform.makeDirectories
import com.orchel.core.platform.readFileBytes
import com.orchel.core.platform.readFileLines
import com.orchel.core.platform.readFileText
import com.orchel.core.platform.renameFileTo
import com.orchel.core.platform.withLock
import com.orchel.core.platform.writeFileBytes
import com.orchel.core.platform.writeFileText

/**
 * The active bundle and the one before it, on disk (hot-bundle-delivery, decision 3). Activation is
 * one rename: the new bundle is written beside the active one and swapped in, so a reader sees the
 * old bundle or the new one, never a partial file. The stored bytes are the exact bytes the Registry
 * served, with their signature and the id of the key that signed it; they are verified again when
 * read back, so a tampered file on disk is not an active bundle. A bundle stored before key ids
 * (registry-signing-keys) reads back as the development key's. Beside them are the signing keys the
 * app has learned through endorsements ([BundleTrust]), re-verified from the pins when read back.
 */
class BundleStore(private val directory: PlatformFile) {
    private val lock = CoreLock()

    private class Slot(val name: String, directory: PlatformFile) {
        val bytes = directory.child("$name.bundle")
        val signature = directory.child("$name.sig")
        val ref = directory.child("$name.ref")
        fun exists() = bytes.fileExists() && signature.fileExists() && ref.fileExists()
        fun delete() {
            bytes.deleteFile(); signature.deleteFile(); ref.deleteFile()
        }
        fun renameTo(other: Slot) {
            other.delete()
            bytes.renameFileTo(other.bytes); signature.renameFileTo(other.signature); ref.renameFileTo(other.ref)
        }
    }

    private val active get() = Slot("active", directory)
    private val previous get() = Slot("previous", directory)
    private val incoming get() = Slot("incoming", directory)

    fun activeRef(): BundleRef? = lock.withLock { readRef(active) }

    fun previousRef(): BundleRef? = lock.withLock { readRef(previous) }

    /** The active bundle's bytes and signature, or null when none is stored or the files are incomplete. */
    fun active(): SignedBundle? = lock.withLock { read(active) }

    fun previous(): SignedBundle? = lock.withLock { read(previous) }

    /** Keeps the active bundle as the previous one and makes [bundle] active, in one swap. */
    fun activate(bundle: SignedBundle) = lock.withLock {
        directory.makeDirectories()
        val slot = incoming
        slot.delete()
        slot.bytes.writeFileBytes(bundle.bytes)
        slot.signature.writeFileText(Base64Standard.encode(bundle.signature))
        slot.ref.writeFileText("${bundle.ref.profile}\n${bundle.ref.version}\n${bundle.keyId}\n")
        if (active.exists()) active.renameTo(previous)
        slot.renameTo(active)
    }

    /** Removes the active bundle (it failed verification when read back); the previous one stays previous. */
    fun discardActive() = lock.withLock { active.delete() }

    private val learnedKeys get() = directory.child("learned-keys.json")

    /** The learned signing keys as [BundleTrust] wrote them, or null when none were learned. */
    internal fun learnedKeys(): String? = lock.withLock { learnedKeys.takeIf { it.fileExists() }?.readFileText() }

    /** Replaces the learned signing keys in one rename, so a reader sees the old document or the new one. */
    internal fun keepLearnedKeys(document: String) = lock.withLock {
        directory.makeDirectories()
        val incoming = directory.child("learned-keys.incoming")
        incoming.writeFileText(document)
        if (!incoming.renameFileTo(learnedKeys)) {
            learnedKeys.deleteFile()
            incoming.renameFileTo(learnedKeys)
        }
    }

    private fun readRef(slot: Slot): BundleRef? {
        if (!slot.exists()) return null
        val lines = slot.ref.readFileLines()
        val version = lines.getOrNull(1)?.toIntOrNull() ?: return null
        val profile = lines.getOrNull(0)?.takeIf { it.isNotBlank() } ?: return null
        return BundleRef(profile, version)
    }

    private fun read(slot: Slot): SignedBundle? {
        val ref = readRef(slot) ?: return null
        val signature = try {
            Base64Standard.decode(slot.signature.readFileText().trim())
        } catch (_: IllegalArgumentException) {
            return null
        }
        val keyId = slot.ref.readFileLines().getOrNull(2)?.takeIf(BundleTrust::isKeyId) ?: BaseProfile.Signing.KEY_ID
        return SignedBundle(ref, slot.bytes.readFileBytes(), signature, keyId)
    }
}
