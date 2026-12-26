package com.orchel.core.transport

import com.orchel.core.account.AccountOrigin
import com.orchel.core.account.PeopleSource
import com.orchel.core.account.isLoopback
import com.orchel.core.account.sameAs
import com.orchel.core.diagnostics.AppEvent
import com.orchel.core.diagnostics.DiagnosticsSink
import com.orchel.core.diagnostics.NoopDiagnostics
import com.orchel.core.install.DailyCheckIn
import com.orchel.core.install.InstallStores
import java.io.IOException
import java.io.InterruptedIOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Buffer
import okio.BufferedSink

/**
 * The app's one way out (device-composes): the core's one set of request rules ([HttpAppTransport],
 * shared with iOS) over OkHttp as the raw HTTP stack. The only hosts it will ever talk to are the two it
 * is given: the app's own backend ([origin]; null for an app without one) and the Registry its releases
 * come from ([registry]). Two things make that observable rather than asserted: [egress] records every
 * attempt (started, failed or blocked), and an application interceptor refuses any destination outside
 * the two before a connection exists. Redirects are never followed.
 *
 * [environment] is the Registry environment the app follows, one of `development`, `staging` and
 * `production`. After its channel is read the install checks in once a UTC day (device-counts): this
 * month's code and the platform, nothing else, off the caller's thread and never waited for.
 *
 * [people] gives every backend call but the wake its credential (backend-sign-in); the shell is given
 * the same one. Its address must be the backend's.
 */
class OkHttpAppTransport private constructor(
    private val transport: HttpAppTransport,
) : AppBackend by transport, FileClient by transport, BundleClient by transport {

    internal constructor(
        origin: String?,
        registry: String?,
        environment: String,
        people: PeopleSource?,
        diagnostics: DiagnosticsSink,
        checkIn: DailyCheckIn,
        /** Where check-ins run: off the caller's thread, outliving the call that read the channel. */
        checkIns: CoroutineScope,
    ) : this(common(origin?.toHttpUrl(), registry?.toHttpUrl(), environment, people, diagnostics, checkIn, checkIns))

    constructor(
        origin: String?,
        registry: String?,
        environment: String,
        people: PeopleSource? = null,
        diagnostics: DiagnosticsSink = NoopDiagnostics,
    ) : this(
        origin,
        registry,
        environment,
        people,
        diagnostics,
        DailyCheckIn(InstallStores::registered),
        CoroutineScope(SupervisorJob() + Dispatchers.IO),
    )

    /** Attempt-level record of everything this transport tried to reach. */
    val egress: EgressLedger get() = transport.egress

    private companion object {
        fun common(
            origin: HttpUrl?,
            registry: HttpUrl?,
            environment: String,
            people: PeopleSource?,
            diagnostics: DiagnosticsSink,
            checkIn: DailyCheckIn,
            checkIns: CoroutineScope,
        ): HttpAppTransport {
            // A credential is for the app's own address; on one computer its services may be on several ports.
            val own = people?.origin
            require(own == null || (origin != null && (own.sameAs(origin) || (own.loopback && AccountOrigin.isLoopback(origin))))) {
                "the people's sign-in is at another address than the backend"
            }
            val egress = EgressLedger()
            val exchange = OkHttpExchange(okHttpClient(setOfNotNull(origin, registry), egress, diagnostics))
            return HttpAppTransport(origin?.origin(), registry?.origin(), environment, exchange, diagnostics, people, checkIns, egress, checkIn)
        }
    }
}

/**
 * The OkHttp client of a fixed-origin transport: no redirect followed, the [origins] guarded before a
 * connection exists, and every attempt recorded in [egress].
 */
internal fun okHttpClient(origins: Set<HttpUrl>, egress: EgressLedger, diagnostics: DiagnosticsSink): OkHttpClient = OkHttpClient.Builder()
    .followRedirects(false)
    .followSslRedirects(false)
    // Servers close idle keep-alive connections (uvicorn after 5 s). Without this, the next
    // call reuses the dead pooled socket and fails as NETWORK. Retries go to the same origin.
    .retryOnConnectionFailure(true)
    .addInterceptor(OriginGuard(origins, egress, diagnostics))
    .eventListener(egress)
    .build()

/** [this] as the common transport's origin text, `scheme://host:port`, an IPv6 literal in brackets. */
internal fun HttpUrl.origin(): String = "$scheme://${if (':' in host) "[$host]" else host}:$port"

/**
 * OkHttp as the core's raw HTTP stack ([HttpExchange]): the call as built, held to its deadline (the
 * call timeout), the body read up to [HttpCall.readLimit] and no further or saved to its file, a refused destination as
 * `EGRESS_BLOCKED`, a deadline as `DEADLINE` and any other I/O failure as `NETWORK`. Cancelling the
 * calling coroutine cancels the call.
 */
