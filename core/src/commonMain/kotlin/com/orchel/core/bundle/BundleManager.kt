package com.orchel.core.bundle

import com.orchel.core.action.DeclaredActions
import com.orchel.core.diagnostics.AppEvent
import com.orchel.core.diagnostics.DiagnosticsSink
import com.orchel.core.flow.Availability
import com.orchel.core.flow.KeptAvailability
import com.orchel.core.pack.ResolvedPack
import com.orchel.core.platform.Base64Standard
import com.orchel.core.platform.CoreLock
import com.orchel.core.platform.IOException
import com.orchel.core.platform.withLock
import com.orchel.core.profile.BaseProfile
import com.orchel.core.protocol.BundleRef
import com.orchel.core.protocol.ClientAdvertisement
import com.orchel.core.protocol.FlowDocument
import com.orchel.core.protocol.SessionContract
import com.orchel.core.protocol.Template
import com.orchel.core.state.ScopeSet
import com.orchel.core.transport.BundleClient
import com.orchel.core.transport.FailureCode
import com.orchel.core.transport.Fetched
import com.orchel.core.transport.FindingReporter
import com.orchel.core.transport.Session
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile

/** What one sync did. Value-free; the finding, if any, was reported by bundle reference. */
sealed interface SyncOutcome {
    /** The contract named no bundle, or the active one already. */
    data object Unchanged : SyncOutcome
    data class Activated(val ref: BundleRef) : SyncOutcome
    data class Refused(val ref: BundleRef, val finding: BundleFinding) : SyncOutcome

    /** The index, or the part at [part] (its position in the index), did not arrive; the parts already checked are kept for the next try. */
    data class Unavailable(val ref: BundleRef, val part: Int? = null) : SyncOutcome
}

/**
 * Follows the Registry's current release through the session contract (bundle-parts-device; the
 * twenty-eighth decision, D2, D3 and D5): a release is a signed index over parts named by their hash
 * (`format.md` of bundle-parts-contract).
 *
 * **Delivery.** When the contract names a version that is not active, the manager takes its index from
 * the store or the baseline when held (a rollback makes no request), otherwise fetches it and checks
 * its signature; then it fetches only the parts neither the store nor the [baseline] holds, a few at
 * once, each read to its stated bytes, hashed, schema-checked, staged and only then given its name. A
 * part that fails is tried once more. When every part is held the release passes the whole check off
 * the main thread while the current one serves, streaming one part at a time (its head by the head
 * rules, then each screens part's templates, then its flow; [check]), and the switch is one write of
 * `state.json`. The previous version's parts are kept; parts no kept version uses are deleted.
 *
 * **Start** ([restore]): the version last switched to, if held whole and verified; else the previous;
 * else the baseline, which a stored version older than it never shadows unless the Registry named that
 * version over this same baseline (a deliberate rollback). A switched-to version is pending until a
 * first screen draws from it ([drawn]); after two starts that drew nothing the previous one is back and
 * that version is refused (`BUNDLE_START`) until the Registry names another.
 *
 * **Opening a release** (lazy-release; the bundled-screens design, section 8): a start reads only what
 * the first screen needs: the index (its signature, its child indexes), the shared parts, this
 * platform's pack, the icons parts and the screens part holding the root's template, each checked
 * against its hash as it is read; every other part is only seen to be held at its stated length. The
 * head passes the head rules; any other template is read from its part when first asked for
 * ([VerifiedBundle.template]), a few parts kept open at once ([openParts]). The rest of the whole check
 * runs once per release, after the first screen has drawn ([drawn]), off the main thread and part by
 * part; its answer is kept in the store by the signed index's hash, so a release that passed is not
 * checked again. A part or template that fails, on opening or in that check, is reported and the
 * release refused from the next start, which steps down to the previous version or the baseline.
 *
 * Indexes verify under the keys [trust] holds (registry-signing-keys): by default the development key
 * alone; a hosted project's host passes `BundleTrust.fromPins(<its signing/keys.json>)`. An index
 * naming a key not yet trusted makes the manager read the Registry's keys document once and follow its
 * endorsements; learned keys are kept in the [store]'s folder and learned again at [restore].
 *
 * The [store]'s folder is the SDK's, never the host's (Android's shell: `bundleStore(context)`; iOS:
 * the bridge's own). [check] is the whole-bundle rules; tests may hold an edited document to their own.
 */
