package com.orchel.core.bundle

import com.orchel.core.report.ReportCode
import com.orchel.core.report.DeviceReports
import com.orchel.core.channel.ChannelFinding
import com.orchel.core.action.DeclaredActions
import com.orchel.core.channel.ChannelKeeper
import com.orchel.core.channel.ChannelOutcome
import com.orchel.core.channel.ReleaseSelection
import com.orchel.core.diagnostics.AppEvent
import com.orchel.core.diagnostics.DiagnosticsSink
import com.orchel.core.flow.RuleFacts
import com.orchel.core.flow.ScreenRules
import com.orchel.core.pack.ResolvedPack
import com.orchel.core.platform.Base64Standard
import com.orchel.core.profile.BaseProfile
import com.orchel.core.protocol.BundleRef
import com.orchel.core.protocol.ClientAdvertisement
import com.orchel.core.protocol.FlowDocument
import com.orchel.core.protocol.Template
import com.orchel.core.state.ScopeSet
import com.orchel.core.transport.BundleClient
import com.orchel.core.transport.FailureCode
import com.orchel.core.transport.Fetched
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlin.time.Clock
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile

/** What one sync did. Value-free; a finding is in the app's own diagnostics. */
sealed interface SyncOutcome {
    /** No channel was ever heard, it names no release this build fits, or it names the active one. */
    data object Unchanged : SyncOutcome
    data class Activated(val ref: BundleRef) : SyncOutcome
    data class Refused(val ref: BundleRef, val finding: BundleFinding) : SyncOutcome

    /** The index, or the part at [part] (its position in the index), did not arrive; the parts already checked are kept for the next try. */
    data class Unavailable(val ref: BundleRef, val part: Int? = null) : SyncOutcome
}

/**
 * Holds the app's releases and decides which one it runs (bundle-parts-device, device-composes; the
 * twenty-eighth decision, D2, D3 and D5). The environment's signed channel ([readChannel]) names the
 * releases it serves, its flags and the oldest store build; from it the phone alone picks the version
 * ([ReleaseSelection], by the build and the install's own random number), each screen's layout and
 * whether it is on ([ScreenRules], by the release's signed rules, the flags and the device's locale). A
 * release is a signed index over parts named by their hash
 * (`format.md` of bundle-parts-contract).
 *
 * **Delivery** ([sync]). When the channel gives this install a version that is not active, the manager takes its index from
 * the store or the baseline when held (a rollback makes no request), otherwise fetches it and checks
 * its signature; then it fetches only the parts neither the store nor the [baseline] holds, a few at
 * once, each read to its stated bytes, hashed, schema-checked, staged and only then given its name. A
 * part that fails is tried once more. When every part is held the release passes the whole check off
 * the main thread while the current one serves, streaming one part at a time (its head by the head
 * rules, then each screens part's templates, then its flow; [check]), and the switch is one write of
 * `state.json`. The previous version's parts are kept; parts no kept version uses are deleted.
 *
 * **Start** ([restore]): the version last switched to, if held whole and verified; else the previous;
 * else the baseline, which a stored version older than it never shadows unless the channel named that
 * version over this same baseline (a deliberate rollback). A version the kept channel has abandoned is passed over
 * while any other is held. A switched-to version is pending until a
 * first screen draws from it ([drawn]); after two starts that drew nothing the previous one is back and
 * that version is refused (`BUNDLE_START`) until the channel names another.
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
 * The channel and indexes verify under the keys [trust] holds (registry-signing-keys), which the host
 * always names: `BundleTrust.fromPins(<its signing/keys.json>)`, and the development key only in a debug
 * build with no pins (Android's shell chooses with `bundleTrust(context)`). One
 * naming a key not yet trusted makes the manager read the Registry's keys document once and follow its
 * endorsements; learned keys are kept in the [store]'s folder and learned again at [restore].
 *
 * The [store]'s folder is the SDK's, never the host's (Android's shell: `bundleStore(context)`; iOS:
 * the bridge's own). [check] is the whole-bundle rules; tests may hold an edited document to their own.
 */
