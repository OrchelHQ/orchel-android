package com.orchel.core.bundle

import com.orchel.core.platform.Base64Standard
import com.orchel.core.platform.CoreLock
import com.orchel.core.platform.IOException
import com.orchel.core.platform.PlatformFile
import com.orchel.core.platform.child
import com.orchel.core.platform.deleteFile
import com.orchel.core.platform.fileExists
import com.orchel.core.platform.fileSize
import com.orchel.core.platform.freeBytes
import com.orchel.core.platform.listFileNames
import com.orchel.core.platform.makeDirectories
import com.orchel.core.platform.readFileBytes
import com.orchel.core.platform.readFileText
import com.orchel.core.platform.renameFileTo
import com.orchel.core.platform.withLock
import com.orchel.core.platform.writeFileBytes
import com.orchel.core.platform.writeFileText
import com.orchel.core.report.SentReports
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * What the device remembers about its releases (`state.json`; bundle-parts-device): the [active]
 * version and the [previous] one, the version the channel last [chosen] and the baseline it was
 * named over, a version [pending] its first drawn screen, and a version [refused] after two failed
 * starts until another is named. Versions of [profile]; the baseline's own version may be any of them.
 */
@Serializable
data class BundleState(
    val format: Int = FORMAT,
    val profile: String? = null,
    val active: Int? = null,
    val previous: Int? = null,
    val chosen: Chosen? = null,
    val pending: Pending? = null,
    val refused: Int? = null,
) {
    /** The channel named [version] while the app carried the baseline of version [baseline] (null: none). */
    @Serializable
    data class Chosen(val version: Int, val baseline: Int? = null)

    /** [version] was switched to and has drawn no screen yet; [starts] runs have had it active since, the switch's own included. */
    @Serializable
    data class Pending(val version: Int, val starts: Int)

    companion object {
        const val FORMAT = 2
        val EMPTY = BundleState()
    }
}

/** The store could not hold what it was given: the volume is full, or a write failed. */
class StorageFull(val most: Long?) : Exception()

/**
 * A device's releases on disk (bundle-parts-device; the folder chosen by the SDK, never the host:
 * Android `noBackupFilesDir/orchel/bundles/`, iOS `Application Support/Orchel/bundles/`):
 *
 * - `parts/<sha256>`: the parts and child indexes of the versions kept, each named by its hash;
 * - `indexes/<version>.json` with `.sig` (base64) and `.key` (the key id): the signed indexes kept;
 * - `staging/<sha256>`: whole, checked parts of a release still arriving, each written beside its name
 *   and renamed into it, so nothing half-written is ever read;
 * - `state.json`: [BundleState], replaced in one rename, which is the switch;
 * - `learned-keys.json`: the signing keys learned through endorsements, and those revoked ([BundleTrust]);
 * - `channel.json`: the last good channel with its signature and when it was heard ([com.orchel.core.channel.ReleaseChannel];
 *   device-composes), replaced in one rename as the state is;
 * - `rollout-seed`: the install's random number, by which it falls in or out of a rollout, sent nowhere;
 * - `reports.json`: what was reported to the Registry today ([com.orchel.core.report.DeviceReports]);
 * - `checked.json`: what the whole check said of each release kept (lazy-release), by its signed
 *   index's hash: passed, so it is not run again at the next start, or refused, so that start steps down.
 *
 * Every byte read back is checked again by its reader (the index's signature, each part's hash), so a
 * tampered file is never an active release. Files a format-1 store left (`active.bundle` and the
 * like) are removed the first time the state is read: a device starts clean from its baseline.
 * [free] says how many bytes the volume has for the store; tests give a figure of their own.
 */
