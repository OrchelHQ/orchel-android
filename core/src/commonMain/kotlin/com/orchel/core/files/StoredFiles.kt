package com.orchel.core.files

import com.orchel.core.account.Person
import com.orchel.core.platform.CoreLock
import com.orchel.core.platform.IOException
import com.orchel.core.platform.IoDispatcher
import com.orchel.core.platform.PlatformFile
import com.orchel.core.platform.child
import com.orchel.core.platform.deleteFile
import com.orchel.core.platform.fileExists
import com.orchel.core.platform.fileSize
import com.orchel.core.platform.freeBytes
import com.orchel.core.platform.listFileNames
import com.orchel.core.platform.makeDirectories
import com.orchel.core.platform.readFileText
import com.orchel.core.platform.renameFileTo
import com.orchel.core.platform.withLock
import com.orchel.core.platform.writeFileText
import com.orchel.core.transport.FailureCode
import com.orchel.core.transport.Fetched
import com.orchel.core.transport.FetchedFile
import com.orchel.core.transport.FileClient
import com.orchel.core.transport.HttpAppTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What a record's file field came to ([StoredFiles.open]). */
sealed interface StoredFile {
    /** On the phone at [file] until the cache needs its room: read it now, and ask again another time. [name] is the one it was sent under. */
    class Ready(val file: PlatformFile, val contentType: String, val bytes: Long, val name: String) : StoredFile {
        override fun toString(): String = "Ready"
    }

    /** The load does not hold it, or no longer: asking again for the same value is answered the same, with no request. */
    data object Gone : StoredFile

    /** It could not be had now; [FailureCode.OVERSIZED] is a phone without the room. */
    data class Unavailable(val code: FailureCode) : StoredFile

    /** The value names no stored file: it is text. */
    data object NotAFile : StoredFile
}

/**
 * The files of the app's records (app-files): a field's value `orchel-stored-file://<loadId>/<file id>`
 * is read from the app's backend through that load, into a private cache in [directory], which the app
 * alone reads and no backup carries. A file never changes, so the cache is by its id and a later load of
 * the same record asks for nothing. It holds [maxBytes], the least recently used going first; a file
 * larger than that is kept alone.
 *
 * Several askers of one file share one request, which ends when the last of them stops waiting. The
 * cache is one person's: another's is removed before it is read, and [signedOut] removes it all.
 */
