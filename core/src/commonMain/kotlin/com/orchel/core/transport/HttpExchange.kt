package com.orchel.core.transport

import com.orchel.core.platform.PlatformFile

/** One HTTP call as the core built it, for a platform's HTTP stack ([HttpExchange]) to make. */
class HttpCall(
    val method: String,
    /** Absolute, built from a configured origin only. */
    val url: String,
    val headers: Map<String, String>,
    /** Null for a GET. */
    val body: ByteArray?,
    /** The call's deadline, which the stack holds it to. */
    val deadlineMs: Long,
    /** Read at most this many bytes of the body: one over the bound, so the core sees an oversized body without the stack buffering it all. */
    val readLimit: Int,
    /** With nothing sent or received for this long the call fails as [FailureCode.DEADLINE]; null leaves the stack's own. */
    val idleMs: Long? = null,
    /** Where a 200's body goes instead of [HttpOutcome.Answered.body]; null for memory. */
    val save: HttpSave? = null,
    /**
     * Told how many bytes of [body] have gone so far, on any thread. A stack that cannot say never calls
     * it, and one that sends the body again starts from the beginning.
     */
    val onSent: ((Long) -> Unit)? = null,
) {
    /** This call with one header more. */
    internal fun with(header: Pair<String, String>) = HttpCall(method, url, headers + header, body, deadlineMs, readLimit, idleMs, save, onSent)
}

/**
 * A 200's body written to [file] as it arrives, never whole in memory (app-files): created or replaced,
 * and written to no more than [most] bytes and one, so the core sees an oversized body by the file's
 * length. Any other status is answered in memory. A stack leaves no file behind for a cancelled call.
 */
class HttpSave(val file: PlatformFile, val most: Long)

/** What a platform's HTTP stack made of an [HttpCall]. */
sealed interface HttpOutcome {
    /** The server answered: its status, headers (names lower-cased) and up to [HttpCall.readLimit] bytes of the body, none when it was saved. */
    class Answered(val status: Int, val headers: Map<String, String>, val body: ByteArray) : HttpOutcome

    /** Nothing answered: [code] is [FailureCode.NETWORK], [FailureCode.DEADLINE] or [FailureCode.EGRESS_BLOCKED]. */
    data class Failed(val code: FailureCode) : HttpOutcome
}

/**
 * The platform's HTTP stack, kept to moving bytes (OkHttp on the JVM, iOS's `URLSession` through
 * [RecordedExchange]): it never follows a redirect (a 3xx is answered as it is), never reads more of a
 * body than [HttpCall.readLimit], sends no header the call does not name, fails a call past
 * [HttpCall.deadlineMs] as [FailureCode.DEADLINE], writes the body to [HttpCall.save] when it names a file, and cancels the call when the calling coroutine is
 * cancelled. Everything else (the origins, the requests, the bounds, the codes) is
 * [HttpAppTransport]'s, once for every platform.
 */
fun interface HttpExchange {
    suspend fun exchange(call: HttpCall): HttpOutcome
}