class BundleManager(
    private val client: BundleClient,
    private val store: BundleStore,
    private val diagnostics: DiagnosticsSink,
    trust: BundleTrust,
    private val baseline: BundleBaseline? = null,
    /**
     * The profile whose channel and releases this app follows. Left out, it is the baseline's, which a
     * generated host always carries.
     */
    private val profile: String? = null,
    /** The device's BCP 47 tag, read when a rule asks and sent nowhere. */
    private val locale: () -> String? = { null },
    private val advertisement: () -> ClientAdvertisement = { BaseProfile.advertisement() },
    private val check: ReleaseChecks = BundleVerifier,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    /** How many parts are fetched at once. */
    private val concurrency: Int = 4,
    /** How many screens parts are kept open at once (lazy-release). */
    private val openParts: Int = ReleaseScreens.OPEN_PARTS,
    /** The wall clock a day's reports are counted by, and the time since the channel was heard. */
    clock: Clock = Clock.System,
) {
    @Volatile
    private var active: VerifiedBundle? = null

    /** The version that has not drawn a screen yet, while it is the active one. */
    @Volatile
    private var pendingVersion: Int? = null

    private val mutex = Mutex()

    /** What the pins say of this build, when it follows the environment they were written for (release-trust). */
    private val build = trust.build?.takeIf { it.environment == client.environment }
    private val keys = KeyRing(client, store, trust, dispatcher)
    private val channels = ChannelKeeper(client, store, keys, dispatcher, clock, build?.channelFloor)
    private val reports = DeviceReports(client, store, dispatcher, clock)

    /** The baseline's release once read and verified; read once per process. */
    private var baselineRead = false
    private var baselineRelease: IndexedRelease? = null

    /** The profile whose channel is read: the host's, else the baseline's or the kept releases'; known from [restore] on. */
    @Volatile
    private var followed: String? = profile

    /** The app's own backend has answered in this process, so the phone is online. */
    @Volatile
    private var answered = false

    init {
        build?.readKey?.let(client::readWith)
    }

    private val platform: String get() = advertisement().sdk.platform

    /** The release this device draws from; null before [restore] and in an app that holds none. */
    fun activeRef(): BundleRef? = active?.ref

    /** Whether the active release's flow opens on a screen of its own for nobody: its `signedOut` route. */
    fun hasSignInScreen(): Boolean = active?.flow?.signInRoute != null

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

    /** The identity of the look that draws: the active pack's, or the base preset's (style-packs, decision 6). */
    fun activeTheme(): String = active?.pack?.id ?: BaseProfile.THEME

    /**
     * The template [route] of the active flow (the root when left out) takes now: the one the release's
     * rules choose ([ScreenRules.template]), or, when this build cannot draw that one, the first of the
     * route's that it can. Null with no release, no such route, or none it can draw.
     */
    fun installedTemplate(route: String? = null): Template? {
        val bundle = active ?: return null
        val flow = bundle.flow ?: return null
        val entry = flow.routes[route ?: flow.root] ?: return null
        return template(bundle, entry.surface, entry.templates)
    }

    /** The template [surface], a route's or an empty pane's, takes now; read off the caller's thread, since its part may not be open yet. */
    suspend fun templateOf(surface: String): Template? = withContext(dispatcher) {
        val bundle = active ?: return@withContext null
        val routes = bundle.flow?.routes?.values.orEmpty()
        val listed = routes.firstOrNull { it.surface == surface }?.templates
            ?: routes.firstNotNullOfOrNull { route -> route.emptyPane?.takeIf { it.surface == surface }?.templates }
        listed?.let { template(bundle, surface, it) }
    }

    private fun template(bundle: VerifiedBundle, surface: String, listed: List<String>): Template? {
        val chosen = ScreenRules.template(bundle.rules, surface, facts() ?: RuleFacts(locale = locale(), catalogId = BaseProfile.catalogId))
        return (listOfNotNull(chosen?.takeIf { it in listed }) + listed).distinct().firstNotNullOfOrNull(bundle::template)
    }

    /** This build lacks [components] of the active release's [screen], which is shown as asking for an update; told to the Registry. */
    fun reportUpdateRequired(screen: String, components: List<String>) {
        activeRef()?.let { reports.send(it, ReportCode.SCREEN_UPDATE_REQUIRED, screen, components) }
    }

    /**
     * The phone's own validator refused the definition the active release has for [surface]; told to the
     * Registry under the surface's default template, whose id is the screen's in the release's index.
     */
    fun reportRefused(surface: String) {
        val bundle = active ?: return
        val screen = bundle.rules[surface]?.default ?: bundle.flow?.routes?.values?.firstOrNull { it.surface == surface }?.templates?.firstOrNull()
        screen?.let { reports.send(bundle.ref, ReportCode.SCREEN_REFUSED, it) }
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

    // ---- the channel (device-composes) ------------------------------------------------------------

    /** What the release's rules are judged by now; null until a channel has been heard. */
    private fun facts(): RuleFacts? = channels.channel?.let { RuleFacts(it.flags, locale(), BaseProfile.catalogId) }

    /** Every route of the active flow that is off now, with the form of its rule ([ScreenRules.offRoutes]). */
    fun offRoutes(): Map<String, String> = active?.let { ScreenRules.offRoutes(it.rules, facts()) + heldBack(it) }.orEmpty()

    /**
     * Whether the screens a flag can stop are held back (release-trust): the environment has not been heard
     * for a week ([ChannelKeeper.OVERDUE]) though the app's own backend answers, so whoever is in the way
     * is not the network. Judged at each read of the channel. A phone that is offline and an app with no
     * backend are never held to it.
     */
    @Volatile
    var overdue: Boolean = false
        private set

    /** The app's own backend answered a load. */
    fun backendAnswered() {
        answered = true
    }

    /** While [overdue], every route a flag can stop, as stopped. The first screen and the sign-in carry no rule in any flow this app takes, so nobody is locked out. */
    private fun heldBack(bundle: VerifiedBundle): Map<String, String> =
        if (overdue) ScreenRules.stoppable(bundle.rules).associateWith { ScreenRules.OFF_WHEN } else emptyMap()

    /** The form under which [route] of the active flow is off now, or null when it is on. */
    fun offForm(route: String): String? = offRoutes()[route]

    /** The oldest store build the environment still serves on this platform, as a version code; null when it asks for none. */
    fun minimumAppVersion(): Long? = channels.channel?.minimumAppVersion?.of(platform)

    /**
     * Reads the environment's channel once. A good one is in force at once and is kept; anything else
     * changes nothing but, in time, whether the environment is [overdue]. It activates no release: [sync] does.
     */
    suspend fun readChannel(): ChannelOutcome {
        val following = followed
        val outcome = if (following == null) ChannelOutcome.Unavailable(NO_PROFILE) else channels.read(following)
        when (outcome) {
            ChannelOutcome.Heard -> Unit
            is ChannelOutcome.Ignored -> {
                diagnostics.emit(AppEvent.CHANNEL_IGNORED, outcome.finding.name)
                // An older one is an answer that came late, and no fault of the channel's.
                if (outcome.finding != ChannelFinding.CHANNEL_STALE) activeRef()?.let { reports.send(it, ReportCode.CHANNEL_REFUSED) }
            }
            is ChannelOutcome.Unavailable -> diagnostics.emit(AppEvent.CHANNEL_UNAVAILABLE, outcome.code)
        }
        val late = answered && channels.isOverdue
        if (late && !overdue) diagnostics.emit(AppEvent.CHANNEL_OVERDUE)
        overdue = late
        return outcome
    }

    /** The release the channel gives this install and build; null when none was heard or it names none this build fits. */
    fun named(): BundleRef? {
        val channel = channels.channel ?: return null
        return ReleaseSelection.select(channel, advertisement(), channels.seed)?.takeIf { it !in channel.abandoned }?.let { BundleRef(channel.profile, it) }
    }

    // ---- start ------------------------------------------------------------------------------------

    /**
     * Chooses what the app starts from, by the ladder above, verifying it again; a stored version that
     * no longer verifies is dropped and the next tried. The kept channel is read again with it. Call once
     * at start, before anything is drawn.
     */
    suspend fun restore(): BundleRef? = mutex.withLock {
        withContext(dispatcher) {
            keys.restore()
            val base = baseline()
            val baseVersion = base?.index?.version
            val initial = store.state()
            followed = profile ?: base?.index?.profile ?: initial.profile
            channels.restore(followed)
            val abandoned = channels.channel?.abandoned.orEmpty()
            var state = initial
            state.pending?.let { pending ->
                state = when {
                    pending.version != state.active -> state.copy(pending = null)
                    pending.starts >= MAX_FAILED_STARTS -> {
                        // Two runs had it active and drew nothing: back to the previous, and not again until another is named.
                        diagnostics.emit(AppEvent.BUNDLE_REFUSED, BundleFinding.BUNDLE_START.name)
                        initial.profile?.let { reports.send(BundleRef(it, pending.version), ReportCode.BUNDLE_START) }
                        state.copy(active = state.previous, previous = null, pending = null, refused = pending.version)
                    }
                    else -> state.copy(pending = pending.copy(starts = pending.starts + 1))
                }
            }
            var chosen: VerifiedBundle? = null
            // An abandoned version draws only when the device holds no other: an app that opens on nothing serves nobody.
            var last: VerifiedBundle? = null
            for (version in listOfNotNull(state.active, state.previous).distinct()) {
                if (version == state.refused) continue
                // Never below the baseline, unless the channel named this version over this same baseline.
                if (baseVersion != null && version < baseVersion && state.chosen != BundleState.Chosen(version, baseVersion)) continue
                when (val loaded = load(state.profile, version)) {
                    is Loaded.Ok -> {
                        if (version in abandoned) {
                            last = last ?: loaded.bundle
                            continue
                        }
                        chosen = loaded.bundle
                        break
                    }
                    is Loaded.Missing -> state = state.without(version)
                    is Loaded.Refused -> {
                        loaded.refusal?.let { refused(state.profile, version, it) }
                        if (version != baseVersion) store.dropIndex(version)
                        state = state.without(version)
                    }
                }
            }
            if (chosen == null && base != null) {
                when (val loaded = load(base.index.profile, base.index.version)) {
                    is Loaded.Ok -> if (last == null || baseVersion !in abandoned) {
                        chosen = loaded.bundle
                        diagnostics.emit(AppEvent.BUNDLE_ACTIVATED)
                    }
                    is Loaded.Missing -> unavailable(base.ref, null, FailureCode.MALFORMED)
                    is Loaded.Refused -> loaded.refusal?.let { refused(base.index.profile, base.index.version, it) }
                }
            }
            chosen = chosen ?: last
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

    /** Brings the device to the release the channel gives it ([named]), if it is not the active one. */
    suspend fun sync(): SyncOutcome = mutex.withLock {
        val current = named() ?: return SyncOutcome.Unchanged
        val base = withContext(dispatcher) { baseline() }
        val initial = withContext(dispatcher) { store.state() }
        // The channel's choice and the baseline it was made over; a refusal lasts until another version is named.
        val state = initial.copy(
            chosen = BundleState.Chosen(current.version, base?.index?.version),
            refused = initial.refused?.takeIf { it == current.version },
        )
        if (state != initial) withContext(dispatcher) { store.writeState(state) }
        if (isCurrent(current)) return SyncOutcome.Unchanged
        if (current.version == state.refused) return SyncOutcome.Refused(current, BundleFinding.BUNDLE_START)
        try {
            deliver(current, state)
        } catch (full: StorageFull) {
            refuse(current, storage(full.most, null))
        }
    }

    /** Whether the kept index of [version] is signed by a key revoked since: it is taken again, signed by another. */
    private suspend fun signerRevoked(version: Int): Boolean =
        keys.trust.anyRevoked && withContext(dispatcher) { store.index(version)?.let { keys.trust.revoked(it.keyId) } == true }

    /** Whether [sync] has nothing to do for [ref]: it is the active release, and the key that signed it is still trusted. */
    suspend fun isCurrent(ref: BundleRef): Boolean = ref == active?.ref && !signerRevoked(ref.version)

    private suspend fun deliver(current: BundleRef, state: BundleState): SyncOutcome {
        val held = if (signerRevoked(current.version)) Held.None else withContext(dispatcher) { heldIndex(current.profile, current.version) }
        val release = when (held) {
            is Held.Release -> held.release
            Held.None -> when (val fetched = fetchIndex(current)) {
                is Fetch.Got -> fetched.release
                is Fetch.Done -> return fetched.outcome
            }
        }
        // The release already running, signed again: its new signature is kept and nothing else changes.
        if (current == active?.ref && release.digest == active?.screens?.release?.digest) return SyncOutcome.Unchanged
        val needed = release.needed(platform)
        withContext(dispatcher) { store.dropStagedExcept(release.hashes(platform)) }
        val inBaseline = baselineRelease?.hashes(platform).orEmpty()
        repeat(2) {
            val missing = withContext(dispatcher) { needed.filter { (_, part) -> part.sha256 !in inBaseline && !store.holds(part.sha256) } }
            val need = missing.sumOf { it.value.bytes }
            val free = store.freeBytes()
            if (missing.isNotEmpty() && free != null && need > free) return refuse(current, storage(free, need))
            fetchParts(current.profile, missing)?.let { failed -> return outcomeOf(failed, current) }
            // The whole check before the switch, off the main thread and streaming, while the current one serves.
            when (val opened = withContext(dispatcher) { open(release, advertisement(), whole = true) }) {
                // A held part did not hash when read back: it was deleted; fetch it once more.
                is Opened.Damaged -> return@repeat
                is Opened.Refused -> {
                    withContext(dispatcher) { if (current.version != state.active && current.version != state.previous) store.dropIndex(current.version) }
                    return refuse(current, opened.refusal)
                }
                is Opened.Ok -> return switch(current, release, opened.bundle, state)
            }
        }
        return unavailable(current, null, FailureCode.MALFORMED)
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
    private suspend fun fetchIndex(current: BundleRef): Fetch {
        val signed = when (val fetched = client.fetchIndex(current)) {
            is Fetched.Ok -> fetched.value
            is Fetched.Failed -> return Fetch.Done(
                if (fetched.code == FailureCode.OVERSIZED) refuse(current, BundleParts.indexLimit(fetched.has))
                else unavailable(current, null, fetched.code),
            )
        }
        val signature = PartRefusal(BundleFinding.BUNDLE_SIGNATURE, BundleRefusal(BundleRule.SIGNATURE, ""))
        if (!keys.trusts(signed.keyId)) return Fetch.Done(refuse(current, signature))
        if (!withContext(dispatcher) { BundleParts.signed(signed.bytes, signed.signature, signed.keyId, keys.trust) }) return Fetch.Done(refuse(current, signature))
        val index = when (val parsed = BundleParts.index(current, signed.bytes)) {
            is BundleParts.Result.Ok -> parsed.value
            is BundleParts.Result.Failed -> return Fetch.Done(refuse(current, parsed.refusal))
        }
        withContext(dispatcher) { store.keepIndex(current.version, StoredIndex(signed.bytes, signed.signature, signed.keyId)) }
        val children = try {
            children(index, BundleParts.hash(signed.bytes), fetch = true)
        } catch (missing: ChildUnavailable) {
            return Fetch.Done(unavailable(current, null, missing.code))
        }
        return when (val release = children) {
            is BundleParts.Result.Ok -> Fetch.Got(release.value)
            is BundleParts.Result.Failed -> Fetch.Done(refuse(current, release.refusal))
        }
    }

    /** A part that could not be made held, at [position]: unavailable ([code]), or a refusal of the release. */
    private class PartFailure(val position: Int, val code: FailureCode?, val refusal: PartRefusal?)

    /** A child index that did not arrive. */
    private class ChildUnavailable(val code: FailureCode) : Exception()

    private fun outcomeOf(failure: PartFailure, ref: BundleRef): SyncOutcome =
        failure.refusal?.let { refuse(ref, it) } ?: unavailable(ref, failure.position, failure.code ?: FailureCode.NETWORK)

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
     * names, revoked since or not) or the baseline's own. A kept index that no longer verifies is dropped.
     */
    private suspend fun heldIndex(profile: String?, version: Int): Held {
        keys.restore()
        store.index(version)?.let { kept ->
            val ref = profile?.let { BundleRef(it, version) }
            val index = if (BundleParts.held(kept.bytes, kept.signature, kept.keyId, keys.trust)) {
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
        refused(release.index.profile, release.index.version, refusal)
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
    private suspend fun load(profile: String?, version: Int): Loaded {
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
        return when (val opened = open(release, advertisement(), whole = false)) {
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
        if (signature == null || BundleParts.signer(bytes, signature, keys.trust) == null) {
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
                refused(index.profile, index.version, release.refusal)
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

    // ---- refusals ------------------------------------------------------------------------

    private fun storage(most: Long?, has: Long?) =
        PartRefusal(BundleFinding.BUNDLE_LIMIT, BundleRefusal(BundleRule.LIMIT, "", BundleLimit.STORAGE, most, has))

    private fun refuse(ref: BundleRef, refusal: PartRefusal): SyncOutcome {
        refused(ref.profile, ref.version, refusal)
        return SyncOutcome.Refused(ref, refusal.finding)
    }

    /** The phone does not take [version] of [profile] for [refusal]: in the app's diagnostics, and told to the Registry. */
    private fun refused(profile: String?, version: Int, refusal: PartRefusal) {
        diagnostics.emitRefusal(AppEvent.BUNDLE_REFUSED, refusal.finding.name, refusal.detail)
        profile?.let { reports.send(BundleRef(it, version), ReportCode.of(refusal.finding)) }
    }

    private fun unavailable(ref: BundleRef, part: Int?, code: FailureCode): SyncOutcome {
        reports.send(ref, ReportCode.BUNDLE_UNAVAILABLE)
        if (part == null) {
            diagnostics.emit(AppEvent.BUNDLE_UNAVAILABLE, code = code.name)
        } else {
            diagnostics.emitRefusal(AppEvent.BUNDLE_UNAVAILABLE, code.name, BundleRefusal(BundleRule.PART, BundleRefusal.pointer("parts", part.toString()), part = part))
        }
        return SyncOutcome.Unavailable(ref, part)
    }

    private fun BundleState.without(version: Int) = copy(
        active = active.takeUnless { it == version },
        previous = previous.takeUnless { it == version },
        pending = pending?.takeUnless { it.version == version },
    )

    private companion object {
        const val MAX_FAILED_STARTS = 2
        const val NO_PROFILE = "NO_PROFILE"
    }
}