class StoredFiles(
    private val client: FileClient,
    private val directory: PlatformFile,
    /** Where a file is fetched: longer than any one of those who asked. */
    private val scope: CoroutineScope,
    private val maxBytes: Long = MAX_BYTES,
    private val io: CoroutineDispatcher = IoDispatcher,
) {
    @Serializable
    private class Kept(val id: String, val type: String, val bytes: Long, val name: String) {
        fun at(file: PlatformFile) = StoredFile.Ready(file, type, bytes, name)
    }

    /** Least recently used first. */
    @Serializable
    private class Index(val subject: String, val files: List<Kept>)

    private class Fetching(val loadId: String, val answer: Deferred<StoredFile>) {
        var askers = 0
    }

    private val lock = CoreLock()

    /** Null until the disk was read for the person who asks. */
    private var index: Index? = null
    private val fetching = mutableMapOf<String, Fetching>()
    private val gone = linkedSetOf<String>()
    private var generation = 0
    private var parts = 0
    private val indexFile get() = directory.child(INDEX)

    /** The file [value] names, from the cache or the backend. */
    suspend fun open(person: Person, value: String?): StoredFile {
        val named = value?.let(VALUE::matchEntire) ?: return StoredFile.NotAFile
        val (loadId, id) = named.destructured
        val subject = person.subject ?: return StoredFile.Unavailable(FailureCode.SIGN_IN_REQUIRED)
        while (true) {
            var joined: Fetching? = null
            try {
                withContext(io) {
                    lock.withLock {
                        held(subject, id)?.let { return@withLock it }
                        if (value in gone) return@withLock StoredFile.Gone
                        joined = (fetching[id] ?: begin(person, subject, loadId, id)).also { it.askers++ }
                        null
                    }
                }?.let { return it }
                val shared = checkNotNull(joined)
                val answer = try {
                    shared.answer.await()
                } catch (_: CancellationException) {
                    // The one who asked stopped waiting, or the person signed out.
                    currentCoroutineContext().ensureActive()
                    return StoredFile.Unavailable(FailureCode.SIGN_IN_REQUIRED)
                }
                // What another load was refused says nothing of this one.
                if (answer is StoredFile.Ready || shared.loadId == loadId) return answer
            } finally {
                joined?.let { leave(id, it) }
            }
        }
    }

    /** Sign-out: every fetch ends and every file goes. */
    fun signedOut() = lock.withLock { wipe() }

    private fun wipe() {
        generation++
        val ending = fetching.values.toList()
        fetching.clear()
        gone.clear()
        index = null
        for (name in directory.listFileNames()) directory.child(name).deleteFile()
        ending.forEach { it.answer.cancel() }
    }

    private fun leave(id: String, shared: Fetching) = lock.withLock {
        if (--shared.askers > 0 || shared.answer.isCompleted) return@withLock
        if (fetching[id] === shared) fetching -= id
        shared.answer.cancel()
    }

    /** Under [lock]: [id] as the cache holds it, now the most recently used. */
    private fun held(subject: String, id: String): StoredFile.Ready? {
        val files = indexOf(subject).files
        val kept = files.firstOrNull { it.id == id } ?: return null
        val file = directory.child(id)
        if (file.fileSize() != kept.bytes) {
            keep(Index(subject, files - kept))
            return null
        }
        if (files.last() !== kept) keep(Index(subject, files - kept + kept))
        return kept.at(file)
    }

    /** Under [lock]: what the cache holds of [subject]'s; what it holds of anybody else, or cannot account for, is removed. */
    private fun indexOf(subject: String): Index {
        index?.let { if (it.subject == subject) return it }
        val read = if (index != null) null else readIndex()?.takeIf { it.subject == subject }
        if (read == null) wipe()
        val known = read?.files.orEmpty().filter { directory.child(it.id).fileSize() == it.bytes }
        val names = known.mapTo(mutableSetOf(INDEX)) { it.id }
        for (name in directory.listFileNames()) if (name !in names) directory.child(name).deleteFile()
        return Index(subject, known).also { index = it }
    }

    private fun readIndex(): Index? = try {
        indexFile.takeIf { it.fileExists() }?.let { Json.decodeFromString(Index.serializer(), it.readFileText()) }
            ?.takeIf { read -> read.files.all { HttpAppTransport.FILE_ID.matches(it.id) } }
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: IOException) {
        null
    }

    private fun keep(next: Index) {
        index = next
        try {
            val incoming = directory.child("$INDEX.incoming")
            incoming.writeFileText(Json.encodeToString(Index.serializer(), next))
            incoming.renameFileTo(indexFile)
        } catch (_: IOException) {
            // The volume is full: this process goes on, and the next removes what the index does not name.
        }
    }

    /** Under [lock]. */
    private fun begin(person: Person, subject: String, loadId: String, id: String): Fetching {
        val began = generation
        val into = directory.child("$id.${++parts}.part")
        val shared = Fetching(loadId, scope.async(start = CoroutineStart.LAZY) { fetch(person, subject, loadId, id, into, began) })
        fetching[id] = shared
        return shared
    }

    private suspend fun fetch(person: Person, subject: String, loadId: String, id: String, into: PlatformFile, began: Int): StoredFile {
        try {
            val room = withContext(io) {
                directory.makeDirectories()
                directory.freeBytes()
            }
            val answer = client.fetchFile(person, loadId, id, into, room ?: UNKNOWN_ROOM)
            return withContext(io) { lock.withLock { settled(answer, subject, loadId, id, into, began) } }
        } finally {
            withContext(NonCancellable + io) { into.deleteFile() }
        }
    }

    /** Under [lock]: the fetch is over, so the next asker finds the file, or asks again. */
    private fun settled(answer: Fetched<FetchedFile>, subject: String, loadId: String, id: String, into: PlatformFile, began: Int): StoredFile {
        if (began != generation) return StoredFile.Unavailable(FailureCode.SIGN_IN_REQUIRED)
        fetching -= id
        if (answer is Fetched.Failed) {
            if (answer.refusal != HttpAppTransport.FILE_UNKNOWN) return StoredFile.Unavailable(answer.code)
            gone += "$SCHEME://$loadId/$id"
            if (gone.size > GONE) gone -= gone.first()
            return StoredFile.Gone
        }
        val got = (answer as Fetched.Ok).value
        val file = directory.child(id)
        if (!into.renameFileTo(file)) return StoredFile.Unavailable(FailureCode.OVERSIZED)
        val kept = Kept(id, got.contentType, got.bytes, FileNames.of(got.name, got.contentType))
        val files = (indexOf(subject).files.filter { it.id != id } + kept).toMutableList()
        while (files.size > 1 && files.sumOf { it.bytes } > maxBytes) directory.child(files.removeAt(0).id).deleteFile()
        keep(Index(subject, files))
        return kept.at(file)
    }

    companion object {
        /** The scheme of a stored file's value in a record. */
        const val SCHEME = "orchel-stored-file"

        /** What the cache holds before the least recently used go: a target, not a bound on a file. */
        const val MAX_BYTES = 256L * 1024 * 1024
        private const val INDEX = "index.json"

        /** The refusals remembered at once. */
        private const val GONE = 256
        private const val UNKNOWN_ROOM = Long.MAX_VALUE - 1
        private val VALUE = Regex("$SCHEME://(ld_[A-Za-z0-9_-]{16,64})/(fl_[A-Za-z0-9_-]{22})")

        /** The file [value] names, whichever load gives it: what a picture drawn from it is known by. Null for text. */
        fun idOf(value: String?): String? = value?.let(VALUE::matchEntire)?.groupValues?.get(2)

        /** [text] with each stored file in it named by its id alone, so two loads of one record read the same. */
        internal fun withoutLoads(text: String): String = VALUE.replace(text) { "$SCHEME://${it.groupValues[2]}" }

        /** Whether [value] is exactly a stored file's. Text of any other shape is text. */
        fun isStored(value: String?): Boolean = value != null && VALUE.matches(value)
    }
}
