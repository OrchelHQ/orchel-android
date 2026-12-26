package com.orchel.core.transport

import com.orchel.core.platform.CoreLock
import com.orchel.core.platform.withLock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/**
 * One observed step of an outgoing HTTP attempt. Only the destination (scheme, host, port, fixed
 * path) and a value-free kind are kept: never headers, bodies, query strings or exception text.
 */
data class EgressEvent(
    val kind: Kind,
    val scheme: String?,
    val host: String,
    val port: Int,
    val path: String? = null,
    /** For failures, the exception class name or failure code; for responses, the status code. */
    val code: String? = null,
) {
    enum class Kind {
        /** A call was started: this is the attempt, whether or not a byte ever leaves. */
        CALL_START,
        DNS,
        CONNECT_START,
        CONNECT_FAILED,
        RESPONSE,
        CALL_END,
        CALL_FAILED,
        /** The egress guard refused a destination outside the configured origin before any connection. */
        BLOCKED,
    }

    val authority: String get() = "$host:$port"

    fun describe(): String = buildString {
        append(kind.name).append(' ').append(authority)
        if (path != null) append(path)
        if (code != null) append(" code=").append(code)
    }
}

/**
 * Attempt-level egress capture (design D9, task 3.4), one per transport: every call start, response,
 * failure and blocked destination, recorded even when nothing is ever sent or received. On the JVM it
 * is also OkHttp's event listener, so DNS lookups and connection attempts are in it too; on iOS the
 * call-level steps are recorded around Swift's stack ([RecordedExchange]). Bounded; the oldest events
 * are dropped past [capacity]. A file's id is never kept: a star stands for it in the path. The privacy
 * canaries read it on both platforms.
 */
expect class EgressLedger(capacity: Int = 1024) {
    val snapshot: List<EgressEvent>

    /** Every attempt, one per call, in order. */
    fun calls(): List<EgressEvent>

    /** Every `host:port` that any event named, whatever the outcome. */
    fun authorities(): Set<String>

    fun clear()

    fun record(event: EgressEvent)
}

/** The ledger's bounded buffer, shared by each platform's [EgressLedger]. */
internal class EgressEvents(private val capacity: Int) {
    private val events = ArrayDeque<EgressEvent>()
    private val lock = CoreLock()

    val snapshot: List<EgressEvent> get() = lock.withLock { events.toList() }

    fun calls(): List<EgressEvent> = snapshot.filter { it.kind == EgressEvent.Kind.CALL_START }

    fun authorities(): Set<String> = snapshot.mapTo(linkedSetOf()) { it.authority }

    fun clear() = lock.withLock { events.clear() }

    fun record(event: EgressEvent) = lock.withLock {
        if (events.size >= capacity) events.removeFirst()
        events.addLast(event.path?.let { event.copy(path = FILE_IDS.replace(it, "$1*")) } ?: event)
    }

    private companion object {
        /** A file's id, and the load it is read under, in a file route's path (app-files): the ledger keeps neither. */
        val FILE_IDS = Regex("(/files/|/loads/)[^/]+")
    }
}

/** The destination of an absolute [url] as the ledger keeps it: scheme, host (IPv6 without brackets), port and path, no query. */
internal fun egressEvent(kind: EgressEvent.Kind, url: String, code: String? = null): EgressEvent {
    val scheme = url.substringBefore("://", "").lowercase()
    val rest = url.substringAfter("://")
    val authority = rest.substringBefore('/').substringBefore('?').substringBefore('#').substringAfterLast('@')
    val path = "/" + rest.substringAfter('/', "").substringBefore('?').substringBefore('#')
    val (host, port) = if (authority.startsWith("[")) {
        authority.substringAfter('[').substringBefore(']') to authority.substringAfter("]:", "").toIntOrNull()
    } else {
        authority.substringBefore(':') to authority.substringAfter(':', "").toIntOrNull()
    }
    val resolvedPort = port ?: if (scheme == "https") 443 else 80
    return EgressEvent(kind, scheme.ifEmpty { null }, host.lowercase(), resolvedPort, path, code)
}

/**
 * [inner] with each call recorded in [egress] as the JVM's listener records an OkHttp call: started,
 * then answered (with its status) and ended, or failed (with its code); and held to the call's deadline,
 * a call past it failing as [FailureCode.DEADLINE]. For a platform whose stack has no listener (iOS).
 */
class RecordedExchange(private val inner: HttpExchange, private val egress: EgressLedger) : HttpExchange {
    override suspend fun exchange(call: HttpCall): HttpOutcome {
        egress.record(egressEvent(EgressEvent.Kind.CALL_START, call.url))
        val outcome = try {
            withTimeoutOrNull(call.deadlineMs) { inner.exchange(call) } ?: HttpOutcome.Failed(FailureCode.DEADLINE)
        } catch (e: CancellationException) {
            egress.record(egressEvent(EgressEvent.Kind.CALL_FAILED, call.url, "CANCELLED"))
            throw e
        }
        when (outcome) {
            is HttpOutcome.Answered -> {
                egress.record(egressEvent(EgressEvent.Kind.RESPONSE, call.url, outcome.status.toString()))
                egress.record(egressEvent(EgressEvent.Kind.CALL_END, call.url))
            }
            is HttpOutcome.Failed -> egress.record(egressEvent(EgressEvent.Kind.CALL_FAILED, call.url, outcome.code.name))
        }
        return outcome
    }
}