internal class OkHttpExchange(private val client: OkHttpClient) : HttpExchange {
    override suspend fun exchange(call: HttpCall): HttpOutcome {
        val contentType = call.headers.entries.firstOrNull { it.key.equals(CONTENT_TYPE, ignoreCase = true) }?.value
        val request = Request.Builder()
            .url(call.url)
            .apply {
                for ((name, value) in call.headers) if (!name.equals(CONTENT_TYPE, ignoreCase = true)) header(name, value)
                // Bytes, not a string: OkHttp would add a charset to the declared type.
                val body = call.body?.toRequestBody(contentType?.toMediaType())
                method(call.method, call.onSent?.let { told -> body?.let { CountedBody(it, call.body, told) } } ?: body)
            }
            .build()
        val okCall = client.newBuilder().callTimeout(call.deadlineMs, TimeUnit.MILLISECONDS)
            .apply { call.idleMs?.let { readTimeout(it, TimeUnit.MILLISECONDS).writeTimeout(it, TimeUnit.MILLISECONDS) } }
            .build().newCall(request)
        // The blocking call on an I/O thread; a cancelled caller cancels it, which ends the wait at once.
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { okCall.cancel() }
            BLOCKING.execute {
                val outcome = made(okCall, call)
                // Nobody waits for it any more: what was written of it goes.
                if (!continuation.isActive) call.save?.file?.delete()
                continuation.resume(outcome)
            }
        }
    }

    private fun made(okCall: okhttp3.Call, call: HttpCall): HttpOutcome = try {
        okCall.execute().use { response ->
            val source = response.body.source()
            val headers = response.headers.names().associate { it.lowercase() to response.headers[it].orEmpty() }
            call.save?.takeIf { response.code == 200 }?.let { save ->
                save.file.outputStream().use { out ->
                    val chunk = ByteArray(CHUNK_BYTES)
                    var left = save.most + 1
                    while (left > 0) {
                        val read = source.read(chunk, 0, minOf(chunk.size.toLong(), left).toInt())
                        if (read == -1) break
                        out.write(chunk, 0, read)
                        left -= read
                    }
                }
                return@use HttpOutcome.Answered(response.code, headers, ByteArray(0))
            }
            val readLimit = call.readLimit
            val buffer = Buffer()
            // At most the limit: one over the bound shows an oversized body without buffering it all.
            while (buffer.size < readLimit) {
                if (source.read(buffer, minOf(8_192L, readLimit - buffer.size)) == -1L) break
            }
            HttpOutcome.Answered(response.code, headers, buffer.readByteArray())
        }
    } catch (_: EgressBlockedException) {
        HttpOutcome.Failed(FailureCode.EGRESS_BLOCKED)
    } catch (_: InterruptedIOException) {
        HttpOutcome.Failed(FailureCode.DEADLINE)
    } catch (_: IOException) {
        HttpOutcome.Failed(FailureCode.NETWORK)
    }

    private companion object {
        const val CONTENT_TYPE = "Content-Type"
        const val CHUNK_BYTES = 65_536
        val BLOCKING = Dispatchers.IO.asExecutor()
    }

    /** [bytes] in chunks, telling [told] how many have gone; a body OkHttp sends again counts from the start. */
    private class CountedBody(private val inner: RequestBody, private val bytes: ByteArray, private val told: (Long) -> Unit) : RequestBody() {
        override fun contentType() = inner.contentType()
        override fun contentLength() = bytes.size.toLong()

        override fun writeTo(sink: BufferedSink) {
            var at = 0
            while (at < bytes.size) {
                val size = minOf(CHUNK_BYTES, bytes.size - at)
                sink.write(bytes, at, size)
                at += size
                told(at.toLong())
            }
        }
    }
}

/**
 * Refuses any destination outside [origins] before a connection exists: records it in [egress] as
 * `BLOCKED`, emits `EGRESS_BLOCKED` and fails the call. The transport builds every URL from its
 * origins and checks them itself, so this is defence in depth; `OriginGuardTest` drives it at a
 * foreign host directly.
 */
internal class OriginGuard(
    private val origins: Set<HttpUrl>,
    private val egress: EgressLedger,
    private val diagnostics: DiagnosticsSink,
) : Interceptor {
    constructor(origin: HttpUrl, egress: EgressLedger, diagnostics: DiagnosticsSink) : this(setOf(origin), egress, diagnostics)

    override fun intercept(chain: Interceptor.Chain): okhttp3.Response {
        val url = chain.request().url
        if (origins.none { url.host == it.host && url.port == it.port && url.scheme == it.scheme }) {
            egress.record(EgressEvent(EgressEvent.Kind.BLOCKED, url.scheme, url.host, url.port, url.encodedPath))
            diagnostics.emit(AppEvent.EGRESS_BLOCKED)
            throw EgressBlockedException()
        }
        return chain.proceed(chain.request())
    }
}

/**
 * The platform's default locale as a BCP 47 tag (`Locale.getDefault().toLanguageTag()`), without
 * its extensions: Android 14's regional preferences add `-u-` ones (`en-US-u-mu-celsius`) that name
 * no locale and that a rule's pattern refuses. Null when what is left names no language (`und`) or is
 * outside that pattern, and then no rule on a locale holds. It is read on the phone and sent nowhere.
 */
fun deviceLocale(locale: Locale = Locale.getDefault()): String? =
    locale.stripExtensions().toLanguageTag().takeIf { it != "und" && LANGUAGE_TAG.matches(it) }

/** The pattern of a locale in a release's rules. */
private val LANGUAGE_TAG = Regex("^[a-z]{2,3}(-[A-Za-z0-9]{2,8})*$")
