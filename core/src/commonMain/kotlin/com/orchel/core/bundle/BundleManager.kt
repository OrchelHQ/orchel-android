package com.orchel.core.bundle

import com.orchel.core.action.DeclaredActions
import com.orchel.core.diagnostics.AppEvent
import com.orchel.core.diagnostics.DiagnosticsSink
import com.orchel.core.pack.ResolvedPack
import com.orchel.core.profile.BaseProfile
import com.orchel.core.protocol.BundleRef
import com.orchel.core.protocol.ClientAdvertisement
import com.orchel.core.protocol.FlowDocument
import com.orchel.core.protocol.Template
import com.orchel.core.state.ScopeSet
import com.orchel.core.transport.BundleClient
import com.orchel.core.transport.Fetched
import com.orchel.core.transport.FindingReporter
import com.orchel.core.transport.Session
import com.orchel.core.transport.SignedBundle
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile
import com.orchel.core.platform.CoreLock
import com.orchel.core.platform.withLock

/** What one sync did. Value-free; the finding, if any, was reported by bundle reference. */
sealed interface SyncOutcome {
    /** The contract named no bundle, or the active one already. */
    data object Unchanged : SyncOutcome
    data class Activated(val ref: BundleRef) : SyncOutcome
    data class Refused(val ref: BundleRef, val finding: BundleFinding) : SyncOutcome
    data class Unavailable(val ref: BundleRef) : SyncOutcome
}

/**
 * Follows the Registry's current bundle through the session contract (hot-bundle-delivery,
 * decision 3): nothing is fetched while the active bundle is the current one; otherwise the
 * current one is fetched, verified off the main thread, validated and activated in one step, with
 * the previous bundle kept and serving meanwhile. `current` is followed newer or older, which is
 * what a rollback is. A bundle that does not verify or fit leaves the active one in place and is
 * reported to the service by reference. The host's [seed], if any, is what the app starts from when
 * nothing newer is stored; with neither, no definition can be accepted and the shell shows a neutral
 * failure.
 *
 * Bundles verify under the keys [trust] holds (registry-signing-keys): by default the development key
 * alone, as an app with no pins; a host built for a hosted project passes
 * `BundleTrust.fromPins(<its signing/keys.json>)`. A bundle naming a key not yet trusted makes the
 * manager read the Registry's keys document once ([BundleClient.fetchKeys]) and follow its
 * endorsements; the keys it learns are kept in the [store]'s folder and learned again, from the pins,
 * at [restore]. A failed read or a walk that does not reach the key is `BUNDLE_SIGNATURE`.
 */