class BundleStore(
    private val directory: PlatformFile,
    private val free: () -> Long? = { directory.freeBytes() },
) {
    private val lock = CoreLock()
    private val json = Json { ignoreUnknownKeys = false; explicitNulls = false; encodeDefaults = true }
    private val parts get() = directory.child("parts")
    private val indexes get() = directory.child("indexes")
    private val staging get() = directory.child("staging")
    private val stateFile get() = directory.child("state.json")

    /** The stored state, or [BundleState.EMPTY] when there is none or it is not this format's. */
    fun state(): BundleState = lock.withLock {
        dropFormatOne()
        val file = stateFile
        if (!file.fileExists()) return@withLock BundleState.EMPTY
        try {
            json.decodeFromString(BundleState.serializer(), file.readFileText()).takeIf { it.format == BundleState.FORMAT } ?: BundleState.EMPTY
        } catch (_: SerializationException) {
            BundleState.EMPTY
        } catch (_: IllegalArgumentException) {
            BundleState.EMPTY
        } catch (_: IOException) {
            BundleState.EMPTY
        }
    }

    /** Replaces the state in one rename: a reader sees the old state or the new one. */
    fun writeState(state: BundleState) = lock.withLock {
        directory.makeDirectories()
        replace(stateFile, json.encodeToString(BundleState.serializer(), state).encodeToByteArray())
    }

    /** The kept index of [version]: its bytes, signature and key id; null when not kept or incomplete. */
    fun index(version: Int): StoredIndex? = lock.withLock {
        val bytes = indexes.child("$version.json")
        val signature = indexes.child("$version.sig")
        val key = indexes.child("$version.key")
        if (!bytes.fileExists() || !signature.fileExists() || !key.fileExists()) return@withLock null
        try {
            StoredIndex(bytes.readFileBytes(), Base64Standard.decode(signature.readFileText().trim()), key.readFileText().trim())
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: IOException) {
            null
        }
    }

    /** Keeps the index of [version], each file written beside its name and renamed into it. */
    fun keepIndex(version: Int, index: StoredIndex) = lock.withLock {
        indexes.makeDirectories()
        try {
            replace(indexes.child("$version.json"), index.bytes)
            replace(indexes.child("$version.sig"), Base64Standard.encode(index.signature).encodeToByteArray())
            replace(indexes.child("$version.key"), index.keyId.encodeToByteArray())
        } catch (_: IOException) {
            throw StorageFull(free())
        }
    }

    fun dropIndex(version: Int) = lock.withLock {
        for (suffix in listOf("json", "sig", "key")) indexes.child("$version.$suffix").deleteFile()
    }

    /** Whether a part named [sha256] is held, kept or staged. */
    fun holds(sha256: String): Boolean = lock.withLock { parts.child(sha256).fileExists() || staging.child(sha256).fileExists() }

    /** A held part's length, kept or staged, from the file system alone (lazy-release); null when not held. */
    fun size(sha256: String): Long? = lock.withLock {
        val file = parts.child(sha256).takeIf { it.fileExists() } ?: staging.child(sha256).takeIf { it.fileExists() } ?: return@withLock null
        file.fileSize()
    }

    /** A held part's bytes, kept or staged, read to at most [most] bytes plus one; null when not held. */
    fun part(sha256: String, most: Long): ByteArray? = lock.withLock {
        val file = parts.child(sha256).takeIf { it.fileExists() } ?: staging.child(sha256).takeIf { it.fileExists() } ?: return@withLock null
        try {
            file.readFileBytes().let { if (it.size > most + 1) it.copyOf((most + 1).toInt()) else it }
        } catch (_: IOException) {
            null
        }
    }

    /** Stages a whole, checked part under its name. */
    fun stage(sha256: String, bytes: ByteArray) = lock.withLock {
        staging.makeDirectories()
        try {
            replace(staging.child(sha256), bytes)
        } catch (_: IOException) {
            throw StorageFull(free())
        }
    }

    /** Gives every staged part in [hashes] its kept name (`parts/`). */
    fun commit(hashes: Set<String>) = lock.withLock {
        parts.makeDirectories()
        for (sha in hashes) {
            val staged = staging.child(sha)
            if (staged.fileExists() && !staged.renameFileTo(parts.child(sha))) throw StorageFull(free())
        }
    }

    /** Removes a part that failed its check when read back, kept or staged. */
    fun discardPart(sha256: String) = lock.withLock {
        parts.child(sha256).deleteFile()
        staging.child(sha256).deleteFile()
    }

    /** Drops every staged part not in [keep]: a release no longer named. */
    fun dropStagedExcept(keep: Set<String>) = lock.withLock {
        for (name in staging.listFileNames()) if (name !in keep) staging.child(name).deleteFile()
    }

    /**
     * Deletes every kept part not in [keepParts], every index not of [keepIndexes], every staged part not
     * in [keepStaged] and, when [keepChecks] is given, every check remembered for another index's hash.
     */
    fun collect(keepParts: Set<String>, keepIndexes: Set<Int>, keepStaged: Set<String>, keepChecks: Set<String>? = null) = lock.withLock {
        for (name in parts.listFileNames()) if (name !in keepParts) parts.child(name).deleteFile()
        for (name in indexes.listFileNames()) {
            val version = name.substringBefore('.').toIntOrNull()
            if (version == null || version !in keepIndexes) indexes.child(name).deleteFile()
        }
        for (name in staging.listFileNames()) if (name !in keepStaged) staging.child(name).deleteFile()
        if (keepChecks != null) {
            val checks = readChecks()
            try {
                if (checks.keys.any { it !in keepChecks }) writeChecks(checks.filterKeys { it in keepChecks })
            } catch (_: IOException) {
                // Left for the next collection.
            }
        }
    }

    private val checksFile get() = directory.child("checked.json")
    private val checksSerializer = MapSerializer(String.serializer(), String.serializer())

    /**
     * What the whole check said of the release whose signed index hashes to [digest] (lazy-release):
     * true when it passed, false when it refused it, null when it has not run to an end.
     */
    fun checked(digest: String): Boolean? = lock.withLock {
        when (readChecks()[digest]) {
            PASSED -> true
            REFUSED -> false
            else -> null
        }
    }

    /** Remembers the whole check's answer for the release whose signed index hashes to [digest], in one rename; a write that fails leaves it to run again. */
    fun keepChecked(digest: String, passed: Boolean) = lock.withLock {
        try {
            directory.makeDirectories()
            writeChecks(readChecks() + (digest to if (passed) PASSED else REFUSED))
        } catch (_: IOException) {
            // The volume is full: the check runs again at the next start.
        }
    }

    private fun readChecks(): Map<String, String> = try {
        checksFile.takeIf { it.fileExists() }?.let { json.decodeFromString(checksSerializer, it.readFileText()) }.orEmpty()
    } catch (_: SerializationException) {
        emptyMap()
    } catch (_: IllegalArgumentException) {
        emptyMap()
    } catch (_: IOException) {
        emptyMap()
    }

    private fun writeChecks(checks: Map<String, String>) = replace(checksFile, json.encodeToString(checksSerializer, checks).encodeToByteArray())

    /** The bytes the volume has for the store, or null when the platform cannot say. */
    fun freeBytes(): Long? = free()

    private val learnedKeys get() = directory.child("learned-keys.json")

    /** The learned signing keys as [BundleTrust] wrote them, or null when none were learned. */
    internal fun learnedKeys(): String? = lock.withLock { learnedKeys.takeIf { it.fileExists() }?.readFileText() }

    /** Replaces the learned signing keys in one rename, so a reader sees the old document or the new one. */
    internal fun keepLearnedKeys(document: String) = lock.withLock {
        directory.makeDirectories()
        replace(learnedKeys, document.encodeToByteArray())
    }

    private val channelFile get() = directory.child("channel.json")

    /** The kept channel as it arrived, its exact bytes, their signature and the key that made it, and when; null when none is kept or it cannot be read. */
    internal fun channel(): HeardChannel? = lock.withLock {
        try {
            val kept = channelFile.takeIf { it.fileExists() }?.let { json.decodeFromString(KeptChannel.serializer(), it.readFileText()) } ?: return@withLock null
            HeardChannel(StoredIndex(Base64Standard.decode(kept.channel), Base64Standard.decode(kept.signature), kept.keyId), kept.heardAt)
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: IOException) {
            null
        }
    }

    /** Replaces the kept channel, bytes, signature and time together, in one rename. */
    internal fun keepChannel(heard: HeardChannel) = lock.withLock {
        directory.makeDirectories()
        val signed = heard.index
        val kept = KeptChannel(Base64Standard.encode(signed.bytes), Base64Standard.encode(signed.signature), signed.keyId, heard.heardAt)
        replace(channelFile, json.encodeToString(KeptChannel.serializer(), kept).encodeToByteArray())
    }

    private val seedFile get() = directory.child("rollout-seed")

    /** The install's random number for rollouts, or null before the first start. */
    internal fun seed(): String? = lock.withLock {
        try {
            seedFile.takeIf { it.fileExists() }?.readFileText()?.takeIf(SEED::matches)
        } catch (_: IOException) {
            null
        }
    }

    /** Keeps the install's random number; one that cannot be written serves this process, and the next start draws another. */
    internal fun keepSeed(seed: String) = lock.withLock {
        try {
            directory.makeDirectories()
            replace(seedFile, seed.encodeToByteArray())
        } catch (_: IOException) {
            // The volume is full.
        }
    }

    private val reportsFile get() = directory.child("reports.json")

    /** What was reported on the last day anything was; null when nothing was, or it cannot be read. */
    internal fun reports(): SentReports? = lock.withLock {
        try {
            reportsFile.takeIf { it.fileExists() }?.let { json.decodeFromString(SentReports.serializer(), it.readFileText()) }
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: IOException) {
            null
        }
    }

    internal fun keepReports(reports: SentReports) = lock.withLock {
        directory.makeDirectories()
        replace(reportsFile, json.encodeToString(SentReports.serializer(), reports).encodeToByteArray())
    }

    /** [bytes] written beside [file] and renamed into it. */
    private fun replace(file: PlatformFile, bytes: ByteArray) {
        val incoming = incomingFor(file)
        incoming.writeFileBytes(bytes)
        if (!incoming.renameFileTo(file)) {
            file.deleteFile()
            if (!incoming.renameFileTo(file)) {
                incoming.deleteFile()
                throw IOException("cannot replace a stored file")
            }
        }
    }

    /** Where [file] is written before it takes its name: one folder of the store, so the rename stays on one volume. */
    private fun incomingFor(file: PlatformFile): PlatformFile =
        directory.child(".incoming").also { it.makeDirectories() }.child(file.toString().substringAfterLast("/") + ".partial")

    /** What a format-1 store kept: removed, so a device on format 2 starts from its baseline. */
    private fun dropFormatOne() {
        for (slot in listOf("active", "previous", "incoming")) {
            for (suffix in listOf("bundle", "sig", "ref")) {
                val file = directory.child("$slot.$suffix")
                if (file.fileExists()) file.deleteFile()
            }
        }
        directory.child("learned-keys.incoming").let { if (it.fileExists()) it.deleteFile() }
    }
}

private const val PASSED = "passed"
private const val REFUSED = "refused"

/** `channel.json`: the channel's exact bytes and their signature, base64, in one file so the two never part, and when it was last heard. */
@Serializable
private class KeptChannel(val channel: String, val signature: String, val keyId: String, val heardAt: Long? = null)

/** The kept channel and when the environment last said it, in milliseconds of the device's wall clock (release-trust). */
internal class HeardChannel(val index: StoredIndex, val heardAt: Long?)

/** A kept signed document, an index or the channel: its exact [bytes], [signature] and the [keyId] that made it. */
class StoredIndex(val bytes: ByteArray, val signature: ByteArray, val keyId: String)

/** The install's random number as it is written. */
private val SEED = Regex("^[0-9a-f]{32}$")
