package com.orchel.core.transport

import com.orchel.core.update.MinimumVersionSource
import com.orchel.core.account.AccessSource
import com.orchel.core.account.AccountOrigin
import com.orchel.core.account.isLoopback
import com.orchel.core.account.sameAs
import com.orchel.core.diagnostics.AppEvent
import com.orchel.core.diagnostics.DiagnosticsSink
import com.orchel.core.diagnostics.NoopDiagnostics
import com.orchel.core.install.DailyCheckIn
import com.orchel.core.install.InstallStores
import com.orchel.core.platform.PLATFORM_NAME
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
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Buffer

/**
 * Fixed-origin client for the phase-0 fixture service (design D3): the core's one set of request
 * rules ([HttpFixtureTransport], shared with iOS) over OkHttp as the raw HTTP stack. Redirects are
 * never followed, bodies are read up to the budget and rejected as a unit above it, each call has a
 * deadline, and the only hosts it will ever talk to are the configured origins: the fixture service,
 * and the Registry for bundles ([registryUrl]; hot-bundle-delivery). Two things make that observable
 * rather than asserted: [egress] records every attempt (started, failed or blocked), and an
 * application interceptor refuses any destination outside the origins before a connection exists.
 *
 * After a session opens whose contract names an environment, the transport checks the install in
 * with the Registry once a UTC day (device-counts): this month's code and the platform, nothing
 * else, off the caller's thread and never waited for. There is no switch for it; without a Registry
 * origin or an install store nothing is sent.
 *
 * An app with accounts gives [accounts] (backend-sign-in): every session's request then carries the
 * person's fifteen-minute credential instead of a session token, and one the trust zone refuses is
 * sent once more with a renewed credential when it is safe to repeat, which is a load, a read or an
 * action that carries its idempotency key. Such a [Session] holds no token.
 */
class OkHttpFixtureTransport private constructor(
    private val transport: HttpFixtureTransport,
) : SessionProvider by transport,
    CompositionClient by transport,
    BindingResolver by transport,
    FindingReporter by transport,
    BundleClient by transport,
    ActionClient by transport,
    MinimumVersionSource by transport {

    internal constructor(
        baseUrl: String,
        registryUrl: String?,
        json: Json,
        diagnostics: DiagnosticsSink,
        locale: () -> String?,
        checkIn: DailyCheckIn,
        /** Where check-ins run: off the caller's thread, outliving the call that opened the session. */
        checkIns: CoroutineScope,
        accounts: AccessSource? = null,
    ) : this(common(baseUrl.toHttpUrl(), registryUrl?.toHttpUrl(), json, diagnostics, locale, checkIn, checkIns, accounts))

    constructor(
        baseUrl: String,
        registryUrl: String? = null,
        json: Json = Json { ignoreUnknownKeys = false; explicitNulls = false },
        diagnostics: DiagnosticsSink = NoopDiagnostics,
        /** The device's locale as one BCP 47 tag, read at each session open (screen-selectors); null sends none. */
        locale: () -> String? = ::deviceLocale,
        /** Where the credential of every session's request comes from, in an app with accounts. */
        accounts: AccessSource? = null,
    ) : this(
        baseUrl,
        registryUrl,
        json,
        diagnostics,
        locale,
        DailyCheckIn(InstallStores::registered),
        CoroutineScope(SupervisorJob() + Dispatchers.IO),
        accounts,
    )

    /** Attempt-level record of everything this transport tried to reach. */
    val egress: EgressLedger get() = transport.egress

    companion object {
        /** An answer is a few session values and an operation id; over this it is rejected as a unit. */
        const val ACTION_RESPONSE_BYTES = HttpFixtureTransport.ACTION_RESPONSE_BYTES
        /** A keys document is a few keys and endorsements, one per rotation; over this it is rejected as a unit. */
        const val KEYS_BYTES = HttpFixtureTransport.KEYS_BYTES
        const val ENVIRONMENT_HEADER = "Orchel-Environment"
        const val PLATFORM = PLATFORM_NAME

        private fun common(
            origin: HttpUrl,
            registry: HttpUrl?,
            json: Json,
            diagnostics: DiagnosticsSink,
            locale: () -> String?,
            checkIn: DailyCheckIn,
            checkIns: CoroutineScope,
            accounts: AccessSource?,
        ): HttpFixtureTransport {
            // A credential is for the app's own address; on one computer its services may be on several ports.
            val own = accounts?.origin
            require(own == null || own.sameAs(origin) || (own.loopback && AccountOrigin.isLoopback(origin))) { "accounts are at another address" }
            val egress = EgressLedger()
            val exchange = OkHttpExchange(okHttpClient(setOfNotNull(origin, registry), egress, diagnostics))
            return HttpFixtureTransport(origin.origin(), registry?.origin(), exchange, diagnostics, locale, accounts, checkIns, egress, json, checkIn)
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
 * call timeout), the body read up to [HttpCall.readLimit] and no further, a refused destination as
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
                method(call.method, call.body?.toRequestBody(contentType?.toMediaType()))
            }
            .build()
        val okCall = client.newBuilder().callTimeout(call.deadlineMs, TimeUnit.MILLISECONDS).build().newCall(request)
        // The blocking call on an I/O thread; a cancelled caller cancels it, which ends the wait at once.
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { okCall.cancel() }
            BLOCKING.execute { continuation.resume(made(okCall, call.readLimit)) }
        }
    }

    private fun made(okCall: okhttp3.Call, readLimit: Int): HttpOutcome = try {
        okCall.execute().use { response ->
            val source = response.body.source()
            val buffer = Buffer()
            // At most the limit: one over the bound shows an oversized body without buffering it all.
            while (buffer.size < readLimit) {
                if (source.read(buffer, minOf(8_192L, readLimit - buffer.size)) == -1L) break
            }
            val headers = response.headers.names().associate { it.lowercase() to response.headers[it].orEmpty() }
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
        val BLOCKING = Dispatchers.IO.asExecutor()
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
 * no locale and that session-open.schema.json's tag pattern refuses. Null when what is left names
 * no language (`und`) or is outside that pattern, so the advertisement leaves it out.
 */
fun deviceLocale(locale: Locale = Locale.getDefault()): String? =
    locale.stripExtensions().toLanguageTag().takeIf { it != "und" && LANGUAGE_TAG.matches(it) }

/** session-open.schema.json's `ClientAdvertisement.locale` pattern. */
private val LANGUAGE_TAG = Regex("^[a-z]{2,3}(-[A-Za-z0-9]{2,8})*$")
