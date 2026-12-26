package com.orchel.core.transport

import com.orchel.core.account.Person
import com.orchel.core.platform.PlatformFile
import kotlinx.serialization.Serializable

/**
 * The files of the app's own backend (app-files): sent in parts before the action that names them, and
 * read again through the load whose record holds them. As every backend call, each carries the
 * credential of its [Person], renewed once after a 401, and goes to the backend's origin alone. A
 * refusal is [FailureCode.REFUSED] with the runtime's code (`FILE_TOO_LARGE`, `FILE_KIND`, ...).
 */
interface FileClient {
    /** `POST /v1/files`: a new file, or for a key already used the same one with what has arrived. */
    suspend fun beginFile(person: Person, request: FileBeginRequest): Fetched<FileBeginAnswer>

    /**
     * `PUT /v1/files/{file}/parts/{part}`, numbered from 1, with the bytes' SHA-256. Safe to repeat.
     * [onSent] is told how many of [bytes] have gone, on any thread, where the platform can say.
     */
    suspend fun sendPart(person: Person, file: String, part: Int, bytes: ByteArray, onSent: (Long) -> Unit = {}): Fetched<FilePartAnswer>

    /** `DELETE /v1/files/{file}`: drops one of [person]'s own that no record uses. */
    suspend fun dropFile(person: Person, file: String): Fetched<Unit>

    /**
     * `GET /v1/loads/{loadId}/files/{file}`: the bytes, written to [into] as they arrive and at most
     * [most] of them, else [FailureCode.OVERSIZED]. A failure may leave part of a file there, which the
     * caller removes. `FILE_UNKNOWN` is a file this load does not hold, or no longer.
     */
    suspend fun fetchFile(person: Person, loadId: String, file: String, into: PlatformFile, most: Long): Fetched<FetchedFile>
}

/** What a file is sent for and how long it is. [toString] says nothing of it. */
@Serializable
class FileBeginRequest(val action: String, val argument: String, val idempotencyKey: String, val name: String, val bytes: Long) {
    override fun toString(): String = "FileBeginRequest(action=$action)"
}

/** [file]'s id, how it is cut (every part but the last is [partBytes]), and which parts have arrived. */
@Serializable
class FileBeginAnswer(val file: String, val partBytes: Int, val parts: Int, val received: List<Int>, val complete: Boolean) {
    /** Whether it can be the answer to [request]: an id, and the cut the length gives. */
    internal fun answers(request: FileBeginRequest): Boolean =
        HttpAppTransport.FILE_ID.matches(file) && partBytes in 1..HttpAppTransport.FILE_PART_BYTES &&
            parts.toLong() == (request.bytes + partBytes - 1) / partBytes && received.all { it in 1..parts }

    override fun toString(): String = "FileBeginAnswer(complete=$complete)"
}

/** Which parts have arrived, and whether the file is whole. */
@Serializable
class FilePartAnswer(val received: List<Int>, val complete: Boolean)

/** A file read from the backend: its [contentType] as the backend found it, its length, and the [name] it was sent under, null when the answer gave none. */
class FetchedFile(val contentType: String, val bytes: Long, val name: String? = null) {
    override fun toString(): String = "FetchedFile"
}
