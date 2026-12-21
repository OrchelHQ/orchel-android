package com.orchel.core.transport

import com.orchel.core.account.Access
import com.orchel.core.account.AccessSource
import com.orchel.core.account.Credential
import com.orchel.core.action.ActionQueue
import com.orchel.core.bundle.BundleTrust
import com.orchel.core.bundle.SigningKeys
import com.orchel.core.diagnostics.AppEvent
import com.orchel.core.diagnostics.DiagnosticsSink
import com.orchel.core.diagnostics.NoopDiagnostics
import com.orchel.core.install.DailyCheckIn
import com.orchel.core.install.InstallCode
import com.orchel.core.install.InstallStores
import com.orchel.core.platform.PLATFORM_NAME
import com.orchel.core.profile.BaseProfile
import com.orchel.core.protocol.ActionAnswer
import com.orchel.core.protocol.ActionConfirmRequest
import com.orchel.core.protocol.ActionInvokeRequest
import com.orchel.core.protocol.ActionPrepareAnswer
import com.orchel.core.protocol.ActionPrepareRequest
import com.orchel.core.protocol.ActionUndoRequest
import com.orchel.core.protocol.BindingResolveRequest
import com.orchel.core.protocol.BindingResolveResponse
import com.orchel.core.protocol.BundleRef
import com.orchel.core.protocol.CompositionEnvelope
import com.orchel.core.protocol.CompositionRequest
import com.orchel.core.protocol.DeviceFindingReport
import com.orchel.core.protocol.FixtureSessionRequest
import com.orchel.core.protocol.FixtureSessionResponse
import com.orchel.core.protocol.NavigationHandle
import com.orchel.core.protocol.SessionContract
import com.orchel.core.protocol.SessionState
import com.orchel.core.update.MinimumAppVersion
import com.orchel.core.update.MinimumVersionSource
import kotlin.io.encoding.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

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
 * [HttpFixtureTransport]'s, once for every platform.
 */
fun interface HttpExchange {
    suspend fun exchange(call: HttpCall): HttpOutcome
}

/**
 * Fixed-origin client for the fixture service, over a platform's [HttpExchange]: the one set of request
 * rules for every platform (the JVM's `OkHttpFixtureTransport` is this over OkHttp; design D3).
 * Redirects are refused, bodies are read up to the budget and rejected as a unit above it, each call
 * has a deadline, and the only hosts it builds a URL for are the configured origins: the fixture
 * service, and the Registry for bundles ([registry]; hot-bundle-delivery). A URL outside them is
 * refused before the stack sees it, recorded in [egress] as `BLOCKED`.
 *
 * After a session opens whose contract names an environment, the install checks in with the Registry
 * once a UTC day when [checkIns] is given (device-counts). An app with accounts gives [accounts]
 * (backend-sign-in): every session's request carries the person's credential instead of a session
 * token, renewed once after a 401 when the call is safe to repeat. Such a [Session] holds no token.
 */
