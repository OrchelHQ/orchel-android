package com.orchel.core.files

import com.orchel.core.account.Person
import com.orchel.core.action.ActionQueue
import com.orchel.core.platform.CoreLock
import com.orchel.core.platform.IOException
import com.orchel.core.platform.IoDispatcher
import com.orchel.core.platform.fileSize
import com.orchel.core.platform.withLock
import com.orchel.core.plugin.DeviceFiles
import com.orchel.core.transport.FailureCode
import com.orchel.core.transport.Fetched
import com.orchel.core.transport.FileBeginRequest
import com.orchel.core.transport.FileClient
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive

/** How far the files of one press have got, over all of them, in bytes; [sent] never goes back. */
data class FileProgress(val sent: Long, val total: Long)

/** One press's files on their way ([FileUploads.sendFirst]): what to show of them, and the person's way to stop. */
class FileSending {
    private val _progress = MutableStateFlow<FileProgress?>(null)

    /** Null until the files were found on the phone. */
    val progress: StateFlow<FileProgress?> = _progress.asStateFlow()

    private enum class End { CANCELLED, SIGNED_OUT }

    private val end = CompletableDeferred<End>()

    /** The person gave up: nothing more is sent, what arrived is dropped, and the action does not run. */
    fun cancel() {
        end.complete(End.CANCELLED)
    }

    internal fun signedOut() {
        end.complete(End.SIGNED_OUT)
    }

    internal val ended: Boolean get() = end.isCompleted

    /** Ended by the person who is still here, so what arrived can be dropped as them. */
    internal suspend fun cancelled(): Boolean = end.isCompleted && end.await() == End.CANCELLED

    internal fun total(bytes: Long) {
        _progress.value = FileProgress(0, bytes)
    }

    internal fun sent(bytes: Long) = _progress.update { it?.copy(sent = bytes.coerceIn(it.sent, it.total)) }

    /** What [block] answers, or null when this ended first. The caller's own cancellation goes through. */
    internal suspend fun <T : Any> unlessEnded(block: suspend () -> T): T? = coroutineScope {
        val work = async { block() }
        val watch = launch {
            end.await()
            work.cancel()
        }
        try {
            work.await()
        } catch (cancelled: CancellationException) {
            ensureActive()
            if (!ended) throw cancelled
            null
        } finally {
            watch.cancel()
        }
    }
}

/** Why an action whose files come first was not sent. The names are the backend's codes where it has one. */
enum class FileProblem {
    FILE_TOO_LARGE,
    /** Not a kind the field takes, as the backend read its bytes. */
    FILE_KIND,
    FILE_EMPTY,
    /** Over what one person may send in a day. */
    FILES_DAILY,
    /** The app takes no new file for now. */
    FILES_FULL,
    /** The phone no longer has the picked file. */
    FILE_MISSING,
    /** Nothing answered, after every retry. The same press for the same file goes on where this one stopped. */
    CONNECTION_LOST,
    /** The person cancelled, or signed out. */
    CANCELLED,
    SIGN_IN_REQUIRED,
    /** Any other refusal: the app and its backend do not agree, and asking again is refused the same way. */
    FILE_REFUSED,
}

/** What became of an action's files. */
sealed interface FilesFirst {
    /** Every file is with the backend: the action goes with [arguments], each handle replaced by its file's id. */
    class Ready(val arguments: Map<String, JsonPrimitive>) : FilesFirst {
        override fun toString(): String = "Ready"
    }

    /** The action is not sent; [argument] is the one whose file stopped it, null when none did. */
    data class NotSent(val problem: FileProblem, val argument: String? = null) : FilesFirst
}

/**
 * The phone's sending of files (app-files): an action whose arguments are picked files has them sent to
 * the app's backend first, in parts, and then carries their ids ([sendFirst]).
 *
 * Each file has a key the phone made, kept in [store] from before the first request until the action was
 * taken ([answered]). The backend knows the file by it, so the same press for the same file, after a lost
 * connection, another session or a restart of the app, sends only the parts it does not have. A key the
 * backend no longer knows is replaced once by a new one. Presses are sent one at a time, holding one
 * part in memory. A lost connection and a backend that fails are tried again after each of [RETRIES],
 * counted for each request.
 *
 * What is kept is one person's: another's is never read, and [signedOut] clears it. Nothing here is logged.
 */
