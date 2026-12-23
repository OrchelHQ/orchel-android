package com.orchel.core.transport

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
)

/** What a platform's HTTP stack made of an [HttpCall]. */
sealed interface HttpOutcome {
    /** The server answered: its status, headers (names lower-cased) and up to [HttpCall.readLimit] bytes of the body. */
    class Answered(val status: Int, val headers: Map<String, String>, val body: ByteArray) : HttpOutcome

    /** Nothing answered: [code] is [FailureCode.NETWORK], [FailureCode.DEADLINE] or [FailureCode.EGRESS_BLOCKED]. */
    data class Failed(val code: FailureCode) : HttpOutcome
}

/**
 * The platform's HTTP stack, kept to moving bytes (OkHttp on the JVM, iOS's `URLSession` through
 * [RecordedExchange]): it never follows a redirect (a 3xx is answered as it is), never reads more of a
 * body than [HttpCall.readLimit], sends no header the call does not name, fails a call past
 * [HttpCall.deadlineMs] as [FailureCode.DEADLINE], and cancels the call when the calling coroutine is
 * cancelled. Everything else (the origins, the requests, the bounds, the codes) is
 * [HttpAppTransport]'s, once for every platform.
 */
fun interface HttpExchange {
    suspend fun exchange(call: HttpCall): HttpOutcome
}
