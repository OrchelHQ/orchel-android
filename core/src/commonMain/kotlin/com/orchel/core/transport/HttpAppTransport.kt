package com.orchel.core.transport

import com.orchel.core.account.Access
import com.orchel.core.account.AccountOrigin
import com.orchel.core.account.PeopleSource
import com.orchel.core.account.Person
import com.orchel.core.action.ActionQueue
import com.orchel.core.bundle.BundleTrust
import com.orchel.core.bundle.SigningKeys
import com.orchel.core.channel.ReleaseChannel
import com.orchel.core.diagnostics.AppEvent
import com.orchel.core.diagnostics.DiagnosticsSink
import com.orchel.core.diagnostics.NoopDiagnostics
import com.orchel.core.install.DailyCheckIn
import com.orchel.core.install.InstallCode
import com.orchel.core.install.InstallStores
import com.orchel.core.files.FileNames
import com.orchel.core.platform.IoDispatcher
import com.orchel.core.platform.PLATFORM_NAME
import com.orchel.core.platform.PlatformFile
import com.orchel.core.platform.fileSize
import com.orchel.core.platform.sha256
import com.orchel.core.platform.toLowerHex
import com.orchel.core.profile.BaseProfile
import com.orchel.core.protocol.ActionAnswer
import com.orchel.core.protocol.ActionConfirmRequest
import com.orchel.core.protocol.ActionInvokeRequest
import com.orchel.core.protocol.ActionPrepareAnswer
import com.orchel.core.protocol.ActionPrepareRequest
import com.orchel.core.protocol.ActionUndoRequest
import com.orchel.core.protocol.BundleRef
import com.orchel.core.protocol.SessionState
import com.orchel.core.protocol.SurfaceLoadAnswer
import com.orchel.core.protocol.SurfaceLoadRequest
import com.orchel.core.report.DeviceReport
import kotlin.concurrent.Volatile
import kotlin.io.encoding.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The app's one way out (device-composes), over a platform's [HttpExchange]: the one set of request
 * rules for every platform (the JVM's `OkHttpAppTransport` is this over OkHttp). It speaks to two
 * origins and no other: the app's own backend, which an app without one leaves out, and the Registry
 * its releases come from. Redirects are refused, bodies are read up to the budget and rejected as a unit
 * above it, and each call has a deadline. A URL outside the two is refused before the stack sees it and
 * recorded in [egress] as `BLOCKED`.
 *
 * Every backend call but the wake carries the credential [people] gives for its [Person], renewed once
 * after a 401. A load, a read and an action, which carries its idempotency key, are all safe to repeat.
 * The Registry is told nothing about a person: no credential, no locale, no install number.
 *
 * A release the phone refused and a screen it could not draw are reported to the Registry as such
 * (device-reports), by the bundle manager. When a channel is read, the install checks in with the Registry once a UTC day if [checkIns] is given
 * (device-counts).
 */
class HttpAppTransport internal constructor(
    origin: String?,
    registry: String?,
    override val environment: String,
    private val exchange: HttpExchange,
    private val diagnostics: DiagnosticsSink,
    private val people: PeopleSource?,
    private val checkIns: CoroutineScope?,
    /** Attempt-level record of everything this transport tried to reach, and what it refused. */
    val egress: EgressLedger,
    private val checkIn: DailyCheckIn,
) : AppBackend, FileClient, BundleClient {

    constructor(
        /** The app's backend, `scheme://host[:port]` (a path after it is ignored); null for an app without one. */
        origin: String?,
        /** The Registry's origin; without one no channel, release, key or check-in is made. */
        registry: String?,
        /** The Registry environment the app follows: whose channel it reads, and where its install and fetches count. */
        environment: String,
        exchange: HttpExchange,
        diagnostics: DiagnosticsSink = NoopDiagnostics,
        /** Whose credential each backend call carries; the shell is given the same one. */
        people: PeopleSource? = null,
        /** Where check-ins run, off the channel's read and outliving it; null sends none. */
        checkIns: CoroutineScope? = null,
        /** Where blocked destinations are recorded; the platform's stack records its own steps in it too. */
        egress: EgressLedger = EgressLedger(),
    ) : this(origin, registry, environment, exchange, diagnostics, people, checkIns, egress, DailyCheckIn(InstallStores::registered))

    private val origin: String? = origin?.let(::originOf)
    private val registry: String? = registry?.let(::originOf)
    private val json = Json { ignoreUnknownKeys = false; explicitNulls = false }

    init {
        require(environment in ReleaseChannel.ENVIRONMENTS) { "an environment is one of ${ReleaseChannel.ENVIRONMENTS}" }
    }

    // -- the app's backend ------------------------------------------------------------------------

    override suspend fun load(person: Person, surface: String, request: SurfaceLoadRequest): Fetched<SurfaceLoadAnswer> {
        if (!SURFACE.matches(surface)) return Fetched.Failed(FailureCode.MALFORMED)
        val answer = post(
            "/v1/surfaces/$surface:load", request, SurfaceLoadRequest.serializer(), SurfaceLoadAnswer.serializer(), person,
            BaseProfile.Budgets.BINDING_DEADLINE_MS, BaseProfile.Budgets.PRIVATE_RESPONSE_BYTES, Refusals.LOAD,
        )
        if (answer is Fetched.Ok && !LOAD_ID.matches(answer.value.loadId)) return Fetched.Failed(FailureCode.MALFORMED, 200)
        return answer
    }

    override suspend fun sessionState(person: Person): Fetched<SessionState> {
        val base = origin ?: return Fetched.Failed(FailureCode.NO_BACKEND)
        val call = get("$base/v1/session-state", emptyMap(), BaseProfile.Budgets.ACTION_DEADLINE_MS, ACTION_RESPONSE_BYTES)
        return decoded(authorized(call, person) { execute(it, ACTION_RESPONSE_BYTES) }, SessionState.serializer())
    }

    override suspend fun invoke(person: Person, request: ActionInvokeRequest): Fetched<ActionAnswer> =
        action("invoke", request, ActionInvokeRequest.serializer(), ActionAnswer.serializer(), person)

    override suspend fun prepare(person: Person, request: ActionPrepareRequest): Fetched<ActionPrepareAnswer> =
        action("prepare", request, ActionPrepareRequest.serializer(), ActionPrepareAnswer.serializer(), person)

    override suspend fun confirm(person: Person, request: ActionConfirmRequest): Fetched<ActionAnswer> =
        action("confirm", request, ActionConfirmRequest.serializer(), ActionAnswer.serializer(), person)

    override suspend fun undo(person: Person, request: ActionUndoRequest): Fetched<ActionAnswer> =
        action("undo", request, ActionUndoRequest.serializer(), ActionAnswer.serializer(), person)

    /** Whatever it answers, or if nothing does, the app goes on as it was. */
    override suspend fun wake() {
        val base = origin ?: return
        execute(HttpCall("POST", "$base/wake", emptyMap(), ByteArray(0), WAKE_DEADLINE_MS, REFUSAL_BYTES), 0)
    }

    private suspend fun <Req, Res> action(verb: String, body: Req, req: KSerializer<Req>, res: KSerializer<Res>, person: Person): Fetched<Res> =
        post("/v1/actions:$verb", body, req, res, person, BaseProfile.Budgets.ACTION_DEADLINE_MS, ACTION_RESPONSE_BYTES, Refusals.ACTION)

    private suspend fun <Req, Res> post(
        path: String,
        body: Req,
        req: KSerializer<Req>,
        res: KSerializer<Res>,
        person: Person,
        deadlineMs: Long,
        maxBytes: Int,
        refusals: Refusals,
    ): Fetched<Res> {
        val base = origin ?: return Fetched.Failed(FailureCode.NO_BACKEND)
        val bytes = json.encodeToString(req, body).encodeToByteArray()
        val call = HttpCall("POST", "$base$path", mapOf(CONTENT_TYPE to JSON_TYPE), bytes, deadlineMs, maxOf(maxBytes, REFUSAL_BYTES) + 1)
        return decoded(authorized(call, person) { execute(it, maxBytes, refusals) }, res)
    }

    /** [send] with [person]'s credential, once more with a renewed one after a 401. */
    private suspend fun authorized(call: HttpCall, person: Person, send: suspend (HttpCall) -> Fetched<Raw>): Fetched<Raw> {
        val people = people ?: return Fetched.Failed(FailureCode.SIGN_IN_REQUIRED)
        val asked = person.subject
        val granted = when (val access = people.access(asked)) {
            is Access.Granted -> access
            else -> return withoutAccess(access, asked)
        }
        val first = send(call.bearing(granted.credential.value))
        if (first !is Fetched.Failed || first.code != FailureCode.UNAUTHORIZED) return first
        return when (val access = people.renewed(granted.subject, granted.credential)) {
            is Access.Granted -> send(call.bearing(access.credential.value))
            else -> withoutAccess(access, granted.subject)
        }
    }

    /** Nobody was signed in to ask for, or the one who was no longer is. */
    private fun withoutAccess(access: Access, asked: String?): Fetched.Failed = Fetched.Failed(
        (access as? Access.Unavailable)?.code ?: if (asked == null) FailureCode.SIGN_IN_REQUIRED else FailureCode.UNAUTHORIZED,
    )

    private fun HttpCall.bearing(token: String) = with("Authorization" to "Bearer $token")

    // -- files (app-files) ------------------------------------------------------------------------

    override val files: FileClient get() = this

    override suspend fun beginFile(person: Person, request: FileBeginRequest): Fetched<FileBeginAnswer> {
        val answer = post(
            "/v1/files", request, FileBeginRequest.serializer(), FileBeginAnswer.serializer(), person,
            BaseProfile.Budgets.ACTION_DEADLINE_MS, FILE_ANSWER_BYTES, Refusals.FILE,
        )
        if (answer is Fetched.Ok && !answer.value.answers(request)) return Fetched.Failed(FailureCode.MALFORMED, 200)
        return answer
    }

    override suspend fun sendPart(person: Person, file: String, part: Int, bytes: ByteArray, onSent: (Long) -> Unit): Fetched<FilePartAnswer> {
        if (!FILE_ID.matches(file) || part < 1 || bytes.size !in 1..FILE_PART_BYTES) return Fetched.Failed(FailureCode.MALFORMED)
        val base = origin ?: return Fetched.Failed(FailureCode.NO_BACKEND)
        val hash = withContext(IoDispatcher) { sha256(bytes).toLowerHex() }
        val headers = mapOf(CONTENT_TYPE to "application/octet-stream", "x-orchel-sha256" to hash)
        val call = HttpCall("PUT", "$base/v1/files/$file/parts/$part", headers, bytes, FILE_PART_DEADLINE_MS, FILE_ANSWER_BYTES + 1, idleMs = FILE_IDLE_MS, onSent = onSent)
        return decoded(authorized(call, person) { execute(it, FILE_ANSWER_BYTES, Refusals.FILE) }, FilePartAnswer.serializer())
    }

    override suspend fun dropFile(person: Person, file: String): Fetched<Unit> {
        if (!FILE_ID.matches(file)) return Fetched.Failed(FailureCode.MALFORMED)
        val base = origin ?: return Fetched.Failed(FailureCode.NO_BACKEND)
        val call = HttpCall("DELETE", "$base/v1/files/$file", emptyMap(), null, BaseProfile.Budgets.ACTION_DEADLINE_MS, REFUSAL_BYTES + 1)
        return when (val raw = authorized(call, person) { execute(it, 0, Refusals.FILE) }) {
            is Fetched.Failed -> raw
            is Fetched.Ok -> Fetched.Ok(Unit, 0)
        }
    }

    override suspend fun fetchFile(person: Person, loadId: String, file: String, into: PlatformFile, most: Long): Fetched<FetchedFile> {
        if (!LOAD_ID.matches(loadId) || !FILE_ID.matches(file)) return Fetched.Failed(FailureCode.MALFORMED)
        val base = origin ?: return Fetched.Failed(FailureCode.NO_BACKEND)
        val call = HttpCall("GET", "$base/v1/loads/$loadId/files/$file", emptyMap(), null, FILE_DEADLINE_MS, REFUSAL_BYTES + 1, idleMs = FILE_IDLE_MS, save = HttpSave(into, most))
        val answered = when (val raw = authorized(call, person) { execute(it, 0, Refusals.FILE) }) {
            is Fetched.Failed -> return raw
            is Fetched.Ok -> raw.value
        }
        val size = into.fileSize()
        if (answered.status != 200 || size == null) return Fetched.Failed(FailureCode.MALFORMED, answered.status)
        if (size > most) return Fetched.Failed(FailureCode.OVERSIZED, 200)
        // A stack that ends a cut body quietly would leave half a file. An encoded body's length is not the file's.
        val declared = answered.headers["content-length"]?.toLongOrNull()?.takeIf { "content-encoding" !in answered.headers }
        if (declared != null && declared != size) return Fetched.Failed(FailureCode.NETWORK, 200)
        val type = answered.headers["content-type"]?.substringBefore(';')?.trim()?.lowercase()?.takeIf(MEDIA_TYPE::matches)
            ?: return Fetched.Failed(FailureCode.MALFORMED, 200)
        return Fetched.Ok(FetchedFile(type, size, answered.headers["content-disposition"]?.let(FileNames::ofDisposition)), 0)
    }

    // -- the Registry -----------------------------------------------------------------------------

    /** What this build's reads show ([readWith]); to the Registry's origin only. */
    @Volatile
    private var readKey: Map<String, String> = emptyMap()

    override fun readWith(key: String) {
        readKey = mapOf(READ_KEY_HEADER to key)
    }

    /** The channel's exact bytes with their signature; nothing is parsed here. A read that answers starts the day's check-in. */
    override suspend fun fetchChannel(profile: String): Fetched<SignedChannel> {
        val base = registry ?: return Fetched.Failed(FailureCode.EGRESS_BLOCKED)
        if (!PROFILE.matches(profile)) return Fetched.Failed(FailureCode.MALFORMED)
        return signed("$base/v1/channels/$environment/$profile", readKey, ::SignedChannel).also {
            if (it is Fetched.Ok) checkIn(base)
        }
    }

    /**
     * The signed index the Registry serves for [ref] (bundle-parts-device): its exact bytes, their
     * signature (`X-Orchel-Signature`, base64 DER) and the id of the key that made it
     * (`X-Orchel-Key-Id`; without either the answer is malformed). Nothing is parsed here; the manager
     * checks the signature over these bytes first.
     */
    override suspend fun fetchIndex(ref: BundleRef): Fetched<SignedIndex> {
        val base = registry ?: return Fetched.Failed(FailureCode.EGRESS_BLOCKED)
        if (!PROFILE.matches(ref.profile)) return Fetched.Failed(FailureCode.MALFORMED)
        return signed("$base/v1/bundles/${ref.profile}/${ref.version}", counted + readKey) { bytes, signature, keyId -> SignedIndex(ref, bytes, signature, keyId) }
    }

    /** A part's bytes, read to the [bytes] its index states (immutable; named by its hash). */
    override suspend fun fetchPart(profile: String, sha256: String, bytes: Int): Fetched<ByteArray> {
        val base = registry ?: return Fetched.Failed(FailureCode.EGRESS_BLOCKED)
        if (!PROFILE.matches(profile) || !SHA256.matches(sha256) || bytes !in 1..BaseProfile.Budgets.BUNDLE_BYTES) return Fetched.Failed(FailureCode.MALFORMED)
        val call = get("$base/v1/bundles/$profile/parts/$sha256", counted, BaseProfile.Budgets.BUNDLE_DEADLINE_MS, bytes)
        return when (val raw = execute(call, bytes)) {
            is Fetched.Failed -> raw
            is Fetched.Ok -> Fetched.Ok(raw.value.body, raw.bytes)
        }
    }

    /** The Registry's keys document (`GET /v1/keys`), public data. */
    override suspend fun fetchKeys(): Fetched<SigningKeys> {
        val base = registry ?: return Fetched.Failed(FailureCode.EGRESS_BLOCKED)
        return when (val raw = execute(get("$base/v1/keys", emptyMap(), BaseProfile.Budgets.BUNDLE_DEADLINE_MS, KEYS_BYTES), KEYS_BYTES)) {
            is Fetched.Failed -> raw
            is Fetched.Ok -> SigningKeys.parse(raw.value.body.decodeToString())?.let { Fetched.Ok(it, raw.bytes) }
                ?: Fetched.Failed(FailureCode.MALFORMED, raw.value.status)
        }
    }

    /** A report with no header of the SDK's own and nothing of a person, an install or a phone. */
    override suspend fun report(report: DeviceReport) {
        val base = registry ?: return
        val body = json.encodeToString(DeviceReport.serializer(), report).encodeToByteArray()
        execute(HttpCall("POST", "$base/v1/environments/$environment/reports", mapOf(CONTENT_TYPE to "application/json"), body, REPORT_DEADLINE_MS, REFUSAL_BYTES + 1), 0)
    }

    /** The Registry counts a release fetch under the environment it is for (device-counts). */
    private val counted: Map<String, String> get() = mapOf(ENVIRONMENT_HEADER to environment)

    /** A signed document: its exact bytes, their signature (base64 DER) and the key that made it. */
    private suspend fun <T> signed(url: String, headers: Map<String, String>, made: (ByteArray, ByteArray, String) -> T): Fetched<T> {
        val most = BaseProfile.Budgets.BUNDLE_BYTES
        return when (val raw = execute(get(url, headers, BaseProfile.Budgets.BUNDLE_DEADLINE_MS, most), most)) {
            is Fetched.Failed -> raw
            is Fetched.Ok -> {
                val encoded = raw.value.headers["x-orchel-signature"] ?: return Fetched.Failed(FailureCode.MALFORMED, 200)
                val signature = try {
                    Base64.decode(encoded)
                } catch (_: IllegalArgumentException) {
                    return Fetched.Failed(FailureCode.MALFORMED, 200)
                }
                val keyId = raw.value.headers["x-orchel-key-id"]
                if (keyId == null || !BundleTrust.isKeyId(keyId)) return Fetched.Failed(FailureCode.MALFORMED, 200)
                Fetched.Ok(made(raw.value.body, signature, keyId), raw.bytes)
            }
        }
    }

    /** Starts the day's check-in and returns at once. */
    private fun checkIn(base: String) {
        val scope = checkIns ?: return
        scope.launch { checkIn.run(environment) { code -> sendCheckIn(base, code) } }
    }

    /** `POST /v1/environments/{environment}/active` with exactly `format`, `code` and `platform`, and no header of the SDK's own. */
    private suspend fun sendCheckIn(base: String, code: InstallCode): Boolean {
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

    // -- one call ---------------------------------------------------------------------------------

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

    private class Raw(val status: Int, val headers: Map<String, String>, val body: ByteArray)

    /** Which codes of a 422 a call takes: a load's own, or on an action's or a file's call any code of the contract's pattern. */
    private enum class Refusals { NONE, LOAD, ACTION, FILE }

    /** One bounded call: status mapped to a code, the body kept up to [maxBytes] and rejected as a unit above it. */
    private suspend fun execute(call: HttpCall, maxBytes: Int, refusals: Refusals = Refusals.NONE): Fetched<Raw> {
        // Built from the origins only; checked again as the JVM's interceptor does, before anything leaves.
        if (listOfNotNull(origin, registry).none { call.url.startsWith("$it/") }) {
            egress.record(egressEvent(EgressEvent.Kind.BLOCKED, call.url))
            diagnostics.emit(AppEvent.EGRESS_BLOCKED)
            return Fetched.Failed(FailureCode.EGRESS_BLOCKED)
        }
        // The stack holds the call to its deadline (OkHttp's call timeout, [RecordedExchange]'s).
        val answered = when (val outcome = exchange.exchange(call)) {
            is HttpOutcome.Failed -> return Fetched.Failed(outcome.code)
            is HttpOutcome.Answered -> outcome
        }
        val status = answered.status
        when {
            status in 300..399 -> {
                egress.record(egressEvent(EgressEvent.Kind.BLOCKED, call.url, FailureCode.REDIRECT_REFUSED.name))
                diagnostics.emit(AppEvent.EGRESS_BLOCKED, code = FailureCode.REDIRECT_REFUSED.name)
                return Fetched.Failed(FailureCode.REDIRECT_REFUSED, status)
            }
            status == 401 -> return Fetched.Failed(FailureCode.UNAUTHORIZED, status)
            status == 422 -> return refused(answered, refusals)
            // One answer for a file that is not there, not theirs, or not of their load.
            status == 404 && refusals == Refusals.FILE -> return Fetched.Failed(FailureCode.REFUSED, status, FILE_UNKNOWN)
            // A backend asked too often, or stopped, may answer the next time.
            status == 429 || status >= 500 -> return Fetched.Failed(FailureCode.SERVER_ERROR, status)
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
     * A 422 is a refusal only when its small body is exactly the contract's `{"detail":{"code":…}}`
     * with a code this call takes ([refusals]). Anything else is malformed. Nothing else of the body is kept.
     */
    private fun refused(answered: HttpOutcome.Answered, refusals: Refusals): Fetched.Failed {
        val body = answered.body.copyOf(minOf(answered.body.size, REFUSAL_BYTES)).decodeToString()
        val code = try {
            json.decodeFromString(RefusalBody.serializer(), body).detail.code
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
        PLATFORM_REFUSALS.firstOrNull { it.name == code }?.let { return Fetched.Failed(it, answered.status) }
        return when {
            code == null -> Fetched.Failed(FailureCode.MALFORMED, answered.status)
            refusals == Refusals.LOAD && code in LOAD_REFUSALS -> Fetched.Failed(FailureCode.LOAD_REFUSED, answered.status)
            (refusals == Refusals.ACTION || refusals == Refusals.FILE) && ActionQueue.REFUSAL_CODE.matches(code) -> Fetched.Failed(FailureCode.REFUSED, answered.status, code)
            else -> Fetched.Failed(FailureCode.MALFORMED, answered.status)
        }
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

        /** The most of a file one call carries, whatever the backend asks for. */
        const val FILE_PART_BYTES = 5_242_880

        /** What a begin or a part answers grows with the parts that have arrived; over this it is rejected as a unit. */
        private const val FILE_ANSWER_BYTES = 65_536

        /** A part or a whole file may take long on a slow connection; one that stops moving is given up sooner. */
        private const val FILE_PART_DEADLINE_MS = 600_000L
        private const val FILE_DEADLINE_MS = 3_600_000L
        private const val FILE_IDLE_MS = 30_000L
        internal const val FILE_UNKNOWN = "FILE_UNKNOWN"

        /** The header a release fetch names its environment in. */
        const val ENVIRONMENT_HEADER = "Orchel-Environment"
        const val READ_KEY_HEADER = "Orchel-Read-Key"

        private val PROFILE = Regex("""^[a-z][a-z0-9-]{0,47}$""")
        private val SURFACE = Regex("""^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$""")
        private val SHA256 = Regex("""^[0-9a-f]{64}$""")
        internal val LOAD_ID = Regex("""^ld_[A-Za-z0-9_-]{16,64}$""")
        internal val FILE_ID = Regex("""^fl_[A-Za-z0-9_-]{22}$""")
        private val MEDIA_TYPE = Regex("""^[a-z0-9][a-z0-9.+-]{0,99}/[a-z0-9][a-z0-9.+-]{0,99}$""")
        private val PLATFORM_REFUSALS = listOf(FailureCode.HANDLE_INVALID, FailureCode.UNDO_UNAVAILABLE)
        private val LOAD_REFUSALS = setOf("FIELD_UNDECLARED", "SURFACE_UNKNOWN", "REQUEST_INVALID")
        private const val REFUSAL_BYTES = 256
        private const val CONTENT_TYPE = "Content-Type"
        private const val JSON_TYPE = "application/json; charset=utf-8"

        /** A check-in is one small call that nothing waits for; past this it is tried when the channel is next read. */
        private const val CHECK_IN_DEADLINE_MS = 5_000L

        /** Nothing waits for a report, and none is sent again. */
        private const val REPORT_DEADLINE_MS = 5_000L

        /** Nothing waits for a wake; past this it has done what it could. */
        private const val WAKE_DEADLINE_MS = 5_000L

        /**
         * [text]'s origin, `scheme://host[:port]`: a host name, an IPv4 address or a bracketed IPv6
         * literal; a path after it is dropped, since every call names its own path from the root. Only
         * `https`, or `http` at a loopback name (a service on this device or forwarded to it), so
         * nothing the app sends or reads crosses a network in clear.
         */
        private fun originOf(text: String): String {
            val match = requireNotNull(ORIGIN.matchEntire(text)) { "an origin is scheme://host[:port]" }
            val scheme = match.groupValues[1].lowercase()
            val host = match.groupValues[2].lowercase()
            require(scheme == "https" || AccountOrigin.isLoopbackHost(host.removeSurrounding("[", "]"))) { "an origin off this device needs https" }
            return scheme + "://" + host + match.groupValues[3]
        }

        private val ORIGIN = Regex("^(https?)://([A-Za-z0-9.\\-]+|\\[[0-9A-Fa-f:.]+])(:[0-9]{1,5})?(/[^?#]*)?$", RegexOption.IGNORE_CASE)
    }
}