class BundleManager(
    private val client: BundleClient,
    private val store: BundleStore,
    private val reporter: FindingReporter,
    private val diagnostics: DiagnosticsSink,
    private val trust: BundleTrust = BundleTrust.development(),
    private val baseline: BundleBaseline? = null,
    private val advertisement: (BundleRef?) -> ClientAdvertisement = { BaseProfile.advertisement(it) },
    private val check: ReleaseChecks = BundleVerifier,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    /** How many parts are fetched at once. */
    private val concurrency: Int = 4,
    /** How many screens parts are kept open at once (lazy-release). */
    private val openParts: Int = ReleaseScreens.OPEN_PARTS,
) {
    @Volatile
    private var active: VerifiedBundle? = null

    /** The version that has not drawn a screen yet, while it is the active one. */
    @Volatile
    private var pendingVersion: Int? = null

    private val mutex = Mutex()
    private val restoreLock = CoreLock()

    @Volatile
    private var learnedRestored = false

    /** The baseline's release once read and verified; read once per process. */
    private var baselineRead = false
    private var baselineRelease: IndexedRelease? = null
    private val reportedStart = mutableSetOf<Int>()

    private val platform: String get() = advertisement(null).sdk.platform

    /** The bundle this device has active, as advertised at session open (`ClientAdvertisement.bundle`). */
    fun activeRef(): BundleRef? = active?.ref

    /** The active bundle itself, for tests that read its templates. */
    internal fun activeBundle(): VerifiedBundle? = active

    /** The active bundle's scope schemas; nothing is declared without one. */
    fun activeScopes(): ScopeSet = active?.scopes ?: ScopeSet.NONE

    /** The active bundle's flow; null means every navigate goes nowhere (FLOW_TARGET_UNKNOWN). */
    fun activeFlow(): FlowDocument? = active?.flow

    /** The active bundle's declared actions. */
    fun activeActions(): DeclaredActions = active?.actions ?: DeclaredActions.NONE

    /** The active bundle's style pack; null without one, and the host's fallback pack draws (style-packs). */
    fun activePack(): ResolvedPack? = active?.pack

    /**
     * The active release's icons (sdk-icons-from-data): its roles and every icon its templates name,
     * from its icons parts; null with no release, and then no icon draws.
     */
    fun activeIcons(): com.orchel.core.icons.ReleaseIcons? = active?.icons

    /**
     * The picture `orchel-asset://[name]` names in the active release (release-pictures): its type,
     * scale and whole hash, from the index alone; null when the release carries none by that name.
     */
    fun activePicture(name: String): ReleasePicture? = active?.screens?.release?.pictures?.get(name)

    /**
     * The bytes of the active release's picture [name] whose whole hash is [sha256], read from the store
     * or the baseline, joined and checked (its hash and its type); null when the active release no longer
     * carries that picture or it fails. Reads files: call it off the main thread.
     */
    fun pictureBytes(name: String, sha256: String): ByteArray? {
        val screens = active?.screens ?: return null
        if (screens.release.pictures[name]?.sha256 != sha256) return null
        return screens.picture(name)
    }

    /** What this device advertises as its theme: the active pack's identity, or the base preset's (style-packs, decision 6). */
    fun activeTheme(): String = active?.pack?.id ?: BaseProfile.THEME

    /** The first template of the flow's root route, or of [route], for a screen no service composed; null without one. */
    fun installedTemplate(route: String? = null): Template? {
        val bundle = active ?: return null
        val flow = bundle.flow ?: return null
        return flow.routes[route ?: flow.root]?.templates?.firstOrNull()?.let(bundle::template)
    }

    /**
     * The screens of [route] of the active flow this build cannot draw, each template id to the
     * components it lacks (native-components, D5), when none of the route's templates is drawable;
     * null when one is, or with no active release or no such route. Such a route is shown as "Update
     * the app to use this", with no load.
     */
    fun routeLacking(route: String): Map<String, List<String>>? {
        val bundle = active ?: return null
        val templates = bundle.flow?.routes?.get(route)?.templates?.takeIf { it.isNotEmpty() } ?: return null
        val lacking = templates.associateWith { bundle.lacking(it) }
        return lacking.takeIf { all -> all.values.all { it.isNotEmpty() } }
    }

    // ---- availability (screen-availability) -----------------------------------------------------

    /** The server's answer about which routes are off, read at [restore]; changed on the shell's thread. */
    @Volatile
    private var availability: KeptAvailability? = null
    private val availabilityWrites = Mutex()

    /** The form under which [route] of the active flow is off now, or null when it is on ([Availability.offForm]). */
    fun offForm(route: String): String? = Availability.offForm(activeFlow(), route, availability, activeRef()?.version)

    /** Every route of the active flow that is off now, with its form. */
    fun offRoutes(): Map<String, String> = Availability.offRoutes(activeFlow(), availability, activeRef()?.version)

    /**
     * A session opened under [contract] while [version] was the release the server composed from: its
     * `off` is the answer from now on; one that carries none leaves the kept answer alone, unless that
     * was heard in another environment. In memory at once; [keepAvailability] writes it.
     */
    fun heardAvailability(contract: SessionContract, version: Int?) {
        availability = Availability.heard(availability, contract, version)
    }

    /** A load of [route] was refused `ROUTE_OFF` in [environment]: the route is off from now on. In memory at once; [keepAvailability] writes it. */
    fun routeRefused(route: String, environment: String?) {
        availability = Availability.refused(availability, route, environment)
    }

    /** Writes the answer as it is held now beside the state, in one rename; a write that fails leaves the one in memory. */
    suspend fun keepAvailability() {
        withContext(dispatcher) {
            availabilityWrites.withLock {
                try {
                    store.keepAvailability(availability?.let(Availability::encode))
                } catch (_: IOException) {
                    // The volume is full: the answer holds for this process, and the next session open writes it again.
                }
            }
        }
    }

    /** Learns again the keys the store kept, once, before anything is verified. */
    private fun restoreLearned() {
        if (learnedRestored) return
        restoreLock.withLock {
            if (learnedRestored) return
            trust.restoreLearned(store.learnedKeys())
            learnedRestored = true
        }
    }

    // ---- start ------------------------------------------------------------------------------------

    /**
     * Chooses what the app starts from, by the ladder above, verifying it again; a stored version that
     * no longer verifies is dropped and the next tried. Call once at start, before any session.
     */
    suspend fun restore(): BundleRef? = mutex.withLock {
        withContext(dispatcher) {
            restoreLearned()
            availability = store.availability()?.let(Availability::decode)
            val base = baseline()
            val baseVersion = base?.index?.version
            val initial = store.state()
            var state = initial
            state.pending?.let { pending ->
                state = when {
                    pending.version != state.active -> state.copy(pending = null)
                    pending.starts >= MAX_FAILED_STARTS -> {
                        // Two runs had it active and drew nothing: back to the previous, and not again until another is named.
                        diagnostics.emit(AppEvent.BUNDLE_REFUSED, BundleFinding.BUNDLE_START.name)
                        state.copy(active = state.previous, previous = null, pending = null, refused = pending.version)
                    }
                    else -> state.copy(pending = pending.copy(starts = pending.starts + 1))
                }
            }
            var chosen: VerifiedBundle? = null
            for (version in listOfNotNull(state.active, state.previous).distinct()) {
                if (version == state.refused) continue
                // Never below the baseline, unless the Registry named this version over this same baseline.
                if (baseVersion != null && version < baseVersion && state.chosen != BundleState.Chosen(version, baseVersion)) continue
                when (val loaded = load(state.profile, version, null)) {
                    is Loaded.Ok -> {
                        chosen = loaded.bundle
                        break
                    }
                    is Loaded.Missing -> state = state.without(version)
                    is Loaded.Refused -> {
                        loaded.refusal?.let { diagnostics.emitRefusal(AppEvent.BUNDLE_REFUSED, it.finding.name, it.detail) }
                        if (version != baseVersion) store.dropIndex(version)
                        state = state.without(version)
                    }
                }
            }
            if (chosen == null && base != null) {
                when (val loaded = load(base.index.profile, base.index.version, null)) {
                    is Loaded.Ok -> {
                        chosen = loaded.bundle
                        diagnostics.emit(AppEvent.BUNDLE_ACTIVATED)
                    }
                    is Loaded.Missing -> diagnostics.emit(AppEvent.BUNDLE_UNAVAILABLE, FailureCode.MALFORMED.name)
                    is Loaded.Refused -> loaded.refusal?.let { diagnostics.emitRefusal(AppEvent.BUNDLE_REFUSED, it.finding.name, it.detail) }
                }
            }
            active = chosen
            pendingVersion = state.pending?.version?.takeIf { it == chosen?.ref?.version }
            if (state != initial) store.writeState(state)
            collect(state)
            chosen?.ref
        }
    }

    /**
     * A first screen drew from the active bundle: a pending version has proved it starts. Cheap when
     * nothing is pending; the shell calls it each time a screen is committed.
     */
    suspend fun drawn() {
        pendingVersion?.let { version ->
            mutex.withLock {
                if (pendingVersion == version && active?.ref?.version == version) {
                    withContext(dispatcher) {
                        val state = store.state()
                        if (state.pending?.version == version) store.writeState(state.copy(pending = null))
                    }
                    pendingVersion = null
                }
            }
        }
        checkActive()
    }

    /**
     * The rest of the active release's whole check, once per release (lazy-release): after a first
     * screen has drawn, off the main thread, streaming part by part; it suspends its caller until it
     * ends. Its answer is kept by the release's index hash; a refusal is reported and the release is
     * stepped down from at the next start.
     */
    private suspend fun checkActive() {
        val bundle = active ?: return
        val screens = bundle.screens ?: return
        if (!screens.claim()) return
        when (val outcome = withContext(dispatcher) { screens.check(bundle, refetch = false) }) {
            ScreensCheck.Passed -> withContext(dispatcher) {
                screens.markChecked()
                screens.release.digest?.let { store.keepChecked(it, passed = true) }
            }
            is ScreensCheck.Refused -> withContext(dispatcher) { screens.fail(outcome.refusal) }
            ScreensCheck.Damaged -> screens.release()
        }
    }

    // ---- delivery ---------------------------------------------------------------------------------

    /** Brings the device to the release the session contract names, if it is not the active one. */
    suspend fun sync(session: Session): SyncOutcome = mutex.withLock {
        val current = session.contract.bundle ?: return SyncOutcome.Unchanged
        val base = withContext(dispatcher) { baseline() }
        val initial = withContext(dispatcher) { store.state() }
        // The Registry's choice and the baseline it was made over; a refusal lasts until another version is named.
        val state = initial.copy(
            chosen = BundleState.Chosen(current.version, base?.index?.version),
            refused = initial.refused?.takeIf { it == current.version },
        )
        if (state != initial) withContext(dispatcher) { store.writeState(state) }
        if (current == active?.ref) return SyncOutcome.Unchanged
        if (current.version == state.refused) {
            if (reportedStart.add(current.version)) reporter.reportBundle(session, current, BundleFinding.BUNDLE_START.name)
            return SyncOutcome.Refused(current, BundleFinding.BUNDLE_START)
        }
        try {
            deliver(session, current, state)
        } catch (full: StorageFull) {
            refuse(session, current, storage(full.most, null))
        }
    }

    private suspend fun deliver(session: Session, current: BundleRef, state: BundleState): SyncOutcome {
        val release = when (val held = withContext(dispatcher) { heldIndex(current.profile, current.version) }) {
            is Held.Release -> held.release
            Held.None -> when (val fetched = fetchIndex(session, current)) {
                is Fetch.Got -> fetched.release
                is Fetch.Done -> return fetched.outcome
            }
        }
        val needed = release.needed(platform)
        withContext(dispatcher) { store.dropStagedExcept(release.hashes(platform)) }
        val inBaseline = baselineRelease?.hashes(platform).orEmpty()
        repeat(2) {
            val missing = withContext(dispatcher) { needed.filter { (_, part) -> part.sha256 !in inBaseline && !store.holds(part.sha256) } }
            val need = missing.sumOf { it.value.bytes }
            val free = store.freeBytes()
            if (missing.isNotEmpty() && free != null && need > free) return refuse(session, current, storage(free, need))
            fetchParts(current.profile, missing)?.let { failed -> return outcomeOf(failed, session, current) }
            // The whole check before the switch, off the main thread and streaming, while the current one serves.
            when (val opened = withContext(dispatcher) { open(release, advertisement(active?.ref), whole = true) }) {
                // A held part did not hash when read back: it was deleted; fetch it once more.
                is Opened.Damaged -> return@repeat
                is Opened.Refused -> {
                    withContext(dispatcher) { if (current.version != state.active && current.version != state.previous) store.dropIndex(current.version) }
                    return refuse(session, current, opened.refusal)
                }
                is Opened.Ok -> return switch(current, release, opened.bundle, state)
            }
        }
        return unavailable(session, current, null, FailureCode.MALFORMED)
    }

    /** The release passed its whole check: the switch, one write of `state.json`, and its check remembered. */
    private suspend fun switch(current: BundleRef, release: IndexedRelease, bundle: VerifiedBundle, state: BundleState): SyncOutcome {
        withContext(dispatcher) {
            store.commit(release.hashes(platform))
            release.digest?.let { store.keepChecked(it, passed = true) }
            val previous = active?.ref?.version?.takeIf { it != current.version } ?: state.previous
            val next = state.copy(
                profile = current.profile,
                active = current.version,
                previous = previous,
                pending = BundleState.Pending(current.version, 1),
            )
            store.writeState(next)
            collect(next)
        }
        active = bundle
        pendingVersion = current.version
        diagnostics.emit(AppEvent.BUNDLE_ACTIVATED)
        return SyncOutcome.Activated(current)
    }

    private sealed interface Fetch {
        class Got(val release: IndexedRelease) : Fetch
        class Done(val outcome: SyncOutcome) : Fetch
    }

    /** The index from the Registry: signature, shape, kept; then its child indexes, held or fetched. */
    private suspend fun fetchIndex(session: Session, current: BundleRef): Fetch {
        val signed = when (val fetched = client.fetchIndex(current)) {
            is Fetched.Ok -> fetched.value
            is Fetched.Failed -> return Fetch.Done(
                if (fetched.code == FailureCode.OVERSIZED) refuse(session, current, BundleParts.indexLimit(fetched.has))
                else unavailable(session, current, null, fetched.code),
            )
        }
        val signature = PartRefusal(BundleFinding.BUNDLE_SIGNATURE, BundleRefusal(BundleRule.SIGNATURE, ""))
        if (!trusted(signed.keyId)) return Fetch.Done(refuse(session, current, signature))
        if (!withContext(dispatcher) { BundleParts.signed(signed.bytes, signed.signature, signed.keyId, trust) }) return Fetch.Done(refuse(session, current, signature))
        val index = when (val parsed = BundleParts.index(current, signed.bytes)) {
            is BundleParts.Result.Ok -> parsed.value
            is BundleParts.Result.Failed -> return Fetch.Done(refuse(session, current, parsed.refusal))
        }
        withContext(dispatcher) { store.keepIndex(current.version, StoredIndex(signed.bytes, signed.signature, signed.keyId)) }
        val children = try {
            children(index, BundleParts.hash(signed.bytes), fetch = true)
        } catch (missing: ChildUnavailable) {
            return Fetch.Done(unavailable(session, current, null, missing.code))
        }
        return when (val release = children) {
            is BundleParts.Result.Ok -> Fetch.Got(release.value)
            is BundleParts.Result.Failed -> Fetch.Done(refuse(session, current, release.refusal))
        }
    }

    /** A part that could not be made held, at [position]: unavailable ([code]), or a refusal of the release. */
    private class PartFailure(val position: Int, val code: FailureCode?, val refusal: PartRefusal?)

    /** A child index that did not arrive. */
    private class ChildUnavailable(val code: FailureCode) : Exception()

    private suspend fun outcomeOf(failure: PartFailure, session: Session, ref: BundleRef): SyncOutcome =
        failure.refusal?.let { refuse(session, ref, it) } ?: unavailable(session, ref, failure.position, failure.code ?: FailureCode.NETWORK)

    /**
     * Fetches [missing] a few at once, each tried twice: read to its stated bytes, length, hash and
     * schema checked, then staged. Null when every one is held; otherwise the failure to report: a
     * refusal of the release before a part that did not arrive, the first by position.
     */
    private suspend fun fetchParts(profile: String, missing: List<IndexedValue<IndexPart>>): PartFailure? {
        if (missing.isEmpty()) return null
        val permits = Semaphore(concurrency.coerceAtLeast(1))
        val failures = coroutineScope {
            missing.map { (position, part) ->
                async { permits.withPermit { fetchPart(profile, position, part) } }
            }.awaitAll().filterNotNull()
        }
        return failures.filter { it.refusal != null }.minByOrNull { it.position } ?: failures.minByOrNull { it.position }
    }

    private suspend fun fetchPart(profile: String, position: Int, part: IndexPart): PartFailure? {
        var failure: PartFailure? = null
        repeat(2) {
            failure = when (val fetched = client.fetchPart(profile, part.sha256, part.bytes.toInt())) {
                is Fetched.Failed ->
                    if (fetched.code == FailureCode.OVERSIZED) PartFailure(position, null, BundleParts.partLimit(position, part.bytes, fetched.has))
                    else PartFailure(position, fetched.code, null)
                is Fetched.Ok -> {
                    val refusal = withContext(dispatcher) { BundleParts.checked(position, part, fetched.value) }
                    if (refusal == null) {
                        withContext(dispatcher) { store.stage(part.sha256, fetched.value) }
                        return null
                    }
                    PartFailure(position, null, refusal)
                }
            }
        }
        return failure
    }

    // ---- reading what is held ---------------------------------------------------------------------

    private sealed interface Held {
        data object None : Held
        class Release(val release: IndexedRelease) : Held
    }

    /**
     * The index of [version], held: kept in the store (its signature checked again under the key it
     * names) or the baseline's own. A kept index that no longer verifies is dropped.
     */
    private suspend fun heldIndex(profile: String?, version: Int): Held {
        restoreLearned()
        store.index(version)?.let { kept ->
            val ref = profile?.let { BundleRef(it, version) }
            val index = if (BundleParts.signed(kept.bytes, kept.signature, kept.keyId, trust)) {
                (BundleParts.index(ref, kept.bytes) as? BundleParts.Result.Ok)?.value
            } else {
                null
            }
            if (index != null) {
                return when (val release = children(index, BundleParts.hash(kept.bytes), fetch = false)) {
                    is BundleParts.Result.Ok -> Held.Release(release.value)
                    is BundleParts.Result.Failed -> Held.None
                }
            }
            store.dropIndex(version)
        }
        val base = baselineRelease ?: return Held.None
        return if (base.index.version == version && (profile == null || base.index.profile == profile)) Held.Release(base) else Held.None
    }

    /**
     * [index] with its child indexes read: held in the store or the baseline, or, when [fetch], from the
     * Registry, each checked by its hash and staged.
     */
    private suspend fun children(index: BundleIndex, digest: String?, fetch: Boolean): BundleParts.Result<IndexedRelease> =
        BundleParts.withChildren(index, digest) { position, ref ->
            val held = heldBytes(ref.sha256, ref.bytes)
            if (held != null) return@withChildren BundleParts.Result.Ok(held)
            if (!fetch) return@withChildren BundleParts.Result.Failed(BundleParts.wrongPart(position, "indexes"))
            when (val fetched = client.fetchPart(index.profile, ref.sha256, ref.bytes.toInt())) {
                is Fetched.Failed ->
                    if (fetched.code == FailureCode.OVERSIZED) BundleParts.Result.Failed(BundleParts.partLimit(position, ref.bytes, fetched.has, "indexes"))
                    else throw ChildUnavailable(fetched.code)
                is Fetched.Ok -> {
                    if (fetched.value.size.toLong() == ref.bytes && BundleParts.hash(fetched.value) == ref.sha256) {
                        withContext(dispatcher) { store.stage(ref.sha256, fetched.value) }
                    }
                    BundleParts.Result.Ok(fetched.value)
                }
            }
        }

    /** A held part's bytes, from the store or the baseline, read to its stated bytes plus one. */
    private fun heldBytes(sha256: String, bytes: Long): ByteArray? =
        store.part(sha256, bytes) ?: baseline?.read(BundleBaseline.part(sha256), bytes.toInt())

    private sealed interface Opened {
        class Ok(val bundle: VerifiedBundle) : Opened
        class Refused(val refusal: PartRefusal) : Opened

        /** A kept part did not hash when read back: it was deleted, so it is fetched again. */
        data object Damaged : Opened
    }

    /** A held part's bytes, from the store or the baseline, read to its stated bytes plus one. */
    private fun heldPart(part: IndexPart): HeldPart? =
        store.part(part.sha256, part.bytes)?.let { HeldPart(it, kept = true) }
            ?: baseline?.read(BundleBaseline.part(part.sha256), part.bytes.toInt())?.let { HeldPart(it, kept = false) }

    /**
     * [release] opened (lazy-release): its shared, pack and icons parts read, checked against their
     * hash and decoded once, merged and judged by the head rules ([ReleaseChecks.head]) for a build
     * that [advertised] what it supports. With [whole] (the check before a switch) every screens part
     * follows, one at a time, each template judged and dropped, then the flow; otherwise only the part
     * holding the root's template, and the rest when drawn or reached by the background check. A kept
     * part that fails its hash is deleted ([Opened.Damaged]); one the baseline carries refuses the
     * release, as does any part that is not one of its kind.
     */
    private fun open(release: IndexedRelease, advertised: ClientAdvertisement, whole: Boolean): Opened {
        val head = BundleParts.Head(release, platform)
        var damaged = false
        for ((position, part) in release.needed(platform)) {
            // Screens parts are read when drawn and pictures when shown or by the whole check; each is seen held at its length.
            if (part.kind == BundleIndex.SCREENS || part.kind == BundleIndex.MEDIA) continue
            val held = heldPart(part) ?: return Opened.Refused(BundleParts.wrongPart(position))
            if (!BundleParts.intact(part, held.bytes)) {
                if (!held.kept) return Opened.Refused(BundleParts.wrongPart(position))
                store.discardPart(part.sha256)
                damaged = true
                continue
            }
            if (damaged) continue
            when (val decoded = BundleParts.decode(position, part, held.bytes)) {
                is BundleParts.Result.Ok -> head.add(position, decoded.value)?.let { return Opened.Refused(it) }
                is BundleParts.Result.Failed -> return Opened.Refused(decoded.refusal)
            }
        }
        if (damaged && !whole) return Opened.Damaged
        val document = when (val made = head.document()) {
            is BundleParts.Result.Ok -> made.value
            is BundleParts.Result.Failed -> return if (damaged) Opened.Damaged else Opened.Refused(made.refusal)
        }
        val judged = when (val verdict = check.head(release.ref, document, advertised)) {
            is BundleVerdict.Refused -> return if (damaged) Opened.Damaged else Opened.Refused(PartRefusal(verdict.finding, verdict.detail ?: BundleRefusal(BundleRule.SCHEMA, "")))
            is BundleVerdict.Accepted -> verdict.bundle
        }
        val screens = ReleaseScreens(release, ::heldPart, store::discardPart, check, { refusal -> refusedOpening(release, refusal) }, openParts)
        val bundle = judged.opening(screens)
        if (whole) {
            return when (val checked = screens.check(bundle, refetch = true)) {
                ScreensCheck.Passed -> if (damaged) Opened.Damaged else Opened.Ok(bundle.also { screens.markChecked() })
                ScreensCheck.Damaged -> Opened.Damaged
                is ScreensCheck.Refused -> if (damaged) Opened.Damaged else Opened.Refused(checked.refusal)
            }
        }
        val root = bundle.flow?.let { flow -> flow.routes[flow.root]?.templates?.firstOrNull() }
        return when (val opened = root?.let { screens.preload(bundle, it) }) {
            null, is PartOpen.Ok -> Opened.Ok(bundle)
            is PartOpen.Damaged -> Opened.Damaged
            is PartOpen.Refused -> Opened.Refused(opened.refusal)
        }
    }

    /** A part or template of an opened release failed when it was read: reported, and the release refused from the next start. */
    private fun refusedOpening(release: IndexedRelease, refusal: PartRefusal) {
        diagnostics.emitRefusal(AppEvent.BUNDLE_REFUSED, refusal.finding.name, refusal.detail)
        release.digest?.let { store.keepChecked(it, passed = false) }
    }

    private sealed interface Loaded {
        class Ok(val bundle: VerifiedBundle) : Loaded
        data object Missing : Loaded

        /** Refused; [refusal] is null when it was reported already, when its whole check refused it. */
        class Refused(val refusal: PartRefusal?) : Loaded
    }

    /**
     * [version] held and opened for start, from its kept or baseline index: every part it needs held
     * at its stated length (a stat of the store's file; a kept part of another length is deleted), and
     * neither its whole check's refusal remembered nor its head failing.
     */
    private suspend fun load(profile: String?, version: Int, current: BundleRef?): Loaded {
        val release = when (val held = heldIndex(profile, version)) {
            is Held.Release -> held.release
            Held.None -> return Loaded.Missing
        }
        val inBaseline = baselineRelease?.hashes(platform).orEmpty()
        var missing = false
        for ((_, part) in release.needed(platform)) {
            val size = store.size(part.sha256)
            if (size != null && size != part.bytes) store.discardPart(part.sha256)
            if (size != part.bytes && part.sha256 !in inBaseline) missing = true
        }
        if (missing) return Loaded.Missing
        val remembered = release.digest?.let(store::checked)
        if (remembered == false) return Loaded.Refused(null)
        return when (val opened = open(release, advertisement(current), whole = false)) {
            is Opened.Ok -> Loaded.Ok(opened.bundle.also { if (remembered == true) it.screens?.markChecked() })
            is Opened.Refused -> Loaded.Refused(opened.refusal)
            Opened.Damaged -> Loaded.Missing
        }
    }

    /** The baseline's release, verified once: its signature under a trusted key, its shape and its child indexes. */
    private suspend fun baseline(): IndexedRelease? {
        if (baselineRead) return baselineRelease
        baselineRead = true
        val base = baseline ?: return null
        val bytes = base.read(BundleBaseline.INDEX, BundleBaseline.INDEX_BYTES) ?: return null
        val signatureText = base.read(BundleBaseline.SIGNATURE, BundleBaseline.SIGNATURE_BYTES)
        val signature = signatureText?.let {
            try {
                Base64Standard.decode(it.decodeToString().trim())
            } catch (_: IllegalArgumentException) {
                null
            }
        }
        if (signature == null || BundleParts.signer(bytes, signature, trust) == null) {
            diagnostics.emitRefusal(AppEvent.BUNDLE_REFUSED, BundleFinding.BUNDLE_SIGNATURE.name, BundleRefusal(BundleRule.SIGNATURE, ""))
            return null
        }
        val index = when (val parsed = BundleParts.index(null, bytes)) {
            is BundleParts.Result.Ok -> parsed.value
            is BundleParts.Result.Failed -> {
                diagnostics.emitRefusal(AppEvent.BUNDLE_REFUSED, parsed.refusal.finding.name, parsed.refusal.detail)
                return null
            }
        }
        val release = BundleParts.withChildren(index, BundleParts.hash(bytes)) { position, ref ->
            base.read(BundleBaseline.part(ref.sha256), ref.bytes.toInt())?.let { BundleParts.Result.Ok(it) }
                ?: BundleParts.Result.Failed(BundleParts.wrongPart(position, "indexes"))
        }
        return when (release) {
            is BundleParts.Result.Ok -> release.value.also { baselineRelease = it }
            is BundleParts.Result.Failed -> {
                diagnostics.emitRefusal(AppEvent.BUNDLE_REFUSED, release.refusal.finding.name, release.refusal.detail)
                null
            }
        }
    }

    /**
     * Deletes what no kept version uses: kept are the active and previous versions' indexes, parts and
     * child indexes, and the staged parts of a named version still arriving.
     */
    private suspend fun collect(state: BundleState) {
        val keepParts = mutableSetOf<String>()
        val kept = listOfNotNull(state.active, state.previous).toSet()
        val keepChecks = listOfNotNull(baselineRelease?.digest).toMutableSet()
        for (version in kept) {
            val release = storedRelease(version) ?: continue
            keepParts += release.hashes(platform)
            release.digest?.let { keepChecks += it }
        }
        val arriving = state.chosen?.version?.takeIf { it !in kept }?.let { storedRelease(it) }
        arriving?.digest?.let { keepChecks += it }
        store.collect(keepParts, kept + listOfNotNull(arriving?.ref?.version), arriving?.hashes(platform).orEmpty(), keepChecks)
    }

    /** A kept index's release, read for its hashes only (what it keeps is checked when it is used). */
    private suspend fun storedRelease(version: Int): IndexedRelease? {
        val kept = store.index(version) ?: return null
        val index = (BundleParts.index(null, kept.bytes) as? BundleParts.Result.Ok)?.value ?: return null
        return (children(index, BundleParts.hash(kept.bytes), fetch = false) as? BundleParts.Result.Ok)?.value
    }

    // ---- trust and reports ------------------------------------------------------------------------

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

    private fun storage(most: Long?, has: Long?) =
        PartRefusal(BundleFinding.BUNDLE_LIMIT, BundleRefusal(BundleRule.LIMIT, "", BundleLimit.STORAGE, most, has))

    private suspend fun refuse(session: Session, ref: BundleRef, refusal: PartRefusal): SyncOutcome {
        diagnostics.emitRefusal(AppEvent.BUNDLE_REFUSED, refusal.finding.name, refusal.detail)
        reporter.reportBundle(session, ref, refusal.finding.name)
        return SyncOutcome.Refused(ref, refusal.finding)
    }

    private suspend fun unavailable(session: Session, ref: BundleRef, part: Int?, code: FailureCode): SyncOutcome {
        if (part == null) {
            diagnostics.emit(AppEvent.BUNDLE_UNAVAILABLE, code = code.name)
        } else {
            diagnostics.emitRefusal(AppEvent.BUNDLE_UNAVAILABLE, code.name, BundleRefusal(BundleRule.PART, BundleRefusal.pointer("parts", part.toString()), part = part))
        }
        reporter.reportBundle(session, ref, UNAVAILABLE)
        return SyncOutcome.Unavailable(ref, part)
    }

    private fun BundleState.without(version: Int) = copy(
        active = active.takeUnless { it == version },
        previous = previous.takeUnless { it == version },
        pending = pending?.takeUnless { it.version == version },
    )

    private companion object {
        const val MAX_FAILED_STARTS = 2
        const val UNAVAILABLE = "BUNDLE_UNAVAILABLE"
    }
}
