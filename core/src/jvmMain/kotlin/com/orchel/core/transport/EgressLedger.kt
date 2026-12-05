package com.orchel.core.transport

import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.HttpUrl
import okhttp3.Protocol
import okhttp3.Response

/**
 * The JVM's ledger: registered as the OkHttp event listener of a transport, so every call start, DNS
 * lookup, connection attempt and failure is recorded even when nothing is ever sent or received.
 */
actual class EgressLedger actual constructor(capacity: Int) : EventListener() {
    private val events = EgressEvents(capacity)

    actual val snapshot: List<EgressEvent> get() = events.snapshot

    actual fun calls(): List<EgressEvent> = events.calls()

    actual fun authorities(): Set<String> = events.authorities()

    /** Events naming a destination other than [origin]. Empty is the only acceptable answer. */
    fun foreign(origin: HttpUrl): List<EgressEvent> =
        snapshot.filter { it.host != origin.host || it.port != origin.port || (it.scheme != null && it.scheme != origin.scheme) }

    actual fun clear() = events.clear()

    actual fun record(event: EgressEvent) = events.record(event)

    private fun record(kind: EgressEvent.Kind, call: Call, code: String? = null) {
        val url = call.request().url
        record(EgressEvent(kind, url.scheme, url.host, url.port, url.encodedPath, code))
    }

    override fun callStart(call: Call) = record(EgressEvent.Kind.CALL_START, call)

    override fun dnsStart(call: Call, domainName: String) =
        record(EgressEvent(EgressEvent.Kind.DNS, null, domainName, call.request().url.port))

    override fun connectStart(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy) =
        record(EgressEvent(EgressEvent.Kind.CONNECT_START, null, inetSocketAddress.hostString, inetSocketAddress.port))

    override fun connectFailed(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy, protocol: Protocol?, ioe: IOException) =
        record(
            EgressEvent(
                EgressEvent.Kind.CONNECT_FAILED,
                null,
                inetSocketAddress.hostString,
                inetSocketAddress.port,
                code = ioe.javaClass.simpleName,
            ),
        )

    override fun responseHeadersEnd(call: Call, response: Response) =
        record(EgressEvent.Kind.RESPONSE, call, code = response.code.toString())

    override fun callEnd(call: Call) = record(EgressEvent.Kind.CALL_END, call)

    override fun callFailed(call: Call, ioe: IOException) =
        record(EgressEvent.Kind.CALL_FAILED, call, code = ioe.javaClass.simpleName)
}

/** Thrown by the egress guard before any connection to a destination outside the configured origin. */
class EgressBlockedException : IOException("egress blocked")
