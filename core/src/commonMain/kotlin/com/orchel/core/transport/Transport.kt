package com.orchel.core.transport

import com.orchel.core.account.Person
import com.orchel.core.bundle.SigningKeys
import com.orchel.core.report.DeviceReport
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

/** Value-free transport failure codes; the only thing a failure path may show or log. */
enum class FailureCode {
    NETWORK,
    DEADLINE,
    UNAUTHORIZED,
    SERVER_ERROR,
    REDIRECT_REFUSED,
    OVERSIZED,
    MALFORMED,
    /** The egress guard refused a destination outside the configured origins; nothing was sent. */
    EGRESS_BLOCKED,
    /**
     * The service refused a handle: a navigation handle, or an action's load or position (another
     * session's, superseded, unknown or out of range; 422).
     */
    HANDLE_INVALID,
    /**
     * The app's backend refused a load its definition cannot answer (a field or a surface it lacks, a
     * request it does not take; 422): asking again is refused the same way.
     */
    LOAD_REFUSED,
    /** The app has no backend of its own, so what the screen needs cannot be asked for; nothing was sent. */
    NO_BACKEND,
    /** The screen has data and nobody is signed in to load it for; nothing was sent. */
    SIGN_IN_REQUIRED,
    /** The service refused an undo: the operation cannot be reversed now (422). */
    UNDO_UNAVAILABLE,
    /** The trust zone refused an action with a code of its own, carried in [Fetched.Failed.refusal] (422). */
    REFUSED,
}

sealed interface Fetched<out T> {
    data class Ok<T>(val value: T, val bytes: Int) : Fetched<T>
    /**
     * [refusal] is the free code of a [FailureCode.REFUSED]; it matches the contract's code pattern.
     * [has] is an [FailureCode.OVERSIZED] body's length in bytes when the server declared it
     * (`Content-Length`): the body itself is read only to one past the bound.
     */
    data class Failed(val code: FailureCode, val status: Int? = null, val refusal: String? = null, val has: Long? = null) : Fetched<Nothing>
}

/**
 * The app's backend, called directly (backend-direct, device-composes): one load per screen that has
 * data, the declared actions, and a wake. Every call but the wake is made for a [Person], whose
 * credential the transport takes from the app's [com.orchel.core.account.PeopleSource].
 */
interface AppBackend : ActionClient {
    /** How files go to it and come from it (app-files); null for a backend that takes and serves none. */
    val files: FileClient? get() = null

    /**
     * `POST /v1/surfaces/{surface}:load`: runs the surface's reads once and answers the values of the
     * fields asked with the id of the load, which handles and actions name.
     */
    suspend fun load(person: Person, surface: String, request: SurfaceLoadRequest): Fetched<SurfaceLoadAnswer>

    /**
     * `POST /wake`: the app is open, so a sleeping database may start. It carries no body, credential or
     * identifier, and nothing waits for it or is told how it went.
     */
    suspend fun wake()
}

/**
 * An app's declared actions in the trust zone (generic-actions, consequential-actions). A request
 * carries handles: an action name, a load id, a position, an operation id, a ticket and an idempotency
 * key, never a record field; and the action's declared arguments, what the person typed, in its body.
 */
interface ActionClient {
    suspend fun invoke(person: Person, request: ActionInvokeRequest): Fetched<ActionAnswer>
    suspend fun prepare(person: Person, request: ActionPrepareRequest): Fetched<ActionPrepareAnswer>
    suspend fun confirm(person: Person, request: ActionConfirmRequest): Fetched<ActionAnswer>
    suspend fun undo(person: Person, request: ActionUndoRequest): Fetched<ActionAnswer>
    suspend fun sessionState(person: Person): Fetched<SessionState>
}

/**
 * The exact bytes of a whole bundle document with its signature, as the native preview's render job
 * carries one ([com.orchel.core.bundle.BundleVerifier.verify]). A device never fetches or stores one:
 * it takes releases in parts ([SignedIndex]). [keyId] names the key that signed it.
 */
class SignedBundle(
    val ref: BundleRef,
    val bytes: ByteArray,
    val signature: ByteArray,
    val keyId: String = BaseProfile.Signing.KEY_ID,
)

/**
 * A release's signed index (`orchel.bundle-index/2`; bundle-parts-device) as the Registry served it:
 * the exact bytes, their signature (`X-Orchel-Signature`) and the id of the key that made it
 * (`X-Orchel-Key-Id`, the development key's when absent). Verified before anything is parsed.
 */
class SignedIndex(
    val ref: BundleRef,
    val bytes: ByteArray,
    val signature: ByteArray,
    val keyId: String = BaseProfile.Signing.KEY_ID,
)

/**
 * An environment's signed channel (`orchel.channel/2`; release-channel) as the Registry served it: the
 * exact bytes, their signature and the id of the key that made it, as a [SignedIndex] is. Verified
 * before anything is parsed.
 */
class SignedChannel(val bytes: ByteArray, val signature: ByteArray, val keyId: String = BaseProfile.Signing.KEY_ID)

/** Reads the Registry's origin: the channel, and the releases it names. Nothing is sent about a person. */
interface BundleClient {
    /** The environment this build follows (`development`, `staging` or `production`): the one the host names, fixed for the process. */
    val environment: String

    /**
     * The key this build shows the Registry with every channel and index it reads (`Orchel-Read-Key`;
     * release-trust): what is not in production is served to its own builds alone. Given once, by the
     * manager, from the build's pins; a client with no Registry has no use for it.
     */
    fun readWith(key: String) = Unit

    /** `GET /v1/channels/{environment}/{profile}`: the signed channel of [environment], at most one download. */
    suspend fun fetchChannel(profile: String): Fetched<SignedChannel>

    /**
     * `GET /v1/bundles/{profile}/{version}`: the signed index, at most one download; a longer one is
     * [FailureCode.OVERSIZED] (`BUNDLE_LIMIT` `indexBytes`).
     */
    suspend fun fetchIndex(ref: BundleRef): Fetched<SignedIndex>

    /**
     * `GET /v1/bundles/{profile}/parts/{sha256}`: a part's (or child index's) bytes, read to the
     * [bytes] the signed index states and no further: a longer body is [FailureCode.OVERSIZED]
     * (`BUNDLE_LIMIT` `partBytes`). The caller checks the hash.
     */
    suspend fun fetchPart(profile: String, sha256: String, bytes: Int): Fetched<ByteArray>

    /**
     * The Registry's keys document (`GET /v1/keys`; registry-signing-keys), read only when an index
     * or a channel names a key the app does not trust yet. Public data. A client that cannot reach it
     * answers a failure, and such an index is refused `BUNDLE_SIGNATURE`.
     */
    suspend fun fetchKeys(): Fetched<SigningKeys> = Fetched.Failed(FailureCode.EGRESS_BLOCKED)

    /**
     * `POST /v1/environments/{environment}/reports` (device-reports): what went wrong with a release or a
     * screen of [environment]. Tried once; nobody is told how it went. A client with no Registry sends nothing.
     */
    suspend fun report(report: DeviceReport) = Unit
}
