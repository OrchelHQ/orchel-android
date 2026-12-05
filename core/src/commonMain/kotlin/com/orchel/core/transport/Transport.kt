package com.orchel.core.transport

import com.orchel.core.bundle.SigningKeys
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
import com.orchel.core.protocol.NavigationHandle
import com.orchel.core.protocol.SessionContract
import com.orchel.core.protocol.SessionState
import kotlinx.coroutines.flow.StateFlow

/**
 * An authenticated fixture session. The token never leaves the transport layer. [expiresInSeconds]
 * is the lifetime the service granted when it issued the session, if it said. [ref] is the
 * session's non-secret reference, which every definition of the session must carry, and
 * [contract] what the service agreed to compose within when the session opened.
 */
data class Session(
    val token: String,
    val subject: String,
    val expiresInSeconds: Int? = null,
    val ref: String,
    val contract: SessionContract,
) {
    override fun toString(): String = "Session(subject=$subject, ref=$ref)"
}

/** Value-free transport failure codes; the only thing a failure path may show or log. */
enum class FailureCode {
    NETWORK,
    DEADLINE,
    UNAUTHORIZED,
    SERVER_ERROR,
    REDIRECT_REFUSED,
    OVERSIZED,
    MALFORMED,
    /** The service refused the session or the composition as incompatible with this build (409). */
    INCOMPATIBLE,
    /** The egress guard refused a destination outside the configured origin; nothing was sent. */
    EGRESS_BLOCKED,
    /**
     * The service refused a handle: a navigation handle, or an action's load or position (another
     * session's, superseded, unknown or out of range; 422).
     */
    HANDLE_INVALID,
    /** The service refused an undo: the operation cannot be reversed now (422). */
    UNDO_UNAVAILABLE,
    /** The trust zone refused an action with a code of its own, carried in [Fetched.Failed.refusal] (422). */
    REFUSED,
}

sealed interface Fetched<out T> {
    data class Ok<T>(val value: T, val bytes: Int) : Fetched<T>
    /** [refusal] is the free code of a [FailureCode.REFUSED]; it matches the contract's code pattern. */
    data class Failed(val code: FailureCode, val status: Int? = null, val refusal: String? = null) : Fetched<Nothing>
}

interface SessionProvider {
    val session: StateFlow<Session?>
    /** Opens a session, advertising the build and [bundle], the one the device has active. */
    suspend fun signIn(subject: String, bundle: BundleRef? = null, theme: String = BaseProfile.THEME): Fetched<Session>
    fun signOut()

    /**
     * Reinstates a session the host kept across process death (persistence-and-restoration). No
     * request is made; the first one that uses it is checked by the service like any other.
     */
    fun restore(session: Session)
}

interface CompositionClient {
    /** Any route's [surface], with the route's [handle] when it takes one, and the host's [scenario]. */
    suspend fun fetchSurface(
        session: Session,
        surface: String,
        handle: NavigationHandle?,
        scenario: String?,
        requestId: String,
    ): Fetched<CompositionEnvelope>
}

/**
 * An app's declared actions in the trust zone (generic-actions, consequential-actions). A request
 * carries handles: an action name, a load id, a position, an operation id, a ticket and an idempotency
 * key, never a record field; and the action's declared arguments, what the person typed, in its body.
 */
interface ActionClient {
    suspend fun invoke(session: Session, request: ActionInvokeRequest): Fetched<ActionAnswer>
    suspend fun prepare(session: Session, request: ActionPrepareRequest): Fetched<ActionPrepareAnswer>
    suspend fun confirm(session: Session, request: ActionConfirmRequest): Fetched<ActionAnswer>
    suspend fun undo(session: Session, request: ActionUndoRequest): Fetched<ActionAnswer>
    suspend fun sessionState(session: Session): Fetched<SessionState>
}

interface BindingResolver {
    suspend fun resolve(session: Session, request: BindingResolveRequest): Fetched<BindingResolveResponse>
}

/** Reports a rejected definition by load id, or a refused bundle by reference, with its finding code (FR-K-17). */
interface FindingReporter {
    suspend fun report(session: Session, loadId: String, code: String): Fetched<Unit>
    suspend fun reportBundle(session: Session, bundle: BundleRef, code: String): Fetched<Unit>
}

/**
 * The exact bytes the Registry served for a bundle, with their signature; verified before parsing.
 * [keyId] names the key that signed it (`X-Orchel-Key-Id`; registry-signing-keys), the development
 * key's when the Registry sent none.
 */
class SignedBundle(
    val ref: BundleRef,
    val bytes: ByteArray,
    val signature: ByteArray,
    val keyId: String = BaseProfile.Signing.KEY_ID,
)

/** Fetches a bundle version from the Registry origin. No session: bundles hold no personal data. */
interface BundleClient {
    suspend fun fetchBundle(ref: BundleRef): Fetched<SignedBundle>

    /**
     * The Registry's keys document (`GET /v1/keys`; registry-signing-keys), read only when a bundle
     * names a key the app does not trust yet. Public data, no session. A client that cannot reach it
     * answers a failure, and such a bundle is refused `BUNDLE_SIGNATURE`.
     */
    suspend fun fetchKeys(): Fetched<SigningKeys> = Fetched.Failed(FailureCode.EGRESS_BLOCKED)
}