class BundleManager(
    private val client: BundleClient,
    private val store: BundleStore,
    private val reporter: FindingReporter,
    private val diagnostics: DiagnosticsSink,
    private val trust: BundleTrust = BundleTrust.development(),
    private val advertisement: (BundleRef?) -> ClientAdvertisement = { BaseProfile.advertisement(it) },
    private val verify: (SignedBundle, ClientAdvertisement) -> BundleVerdict = { signed, advertised -> BundleVerifier.verify(signed, advertised, trust) },
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val seed: BundleSeed? = null,
    private val verifySeed: (BundleSeed, ClientAdvertisement) -> BundleVerdict = { shipped, advertised -> BundleVerifier.verifySeed(shipped, advertised, trust) },
) {
    @Volatile
    private var active: VerifiedBundle? = null

    @Volatile
    private var learnedRestored = false
    private val restoreLock = CoreLock()

    /** Learns again the keys the store kept, once, before anything is verified. */
    private fun restoreLearned() {
        if (learnedRestored) return
        restoreLock.withLock {
            if (learnedRestored) return
            trust.restoreLearned(store.learnedKeys())
            learnedRestored = true
        }
    }

    /** The bundle this device has active, as advertised at session open. */
    fun activeRef(): BundleRef? = active?.ref

    /** The active bundle's scope schemas; nothing is declared without one. */
    fun activeScopes(): ScopeSet = active?.scopes ?: ScopeSet.NONE

    /** The active bundle's flow; null means every navigate goes nowhere (FLOW_TARGET_UNKNOWN). */
    fun activeFlow(): FlowDocument? = active?.flow

    /** The active bundle's declared actions. */
    fun activeActions(): DeclaredActions = active?.actions ?: DeclaredActions.NONE

    /** The active bundle's style pack; null without one, and the host's fallback pack draws (style-packs). */
    fun activePack(): ResolvedPack? = active?.pack

    /** What this device advertises as its theme: the active pack's identity, or the base preset's (style-packs, decision 6). */
    fun activeTheme(): String = active?.pack?.id ?: BaseProfile.THEME

    /** The first template of the flow's root route, or of [route], for a screen no service composed; null without one. */
    fun installedTemplate(route: String? = null): Template? {
        val bundle = active ?: return null
        val flow = bundle.flow ?: return null
        return flow.routes[route ?: flow.root]?.templates?.firstOrNull()?.let(bundle::template)
    }

    /**
     * Reads the active bundle back from disk and verifies it again; a stored bundle that no longer
     * verifies is discarded, and the previous one tried. The seed starts the app when nothing stored
     * is as new: it lives in memory and is shipped again, so it is not stored. Call once at start,
     * before any session.
     */
    suspend fun restore(): BundleRef? = withContext(dispatcher) {
        restoreLearned()
        val stored = restoreStored()
        val shipped = seed?.let { own ->
            when (val verdict = verifySeed(own, advertisement(null))) {
                is BundleVerdict.Accepted -> verdict.bundle
                is BundleVerdict.Refused -> {
                    diagnostics.emit(AppEvent.BUNDLE_REFUSED, code = verdict.finding.name)
                    null
                }
            }
        }
        val keepStored = stored != null && (shipped == null || stored.ref.profile != shipped.ref.profile || stored.ref.version >= shipped.ref.version)
        active = if (keepStored) stored else shipped
        if (!keepStored && shipped != null) diagnostics.emit(AppEvent.BUNDLE_ACTIVATED)
        active?.ref
    }

    private fun restoreStored(): VerifiedBundle? {
        for (candidate in listOf(store.active(), store.previous())) {
            val signed = candidate ?: continue
            when (val verdict = verify(signed, advertisement(null))) {
                is BundleVerdict.Accepted -> return verdict.bundle
                is BundleVerdict.Refused -> {
                    diagnostics.emit(AppEvent.BUNDLE_REFUSED, code = verdict.finding.name)
                    if (signed.ref == store.activeRef()) store.discardActive()
                }
            }
        }
        return null
    }

    /** Brings the device to the bundle the session contract names, if it is not the active one. */
    suspend fun sync(session: Session): SyncOutcome {
        val current = session.contract.bundle ?: return SyncOutcome.Unchanged
        if (current == active?.ref) return SyncOutcome.Unchanged
        val signed = when (val fetched = client.fetchBundle(current)) {
            is Fetched.Ok -> fetched.value
            is Fetched.Failed -> {
                diagnostics.emit(AppEvent.BUNDLE_UNAVAILABLE, code = fetched.code.name)
                reporter.reportBundle(session, current, "BUNDLE_UNAVAILABLE")
                return SyncOutcome.Unavailable(current)
            }
        }
        if (!trusted(signed.keyId)) return refuse(session, current, BundleFinding.BUNDLE_SIGNATURE)
        return when (val verdict = withContext(dispatcher) { verify(signed, advertisement(active?.ref)) }) {
            is BundleVerdict.Refused -> refuse(session, current, verdict.finding)
            is BundleVerdict.Accepted -> {
                withContext(dispatcher) { store.activate(signed) }
                active = verdict.bundle
                diagnostics.emit(AppEvent.BUNDLE_ACTIVATED)
                SyncOutcome.Activated(current)
            }
        }
    }

    /**
     * Whether [keyId] is trusted, reading the keys document once when it is not yet: the walk's keys
     * are kept only when it reaches [keyId].
     */
    private suspend fun trusted(keyId: String): Boolean {
        withContext(dispatcher) { restoreLearned() }
        if (trust.trusts(keyId)) return true
        val document = when (val fetched = client.fetchKeys()) {
            is Fetched.Ok -> fetched.value
            is Fetched.Failed -> return false
        }
        return withContext(dispatcher) {
            trust.follow(document, keyId).also { reached -> if (reached) store.keepLearnedKeys(trust.learnedDocument()) }
        }
    }

    private suspend fun refuse(session: Session, ref: BundleRef, finding: BundleFinding): SyncOutcome {
        diagnostics.emit(AppEvent.BUNDLE_REFUSED, code = finding.name)
        reporter.reportBundle(session, ref, finding.name)
        return SyncOutcome.Refused(ref, finding)
    }
}