class HttpFixtureTransport internal constructor(
    origin: String,
    registry: String?,
    private val exchange: HttpExchange,
    private val diagnostics: DiagnosticsSink,
    private val locale: () -> String?,
    private val accounts: AccessSource?,
    private val checkIns: CoroutineScope?,
    /** Attempt-level record of everything this transport tried to reach, and what it refused. */
    val egress: EgressLedger,
    private val json: Json,
    private val checkIn: DailyCheckIn,
) : SessionProvider, CompositionClient, BindingResolver, FindingReporter, BundleClient, ActionClient, MinimumVersionSource {

    constructor(
        /** The fixture service's origin, `scheme://host[:port]` (a path after it is ignored). */
        origin: String,
        /** The Registry's origin; without one no bundle, key or check-in is fetched. */
        registry: String? = null,
        exchange: HttpExchange,
        diagnostics: DiagnosticsSink = NoopDiagnostics,
        /** The device's locale as one BCP 47 tag, read at each session open (screen-selectors); null sends none. */
        locale: () -> String? = { null },
        accounts: AccessSource? = null,
        /** Where check-ins run, off the session's call and outliving it; null sends none. */
        checkIns: CoroutineScope? = null,
        /** Where blocked destinations are recorded; the platform's stack records its own steps in it too. */
        egress: EgressLedger = EgressLedger(),
    ) : this(
        origin, registry, exchange, diagnostics, locale, accounts, checkIns, egress,
        Json { ignoreUnknownKeys = false; explicitNulls = false },
        DailyCheckIn(InstallStores::registered),
    )

    private val origin: String = originOf(origin)
    private val registry: String? = registry?.let(::originOf)

    private val _session = MutableStateFlow<Session?>(null)
    override val session: StateFlow<Session?> = _session.asStateFlow()

    override suspend fun signIn(subject: String, bundle: BundleRef?, theme: String): Fetched<Session> {
        val fetched = post(
            "/fixture/session", FixtureSessionRequest(subject, BaseProfile.advertisement(bundle, theme, locale())),
            FixtureSessionRequest.serializer(), FixtureSessionResponse.serializer(),
            session = null, requestId = null, deadlineMs = BaseProfile.Budgets.BINDING_DEADLINE_MS, maxBytes = 4_096,
            subject = subject.takeIf { accounts != null },
        )
        // The credential's own person, or nobody.
        if (accounts != null && fetched is Fetched.Ok && fetched.value.subject != subject) return Fetched.Failed(FailureCode.MALFORMED, 200)
        return when (fetched) {
            is Fetched.Ok -> Session(
                token = if (accounts == null) fetched.value.session else "",
                subject = fetched.value.subject,
                expiresInSeconds = fetched.value.expiresInSeconds,
                ref = fetched.value.sessionRef,
                contract = fetched.value.contract,
            )
                .also { _session.value = it }
                .also { checkInAfter(it.contract) }
                .let { Fetched.Ok(it, fetched.bytes) }
            is Fetched.Failed -> fetched
        }
    }

    /** Starts the day's check-in for a session just opened under [contract] and returns at once. */
    private fun checkInAfter(contract: SessionContract) {
        val base = registry ?: return
        val scope = checkIns ?: return
        val environment = contract.knownEnvironment ?: return
        scope.launch { checkIn.run(environment) { code -> sendCheckIn(base, environment, code) } }
    }

    /** `POST /v1/environments/{environment}/active` with exactly `format`, `code` and `platform`, and no header of the SDK's own. */
    private suspend fun sendCheckIn(base: String, environment: String, code: InstallCode): Boolean {
        val body = buildJsonObject {
            put("format", 1)
            put("code", code.hex)
            put("platform", PLATFORM_NAME)
        }.toString().encodeToByteArray()
        val call = HttpCall("POST", "$base/v1/environments/$environment/active", mapOf(CONTENT_TYPE to "application/json"), body, CHECK_IN_DEADLINE_MS, REFUSAL_BYTES + 1)
        return when (val sent = execute(call, 0)) {
            is Fetched.Ok -> true
            is Fetched.Failed -> {
                diagnostics.emit(AppEvent.CHECK_IN_FAILED, code = sent.code.name)
                false
            }
        }
    }

    override suspend fun report(session: Session, loadId: String, code: String): Fetched<Unit> =
        postNothing("/fixture/findings", DeviceFindingReport(loadId = loadId, code = code), session)

    override suspend fun reportBundle(session: Session, bundle: BundleRef, code: String): Fetched<Unit> =
        postNothing("/fixture/findings", DeviceFindingReport(code = code, bundle = bundle), session)

    override suspend fun reportScreen(session: Session, bundle: BundleRef, screen: String, components: List<String>): Fetched<Unit> =
        postNothing("/fixture/findings", DeviceFindingReport(code = com.orchel.core.bundle.ReleaseFit.SCREEN_UPDATE_REQUIRED, bundle = bundle, screen = screen, components = components.sorted()), session)

    /**
     * The signed index the Registry serves for [ref] (bundle-parts-device): its exact bytes, their
     * signature (`X-Orchel-Signature`, base64 DER) and the id of the key that made it
     * (`X-Orchel-Key-Id`; the development key's when absent). Nothing is parsed here; the manager
     * checks the signature over these bytes first.
     */
    override suspend fun fetchIndex(ref: BundleRef): Fetched<SignedIndex> {
        val base = registry ?: return Fetched.Failed(FailureCode.EGRESS_BLOCKED)
        if (!PROFILE.matches(ref.profile)) return Fetched.Failed(FailureCode.MALFORMED)
        val call = get("$base/v1/bundles/${ref.profile}/${ref.version}", environmentHeaders(), BaseProfile.Budgets.BUNDLE_DEADLINE_MS, BaseProfile.Budgets.BUNDLE_BYTES)
        return when (val raw = execute(call, BaseProfile.Budgets.BUNDLE_BYTES)) {
            is Fetched.Failed -> raw
            is Fetched.Ok -> {
                val encoded = raw.value.headers["x-orchel-signature"] ?: return Fetched.Failed(FailureCode.MALFORMED, 200)
                val signature = try {
                    Base64.decode(encoded)
                } catch (_: IllegalArgumentException) {
                    return Fetched.Failed(FailureCode.MALFORMED, 200)
                }
                val keyId = raw.value.headers["x-orchel-key-id"] ?: BaseProfile.Signing.KEY_ID
                if (!BundleTrust.isKeyId(keyId)) return Fetched.Failed(FailureCode.MALFORMED, 200)
                Fetched.Ok(SignedIndex(ref, raw.value.body, signature, keyId), raw.bytes)
            }
        }
    }

    /** A part's bytes, read to the [bytes] its index states (immutable; named by its hash). */
    override suspend fun fetchPart(profile: String, sha256: String, bytes: Int): Fetched<ByteArray> {
        val base = registry ?: return Fetched.Failed(FailureCode.EGRESS_BLOCKED)
        if (!PROFILE.matches(profile) || !SHA256.matches(sha256) || bytes !in 1..BaseProfile.Budgets.BUNDLE_BYTES) return Fetched.Failed(FailureCode.MALFORMED)
        val call = get("$base/v1/bundles/$profile/parts/$sha256", environmentHeaders(), BaseProfile.Budgets.BUNDLE_DEADLINE_MS, bytes)
        return when (val raw = execute(call, bytes)) {
            is Fetched.Failed -> raw
            is Fetched.Ok -> Fetched.Ok(raw.value.body, raw.bytes)
        }
    }

    /** The serving app counts a bundle fetch under the session's environment (device-counts). */
    private fun environmentHeaders(): Map<String, String> =
        _session.value?.contract?.knownEnvironment?.let { mapOf(ENVIRONMENT_HEADER to it) }.orEmpty()

    /** The Registry's keys document (`GET /v1/keys`), public data: no session is sent. */
    override suspend fun fetchKeys(): Fetched<SigningKeys> {
        val base = registry ?: return Fetched.Failed(FailureCode.EGRESS_BLOCKED)
        return when (val raw = execute(get("$base/v1/keys", emptyMap(), BaseProfile.Budgets.BUNDLE_DEADLINE_MS, KEYS_BYTES), KEYS_BYTES)) {
            is Fetched.Failed -> raw
            is Fetched.Ok -> SigningKeys.parse(raw.value.body.decodeToString())?.let { Fetched.Ok(it, raw.bytes) }
                ?: Fetched.Failed(FailureCode.MALFORMED, raw.value.status)
        }
    }

    /**
     * The environment's minimum app version (store-release), from its serving document: public data,
     * no session is sent. Null when there is none or it couldn't be read, so a Registry that is down
     * never locks anyone out.
     */
    override suspend fun minimumAppVersion(profile: String, environment: String, platform: String): Long? {
        val base = registry ?: return null
        if (environment !in SessionContract.ENVIRONMENTS || !PROFILE.matches(profile)) return null
        val call = get("$base/v1/environments/$environment/bundles/$profile/serving", emptyMap(), BaseProfile.Budgets.BUNDLE_DEADLINE_MS, SERVING_BYTES)
        return when (val raw = execute(call, SERVING_BYTES)) {
            is Fetched.Failed -> null
            is Fetched.Ok -> MinimumAppVersion.parse(raw.value.body, platform)
        }
    }

    override fun restore(session: Session) {
        _session.value = session
    }

    override fun signOut() {
        _session.value = null
    }

    /** Every surface is one composition request; the schema's `surface` names it and a handle addresses it. */
    override suspend fun fetchSurface(session: Session, surface: String, handle: NavigationHandle?, scenario: String?, requestId: String): Fetched<CompositionEnvelope> =
        post(
            "/fixture/surface", CompositionRequest(scenario = scenario, surface = surface, handle = handle),
            CompositionRequest.serializer(), CompositionEnvelope.serializer(),
            session, requestId, BaseProfile.Budgets.COMPOSITION_DEADLINE_MS, BaseProfile.Budgets.SURFACE_RESPONSE_BYTES,
        )

    override suspend fun sessionState(session: Session): Fetched<SessionState> {
        val call = get("$origin/fixture/session-state", emptyMap(), BaseProfile.Budgets.ACTION_DEADLINE_MS, ACTION_RESPONSE_BYTES)
        return decoded(authorized(call, session, session.subject) { execute(it, ACTION_RESPONSE_BYTES) }, SessionState.serializer())
    }

    override suspend fun invoke(session: Session, request: ActionInvokeRequest): Fetched<ActionAnswer> =
        action("/fixture/actions:invoke", request, ActionInvokeRequest.serializer(), ActionAnswer.serializer(), session)

    override suspend fun prepare(session: Session, request: ActionPrepareRequest): Fetched<ActionPrepareAnswer> =
        action("/fixture/actions:prepare", request, ActionPrepareRequest.serializer(), ActionPrepareAnswer.serializer(), session)

    override suspend fun confirm(session: Session, request: ActionConfirmRequest): Fetched<ActionAnswer> =
        action("/fixture/actions:confirm", request, ActionConfirmRequest.serializer(), ActionAnswer.serializer(), session)

    override suspend fun undo(session: Session, request: ActionUndoRequest): Fetched<ActionAnswer> =
        action("/fixture/actions:undo", request, ActionUndoRequest.serializer(), ActionAnswer.serializer(), session)

    override suspend fun resolve(session: Session, request: BindingResolveRequest): Fetched<BindingResolveResponse> =
        post(
            "/fixture/bindings:resolve", request, BindingResolveRequest.serializer(), BindingResolveResponse.serializer(),
            session, null, BaseProfile.Budgets.BINDING_DEADLINE_MS, BaseProfile.Budgets.PRIVATE_RESPONSE_BYTES,
        )

    private suspend fun <Req, Res> action(path: String, body: Req, req: KSerializer<Req>, res: KSerializer<Res>, session: Session): Fetched<Res> =
        post(path, body, req, res, session, null, BaseProfile.Budgets.ACTION_DEADLINE_MS, ACTION_RESPONSE_BYTES, refusals = true)

    private suspend fun <Req, Res> post(
        path: String,
        body: Req,
        req: KSerializer<Req>,
        res: KSerializer<Res>,
        session: Session?,
        requestId: String?,
        deadlineMs: Long,
        maxBytes: Int,
        refusals: Boolean = false,
        /** Who the request is for: the session's person, and for an app with accounts whoever opens one. */
        subject: String? = session?.subject,
    ): Fetched<Res> {
        val call = postCall(path, json.encodeToString(req, body).encodeToByteArray(), requestId, deadlineMs, maxBytes)
        return decoded(authorized(call, session, subject) { execute(it, maxBytes, refusals) }, res)
    }

    /** A call that returns nothing (204): success is the status, and no body is read. Never repeated, as a finding is not a read. */
    private suspend fun postNothing(path: String, body: DeviceFindingReport, session: Session): Fetched<Unit> {
        val call = postCall(path, json.encodeToString(DeviceFindingReport.serializer(), body).encodeToByteArray(), null, BaseProfile.Budgets.BINDING_DEADLINE_MS, 0)
        return when (val raw = authorized(call, session, session.subject, repeatable = false) { execute(it, 0) }) {
            is Fetched.Failed -> raw
            is Fetched.Ok -> Fetched.Ok(Unit, 0)
        }
    }

    private fun postCall(path: String, body: ByteArray, requestId: String?, deadlineMs: Long, maxBytes: Int): HttpCall {
        val headers = buildMap {
            put(CONTENT_TYPE, JSON_TYPE)
            if (requestId != null) put("X-Orchel-Request-Id", requestId)
        }
        return HttpCall("POST", "$origin$path", headers, body, deadlineMs, maxOf(maxBytes, REFUSAL_BYTES) + 1)
    }

    private fun get(url: String, headers: Map<String, String>, deadlineMs: Long, maxBytes: Int) =
        HttpCall("GET", url, headers, null, deadlineMs, maxOf(maxBytes, REFUSAL_BYTES) + 1)

    private fun <Res> decoded(raw: Fetched<Raw>, serializer: KSerializer<Res>): Fetched<Res> = when (raw) {
        is Fetched.Failed -> raw
        is Fetched.Ok -> {
            val text = raw.value.body.decodeToString()
            try {
                Fetched.Ok(json.decodeFromString(serializer, text), text.length)
            } catch (_: SerializationException) {
                Fetched.Failed(FailureCode.MALFORMED, raw.value.status)
            } catch (_: IllegalArgumentException) {
                Fetched.Failed(FailureCode.MALFORMED, raw.value.status)
            }
        }
    }

    /**
     * [send] with who it is for: the session's token, or in an app with accounts [subject]'s
     * credential, sent once more with a renewed one after a 401 when [repeatable].
     */
    private suspend fun authorized(
        call: HttpCall,
        session: Session?,
        subject: String?,
        repeatable: Boolean = true,
        send: suspend (HttpCall) -> Fetched<Raw>,
    ): Fetched<Raw> {
        val accounts = accounts
        if (accounts == null || subject == null) return send(if (session == null) call else call.bearing(session.token))
        val credential = when (val access = accounts.access(subject)) {
            is Access.Granted -> access.credential
            else -> return unauthorized(access)
        }
        val first = send(call.bearing(credential.value))
        if (first !is Fetched.Failed || first.code != FailureCode.UNAUTHORIZED) return first
        val next: Credential = when (val access = accounts.renewed(subject, credential)) {
            is Access.Granted -> access.credential
            else -> return unauthorized(access)
        }
        // Refused as it was, but the sign-in stands: no reason to end it.
        return if (repeatable) send(call.bearing(next.value)) else Fetched.Failed(FailureCode.SERVER_ERROR, first.status)
    }

    private fun unauthorized(access: Access): Fetched.Failed =
        Fetched.Failed((access as? Access.Unavailable)?.code ?: FailureCode.UNAUTHORIZED)

    private fun HttpCall.bearing(token: String) = HttpCall(method, url, headers + ("Authorization" to "Bearer $token"), body, deadlineMs, readLimit)

    private class Raw(val status: Int, val headers: Map<String, String>, val body: ByteArray)

    /** One bounded call: status mapped to a code, the body kept up to [maxBytes] and rejected as a unit above it. */
    private suspend fun execute(call: HttpCall, maxBytes: Int, refusals: Boolean = false): Fetched<Raw> {
        // Built from the origins only; checked again as the JVM's interceptor does, before anything leaves.
        if (listOfNotNull(origin, registry).none { call.url.startsWith("$it/") }) {
            egress.record(egressEvent(EgressEvent.Kind.BLOCKED, call.url))
            diagnostics.emit(AppEvent.EGRESS_BLOCKED)
            return Fetched.Failed(FailureCode.EGRESS_BLOCKED)
        }
        // The stack holds the call to its deadline (OkHttp's call timeout, [RecordedExchange]'s).
        val outcome = exchange.exchange(call)
        val answered = when (outcome) {
            is HttpOutcome.Failed -> return Fetched.Failed(outcome.code)
            is HttpOutcome.Answered -> outcome
        }
        val status = answered.status
        when {
            status in 300..399 -> return Fetched.Failed(FailureCode.REDIRECT_REFUSED, status)
            status == 401 -> return Fetched.Failed(FailureCode.UNAUTHORIZED, status)
            status == 409 -> return Fetched.Failed(FailureCode.INCOMPATIBLE, status)
            status == 422 -> return refused(answered, refusals)
            status >= 500 -> return Fetched.Failed(FailureCode.SERVER_ERROR, status)
            status !in 200..299 -> return Fetched.Failed(FailureCode.MALFORMED, status)
        }
        val headers = answered.headers.mapKeys { it.key.lowercase() }
        if (maxBytes == 0) return Fetched.Ok(Raw(status, headers, ByteArray(0)), 0)
        if (answered.body.size > maxBytes) {
            val declared = headers["content-length"]?.toLongOrNull()?.takeIf { it > maxBytes }
            return Fetched.Failed(FailureCode.OVERSIZED, status, has = declared)
        }
        return Fetched.Ok(Raw(status, headers, answered.body), answered.body.size)
    }

    /**
     * A 422 is a refusal only when its small body is exactly the contract's `{"detail":{"code":…}}`:
     * one of the platform's codes, or, on an action's call ([freeCodes]), any code of the contract's
     * pattern. Anything else is malformed. Nothing else of the body is kept.
     */
    private fun refused(answered: HttpOutcome.Answered, freeCodes: Boolean): Fetched.Failed {
        val body = answered.body.copyOf(minOf(answered.body.size, REFUSAL_BYTES)).decodeToString()
        val code = try {
            json.decodeFromString(RefusalBody.serializer(), body).detail.code
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
        PLATFORM_REFUSALS.firstOrNull { it.name == code }?.let { return Fetched.Failed(it, answered.status) }
        // A load's own refusal (screen-availability); on an action's call the same word is the app's free code.
        if (!freeCodes && code == FailureCode.ROUTE_OFF.name) return Fetched.Failed(FailureCode.ROUTE_OFF, answered.status)
        if (freeCodes && code != null && ActionQueue.REFUSAL_CODE.matches(code)) return Fetched.Failed(FailureCode.REFUSED, answered.status, code)
        return Fetched.Failed(FailureCode.MALFORMED, answered.status)
    }

    @kotlinx.serialization.Serializable
    private class RefusalBody(val detail: RefusalDetail)

    @kotlinx.serialization.Serializable
    private class RefusalDetail(val code: String)

    companion object {
        /** An answer is a few session values and an operation id; over this it is rejected as a unit. */
        const val ACTION_RESPONSE_BYTES = 16_384

        /** A keys document is a few keys and endorsements; over this it is rejected as a unit. */
        const val KEYS_BYTES = 65_536

        /** A serving document is small: its lineage is bounded by the Registry. */
        const val SERVING_BYTES = 262_144
        private val PROFILE = Regex("""^[a-z][a-z0-9-]{0,47}$""")
        private val SHA256 = Regex("""^[0-9a-f]{64}$""")
        private val PLATFORM_REFUSALS = listOf(FailureCode.HANDLE_INVALID, FailureCode.UNDO_UNAVAILABLE)
        private const val REFUSAL_BYTES = 256
        private const val CONTENT_TYPE = "Content-Type"
        private const val JSON_TYPE = "application/json; charset=utf-8"

        /** A check-in is one small call that nothing waits for; past this it is tried at the next session. */
        private const val CHECK_IN_DEADLINE_MS = 5_000L
        private const val ENVIRONMENT_HEADER = "Orchel-Environment"

        /**
         * [text]'s origin, `scheme://host[:port]`: a host name, an IPv4 address or a bracketed IPv6
         * literal; a path after it is dropped, since every call names its own path from the root.
         */
        private fun originOf(text: String): String {
            val match = requireNotNull(ORIGIN.matchEntire(text)) { "an origin is scheme://host[:port]" }
            return match.groupValues[1].lowercase() + "://" + match.groupValues[2].lowercase() + match.groupValues[3]
        }

        private val ORIGIN = Regex("^(https?)://([A-Za-z0-9.\\-]+|\\[[0-9A-Fa-f:.]+])(:[0-9]{1,5})?(/[^?#]*)?$", RegexOption.IGNORE_CASE)
    }
}
