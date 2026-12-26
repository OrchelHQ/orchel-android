package com.orchel.core.files

import com.orchel.core.platform.CoreLock
import com.orchel.core.platform.IOException
import com.orchel.core.platform.PlatformFile
import com.orchel.core.platform.child
import com.orchel.core.platform.deleteFile
import com.orchel.core.platform.fileExists
import com.orchel.core.platform.makeDirectories
import com.orchel.core.platform.readFileText
import com.orchel.core.platform.renameFileTo
import com.orchel.core.platform.withLock
import com.orchel.core.platform.writeFileText
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * One file being sent for one argument of an action (app-files): the picked file's [id], and the [key]
 * the backend knows it by, so the same press continues it after the app was closed. [began] is in
 * seconds since 1970.
 */
@Serializable
data class KeptUpload(val id: String, val action: String, val argument: String, val key: String, val began: Long) {
    /** The backend drops a file no record took in 24 hours, so an older key has nothing to continue. */
    internal fun live(now: Instant): Boolean = now.epochSeconds - began in 0 until KEPT.inWholeSeconds

    override fun toString(): String = "KeptUpload(action=$action, argument=$argument)"

    private companion object {
        val KEPT = 24.hours
    }
}

/** The uploads under way of one person, [subject]: another's are never read, and sign-out clears them. */
@Serializable
class KeptUploads(val subject: String, val uploads: List<KeptUpload>)

/** Where the uploads under way are kept: app-private storage that no backup carries. */
interface UploadStore {
    /** What is kept, or null when there is nothing or it cannot be read. */
    fun read(): KeptUploads?

    /** Replaces what is kept in one step; null removes it. */
    @Throws(IOException::class)
    fun write(uploads: KeptUploads?)
}

/** The ids of the picked files an unfinished upload still reads, which the phone's own store of them must not evict. */
fun UploadStore.picksInUse(now: Instant = Clock.System.now()): Set<String> =
    read()?.uploads.orEmpty().filter { it.live(now) }.mapTo(mutableSetOf()) { it.id }

/** The record as one small file, `uploads.json` in [directory], replaced in one rename. */
class FileUploadStore(private val directory: PlatformFile) : UploadStore {
    private val lock = CoreLock()
    private val file get() = directory.child("uploads.json")

    override fun read(): KeptUploads? = lock.withLock {
        try {
            file.takeIf { it.fileExists() }?.let { Json.decodeFromString(KeptUploads.serializer(), it.readFileText()) }
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: IOException) {
            null
        }
    }

    override fun write(uploads: KeptUploads?): Unit = lock.withLock {
        if (uploads == null) {
            if (file.fileExists() && !file.deleteFile()) throw IOException("upload store unavailable")
            return
        }
        directory.makeDirectories()
        val incoming = directory.child("uploads.json.incoming")
        incoming.writeFileText(Json.encodeToString(KeptUploads.serializer(), uploads))
        if (!incoming.renameFileTo(file)) {
            incoming.deleteFile()
            throw IOException("upload store unavailable")
        }
    }
}
