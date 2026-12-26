package com.orchel.core.account

import com.orchel.core.diagnostics.AppEvent
import com.orchel.core.diagnostics.DiagnosticsSink
import com.orchel.core.diagnostics.NoopDiagnostics
import com.orchel.core.transport.EgressEvent
import com.orchel.core.transport.EgressLedger
import com.orchel.core.transport.FailureCode
import com.orchel.core.transport.HttpCall
import com.orchel.core.transport.HttpExchange
import com.orchel.core.transport.HttpOutcome
import com.orchel.core.transport.egressEvent
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The fixed-origin client of `<origin>/v1/auth/` (backend-sign-in) over a platform's [HttpExchange],
 * under the app transport's rules: no redirect, a deadline, a body read up to [RESPONSE_BYTES]
 * and refused as a unit above it, and no other destination. A request is never sent twice by itself:
 * a code and a nonce are used once. [egress] holds destinations and paths, which carry no value. The
 * JVM's `AccountClient` is this over OkHttp; iOS's shell uses it over Swift's stack.
 */
class HttpAccountClient(
    override val origin: AccountOrigin,
    private val exchange: HttpExchange,
    private val diagnostics: DiagnosticsSink = NoopDiagnostics,
    private val deadlineMs: Long = DEADLINE_MS,
    /** Where blocked destinations are recorded; the platform's stack records its own steps in it too. */
    val egress: EgressLedger = EgressLedger(),
) : AccountRoutes {

    private val base = origin.originText

    override suspend fun methods() = call(get("methods"), MethodsBody.serializer()) { AccountMethods(it.methods, it.guest) }

    override suspend fun requestCode(email: String): AccountAnswer<Unit> =
        call(post("email:request") { put("email", email) })

    override suspend fun verifyCode(email: String, code: String) = signedIn(post("email:verify") { put("email", email); put("code", code) })

    override suspend fun challenge() = call(post("challenge"), ChallengeBody.serializer()) {
        require(NONCE.matches(it.nonce)) { "not a nonce" }
        AccountChallenge(it.nonce, it.expiresInSeconds)
    }

    override suspend fun google(idToken: String, nonce: String) = signedIn(post("google") { put("idToken", idToken); put("nonce", nonce) })

    override suspend fun apple(idToken: String, nonce: String, authorizationCode: String) =
        signedIn(post("apple") { put("idToken", idToken); put("nonce", nonce); put("authorizationCode", authorizationCode) })

    override suspend fun guest() = signedIn(post("guest"))

    override suspend fun renew(token: DeviceToken) = call(post("session", token), CredentialBody.serializer()) {
        issued(it.credential, it.expiresInSeconds, it.subject)
    }

    override suspend fun signOut(token: DeviceToken, everywhere: Boolean): AccountAnswer<Unit> =
        call(post(if (everywhere) "sign-out-everywhere" else "sign-out", token))

    override suspend fun delete(token: DeviceToken) = call(post("account:delete", token), DeletedBody.serializer()) { it.deleted }

    // -- one call ---------------------------------------------------------------------------------

    private fun get(route: String) = HttpCall("GET", "$base/v1/auth/$route", emptyMap(), null, deadlineMs, READ_LIMIT)

    private fun post(route: String, token: DeviceToken? = null, body: JsonObjectBuilder.() -> Unit = {}): HttpCall {
        val headers = buildMap {
            put("Content-Type", "application/json")
            if (token != null) put("Authorization", "Bearer ${token.value}")
        }
        return HttpCall("POST", "$base/v1/auth/$route", headers, buildJsonObject(body).toString().encodeToByteArray(), deadlineMs, READ_LIMIT)
    }

    private suspend fun signedIn(call: HttpCall) = call(call, SignedInBody.serializer()) {
        SignedIn(DeviceToken(it.deviceToken), issued(it.credential, it.expiresInSeconds, it.subject), it.guest)
    }

    private fun issued(credential: String, expiresInSeconds: Int, subject: String): IssuedCredential {
        require(expiresInSeconds in 0..MOST_SECONDS && subject.isNotBlank() && subject.length <= SUBJECT_LENGTH) { "not a credential" }
        return IssuedCredential(Credential(credential), expiresInSeconds, subject)
    }

    /** A call whose answer is its status. */
    private suspend fun call(call: HttpCall): AccountAnswer<Unit> = exchanged(call) { AccountAnswer.Ok(Unit) }

    /** A call whose answer is a body; one that is not what it should be is the service's failure, and none of it is kept. */
    private suspend fun <B, T> call(call: HttpCall, body: KSerializer<B>, read: (B) -> T): AccountAnswer<T> = exchanged(call) { answered ->
        val text = bounded(answered) ?: return@exchanged FAILED
        try {
            AccountAnswer.Ok(read(json.decodeFromString(body, text)))
        } catch (_: SerializationException) {
            FAILED
        } catch (_: IllegalArgumentException) {
            FAILED
        }
    }

    private suspend fun <T> exchanged(call: HttpCall, ok: (HttpOutcome.Answered) -> AccountAnswer<T>): AccountAnswer<T> {
        if (!call.url.startsWith("$base/")) {
            egress.record(egressEvent(EgressEvent.Kind.BLOCKED, call.url))
            diagnostics.emit(AppEvent.EGRESS_BLOCKED)
            return AccountAnswer.Refused(AccountCode.SERVICE_FAILED)
        }
        return when (val outcome = exchange.exchange(call)) {
            is HttpOutcome.Failed ->
                AccountAnswer.Refused(if (outcome.code == FailureCode.EGRESS_BLOCKED) AccountCode.SERVICE_FAILED else AccountCode.NETWORK)
            is HttpOutcome.Answered -> if (outcome.status in 200..299) ok(outcome) else refused(outcome)
        }
    }

    /** The service's code when it is one this build knows, and how long to wait; nothing else of the body. */
    private fun refused(answered: HttpOutcome.Answered): AccountAnswer.Refused {
        val body = bounded(answered)?.let {
            try {
                json.decodeFromString(RefusalBody.serializer(), it)
            } catch (_: SerializationException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }
        val code = SERVICE_CODES[body?.code] ?: when (answered.status) {
            401 -> AccountCode.SESSION_REQUIRED
            429 -> AccountCode.TOO_MANY
            else -> AccountCode.SERVICE_FAILED
        }
        val wait = body?.retryAfterSeconds ?: answered.headers.entries.firstOrNull { it.key.equals("Retry-After", ignoreCase = true) }?.value?.trim()?.toIntOrNull()
        return AccountAnswer.Refused(code, answered.status, wait?.takeIf { code == AccountCode.TOO_MANY }?.coerceIn(1, MOST_WAIT_SECONDS))
    }

    private fun bounded(answered: HttpOutcome.Answered): String? =
        if (answered.body.size > RESPONSE_BYTES) null else answered.body.decodeToString()

    @Serializable
    private class MethodsBody(val methods: List<String>, val guest: Boolean)

    @Serializable
    private class ChallengeBody(val nonce: String, val expiresInSeconds: Int)

    @Serializable
    private class CredentialBody(val credential: String, val expiresInSeconds: Int, val subject: String)

    @Serializable
    private class SignedInBody(val deviceToken: String, val credential: String, val expiresInSeconds: Int, val subject: String, val guest: Boolean)

    @Serializable
    private class DeletedBody(val deleted: Boolean)

    @Serializable
    private class RefusalBody(val code: String, val retryAfterSeconds: Int? = null)

    companion object {
        /** A session answer is a few short strings; over this it is refused as a unit. */
        const val RESPONSE_BYTES = 16_384L

        /** Long enough for a sleeping database to wake and a message to be sent. */
        const val DEADLINE_MS = 20_000L
        private const val READ_LIMIT = RESPONSE_BYTES.toInt() + 1
        private const val MOST_SECONDS = 86_400
        private const val MOST_WAIT_SECONDS = 86_400
        private const val SUBJECT_LENGTH = 128
        private val NONCE = Regex("^[A-Za-z0-9_-]{43}$")
        private val json = Json { ignoreUnknownKeys = true }
        private val FAILED = AccountAnswer.Refused(AccountCode.SERVICE_FAILED)
        private val SERVICE_CODES: Map<String?, AccountCode> = listOf(
            AccountCode.SESSION_REQUIRED, AccountCode.CODE_INVALID, AccountCode.TOKEN_INVALID, AccountCode.METHOD_OFF,
            AccountCode.EMAIL_CODE_REQUIRED, AccountCode.TOO_MANY, AccountCode.MAIL_CAP, AccountCode.MAIL_UNAVAILABLE,
            AccountCode.FRESH_SIGN_IN_REQUIRED, AccountCode.REQUEST_INVALID, AccountCode.ACCOUNT_DELETING, AccountCode.SIGN_IN_OFF,
            AccountCode.PROVIDER_UNAVAILABLE,
        ).associateBy { it.name } + ("INVALID" to AccountCode.REQUEST_INVALID) // Apple's route says it so.
    }
}