class FileUploads(
    private val client: FileClient,
    private val picked: PickedFiles,
    private val store: UploadStore,
    /** Where a cancelled file is dropped, outliving the press that sent it. */
    private val scope: CoroutineScope,
    private val clock: Clock = Clock.System,
    private val wait: suspend (Duration) -> Unit = { delay(it) },
    private val mintKey: () -> String = ActionQueue::idempotencyKey,
    private val io: CoroutineDispatcher = IoDispatcher,
) {
    private val lock = CoreLock()
    private val turn = Mutex()
    private val running = mutableSetOf<FileSending>()

    /** Bumped by [signedOut]: a press of an older one keeps nothing more. */
    private var generation = 0

    /** One argument's file, found on the phone. [file] is its id once the backend gave one. */
    private class Sent(val argument: String, val id: String, val pick: PickedFile, val bytes: Long) {
        var file: String? = null
    }

    /**
     * The rule of an action with files: the arguments named in [fileArguments], as [action]'s declaration
     * marks them, are picked files' handles, each sent and replaced by the id the backend gave it. Any
     * other argument goes as it is, whatever it says. Unless every file arrived the action is not to be
     * sent. When the action was taken, tell [answered] with the same [arguments].
     *
     * Cancelling the caller only stops, as the app closing does, and the next press goes on;
     * [FileSending.cancel] is the person giving up.
     */
    suspend fun sendFirst(
        person: Person,
        action: String,
        arguments: Map<String, JsonPrimitive>,
        fileArguments: Set<String>,
        sending: FileSending = FileSending(),
    ): FilesFirst {
        val handles = arguments.filterKeys { it in fileArguments }
        if (handles.isEmpty()) return FilesFirst.Ready(arguments)
        val subject = person.subject ?: return FilesFirst.NotSent(FileProblem.SIGN_IN_REQUIRED)
        val began = lock.withLock {
            running += sending
            generation
        }
        val sent = mutableListOf<Sent>()
        try {
            val answer = sending.unlessEnded {
                // Before its turn, so what is shown of several presses counts the ones that wait.
                handles.values.mapNotNull { find(it) }.takeIf { it.size == handles.size }?.let { found -> sending.total(found.sumOf { it.second }) }
                turn.withLock { sendAll(Press(person, subject, action, began), handles, sent, sending) }
            }
            if (answer is FilesFirst.NotSent) return answer
            if (answer == null || sending.ended) {
                if (sending.cancelled()) drop(person, began, action, handles, sent)
                return FilesFirst.NotSent(FileProblem.CANCELLED)
            }
            return FilesFirst.Ready(arguments + sent.associate { it.argument to JsonPrimitive(it.file) })
        } finally {
            lock.withLock { running -= sending }
        }
    }

    /** The backend took [action] with the files of [arguments], as [sendFirst] was given them: their keys are forgotten. */
    fun answered(action: String, arguments: Map<String, JsonPrimitive>) = lock.withLock { forget(action, arguments) }

    /** Sign-out: every press on its way ends, and what is kept goes, the files picked with it. */
    fun signedOut() {
        val ending = lock.withLock {
            generation++
            write(null)
            running.toList()
        }
        ending.forEach { it.signedOut() }
        picked.signedOut()
    }

    private class Press(val person: Person, val subject: String, val action: String, val generation: Int)

    private fun idOf(value: JsonPrimitive): String? = DeviceFiles.idOf(value.content.takeIf { value.isString })

    /** The picked file [value] is the handle of, with its length; null when it is not on the phone. */
    private suspend fun find(value: JsonPrimitive): Pair<PickedFile, Long>? = idOf(value)?.let { id ->
        withContext(io) { picked.find(id)?.let { found -> found.file.fileSize()?.let { size -> found to size } } }
    }

    private suspend fun sendAll(press: Press, handles: Map<String, JsonPrimitive>, sent: MutableList<Sent>, sending: FileSending): FilesFirst {
        for ((argument, value) in handles) {
            val id = idOf(value)
            val pick = find(value)
            if (id == null || pick == null) return FilesFirst.NotSent(FileProblem.FILE_MISSING, argument)
            if (pick.second == 0L) return FilesFirst.NotSent(FileProblem.FILE_EMPTY, argument)
            sent += Sent(argument, id, pick.first, pick.second)
        }
        sending.total(sent.sumOf { it.bytes })
        var before = 0L
        for (one in sent) {
            val start = before
            send(press, one) { sending.sent(start + it) }?.let { problem ->
                // Only a file that may still arrive is worth its key.
                if (problem != FileProblem.CONNECTION_LOST && problem != FileProblem.SIGN_IN_REQUIRED) {
                    lock.withLock { if (press.generation == generation) forget(press.action, handles.filterKeys { it == one.argument }) }
                }
                return FilesFirst.NotSent(problem, one.argument)
            }
            before += one.bytes
            sending.sent(before)
        }
        return FilesFirst.Ready(emptyMap())
    }

    /** Sends [one] whole; null when it is, else why not. A key whose file the backend dropped is replaced, once. */
    private suspend fun send(press: Press, one: Sent, progress: (Long) -> Unit): FileProblem? {
        val key = withContext(io) { key(press, one, afresh = false) }
        val refused = attempt(press, one, key, progress) ?: return null
        if (refused.refusal != FILE_UNKNOWN) return problemOf(refused)
        val fresh = withContext(io) { key(press, one, afresh = true) }
        return attempt(press, one, fresh, progress)?.let(::problemOf)
    }

    private suspend fun attempt(press: Press, one: Sent, key: String, progress: (Long) -> Unit): Fetched.Failed? {
        val request = FileBeginRequest(press.action, one.argument, key, one.pick.name, one.bytes)
        val begun = when (val answer = retried { client.beginFile(press.person, request) }) {
            is Fetched.Failed -> return answer
            is Fetched.Ok -> answer.value
        }
        one.file = begun.file
        if (begun.complete) return null
        fun size(part: Int) = minOf(begun.partBytes.toLong(), one.bytes - (part - 1L) * begun.partBytes)
        // What each answer says has arrived, which may be less than before when the backend's store lost it.
        var received = begun.received.toSet()
        repeat(ROUNDS) {
            // Every part there and the file not whole: the last one again completes it.
            for (part in (1..begun.parts).filter { it !in received }.ifEmpty { listOf(begun.parts) }) {
                val before = received.filter { it != part }.sumOf(::size)
                progress(before)
                val bytes = withContext(io) { one.pick.file.readRange((part - 1L) * begun.partBytes, size(part).toInt()) }
                    ?: return Fetched.Failed(FailureCode.REFUSED, refusal = FileProblem.FILE_MISSING.name)
                val answer = when (val sent = retried { client.sendPart(press.person, begun.file, part, bytes) { progress(before + it) } }) {
                    is Fetched.Failed -> return sent
                    is Fetched.Ok -> sent.value
                }
                if (answer.complete) return null
                received = answer.received.filterTo(mutableSetOf()) { it in 1..begun.parts }
            }
        }
        // A backend that keeps losing what arrived: the key is kept, and the next press goes on.
        return Fetched.Failed(FailureCode.SERVER_ERROR)
    }

    private suspend fun <T> retried(ask: suspend () -> Fetched<T>): Fetched<T> {
        for (pause in RETRIES) {
            val answer = ask()
            if (answer !is Fetched.Failed || (answer.code !in LOST && answer.refusal != FILE_PART)) return answer
            wait(pause)
        }
        return ask()
    }

    private fun problemOf(failed: Fetched.Failed): FileProblem = when (failed.code) {
        in LOST -> FileProblem.CONNECTION_LOST
        FailureCode.UNAUTHORIZED, FailureCode.SIGN_IN_REQUIRED -> FileProblem.SIGN_IN_REQUIRED
        else -> FileProblem.entries.firstOrNull { it.name == failed.refusal && it in NAMED } ?: FileProblem.FILE_REFUSED
    }

    /** The key of [one] for this press: the one kept, unless [afresh], else a new one, kept before it is used. */
    private fun key(press: Press, one: Sent, afresh: Boolean): String = lock.withLock {
        val others = uploads(press.subject).toMutableList()
        val kept = others.firstOrNull { it.id == one.id && it.action == press.action && it.argument == one.argument }
        if (kept != null && !afresh) return kept.key
        if (kept != null) others -= kept
        val made = KeptUpload(one.id, press.action, one.argument, mintKey(), clock.now().epochSeconds)
        if (press.generation == generation) write(KeptUploads(press.subject, others + made))
        made.key
    }

    private fun uploads(subject: String): List<KeptUpload> {
        val now = clock.now()
        return store.read()?.takeIf { it.subject == subject }?.uploads.orEmpty().filter { it.live(now) }
    }

    /** Under [lock]. */
    private fun forget(action: String, arguments: Map<String, JsonPrimitive>) {
        val kept = store.read() ?: return
        val left = kept.uploads.filterNot { it.action == action && arguments[it.argument]?.content == DeviceFiles.handle(it.id) }
        if (left.size != kept.uploads.size) write(KeptUploads(kept.subject, left).takeIf { left.isNotEmpty() })
    }

    private fun write(uploads: KeptUploads?) {
        try {
            store.write(uploads)
        } catch (_: IOException) {
            // Not kept: this press goes on, and another after a restart sends the file again.
        }
    }

    /** The person gave up: what arrived is dropped, beside whatever comes next. One not begun yet the backend sweeps itself. */
    private fun drop(person: Person, began: Int, action: String, handles: Map<String, JsonPrimitive>, sent: List<Sent>) {
        lock.withLock { if (began == generation) forget(action, handles) }
        for (file in sent.mapNotNull { it.file }) scope.launch { retried { client.dropFile(person, file) } }
    }

    companion object {
        /** The waits between the attempts of one request. */
        val RETRIES: List<Duration> = listOf(1.seconds, 2.seconds, 4.seconds, 8.seconds)

        private const val FILE_UNKNOWN = "FILE_UNKNOWN"

        /** The bytes arrived otherwise than they were sent, and nothing of them was kept. */
        private const val FILE_PART = "FILE_PART"
        private const val ROUNDS = 3
        private val LOST = setOf(FailureCode.NETWORK, FailureCode.DEADLINE, FailureCode.SERVER_ERROR)
        private val NAMED = setOf(
            FileProblem.FILE_TOO_LARGE, FileProblem.FILE_KIND, FileProblem.FILE_EMPTY, FileProblem.FILES_DAILY,
            FileProblem.FILES_FULL, FileProblem.FILE_MISSING,
        )
    }
}
