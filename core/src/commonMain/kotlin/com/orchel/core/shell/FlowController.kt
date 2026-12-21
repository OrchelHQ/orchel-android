package com.orchel.core.shell

import com.orchel.core.account.AccountEvents
import com.orchel.core.account.AccountRequest
import com.orchel.core.account.AccountState
import com.orchel.core.plugin.DeviceEvents
import com.orchel.core.plugin.DeviceRequests
import com.orchel.core.plugin.ShellPlugins
import com.orchel.core.action.ActionArguments
import com.orchel.core.action.Approval
import com.orchel.core.action.ActionNotice
import com.orchel.core.action.ActionQueue
import com.orchel.core.action.ActionTarget
import com.orchel.core.action.ActionView
import com.orchel.core.action.ConfirmedValues
import com.orchel.core.action.DeclaredAction
import com.orchel.core.action.DeclaredAfter
import com.orchel.core.action.ItemOverlay
import com.orchel.core.action.LoadList
import com.orchel.core.bundle.BundleManager
import com.orchel.core.bundle.BundleVerifier
import com.orchel.core.bundle.SyncOutcome
import com.orchel.core.diagnostics.AppEvent
import com.orchel.core.diagnostics.DevelopmentCheckpoints
import com.orchel.core.diagnostics.DevelopmentStage
import com.orchel.core.diagnostics.DiagnosticsSink
import com.orchel.core.expr.Expressions
import com.orchel.core.expr.LocalActions
import com.orchel.core.expr.Visibility
import com.orchel.core.flow.Availability
import com.orchel.core.flow.BackStack
import com.orchel.core.flow.Navigator
import com.orchel.core.flow.Panes
import com.orchel.core.hydration.Hydrator
import com.orchel.core.load.LoadOutcome
import com.orchel.core.load.SurfaceLoader
import com.orchel.core.load.SurfaceWrites
import com.orchel.core.pack.ResolvedPack
import com.orchel.core.profile.BaseProfile
import com.orchel.core.profile.Finding
import com.orchel.core.profile.ValueType
import com.orchel.core.protocol.BindingType
import com.orchel.core.protocol.FlowDocument
import com.orchel.core.protocol.FlowRoute
import com.orchel.core.protocol.NavigationHandle
import com.orchel.core.state.SavedEntry
import com.orchel.core.state.SavedStack
import com.orchel.core.state.SavedStacks
import com.orchel.core.state.ScopeKind
import com.orchel.core.state.ScopeState
import com.orchel.core.state.SizeClass
import com.orchel.core.state.StateEgress
import com.orchel.core.state.StateEngine
import com.orchel.core.state.StatePaths
import com.orchel.core.state.WindowClasses
import com.orchel.core.state.WindowSize
import com.orchel.core.state.Write
import com.orchel.core.state.WriteResult
import com.orchel.core.state.Writer
import com.orchel.core.transport.ActionClient
import com.orchel.core.transport.BindingResolver
import com.orchel.core.transport.CompositionClient
import com.orchel.core.transport.FailureCode
import com.orchel.core.transport.Fetched
import com.orchel.core.transport.FindingReporter
import com.orchel.core.transport.SavedSession
import com.orchel.core.transport.Session
import com.orchel.core.transport.SessionProvider
import kotlin.math.min
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The SDK's host of one flow (generic-shell; FR-T-03, FR-K-07): owner of session generation, load
 * identity, the device scopes, the bounded back stack, the declared actions' queue and restoration.
 * The active flow artifact decides everything route-shaped: the root, the surface each route
 * composes, its handle and the edges between routes; the bundle's declarations decide what an action
 * does. Nothing here names a route, a surface or an action of any app; with no bundle there is nothing
 * to show, and the shell says so neutrally.
 *
 * The platform drives it through a thin layer: Android's `FlowShell` view model, iOS's `FlowShell`
 * through `ShellBridge`. What it draws goes to the renderer as a [SurfaceSink]; everything runs on
 * [scope], the platform's main thread, so a renderer's callback re-enters it synchronously, in order.
 *
 * The root is the stack's bottom entry and this controller makes its loads; every pushed route
 * has its own [RouteController]. The root is the flow's root until a declared action's `after.replace`
 * (tab-routes) clears the stack and opens its route as the only entry: from then on that entry is
 * the root, for back, switch edges, `after.reset`, the depth and everything keyed to the root. Every load carries (generation, loadSeq); results are re-checked
 * before anything is committed, because cancelled work can still complete late. What a load writes
 * into its surface scope follows the definition's bindings ([SurfaceWrites]), never its route.
 *
 * Declared actions (generic-actions) go through [actions]: the trust zone's session values go into
 * the session scope as they arrive, and every presented surface reads them at `/_session` with the
 * pending effects applied, as a surface reads its lists with what the person did to their items. The
 * queue itself is never written anywhere. A declared action's arguments are read from the surface
 * scope when it is invoked and cleared from it when it succeeds, and are never saved. A consequential
 * action's sheet and values (consequential-actions) stay in the queue, which only this controller
 * holds: a configuration change keeps them, and process death loses them and sends nothing.
 *
 * What an action changed reaches the screen with no declaration (refresh-after-action). Any success
 * marks every entry [StackEntry.stale] but an optimistic action's own, whose effects already say what
 * the person sees. Only the entry on top ever loads, by [catchUp], and only once the queue is idle,
 * since a load ends what names the one before it: an entry's handle names its parent's current load,
 * so a parent stays as it is until it is uncovered. While a surface on screen reloads it stays there,
 * and an action or a navigate tapped on it is ignored, as what it names may already be superseded.
 *
 * Across process death (persistence-and-restoration) the live session, the stack's routes and
 * handles and each surface's drafts and presentation are kept in [saved], the platform's saved
 * state, and nowhere else. Restoring loads every surface again by its handle, the ones above the
 * root first, and never invokes an action: pending invocations and undo offers are not kept.
 *
 * A route may be off (screen-availability): the signed flow carries the form of its screen's rule,
 * the server answers at session open with the routes that are off, and the bundle manager keeps that
 * answer beside the releases ([Availability]). An `onWhen` route that is off is never navigated to
 * (`FLOW_ROUTE_OFF`) and the controls that lead to it are not drawn ([hiddenRoutes]); an `offWhen`
 * route that is off takes its place on the stack as [RouteStatus.Unavailable], with no load. A load
 * refused `ROUTE_OFF` turns its route off from then on. Only an answer turns a route on.
 *
 * With [accounts] (backend-sign-in) the person's own sign-in decides the session: the shell opens one
 * for whoever [AccountState] says is signed in, replaces the whole stack when that changes, and ends
 * it, with every surface and what is saved, when nobody is. The credential renews underneath, so such
 * a session has no lifetime of its own here, and what is saved of it holds no token.
 */
class FlowController(
    private val sessions: SessionProvider,
    private val compositions: CompositionClient,
    private val resolver: BindingResolver,
    private val reporter: FindingReporter,
    actionClient: ActionClient,
    private val bundles: BundleManager,
    /** Every event and checkpoint; a platform may wrap its sink first (Android's development trace). */
    val diagnostics: DiagnosticsSink,
    /** The renderer: what is presented, hydrated and cleared, the panes, the selection, the window and the pack. */
    private val sink: SurfaceSink,
    /**
     * Where all of the shell's work runs: the platform's main thread, dispatching at once when already
     * on it (Android's `viewModelScope`), so what a renderer's callback starts happens before it returns.
     * Its owner cancels it; nothing here outlives it.
     */
    private val scope: CoroutineScope,
    /** The platform's saved state: what comes back after process death, on the device only. */
    private val saved: SavedStateStore = SavedStateStore.Memory(),
    /** Waits out a session's local lifetime; a test can substitute a timer it fires itself. */
    private val expiryTimer: suspend (Duration) -> Unit = { delay(it) },
    /**
     * The clock the session's deadline is kept on. A device gives one that keeps counting in deep sleep
     * (Android's elapsed realtime, iOS's continuous time); the timer above does not (the main
     * dispatcher delays on uptime), so it can fire late.
     */
    private val now: () -> Duration,
    /** The host's request option for the root's composition until it selects another; see [selectScenario]. */
    scenario: String? = null,
    /** The style pack to draw with before any bundle or a bundle with none is active: the fallback (style-packs). */
    private val fallbackPack: ResolvedPack,
    /** Told once when an activated bundle changes the theme, with the pack now in effect (FR-K-18); not for the bundle the app starts from. */
    private val onThemeChanged: (ResolvedPack) -> Unit = {},
    /** The app's accounts, when it has them; the transport is given the same session. */
    private val accounts: ShellAccounts? = null,
    /** The device capabilities the host installed (device-capabilities); none by default, so a device event answers `unavailable`. */
    private val plugins: ShellPlugins = ShellPlugins(),
    /** A new request id for each load; unique per call. */
    private val newId: () -> String,
    /** The root's scroll container, as the platform holds it. */
    private val rootScroll: RootScroll = RootScroll.Memory(),
) {
    private val _state = MutableStateFlow(ShellUiState(scenario = scenario))
    val state: StateFlow<ShellUiState> = _state.asStateFlow()

    /**
     * The type the active scopes declare at [path] of [surfaceId] (catalog-gaps): a string leaf, or a
     * list of strings, so a single choice writes what its scope holds, whatever the data holds now.
     */
    fun declaredInput(surfaceId: String, path: String): ValueType? {
        val node = engine.scopes.lookup(surfaceId, path).node ?: return null
        return when ((node["type"] as? JsonPrimitive)?.content) {
            "string" -> ValueType.STRING
            "array" -> ValueType.STRING_LIST
            else -> null
        }
    }

    private val _hiddenRoutes = MutableStateFlow<Set<String>>(emptySet())

    /**
     * The routes whose controls are not drawn (screen-availability): every `onWhen` route of the active
     * flow that is off now. A renderer leaves out a navigation control whose action leads to one, and
     * draws any other component without that action.
     */
    val hiddenRoutes: StateFlow<Set<String>> = _hiddenRoutes.asStateFlow()

    /** The form under which [route] is off now, or null when it is on. */
    private fun offForm(route: String): String? = bundles.offForm(route)

    /** The kept answer, the active flow or the active version changed: the hidden routes follow, and the answer is written. */
    private fun availabilityChanged(write: Boolean = true) {
        _hiddenRoutes.value = bundles.offRoutes().filterValues { it == Availability.ON_WHEN }.keys
        if (write) scope.launch { bundles.keepAvailability() }
    }

    /** A navigate, switch, replace or declared `after` to a route that is off: nothing is pushed and nothing is requested. */
    private fun refuseOff() = diagnostics.emit(AppEvent.NAVIGATION_REFUSED, code = Finding.FLOW_ROUTE_OFF.name)

    /** The route the active flow composes [surfaceId] for; null for a surface no route names. */
    fun routeOf(surfaceId: String): String? = flow?.routes?.entries?.firstOrNull { it.value.surface == surfaceId }?.key

    private val _activePack = MutableStateFlow(fallbackPack)

    /** The pack in effect: the active bundle's, or the fallback. The chrome and the next surface draw in it. */
    val activePack: StateFlow<ResolvedPack> = _activePack.asStateFlow()

    /** Every device scope of the app; the active bundle's schemas. */
    val engine = StateEngine(bundles.activeScopes())

    /** The bundle's declared actions: applied at once, sent in order, offered undo as declared. */
    val actions = ActionQueue(
        actionClient, { sessions.session.value }, scope, { engine.scopes.ofKind(ScopeKind.SESSION) }, this.diagnostics,
        onFinding = { session, loadId, code -> reporter.report(session, loadId, code) },
    )

    /** What the actions show and offer; the screen draws the undo bar and the notice from it. */
    val actionView: StateFlow<ActionView> get() = actions.view

    /** Surfaces on screen, which read the session's server-written values at their mount. */
    private val presented = mutableSetOf<String>()

    /** The session values last written into the session scope, and those last shown; forgotten with the session. */
    private var writtenValues: ConfirmedValues? = null
    private var shownValues: Map<String, JsonPrimitive> = emptyMap()

    /** The item overlays each list of a load was last hydrated with. */
    private var renderedOverlays: Map<LoadList, ItemOverlay> = emptyMap()

    private val _bundleRestored = MutableStateFlow(false)

    /** True once the stored bundle or the host's seed has been verified and adopted: a sign-in advertises it, and the theme draws its pack from the first frame. */
    val bundleRestored: StateFlow<Boolean> = _bundleRestored.asStateFlow()

    /** The fetch -> validate -> resolve -> hydrate pipeline lives in core so the privacy suite drives the same code. */
    private val loader = SurfaceLoader(
        compositions, resolver, reporter, this.diagnostics, { engine.scopes }, { bundles.activeFlow() }, { bundles.activeActions() },
        drawable = { name -> bundles.activeBundle()?.drawable(name) ?: (name in BaseProfile.components) },
    )

    private val accountRequests = accounts?.let { AccountRequests(it, scope, this.diagnostics) }

    /** The device events of the surfaces on the stack; what a plugin answers is shown on its entry while that entry is drawn. */
    private val devices = DeviceRequests(plugins, scope, engine) { entry, path, value ->
        stack.toList().firstOrNull { it.id == entry && shown(it) }?.let { sink.hydrate(it.surfaceId, path, value) }
    }

    init {
        // The build's plugins are what the transport and the bundle check advertise (device-capabilities).
        BaseProfile.installPlugins(plugins.installed.keys)
    }

    /** What the built-in account requests show; for an app without accounts, nobody. */
    val account: StateFlow<AccountView> = accountRequests?.view ?: MutableStateFlow(AccountView())

    /** The sign-in ([AccountState.Present.number]) the session is for; null while it is for none. */
    private var followed: Int? = null

    /** The installed template shown while nobody is signed in; its inputs and account events are live. */
    private var signedOutTemplate: CommittedLoad? = null

    private val stack = BackStack<StackEntry>()
    private val _entries = MutableStateFlow<List<StackEntry>>(emptyList())

    /** The back stack, bottom first; the screen shows the top entry. */
    val entries: StateFlow<List<StackEntry>> = _entries.asStateFlow()

    private val _panes = MutableStateFlow(PaneLayout())

    /**
     * How the top of the stack is drawn (canonical-layouts): one surface, or two side by side at
     * expanded width. The stack itself never changes with the width; only this does.
     */
    val panes: StateFlow<PaneLayout> = _panes.asStateFlow()

    /** The window's width class and width (dp on Android, points on iOS), as the screen last measured them; compact and unknown until it does. */
    private var windowClass: SizeClass = SizeClass.COMPACT
    private var windowDp: Float? = null

    /**
     * The empty detail pane's screen of the list entry [listId] (canonical-layouts): composed the first
     * time the list is drawn at expanded width with nothing open beside it, kept while the list is on
     * the stack, so going back to it, or widening the window again, asks for nothing.
     */
    private class EmptyPane(val listId: String, val entry: StackEntry)
    private var emptyPane: EmptyPane? = null

    /** The surface drawing a selected item, which [arrange] clears when nothing is open beside it. */
    private var selectedSurface: String? = null

    /** While true, a stack change is not drawn yet: a pane being replaced, or a main route and its supporting route opening together. */
    private var holdArrange = false

    private var entrySeq = 0
    /** The root's committed load, which navigation handles point into; null before one and for the fallback. */
    private var rootLoad: CommittedLoad? = null

    private var generation = 0
    private var loadSeq = 0
    private var loadJob: Job? = null
    private var signInJob: Job? = null
    private var restoreJob: Job? = null
    /** A stale entry on top waits for the action queue to go idle; see [catchUp]. */
    private var reloadHeld = false
    private var expiryJob: Job? = null
    private var expiresAt: Duration? = null
    private var committedSurfaceId: String? = null
    /** Sequence of the last definition committed in this session; a definition not newer is stale. */
    private var lastSequence = 0
    /** Who last asked to sign in, so a retry after a refused session can ask again. */
    private var lastSubject: String? = null
    /** True while the installed template, not a served root, is on screen. */
    private var fallbackShown = false

    /** The flow that decides the stack: the active bundle's, or none. */
    private val flow: FlowDocument? get() = bundles.activeFlow()

    /**
     * The surface the root composes: the stack's first entry's route (tab-routes: an `after.replace`
     * may have made another route the root), or the flow's root before there is one; null while no
     * bundle is active.
     */
    private val rootSurface: String? get() = flow?.let { f -> f.routes[stack.root?.route?.takeIf { it in f.routes } ?: f.root]?.surface }

    /** The route of the stack's first entry, or the flow's root before there is one. */
    private val rootRoute: String? get() = stack.root?.route ?: flow?.root

    private var started = false

    /**
     * Starts the shell, once: verifies the stored bundle and restores what was saved, then follows the
     * action queue and the account. The platform calls it right after construction (Android in its
     * view model's `init`), on [scope]'s thread.
     */
    fun start() {
        if (started) return
        started = true
        // The bundle on disk is verified again before anything trusts it (hot-bundle-delivery);
        // saved state is read against its scopes and flow, and written only once it has been read.
        scope.launch {
            val startGeneration = generation
            bundles.restore()
            adoptBundle(announce = false)
            _bundleRestored.value = true
            if (accounts != null) return@launch restoreAccount(accounts, startGeneration)
            // Ending the session cancels a restore still waiting on a surface; saving starts after either.
            restoreJob = launch { restoreSaved(startGeneration) }
            restoreJob?.join()
            restoreJob = null
            combine(engine.snapshot, _entries) { _, _ -> }.collect { saveStack() }
        }
        scope.launch { actions.view.collect(::onActionsChanged) }
        if (accountRequests != null) scope.launch { accountRequests.view.collect { showAccount() } }
    }

    /** The host's request option for the root's composition, kept across process death; it is not part of the session. */
    fun selectScenario(scenario: String?) {
        _state.update { it.copy(scenario = scenario) }
        saved.putString(SAVED_SCENARIO, scenario)
    }

    /** Opens a session for [subject] through the client's own sign-in ([SessionProvider]). */
    fun signIn(subject: String) {
        // A new identity invalidates the generation: nothing from the previous person may survive,
        // including the local filter, a load still in flight and a sign-in still in flight.
        endSession()
        lastSubject = subject
        val myGeneration = generation
        _state.update { ShellUiState(scenario = it.scenario, bundle = it.bundle, status = ShellStatus.Loading) }
        signInJob = scope.launch {
            _bundleRestored.first { it }
            val advertised = bundles.activeRef()
            val result = sessions.signIn(subject, advertised, bundles.activeTheme())
            if (myGeneration != generation) {
                // Superseded while in flight. Cancellation normally stops it before the transport
                // stores the session; if it did not, fail closed rather than keep a stale identity.
                sessions.signOut()
                return@launch
            }
            when (result) {
                is Fetched.Ok -> {
                    diagnostics.emit(AppEvent.SESSION_SIGNED_IN)
                    _state.update { it.copy(subject = subject, contract = contractLine(result.value), status = ShellStatus.Loading) }
                    engine.write(StateEngine.Target.Session, Writer.HOST, SESSION_SUBJECT, JsonPrimitive(subject))
                    scheduleLocalExpiry(result.value)
                    saveSession(result.value)
                    // The server's answer about which routes are off, for the release it composes from:
                    // the one advertised, or with none the one it named (screen-availability).
                    val contract = result.value.contract
                    bundles.heardAvailability(contract, advertised?.version ?: contract.bundle?.version)
                    availabilityChanged()
                    actions.refresh()
                    syncBundle(result.value, myGeneration)
                    load()
                }
                // No contract, or no service: this build cannot run what it has, or nothing answered.
                is Fetched.Failed -> showFallbackOr(unsupportedOrFailure(result.code))
            }
        }
    }

    fun signOut() {
        if (accounts != null) return accountRequests!!.run(AccountRequest.SignOut) { null }
        endSession()
        lastSubject = null
        diagnostics.emit(AppEvent.SESSION_SIGNED_OUT)
        _state.update { ShellUiState(scenario = it.scenario, bundle = it.bundle) }
    }

    private fun contractLine(session: Session): String =
        session.contract.let { listOf(it.envelope, it.protocol, it.catalogId, bundles.activeTheme()).joinToString(" · ") }

    /**
     * Follows the Registry's current bundle named by the contract, off the main thread, after the
     * session opened. The root waits for it, for at most [BUNDLE_WAIT], so that a release's first
     * screen is drawn whole in its pack and not half in the last one (style-packs); an unchanged
     * bundle costs nothing. Past that the root loads, and the previous bundle serves until the new
     * one verifies. With no bundle at all there is nothing to load with, so the load syncs first instead.
     */
    private suspend fun syncBundle(session: Session, gen: Int) {
        if (flow == null) return
        val sync = scope.launch {
            syncDevelopmentBundle(session)
            if (gen == generation) {
                adoptBundle()
                _state.update { it.copy(contract = contractLine(session)) }
            }
        }
        withTimeoutOrNull(BUNDLE_WAIT) { sync.join() }
    }

    /**
     * The active bundle's scope schemas replace the engine's, its reference goes into the app scope,
     * and its pack takes effect for the chrome and the next surface. [announce] tells the host of a
     * change of theme; what the app starts from is not one.
     */
    private suspend fun syncDevelopmentBundle(session: Session) {
        val outcome = bundles.sync(session)
        val sink = diagnostics as? DevelopmentCheckpoints ?: return
        when (outcome) {
            is SyncOutcome.Activated -> sink.checkpoint(DevelopmentStage.BUNDLE_OFFER_ACTIVATED)
            is SyncOutcome.Refused -> sink.checkpoint(DevelopmentStage.BUNDLE_OFFER_REFUSED, outcome.finding.name)
            is SyncOutcome.Unavailable -> sink.checkpoint(DevelopmentStage.BUNDLE_OFFER_UNAVAILABLE)
            SyncOutcome.Unchanged -> sink.checkpoint(if (session.contract.bundle == null) DevelopmentStage.BUNDLE_NO_OFFER else DevelopmentStage.BUNDLE_ALREADY_ACTIVE)
        }
    }

    private fun adoptBundle(announce: Boolean = true) {
        adoptPack(announce)
        adoptIcons()
        engine.adopt(bundles.activeScopes())
        val ref = bundles.activeRef()?.toString()
        ref?.let { engine.write(StateEngine.Target.App, Writer.SDK, APP_BUNDLE, JsonPrimitive(it)) }
        _state.update { it.copy(bundle = ref) }
        // Another flow or another version: which routes are off is judged again (screen-availability).
        availabilityChanged(write = false)
        // The session's values are judged by the session scope, which came with this bundle: what was
        // read before it (a first run reads them before any bundle is active) is read again.
        if (announce) actions.refresh()
        showAccount()
    }

    /** The active release's icons go to the renderer with its pack, before any of its surfaces is presented. */
    private fun adoptIcons() {
        val next = bundles.activeIcons()
        if (next === adoptedIcons) return
        adoptedIcons = next
        sink.icons(next)
    }

    private var adoptedIcons: com.orchel.core.icons.ReleaseIcons? = null

    private fun adoptPack(announce: Boolean) {
        val next = bundles.activePack() ?: fallbackPack
        if (next == _activePack.value) return
        _activePack.value = next
        sink.activate(next)
        if (announce) {
            diagnostics.emit(AppEvent.THEME_CHANGED)
            onThemeChanged(next)
        }
    }

    /**
     * The host's report that the session ended on its own clock (design D6). Clears exactly as
     * logout does. The shell schedules this itself from the lifetime the service granted.
     */
    fun onSessionExpired() {
        endSession()
        diagnostics.emit(AppEvent.SESSION_EXPIRED)
        _state.update { ShellUiState(scenario = it.scenario, bundle = it.bundle) }
    }

    /**
     * Ends the session if its local deadline has passed, whether or not the timer has fired: the
     * timer stalls while the device sleeps. The screen calls this when it starts again, and every
     * load checks it before sending anything. Returns true if the session ended.
     */
    fun checkLocalExpiry(): Boolean {
        val deadline = expiresAt ?: return false
        if (now() < deadline) return false
        onSessionExpired()
        return true
    }

    /** The native retry action: a new load for the current session, or a new session when the last one was refused. */
    fun retry() {
        val subject = lastSubject
        if (sessions.session.value == null && subject != null) signIn(subject) else load()
    }

    /** Loads the root again for the current session (refresh); the committed root stays until the new one commits. */
    fun load() {
        if (checkLocalExpiry()) return
        val session = sessions.session.value
        // Nobody is signed in and the screen that says so is up: there is nothing to load.
        if (session == null && signedOutTemplate != null) return
        if (session == null || session.subject != _state.value.subject) {
            // No usable session: nothing from a previous one may stay on screen.
            endSession()
            diagnostics.emit(AppEvent.SESSION_REQUIRED)
            _state.update { ShellUiState(scenario = it.scenario, bundle = it.bundle) }
            return
        }
        val myGeneration = generation
        val mySeq = ++loadSeq
        loadJob?.cancel()
        stack.root?.stale = false
        // A root an action's replace opened whose route is off (screen-availability): no load is asked.
        if (stack.root?.let { offForm(it.route) } == Availability.OFF_WHEN) return rootUnavailable()
        _state.update { it.copy(status = ShellStatus.Loading) }
        loadJob = scope.launch {
            if (flow == null) {
                // No stored bundle and no seed: only the service can still give the app something to show.
                syncDevelopmentBundle(session)
                if (!isCurrent(myGeneration, mySeq)) return@launch
                adoptBundle()
            }
            val surface = rootSurface ?: return@launch fail(ShellStatus.Failure(BUNDLE_UNAVAILABLE))
            // native-components: a root screen this build cannot draw asks for an update; nothing is loaded.
            rootRoute?.let { updateRequired(it, session) }?.let { return@launch rootUpdateRequired(it) }
            runLoad(session, surface, myGeneration, mySeq, _state.value.scenario)
        }
    }

    private fun isCurrent(gen: Int, seq: Int) = gen == generation && seq == loadSeq

    private suspend fun runLoad(session: Session, surface: String, gen: Int, seq: Int, scenario: String?) {
        val requestId = newId()
        val outcome = loader.loadSurface(session, surface, null, scenario, requestId, lastSequence) { isCurrent(gen, seq) }
        if (!isCurrent(gen, seq)) return

        when (outcome) {
            LoadOutcome.Superseded -> return
            is LoadOutcome.TransportFailed -> return when {
                outcome.sessionLost -> sessionLost()
                outcome.code == FailureCode.ROUTE_OFF -> rootOff()
                else -> showFallbackOr(unsupportedOrFailure(outcome.code))
            }
            is LoadOutcome.Rejected -> return showFallbackOr(ShellStatus.Unsupported(outcome.finding.name))
            is LoadOutcome.Denied -> return showFallbackOr(ShellStatus.Unsupported(outcome.code))
            is LoadOutcome.Committed -> Unit
        }

        // Commit: what the bindings resolved into the root's scope, with the positions the SDK
        // gives list items (a handle names one), and the computed paths evaluated over it; then
        // replace the surface, present the definition and write the values locally. The person's
        // drafts stay as typed.
        val envelope = outcome.envelope
        val hydrated = outcome.hydrated
        val root = rootEntry()
        val written = engine.write(StateEngine.Target.Surface(root.id), SurfaceWrites.of(hydrated, engine.scopes.surface(envelope.surfaceId)))
        if (written !is WriteResult.Committed) return showFallbackOr(ShellStatus.Unsupported(Hydrator.VALUE_SHAPE))
        if (committedSurfaceId == envelope.surfaceId && !fallbackShown) {
            sink.replace(envelope.surfaceId, envelope.messages)
        } else {
            committedSurfaceId?.let { sink.clear(it) }
            sink.present(envelope.messages)
        }
        committedSurfaceId = envelope.surfaceId
        val opened = rootLoad == null
        rootLoad?.let { actions.forgetLoad(it.loadId) }
        rootLoad = CommittedLoad.of(envelope)
        fallbackShown = false
        lastSequence = envelope.sequence
        saved.putInt(SAVED_SEQUENCE, lastSequence)
        for (path in SurfaceWrites.paths(hydrated)) {
            written.state.read(path)?.let { sink.hydrate(envelope.surfaceId, path, it) }
        }
        hydrateDrafts(root, envelope.surfaceId)
        present(envelope.surfaceId)
        diagnostics.emit(AppEvent.ROOT_COMMITTED, loadId = envelope.loadId)
        _state.update { it.copy(status = ShellStatus.Ready, rootVisible = true) }
        bundleDrawn()
        // The root opening at expanded width opens its supporting route beside it (canonical-layouts); a reload does not.
        if (opened && stack.top === root) held { openSupporting(root, session) } else arrange()
    }

    private fun fail(status: ShellStatus) {
        _state.update { it.copy(status = status) }
    }

    /**
     * With a served root on screen, a failure keeps it and shows the status, as before. With
     * nothing served, the installed Tier 0 template is shown instead of a bare code when a bundle
     * is active (hot-bundle-delivery, decision 4): its structure and reviewed copy, every binding
     * empty, the refresh action as the retry. No private value is on disk to show.
     */
    private fun showFallbackOr(status: ShellStatus) {
        stack.root?.stale = true
        if (_state.value.rootVisible && !fallbackShown) return fail(status)
        val code = when (status) {
            is ShellStatus.Failure -> status.code
            is ShellStatus.Unsupported -> status.code
            else -> return fail(status)
        }
        // The installed template stands in for the flow's root only, not for a route an action replaced it with.
        if (stack.root != null && stack.root?.route != flow?.root) return fail(status)
        val template = bundles.installedTemplate() ?: return fail(status)
        committedSurfaceId?.let { sink.clear(it); presented -= it }
        committedSurfaceId = template.surface
        rootLoad?.let { actions.forgetLoad(it.loadId) }
        rootLoad = null
        fallbackShown = true
        val root = rootEntry()
        sink.present(BundleVerifier.messagesFor(template))
        for (binding in template.bindings) {
            val empty = when (binding.type) {
                BindingType.RECORD_LIST -> JsonArray(emptyList())
                BindingType.RECORD -> JsonObject(emptyMap())
                BindingType.TEXT -> JsonPrimitive("")
            }
            sink.hydrate(template.surface, binding.dataPath, empty)
        }
        hydrateDrafts(root, template.surface)
        diagnostics.emit(AppEvent.FALLBACK_SHOWN, code = code)
        _state.update { it.copy(status = ShellStatus.Fallback(code), rootVisible = true) }
        bundleDrawn()
    }

    /** A 409 is not transient: the service said this build cannot run what it has, so no retry; nor is a route that is off. */
    private fun unsupportedOrFailure(code: FailureCode): ShellStatus =
        if (code == FailureCode.INCOMPATIBLE || code == FailureCode.ROUTE_OFF) ShellStatus.Unsupported(code.name) else ShellStatus.Failure(code.name)

    /**
     * The root's load was refused `ROUTE_OFF` (screen-availability). Only a root an action's replace
     * opened can carry a rule: its route is off from now on; an `offWhen` root stays as unavailable, and
     * an `onWhen` root is popped, which leaves the flow's own root to open. A root the signed flow gives
     * no rule was refused like any other load.
     */
    private fun rootOff() {
        val root = stack.root
        val form = root?.let { flow?.routes?.get(it.route)?.availability }?.takeIf { it in Availability.FORMS }
        if (root == null || form == null) return showFallbackOr(ShellStatus.Unsupported(FailureCode.ROUTE_OFF.name))
        bundles.routeRefused(root.route, sessions.session.value?.contract?.environment)
        availabilityChanged()
        if (form == Availability.OFF_WHEN) return rootUnavailable()
        held {
            while (pop() != null) Unit
            dropRoot()
        }
        load()
    }

    /**
     * The components [route]'s screen lacks on this build, sorted and once, when none of its templates
     * is drawable (native-components, D5); null when it is drawable. Each screen is reported once per
     * release and process: `SCREEN_UPDATE_REQUIRED` in the diagnostics, and to the service with the
     * release, the screen and the names. Never a crash, never an empty hole.
     */
    private fun updateRequired(route: String, session: Session?): List<String>? {
        val lacking = bundles.routeLacking(route) ?: return null
        val bundle = bundles.activeRef()
        for ((screen, names) in lacking) {
            if (bundle == null || !reportedScreens.add("$bundle/$screen")) continue
            diagnostics.emit(AppEvent.SCREEN_UPDATE_REQUIRED, code = names.joinToString(","))
            if (session != null) scope.launch { reporter.reportScreen(session, bundle, screen, names) }
        }
        return lacking.values.flatten().distinct().sorted()
    }

    /** The screens already reported as needing an update, by release and template id. */
    private val reportedScreens = HashSet<String>()

    /** The root's screen cannot be drawn on this build: what was drawn goes, and the shell asks for an update. */
    private fun rootUpdateRequired(components: List<String>) {
        committedSurfaceId?.let { sink.clear(it); sink.pane(it, null); presented -= it }
        committedSurfaceId = null
        rootLoad?.let { actions.forgetLoad(it.loadId) }
        rootLoad = null
        fallbackShown = false
        _state.update { it.copy(status = ShellStatus.UpdateRequired(components), rootVisible = false) }
        arrange()
    }

    /** The root's route is off: its surface, if one was drawn, leaves the renderer, and the shell says it is not available. */
    private fun rootUnavailable() {
        committedSurfaceId?.let { sink.clear(it); sink.pane(it, null); presented -= it }
        committedSurfaceId = null
        rootLoad?.let { actions.forgetLoad(it.loadId) }
        rootLoad = null
        fallbackShown = false
        _state.update { it.copy(status = ShellStatus.Unavailable, rootVisible = false) }
        arrange()
    }

    /** The service rejected the session (401): clear as on logout, then ask for a new session. */
    private fun sessionLost() {
        endSession()
        // Still signed in: the trust zone refused the credential though it renewed, so the person may try again.
        val status = if (accounts?.session?.state?.value is AccountState.Present) ShellStatus.Failure(FailureCode.UNAUTHORIZED.name) else ShellStatus.SessionRequired
        _state.update { ShellUiState(scenario = it.scenario, status = status) }
    }

    /** Invalidates the generation, stops all pending work for it and removes every private value. */
    private fun endSession() {
        generation++
        loadJob?.cancel()
        signInJob?.cancel()
        restoreJob?.cancel()
        reloadHeld = false
        expiryJob?.cancel()
        expiresAt = null
        lastSequence = 0
        sessions.signOut()
        actions.clear()
        writtenValues = null
        shownValues = emptyMap()
        renderedOverlays = emptyMap()
        clearStack()
        forgetSaved()
    }

    private fun scheduleLocalExpiry(session: Session) {
        // An account's credential renews; signing out is what ends its session.
        if (accounts != null) return
        // Fail closed: a session that arrives without a usable lifetime still ends on the device.
        val issued = session.expiresInSeconds?.takeIf { it > 0 } ?: DEFAULT_SESSION_SECONDS
        val lifetime = localLifetime(issued)
        scheduleExpiryAt(now() + lifetime, lifetime)
    }

    /** The timer waits [wait], computed before it starts, so a late start never shortens the granted lifetime. */
    private fun scheduleExpiryAt(deadline: Duration, wait: Duration = deadline - now()) {
        expiryJob?.cancel()
        expiresAt = deadline
        expiryJob = scope.launch {
            expiryTimer(wait)
            onSessionExpired()
        }
    }

    // -- saved state across process death (persistence-and-restoration) ---------------------------

    /** The live session and its local deadline, kept for a restore; nowhere but the saved state. */
    private fun saveSession(session: Session) {
        val deadline = expiresAt ?: if (accounts != null) now() + ACCOUNT_KEPT else return
        saved.putString(SAVED_SESSION, SavedSession.of(session, deadline.inWholeMilliseconds, now().inWholeMilliseconds).encode())
    }

    /** The stack's routes and handles and each surface's kept values; nothing when there is no stack. */
    private fun saveStack() {
        // The session again, so its saved time is recent and a clock behind it still means a reboot.
        sessions.session.value?.let(::saveSession)
        val entries = stack.toList()
        if (entries.isEmpty() || sessions.session.value == null) return run { saved.remove(SAVED_STACK) }
        val surfaces = engine.snapshot.value.surfaces
        val stack = SavedStack(
            profile = BaseProfile.BUNDLE_PROFILE,
            scopeVersion = engine.scopes.version,
            entries = entries.map { e ->
                val kept = surfaces[e.id]?.let { SavedStacks.keep(it, except = bundles.activeActions().argumentPathsOf(e.surfaceId) + accountPathsOf(e)) }
                SavedEntry(e.route, e.surfaceId, e.handle, kept.orEmpty())
            },
        )
        // Over its bound, nothing of the stack is kept: a restore then opens the root as a new load.
        val text = SavedStacks.encode(stack)
        if (text == null) saved.remove(SAVED_STACK) else saved.putString(SAVED_STACK, text)
    }

    private fun forgetSaved() {
        saved.remove(SAVED_SESSION)
        saved.remove(SAVED_STACK)
        saved.remove(SAVED_SEQUENCE)
    }

    /**
     * After process death: the kept session if its local deadline holds, then the kept stack. The
     * entries above the root are loaded again first, in stack order and by their handles, because a
     * handle points into the session's latest root load and a new root load would supersede it. The
     * root is loaded only once it is on top again (it stays [StackEntry.stale] until then), so the
     * handles kept for the entries above it stay valid for another process death. The first entry
     * that cannot be loaded ends the stack beneath it. Nothing the server wrote was kept, so nothing from before shows;
     * no action is invoked (the session values are read again).
     */
    private suspend fun restoreSaved(startGeneration: Int) {
        saved.string(SAVED_SCENARIO)?.let { scenario -> _state.update { it.copy(scenario = scenario) } }
        // A sign-in that completed while the bundle was being verified is newer than anything kept.
        if (generation != startGeneration || sessions.session.value != null) return
        val text = saved.string(SAVED_SESSION) ?: return
        val kept = SavedSession.decode(text)
        if (kept == null) {
            forgetSaved()
            return diagnostics.emit(AppEvent.RESTORE_DISCARDED, code = SavedStacks.Refusal.RESTORE_FORMAT.name)
        }
        val session = kept.live(now().inWholeMilliseconds)
        if (session == null) {
            forgetSaved()
            return diagnostics.emit(AppEvent.SESSION_EXPIRED)
        }
        sessions.restore(session)
        lastSubject = session.subject
        lastSequence = saved.int(SAVED_SEQUENCE) ?: 0
        val gen = generation
        _state.update { it.copy(subject = session.subject, contract = contractLine(session), status = ShellStatus.Loading) }
        engine.write(StateEngine.Target.Session, Writer.HOST, SESSION_SUBJECT, JsonPrimitive(session.subject))
        if (accounts == null) scheduleExpiryAt(kept.deadlineMs.milliseconds)
        actions.refresh()
        syncBundle(session, gen)

        val read = saved.string(SAVED_STACK)?.let {
            SavedStacks.read(it, BaseProfile.BUNDLE_PROFILE, engine.scopes, flow, bundles.activeActions().replaceTargets, bundles.offRoutes().keys)
        }
        when (read) {
            null -> Unit
            is SavedStacks.Read.Discarded -> diagnostics.emit(AppEvent.RESTORE_DISCARDED, code = read.refusal.name)
            is SavedStacks.Read.Ok -> {
                read.cut?.let { diagnostics.emit(AppEvent.RESTORE_DISCARDED, code = it.name) }
                val entries = read.stack.entries
                val root = rootEntry(entries.first().route)
                writeKept(root, entries.first())
                rootScroll.reset(scrollOf(root))
                for (savedEntry in entries.drop(1)) {
                    val entry = pushEntry(savedEntry.route, savedEntry.surface, savedEntry.handle, session)
                    if (entry == null) {
                        diagnostics.emit(AppEvent.RESTORE_DISCARDED, code = SavedStacks.Refusal.RESTORE_ROUTE.name)
                        break
                    }
                    writeKept(entry, savedEntry)
                    // Its first answer, or the entry gone: popped by the person, or the session ended.
                    val status = entry.view?.status ?: break
                    val (answer, present) = combine(status, _entries) { s, list -> s to (entry in list) }
                        .first { (s, present) -> s !is RouteStatus.Loading || !present }
                    if (gen != generation) return
                    if (!present) break
                    if (answer !is RouteStatus.Ready) {
                        val code = (answer as? RouteStatus.Unsupported)?.code ?: (answer as? RouteStatus.Failure)?.code
                        diagnostics.emit(AppEvent.RESTORE_DISCARDED, code = code)
                        back()
                        break
                    }
                }
            }
        }
        if (gen != generation) return
        diagnostics.emit(AppEvent.STATE_RESTORED)
        if (stack.top === stack.root || stack.root == null) load() else stack.root?.stale = true
    }

    /** [kept]'s values into [entry]'s scope, each as the writer its schema declares. */
    private fun writeKept(entry: StackEntry, kept: SavedEntry) {
        val scope = engine.snapshot.value.surfaces[entry.id] ?: return
        val writes = kept.values.mapNotNull { (pointer, value) ->
            val writer = StatePaths.nodeAt(scope.schema.schema, pointer)?.let(StatePaths::writerOf) ?: return@mapNotNull null
            if (writer != Writer.USER && writer != Writer.SDK) return@mapNotNull null
            Write(writer, pointer, value)
        }
        if (engine.write(StateEngine.Target.Surface(entry.id), writes) !is WriteResult.Committed) {
            diagnostics.emit(AppEvent.RESTORE_DISCARDED, code = SavedStacks.Refusal.RESTORE_BOUND.name)
        }
    }

    private fun scrollOf(entry: StackEntry): Int =
        (engine.snapshot.value.surfaces[entry.id]?.read(VIEW_SCROLL) as? JsonPrimitive)?.content?.toIntOrNull() ?: 0

    /** The root's scroll position once it settles while the root is on top, into its scope (when declared), so it is kept across process death. */
    fun onRootScrolled(value: Int) {
        val root = stack.root ?: return
        if (stack.top !== root || value < 0) return
        engine.write(StateEngine.Target.Surface(root.id), Writer.SDK, VIEW_SCROLL, JsonPrimitive(value))
    }

    /**
     * Sign-out and session loss: every entry above the root goes with its controller, the root's
     * surface goes, and every surface, flow and session scope; the app scope stays.
     */
    private fun clearStack() {
        disposeEmptyPane()
        for (entry in stack.clear()) {
            sink.clear(entry.surfaceId)
            sink.pane(entry.surfaceId, null)
            entry.view?.dispose()
        }
        selectedSurface?.let { sink.select(it, null) }
        selectedSurface = null
        _panes.value = PaneLayout()
        _entries.value = emptyList()
        engine.endSession()
        presented.clear()
        committedSurfaceId?.let { sink.clear(it) }
        committedSurfaceId = null
        rootLoad = null
        fallbackShown = false
        signedOutTemplate = null
        rootScroll.reset(0)
        _state.update { it.copy(rootVisible = false, depth = 0) }
    }

    /**
     * The root entry, pushed with the flow's scope when the first root of a session commits: the
     * flow's root, or [route] when an action's `after.replace` opened it or a restored stack starts at it.
     */
    private fun rootEntry(route: String? = null): StackEntry {
        stack.root?.let { return it }
        // A root is only ever committed or restored under a flow.
        val flow = checkNotNull(flow)
        val name = route ?: flow.root
        val entry = StackEntry("e${++entrySeq}", name, flow.routes.getValue(name).surface)
        engine.openFlow(flow.scope)
        engine.openSurface(entry.id, entry.surfaceId)
        stack.push(entry)
        onStackChanged()
        return entry
    }

    // -- accounts (backend-sign-in) ----------------------------------------------------------------

    /**
     * The session of whoever the device keeps signed in: what was saved of it when it is theirs, else
     * a new one. Then every change of who is signed in, as it comes.
     */
    private suspend fun restoreAccount(accounts: ShellAccounts, startGeneration: Int) {
        val known = accounts.session.known()
        accountRequests?.signedIn(known)
        saved.string(SAVED_SCENARIO)?.let { scenario -> _state.update { it.copy(scenario = scenario) } }
        val kept = saved.string(SAVED_SESSION)?.let(SavedSession::decode)
        val theirs = known is AccountState.Present && kept?.subject == known.subject
        if (theirs) {
            followed = (known as AccountState.Present).number
            restoreJob = scope.launch { restoreSaved(startGeneration) }
        } else {
            forgetSaved()
        }
        scope.launch { accounts.session.state.collect(::follow) }
        restoreJob?.join()
        restoreJob = null
        // Saved, but past restoring: a new session.
        if (theirs && generation == startGeneration && sessions.session.value == null) signIn(checkNotNull(kept).subject)
        combine(engine.snapshot, _entries) { _, _ -> }.collect { saveStack() }
    }

    /** A sign-in replaces the stack with the flow's root, and a sign-out with the signed-out route, as a declared `replace` does. */
    private fun follow(state: AccountState) {
        accountRequests?.signedIn(state)
        when (state) {
            AccountState.Unknown -> Unit
            is AccountState.Present -> if (followed != state.number) {
                followed = state.number
                signIn(state.subject)
            }
            AccountState.SignedOut -> {
                val ended = followed != null || sessions.session.value != null
                followed = null
                endSession()
                lastSubject = null
                if (ended) diagnostics.emit(AppEvent.SESSION_SIGNED_OUT)
                _state.update { ShellUiState(scenario = it.scenario, bundle = it.bundle) }
                showSignedOut()
            }
        }
    }

    /** The signed-out route's installed template, with no value in it; nothing when the flow names none (`signedOut`) or it needs a load. */
    private fun showSignedOut() {
        if (accounts == null) return
        val route = flow?.signedOut ?: return
        val target = flow?.routes?.get(route) ?: return
        val template = bundles.installedTemplate(route)?.takeIf { it.bindings.none { binding -> binding.required } } ?: return
        if (target.handle != null || engine.scopes.surface(target.surface) == null || stack.root != null) return
        committedSurfaceId = template.surface
        signedOutTemplate = CommittedLoad("", template.surface, template.components)
        val root = rootEntry(route)
        sink.present(BundleVerifier.messagesFor(template))
        hydrateDrafts(root, template.surface)
        present(template.surface)
        _state.update { it.copy(rootVisible = true, status = ShellStatus.Ready) }
        arrange()
        bundleDrawn()
    }

    /**
     * A screen drew from the active bundle: a version switched to has proved it starts
     * (bundle-parts-device). Nothing is written unless one is pending.
     */
    private fun bundleDrawn() {
        scope.launch { bundles.drawn() }
    }

    /**
     * A built-in account event from the surface on top, handled here as a navigate is: nothing of it
     * is a composition or an action. What the person typed is read from the surface's scope by the
     * path the event names, goes to the account routes alone, and is in no event, log, trace or saved state.
     */
    fun accountEvent(surfaceId: String, name: String, context: Map<String, Any?>) {
        val top = onScreen(surfaceId) ?: return
        val requests = accountRequests ?: return diagnostics.emit(AppEvent.ACTION_UNREGISTERED)
        val request = AccountEvents.read(name, context) ?: return diagnostics.emit(AppEvent.ACTION_UNREGISTERED)
        val scope = engine.snapshot.value.surfaces[top.id] ?: return
        val shown = committedOf(top) ?: signedOutTemplate?.takeIf { it.surfaceId == surfaceId }
        val hidden = shown?.let { hiddenInputs(it, scope) }.orEmpty()
        requests.run(request) { path -> AccountEvents.typed(scope, path, hidden) }
    }

    fun confirmAccountDelete() = accountRequests?.confirmDelete() ?: Unit

    /**
     * A built-in device event from the surface on top (device-capabilities), handled here as a navigate
     * is: nothing of it is a composition or an action. Its context is checked again against the surface's
     * own scope; a typed path is read as the person left it (an input hidden now gives nothing); the
     * plugin runs, and what it answers is written under `into` as `sdk` and shown. One at a time per
     * surface: another while one runs is ignored. Nothing of it is in an event, log or trace.
     */
    fun deviceEvent(surfaceId: String, name: String, context: JsonObject) {
        val top = onScreen(surfaceId) ?: return
        if (name !in DeviceEvents.names) return diagnostics.emit(AppEvent.ACTION_UNREGISTERED)
        val scope = engine.snapshot.value.surfaces[top.id] ?: return
        val shown = committedOf(top) ?: signedOutTemplate?.takeIf { it.surfaceId == surfaceId }
        val hidden = shown?.let { hiddenInputs(it, scope) }.orEmpty()
        if (!devices.run(top.id, name, context) { path -> AccountEvents.typed(scope, path, hidden) } && !devices.busy(top.id)) {
            diagnostics.emit(AppEvent.ACTION_UNREGISTERED)
        }
    }

    fun cancelAccountDelete() = accountRequests?.cancelDelete() ?: Unit

    private fun accountPathsOf(entry: StackEntry): Set<String> =
        if (accounts == null) emptySet() else committedOf(entry)?.let { AccountEvents.paths(it.components) }.orEmpty()

    /**
     * The account's state in the app scope, at the [ACCOUNT] leaves the bundle declares written by the
     * `sdk`, and on every presented surface at `/_app`. A leaf it does not declare is not written.
     */
    private fun showAccount() {
        if (accounts == null) return
        val view = account.value
        val leaves = mapOf(
            "busy" to JsonPrimitive(view.busy),
            "code" to JsonPrimitive(view.code?.name.orEmpty()),
            "signedIn" to JsonPrimitive(view.signedIn),
            "guest" to JsonPrimitive(view.guest),
            "waitSeconds" to JsonPrimitive(view.waitSeconds),
        )
        for ((leaf, value) in leaves) {
            if (engine.write(StateEngine.Target.App, Writer.SDK, "$ACCOUNT/$leaf", value) !is WriteResult.Committed) continue
            presented.forEach { sink.hydrate(it, "$APP_MOUNT$ACCOUNT/$leaf", value) }
        }
    }

    // -- local actions and inputs (expressions-and-local-actions) -----------------------------------

    /**
     * A local action from the surface on top, or what the person typed into one of its text fields
     * (FR-T-05): written as the person through the state engine, into the surface's scope or, under
     * `/_flow`, the flow's, checked by the scope like every write; then the path and the computed
     * paths are hydrated again. Nothing is requested and nothing is offered undo. A call the scope
     * refuses, or one that cannot apply, changes nothing and is counted value-free.
     */
    fun localAction(surfaceId: String, call: JsonObject) {
        val top = onScreen(surfaceId)
        if (top == null || LocalActions.check(call) != null) return diagnostics.emit(AppEvent.ACTION_UNREGISTERED)
        val path = LocalActions.path(call) ?: return
        val inFlow = path.startsWith("$FLOW_MOUNT/")
        val pointer = if (inFlow) path.removePrefix(FLOW_MOUNT) else path
        val snapshot = engine.snapshot.value
        val state = (if (inFlow) snapshot.flow else snapshot.surfaces[top.id]) ?: return
        val value = LocalActions.apply(call, state.read(pointer), modelOf(top))
            ?: return diagnostics.emit(AppEvent.LOCAL_ACTION_REFUSED, code = Finding.FUNCTION_ARGS.name)
        val target = if (inFlow) StateEngine.Target.Flow else StateEngine.Target.Surface(top.id)
        when (val written = engine.write(target, LocalActions.writes(state, pointer, value))) {
            is WriteResult.Refused -> diagnostics.emit(AppEvent.LOCAL_ACTION_REFUSED, code = written.refusal.name)
            is WriteResult.Committed -> {
                val now = written.state.read(pointer) ?: JsonNull
                if (inFlow) stack.toList().forEach { sink.hydrate(it.surfaceId, path, now) } else sink.hydrate(surfaceId, path, now)
                hydrateDrafts(top, surfaceId, computedOnly = true)
            }
        }
    }

    /**
     * The surface data model a local action's expressions read: [entry]'s scope, with the flow,
     * session and app scopes at their mounts.
     */
    private fun modelOf(entry: StackEntry): JsonObject {
        val snapshot = engine.snapshot.value
        val own = snapshot.surfaces[entry.id]?.root ?: JsonObject(emptyMap())
        return JsonObject(own + listOfNotNull(
            snapshot.flow?.let { "_flow" to it.root },
            snapshot.session?.let { "_session" to it.root },
            snapshot.app?.let { "_app" to it.root },
        ))
    }

    /**
     * What [entry]'s scope holds that its loads do not write, into the renderer: the person's
     * drafts as typed (unless [computedOnly]) and every computed path.
     */
    private fun hydrateDrafts(entry: StackEntry, surfaceId: String, computedOnly: Boolean = false) {
        val state = engine.snapshot.value.surfaces[entry.id] ?: return
        if (!computedOnly) {
            for (pointer in StatePaths.userLeaves(state.schema.schema)) state.read(pointer)?.let { sink.hydrate(surfaceId, pointer, it) }
            for (pointer in WindowSize.paths) state.read(pointer)?.let { sink.hydrate(surfaceId, pointer, it) }
            // What a plugin wrote under a device target (device-capabilities), shown again with the drafts.
            for (pointer in DeviceEvents.targetLeaves(state.schema.schema)) state.read(pointer)?.let { sink.hydrate(surfaceId, pointer, it) }
        }
        // Computed over the lists as the surface shows them: what takes the first item takes the first still shown.
        val shown = committedOf(entry)?.let { shownLists(state, it) }.orEmpty()
        for ((pointer, value) in state.computedValues(shown)) sink.hydrate(surfaceId, pointer, value)
    }

    /** The lists of [load]'s surface that the bundle's item actions name, as the surface shows them. */
    private fun shownLists(state: ScopeState, load: CommittedLoad): Map<String, JsonArray> = actionLists(load.surfaceId).mapNotNull { list ->
        (state.read(list) as? JsonArray)?.let { list to actions.view.value.shown(load.loadId, list, it) }
    }.toMap()

    /** The lists of [surfaceId] the bundle's item actions name. */
    private fun actionLists(surfaceId: String): Set<String> = bundles.activeActions().listsOf(surfaceId)

    // -- navigation (state-scopes-and-flow) --------------------------------------------------------

    /**
     * A navigate from the surface on top: along an edge of the active flow only, with a handle into
     * the top surface's committed load when the route takes one, without one when it does not. A
     * route whose surface no active scope declares goes nowhere, like one the flow lacks. Anything
     * else is reported as a finding and requests nothing; a push beyond the stack's bound is
     * refused and the top stays.
     */
    fun navigate(surfaceId: String, route: String, position: Int?) {
        val top = onScreen(surfaceId) ?: return
        val session = sessions.session.value ?: return
        if (reloading(top)) return diagnostics.emit(AppEvent.TAP_DURING_RELOAD)
        val loadId = committedOf(top)?.loadId ?: return
        val scope = engine.snapshot.value.surfaces[top.id]
        val flow = flow
        // How many items the tapped list holds: the list the target route's handle names, in the top's scope.
        val list = flow?.routes?.get(route)?.handle?.list
        val listed = list?.let { (scope?.read(it) as? JsonArray)?.size } ?: 0
        val step = Navigator.navigate(flow, top.route, route, loadId, position, listed)
        if (step is Navigator.Step.Refused) return refuse(step.finding, session, loadId)
        // An `onWhen` route that is off is not opened (screen-availability); an `offWhen` one opens as unavailable ([pushEntry]).
        if (offForm(route) == Availability.ON_WHEN) return refuseOff()
        if (step is Navigator.Step.Switch) return switchTo(top, step, session, loadId)
        step as Navigator.Step.Push
        // The handle leaves the device: only the position, a value classed internal, may be in it.
        val handle = step.handle
        if (handle != null && (scope == null || !StateEgress.mayLeaveDevice(scope, "$list/${handle.position}/position"))) {
            return refuse(Finding.FLOW_TARGET_UNKNOWN, session, loadId)
        }
        if (engine.scopes.surface(step.target.surface) == null) return refuse(Finding.FLOW_TARGET_UNKNOWN, session, loadId)
        // From the surface beside which a pane is open (canonical-layouts), a route that sits beside it takes the pane's place.
        val pane = stack.top?.takeIf { it !== top && Panes.beside(flow, top.route, step.route) != null }
        if (pane != null && pane.route == step.route && step.handle == null) return
        if (pane == null && stack.depth >= (flow?.maxDepth ?: BackStack.MAX_DEPTH)) return refuse(Finding.FLOW_STACK_LIMIT, session, loadId)

        if (top === stack.root) rootScroll.position.let { engine.write(StateEngine.Target.Surface(top.id), Writer.SDK, VIEW_SCROLL, JsonPrimitive(it)) }
        held {
            if (pane != null) pop()
            val entry = pushEntry(step.route, step.target.surface, step.handle, session) ?: return@held refuse(Finding.FLOW_STACK_LIMIT, session, loadId)
            openSupporting(entry, session)
        }
    }

    /**
     * A navigate along a switch edge (tab-routes): the top-level destination [step] names sits on the
     * root, or is the root. With a flow one deep, a target other than the root is refused
     * (`FLOW_STACK_LIMIT`) and nothing changes; a stack that is already what the switch would leave
     * stays as it is (a supporting route opened beside the last kept entry counts as part of it);
     * otherwise the stack is popped to the root entry by entry, each popped entry's controller and
     * scope disposed as back disposes them, and the target is pushed unless it is the root.
     */
    private fun switchTo(top: StackEntry, step: Navigator.Step.Switch, session: Session, loadId: String) {
        val flow = flow ?: return refuse(Finding.FLOW_TARGET_UNKNOWN, session, loadId)
        if (engine.scopes.surface(step.target.surface) == null) return refuse(Finding.FLOW_TARGET_UNKNOWN, session, loadId)
        // The stack's first entry is the root: the flow's, or the route an action's after.replace opened.
        val root = rootRoute ?: flow.root
        val toRoot = step.route == root
        if (!toRoot && flow.maxDepth == 1) return refuse(Finding.FLOW_STACK_LIMIT, session, loadId)
        val kept = if (toRoot) listOf(root) else listOf(root, step.route)
        val routes = stack.toList().map { it.route }
        val rest = routes.drop(kept.size)
        if (routes.take(kept.size) == kept && (rest.isEmpty() || rest == listOfNotNull(flow.routes[kept.last()]?.supporting))) return

        if (top === stack.root) rootScroll.position.let { engine.write(StateEngine.Target.Surface(top.id), Writer.SDK, VIEW_SCROLL, JsonPrimitive(it)) }
        held {
            while (pop() != null) Unit
            if (!toRoot) {
                val entry = pushEntry(step.route, step.target.surface, null, session) ?: return@held refuse(Finding.FLOW_STACK_LIMIT, session, loadId)
                openSupporting(entry, session)
            }
        }
        // Uncovered, the root may have been marked stale while it was under the popped entries, as after back.
        if (toRoot) catchUp()
    }

    /**
     * Pushes [main]'s supporting route over it when the window is expanded (canonical-layouts), so the
     * two open side by side: one more composition, as navigating to it would be. A supporting route
     * that takes a handle, or a full stack, opens nothing; at compact and medium the person reaches it
     * by its edge.
     */
    private fun openSupporting(main: StackEntry, session: Session) {
        if (!Panes.paned(windowClass)) return
        val flow = flow ?: return
        val name = flow.routes[main.route]?.supporting ?: return
        val target = flow.routes[name]?.takeIf { it.handle == null } ?: return
        if (stack.depth >= flow.maxDepth) return
        pushEntry(name, target.surface, null, session)
    }

    /** Runs [change] to the stack and draws its outcome once, not each step of it. */
    private inline fun held(change: () -> Unit) {
        val was = holdArrange
        holdArrange = true
        try {
            change()
        } finally {
            holdArrange = was
        }
        if (!was) onStackChanged()
    }

    /**
     * Pushes [route]'s surface with its own [RouteController], which loads it by [handle], or without
     * one when the route takes none. Null when the stack is full, or when the active flow and scopes
     * do not give [route] that surface and that kind of handle (a restored entry is checked again).
     * A route that is off (screen-availability) is not pushed when its form is `onWhen` (null: a
     * supporting route is then not opened), and takes its place without a load, as
     * [RouteStatus.Unavailable], when its form is `offWhen`.
     */
    private fun pushEntry(route: String, surfaceId: String, handle: NavigationHandle?, session: Session): StackEntry? {
        val target = flow?.routes?.get(route) ?: return null
        if (target.surface != surfaceId || (target.handle == null) != (handle == null)) return null
        if (engine.scopes.surface(surfaceId) == null) return null
        val off = offForm(route)
        if (off == Availability.ON_WHEN) return null
        val entry = StackEntry("e${++entrySeq}", route, surfaceId, handle)
        if (stack.push(entry) is BackStack.Push.Refused) return null
        engine.openSurface(entry.id, entry.surfaceId)
        val gen = generation
        attachView(entry, session, available = off == null) { gen == generation && live(entry) }
        diagnostics.emit(AppEvent.SURFACE_PUSHED)
        onStackChanged()
        return entry
    }

    /**
     * Whether [entry] is on screen by the stack's shape: on top, or directly under a route that sits
     * beside it (canonical-layouts). Not by the width, so a load does not fail because the window turned.
     */
    private fun live(entry: StackEntry): Boolean {
        val top = stack.top ?: return false
        if (top === entry) return true
        val list = stack.toList()
        return list.size >= 2 && list[list.size - 2] === entry && Panes.beside(flow, entry.route, top.route) != null
    }

    /**
     * [entry]'s own [RouteController], which loads [entry]'s surface by its handle while [isLive]; or,
     * when the route's screen names components this build cannot draw (native-components, D5), shows
     * "Update the app to use this" with no load, reported once.
     */
    private fun attachView(entry: StackEntry, session: Session, available: Boolean = true, isLive: () -> Boolean) {
        val lacking = if (available) updateRequired(entry.route, session) else null
        entry.view = RouteController(
            loader = loader,
            sink = sink,
            engine = engine,
            diagnostics = this.diagnostics,
            session = session,
            surfaceId = entry.surfaceId,
            handle = entry.handle,
            entry = entry.id,
            parent = scope,
            newId = newId,
            lastSequence = { lastSequence },
            onApplied = ::applied,
            isLive = isLive,
            onSessionLost = ::sessionLost,
            onCommitted = { load, replaced ->
                replaced?.let { actions.forgetLoad(it.loadId) }
                present(load.surfaceId)
                hydrateDrafts(entry, load.surfaceId)
                // Marked while its first load ran, whose answer may predate the action.
                catchUp()
                // A list committed at expanded width may now show its empty pane.
                if (replaced == null) arrange()
            },
            onReloadFailed = { entry.stale = true },
            available = available,
            onRouteOff = { routeOff(entry) },
            updateRequired = lacking,
        )
    }

    /**
     * A load of [entry]'s surface was refused `ROUTE_OFF` (screen-availability): its route is off from
     * now on. An `onWhen` entry is popped, with whatever is open over it; an `offWhen` entry stays, as
     * unavailable, and what it had drawn goes. A route the signed flow gives no rule is not judged.
     */
    private fun routeOff(entry: StackEntry): RouteOff {
        // An empty-pane screen is no route's entry; a route the flow gives no rule cannot be off.
        if (stack.toList().none { it === entry }) return RouteOff.UNJUDGED
        val form = flow?.routes?.get(entry.route)?.availability?.takeIf { it in Availability.FORMS } ?: return RouteOff.UNJUDGED
        bundles.routeRefused(entry.route, sessions.session.value?.contract?.environment)
        availabilityChanged()
        if (form == Availability.OFF_WHEN) {
            committedOf(entry)?.let { actions.forgetLoad(it.loadId) }
            presented -= entry.surfaceId
            return RouteOff.UNAVAILABLE
        }
        held {
            while (stack.top !== entry && stack.depth > 1) pop()
            pop()
        }
        catchUp()
        return RouteOff.POPPED
    }

    /** A pushed surface applied [sequence]; kept so an older definition is still stale after a restore. */
    private fun applied(sequence: Int) {
        lastSequence = maxOf(lastSequence, sequence)
        saved.putInt(SAVED_SEQUENCE, lastSequence)
    }

    /** The committed load of [entry]'s surface: a handle points into it, and a refusal is reported against it. */
    private fun committedOf(entry: StackEntry): CommittedLoad? = if (entry === stack.root) rootLoad else entry.view?.committed

    // -- declared actions (generic-actions) ---------------------------------------------------------

    /**
     * A declared action from the surface on top, dispatched by its declaration: on the surface's
     * committed load, or on the item at [position] of the list the action names. The position leaves
     * the device, so it must be a value the scope classes as allowed to. Anything undeclared, for
     * another surface or of the wrong shape requests nothing and is counted value-free.
     *
     * Returns the wait of the invocation it started (catalog-gaps), which ties it to the control that
     * raised it; null when it started none.
     */
    fun raiseAction(surfaceId: String, name: String, position: Int?): InvocationWait? {
        val top = onScreen(surfaceId) ?: return null
        if (sessions.session.value == null) return null
        if (reloading(top)) return none(AppEvent.TAP_DURING_RELOAD)
        val action = bundles.activeActions()[name]?.takeIf { surfaceId in it.surfaces }
            ?: return none(AppEvent.ACTION_UNREGISTERED)
        val load = committedOf(top) ?: return null
        val scope = engine.snapshot.value.surfaces[top.id] ?: return null
        (diagnostics as? DevelopmentCheckpoints)?.checkpoint(DevelopmentStage.ACTION_INVOKED, loadId = load.loadId, action = action.name)
        val arguments = ActionArguments.read(action, scope, if (action.arguments.isEmpty()) emptySet() else hiddenInputs(load, scope))
        val succeeded = { onSucceeded(top, action) }
        val undone = { settled(top, action) }
        val id = when (action.target) {
            ActionTarget.LOAD -> {
                if (position != null) return none(AppEvent.ACTION_UNREGISTERED)
                actions.invoke(action, load.loadId, arguments = arguments, onSucceeded = succeeded, onUndone = undone)
            }
            ActionTarget.ITEM -> {
                val list = action.list
                if (position == null || list == null) return none(AppEvent.ACTION_UNREGISTERED)
                if (!StateEgress.mayLeaveDevice(scope, "$list/$position/${BaseProfile.Handle.ITEM_PROPERTY}")) return null
                val item = scope.read("$list/$position") as? JsonObject ?: return null
                actions.invoke(action, load.loadId, position, item, arguments, onSucceeded = succeeded, onUndone = undone)
            }
        }
        return id?.let { InvocationWait(it, action, actions.view) }
    }

    /** Counts [event] value-free; nothing was started. */
    private fun none(event: AppEvent): InvocationWait? {
        diagnostics.emit(event)
        return null
    }

    /**
     * The paths whose every input the surface on top has hidden now (conditional-display), read over
     * its data model as the person sees it: the lists and session values with the pending effects
     * applied, as [renderActions] draws them.
     */
    private fun hiddenInputs(load: CommittedLoad, scope: ScopeState): Set<String> {
        return Visibility.inputPaths(load.components, inspectionModel(load, scope)).hidden
    }

    private fun inspectionModel(load: CommittedLoad, scope: ScopeState): JsonObject {
        val snapshot = engine.snapshot.value
        val model = scope.shownTree(shownLists(scope, load)) + listOfNotNull(
            snapshot.flow?.let { "_flow" to it.root },
            snapshot.session?.let { "_session" to it.shownTree(actions.view.value.values) },
            snapshot.app?.let { "_app" to it.root },
        )
        return JsonObject(model)
    }

    // -- development inspection (the Studio's running-feature inspector; Android only for now) ---------

    /** A fixed projection of whether the surface on top and the session are the ones the Studio expects; no value. */
    fun checkpointDevelopment(nonce: String, expectedSurface: String, expectedSubject: String): JsonObject {
        val liveSession = sessions.session.value?.takeIf { expiresAt?.let { deadline -> now() < deadline } == true }
        val top = stack.top
        val surface = if (liveSession != null && top != null && committedOf(top) != null &&
            (top !== stack.root || !fallbackShown) && !reloading(top)) top.surfaceId else null
        return DevelopmentProjection.checkpoint(nonce,bundles.activeRef()?.toString(),surface,liveSession?.subject,expectedSurface,expectedSubject)
    }

    /** The committed load of the surface [surface] on screen; null when it is not on screen or not committed. */
    fun developmentLoad(surface: String): String? =
        onScreen(surface)?.let { committedOf(it)?.loadId }

    /**
     * A fixed projection of component [id] of [surface] as the person sees it now: its visibility, its
     * action's state and which of [paths] are present, never their values. A platform adds its trace.
     */
    fun inspectSelection(nonce: String, surface: String, id: String, digest: String, paths: List<String>): JsonObject {
        val bundle = bundles.activeRef()?.toString()
        val top = onScreen(surface)
        val load = top?.let { committedOf(it) }
        val snapshot = engine.snapshot.value
        val scope = top?.let { snapshot.surfaces[it.id] }
        if (top == null || top.surfaceId != surface || load == null || scope == null)
            return DevelopmentProjection.result(nonce, bundle, "SURFACE_INACTIVE")
        if (DevelopmentProjection.digest(load.components) != digest)
            return DevelopmentProjection.result(nonce, bundle, "TEMPLATE_CHANGED")
        val model = inspectionModel(load, scope)
        val node = load.components.firstOrNull { (it["id"] as? JsonPrimitive)?.content == id }
        val event = (node?.get("action") as? JsonObject)?.get("event") as? JsonObject
        val name = (event?.get("name") as? JsonPrimitive)?.content
        val declaration = name?.let { bundles.activeActions()[it] }
        val action = when {
            name == null -> "unavailable"
            sessions.session.value == null -> "no-session"
            reloading(top) -> "reloading"
            declaration == null -> "unavailable"
            !ActionArguments.complete(declaration, ActionArguments.read(declaration, scope, hiddenInputs(load, scope))) -> "required-input-missing"
            declaration.confirmation != null -> "confirmation-required"
            else -> "ready"
        }
        val availability = paths.map { path ->
            val owner = when {
                path.startsWith("/_session/") -> snapshot.session to path.removePrefix("/_session")
                path.startsWith("/_flow/") -> snapshot.flow to path.removePrefix("/_flow")
                path.startsWith("/_app/") -> snapshot.app to path.removePrefix("/_app")
                else -> scope to path
            }
            when {
                owner.first?.classOf(owner.second)?.wire != "public" -> "restricted"
                Expressions.pointer(model, path) == JsonNull -> "absent-or-null"
                else -> "present"
            }
        }
        return DevelopmentProjection.result(nonce, bundle, DevelopmentProjection.visibility(load.components, model, id), action, availability)
    }

    /** The trust zone took [action], invoked from [entry]: what the person typed for it goes, what it changed is marked, then its declared route opens. */
    private fun onSucceeded(entry: StackEntry, action: DeclaredAction) {
        // What the person typed goes once it has done its job; what a plugin wrote stays (device-capabilities).
        val paths = engine.snapshot.value.surfaces[entry.id]?.schema?.schema.let { schema ->
            ActionArguments.paths(action).filter { StatePaths.nodeAt(schema, it)?.let(StatePaths::writerOf) == Writer.USER }
        }
        if (paths.isNotEmpty() && entry.id in engine.snapshot.value.surfaces) {
            when (val cleared = engine.clear(StateEngine.Target.Surface(entry.id), Writer.USER, paths)) {
                is WriteResult.Refused -> diagnostics.emit(AppEvent.LOCAL_ACTION_REFUSED, code = cleared.refusal.name)
                is WriteResult.Committed -> {
                    for (path in paths) {
                        // An input shows empty text for "", and keeps what it holds for an absent value.
                        val text = StatePaths.nodeAt(cleared.state.schema.schema, path)?.get("type") == JsonPrimitive("string")
                        sink.hydrate(entry.surfaceId, path, if (text) JsonPrimitive("") else JsonNull)
                    }
                    hydrateDrafts(entry, entry.surfaceId, computedOnly = true)
                }
            }
        }
        settled(entry, action) { action.after?.let { after -> openAfter(after, action) } }
    }

    /**
     * The trust zone took [action] or its undo, invoked from [entry]: every entry is marked before
     * anything [moves] the stack, and the one on top catches up. An optimistic action's own surface
     * is left alone, or a run of quick item actions would fail after the first, each naming the load.
     */
    private fun settled(entry: StackEntry, action: DeclaredAction, moves: () -> Unit = {}) {
        val own = action.optimistic.isEmpty()
        for (each in stack.toList()) if (own || each !== entry) each.stale = true
        moves()
        if (own || reloadHeld || stack.top !== entry) catchUp()
    }

    /**
     * The entry on top loads again if it is stale, unless the queue still has work that names its
     * load or an approval is open: [onActionsChanged] tries again when that ends. A first load still
     * running is left to commit first. Every load but the top's would strand what is above it.
     */
    private fun catchUp() {
        reloadHeld = false
        val top = stack.top ?: return
        if (!top.stale) return
        if (!actions.view.value.idle) {
            reloadHeld = true
            return
        }
        val view = top.view
        if (view == null) {
            (diagnostics as? DevelopmentCheckpoints)?.checkpoint(DevelopmentStage.REFRESH_STARTED, loadId = committedOf(top)?.loadId)
            return load()
        }
        if (view.committed == null || checkLocalExpiry()) return
        (diagnostics as? DevelopmentCheckpoints)?.checkpoint(DevelopmentStage.REFRESH_STARTED, loadId = committedOf(top)?.loadId)
        top.stale = false
        view.reload()
    }

    /** `surface.refresh`, or the host's own control: the surface on top loads again, and only that one. */
    fun refresh() {
        val top = stack.top ?: return load()
        top.stale = true
        catchUp()
    }

    /** Whether [entry]'s committed surface is being replaced: what a tap on it would name may already be superseded. */
    private fun reloading(entry: StackEntry): Boolean = when (val view = entry.view) {
        null -> rootLoad != null && _state.value.status == ShellStatus.Loading
        else -> view.reloading.value
    }

    /**
     * The route the action declares for its success: replacing the whole stack with it when it says
     * so (tab-routes), popping to the root first when it says so, otherwise along the edge the
     * bundle's check found from the action's surface. An outcome settled
     * later, by Check again, may find another surface on top; then there is no edge to follow.
     */
    private fun openAfter(after: DeclaredAfter, action: DeclaredAction) {
        val session = sessions.session.value ?: return
        val target = flow?.routes?.get(after.route) ?: return
        // An `onWhen` route that is off is not opened, and nothing is popped for it (screen-availability).
        if (offForm(after.route) == Availability.ON_WHEN) return refuseOff()
        if (after.replace) return replaceWith(after.route, target)
        if (!after.reset && stack.top?.surfaceId !in action.surfaces) return
        // Nothing popped to loads: the route goes over the root at once. A root left uncovered by a refused push loads below.
        held {
            if (after.reset) while (stack.depth > 1) pop()
            val entry = pushEntry(after.route, target.surface, null, session)
            if (entry == null) diagnostics.emit(AppEvent.NAVIGATION_REFUSED, code = Finding.FLOW_STACK_LIMIT.name) else openSupporting(entry, session)
        }
    }

    /**
     * An action's `after.replace` (tab-routes): every entry is popped as back pops it, from the top,
     * the root included, each with its controller, scope and load, and [route] opens as the stack's
     * only entry, the root from then on, loaded as the root is. A stack that is already exactly
     * [route] is left as it is: the success marked it stale, and it loads again as after any action.
     */
    private fun replaceWith(route: String, target: FlowRoute) {
        if (stack.toList().map { it.route } == listOf(route)) return
        if (engine.scopes.surface(target.surface) == null || target.handle != null) {
            return diagnostics.emit(AppEvent.NAVIGATION_REFUSED, code = Finding.FLOW_TARGET_UNKNOWN.name)
        }
        held {
            while (pop() != null) Unit
            dropRoot()
            rootEntry(route)
        }
        load()
    }

    /** The root goes as a popped entry goes: its load, its scope and its surface; the flow's scope stays. */
    private fun dropRoot() {
        disposeEmptyPane()
        val root = stack.clear().singleOrNull() ?: return
        rootLoad?.let { actions.forgetLoad(it.loadId) }
        rootLoad = null
        engine.closeSurface(root.id)
        committedSurfaceId?.let { sink.clear(it); sink.pane(it, null); presented -= it }
        committedSurfaceId = null
        fallbackShown = false
        rootScroll.reset(0)
        _state.update { it.copy(rootVisible = false) }
        diagnostics.emit(AppEvent.SURFACE_POPPED)
    }

    /**
     * The person approved the sheet. A sheet whose declaration sets `confirmation.authenticate` asks the
     * device's owner check first (device-capabilities): passed, it confirms that sheet; failed or
     * cancelled, the sheet stays open and nothing is sent; on a device with no screen lock it says so and
     * Confirm is off.
     */
    fun confirm() {
        val sheet = actions.view.value.approval as? Approval.Sheet ?: return
        if (sheet.authenticate) devices.check(actions) else actions.confirm()
    }

    /** The person closed the sheet, by Cancel, the scrim or back: nothing further is sent. */
    fun cancelApproval() = actions.cancel()

    /** Asks about an unknown outcome with the same ticket and key. */
    fun checkAgain() = actions.checkAgain()

    fun undo(id: Long) = actions.undo(id)

    fun dismissUndo(id: Long) = actions.dismissOffer(id)

    /** The undo offer whose bar is timing out, and its timer; one at a time, as the bar shows one. */
    private var undoTimer: Pair<Long, Job>? = null

    /**
     * The undo bar shows offer [id]. Unless touch exploration is on ([timed] false), it closes after
     * [UNDO_MILLIS]. The timer lives here, not in the screen, so a redraw or a
     * configuration change neither restarts nor cancels it.
     */
    fun undoShown(id: Long, timed: Boolean) {
        if (undoTimer?.first == id && timed) return
        undoTimer?.second?.cancel()
        undoTimer = if (!timed) null else id to scope.launch {
            delay(UNDO_MILLIS)
            actions.dismissOffer(id)
        }
    }

    fun acknowledge(notice: ActionNotice) = actions.acknowledge(notice)

    /** The notice whose bar is timing out, and its timer; one at a time, as the bar shows one. */
    private var noticeTimer: Pair<ActionNotice, Job>? = null

    /**
     * The bar shows [notice] (device-fixes-from-a-customer-run, U22): a notice offers no action of its
     * own, only an acknowledgement, so it does not stay. Unless touch exploration is on ([timed] false,
     * WCAG 2.2.1, as for the undo bar), it closes after [NOTICE_MILLIS] when it reports what was done
     * and after [NOTICE_LONG_MILLIS] when it reports what was not. The timer lives here, as the undo
     * bar's does, so a redraw neither restarts nor cancels it.
     */
    fun noticeShown(notice: ActionNotice, timed: Boolean) {
        if (noticeTimer?.first == notice && timed) return
        noticeTimer?.second?.cancel()
        noticeTimer = if (!timed) null else notice to scope.launch {
            delay(if (notice.kind == ActionNotice.Kind.APPLIED) NOTICE_MILLIS else NOTICE_LONG_MILLIS)
            actions.acknowledge(notice)
        }
    }

    /**
     * The host window's size classes (window-size), measured by the screen before its first frame and
     * again in the frame they change: written into every surface scope as `sdk`, then the two paths
     * and the computed paths that may read them into each surface on the stack. Nothing else in any
     * scope changes and nothing is requested; the renderer resolves its size maps from the same
     * classes ([SurfaceSink.window]).
     */
    fun onWindow(classes: WindowClasses, widthDp: Float? = null) {
        sink.window(classes)
        windowClass = classes.width
        val measured = widthDp != null && widthDp != windowDp
        if (widthDp != null) windowDp = widthDp
        val changed = engine.setWindow(classes)
        if (changed) {
            for (entry in stack.toList() + listOfNotNull(emptyPane?.entry)) {
                // A surface still loading takes the window with its first commit; the renderer has nothing to write into yet.
                if (!shown(entry)) continue
                val state = engine.snapshot.value.surfaces[entry.id] ?: continue
                for (pointer in WindowSize.paths) state.read(pointer)?.let { sink.hydrate(entry.surfaceId, pointer, it) }
                hydrateDrafts(entry, entry.surfaceId, computedOnly = true)
            }
        }
        // The panes are rearranged in the same frame (canonical-layouts): what is composed moves, nothing is asked for.
        if (changed || measured) arrange()
    }

    /** Whether [entry]'s surface is in the renderer: committed, or for the root, the installed template shown in its place. */
    private fun shown(entry: StackEntry): Boolean = if (entry === stack.root) committedSurfaceId != null else committedOf(entry) != null

    /** The entry on screen that draws [surfaceId]: the one on top, the one beside it, or the empty pane's screen. */
    private fun onScreen(surfaceId: String): StackEntry? {
        val layout = _panes.value
        if (layout.main == null) return stack.top?.takeIf { it.surfaceId == surfaceId }
        return listOfNotNull(layout.main, layout.beside).firstOrNull { it.surfaceId == surfaceId }
    }

    /**
     * Draws the stack at the window's width (canonical-layouts). At expanded width the route on top
     * sits beside the one under it when the flow says so: a detail beside the list its handle names, a
     * supporting route beside its main route; a list on top with nothing beside it gets its empty
     * pane. Otherwise the top is drawn alone. Every surface's `/window/pane` and pane class follow,
     * the list marks the item its detail shows, and `/_flow/depth` counts the levels as drawn.
     * The stack is not changed, nothing is recomposed, and only a list's empty-pane screen, the first
     * time it is drawn, is a request.
     */
    private fun arrange() {
        if (holdArrange) return
        val entries = stack.toList()
        val top = entries.lastOrNull()
        val lower = entries.getOrNull(entries.size - 2)
        val flow = flow
        val paned = Panes.paned(windowClass)
        val kind = if (paned && top != null && lower != null) Panes.beside(flow, lower.route, top.route) else null
        emptyPane?.takeIf { empty -> entries.none { it.id == empty.listId } }?.let { disposeEmptyPane() }
        val layout = when {
            kind != null -> PaneLayout(lower, top, kind)
            paned && top != null && Panes.hasDetail(flow, top.route) -> PaneLayout(top, emptyPaneOf(top), Panes.Kind.DETAIL, emptyPane = true)
            else -> PaneLayout(top)
        }
        val classes = layout.kind?.let { k ->
            val width = windowDp ?: return@let null
            val layouts = _activePack.value.sys.layouts
            Panes.classes(k, width, layouts.getValue("listPane").toFloat(), layouts.getValue("supportingPane").toFloat())
        }
        val arranged = layout.copy(mainPane = classes?.first, besidePane = classes?.second)
        val drawn = listOfNotNull(arranged.main, arranged.beside)
        for (entry in entries + listOfNotNull(emptyPane?.entry)) if (drawn.none { it === entry }) setPane(entry, null)
        arranged.main?.let { setPane(it, arranged.mainPane) }
        arranged.beside?.let { setPane(it, arranged.besidePane) }

        // The list marks the item its detail pane shows.
        val selection = arranged.takeIf { it.kind == Panes.Kind.DETAIL && !it.emptyPane }?.let { a ->
            val position = a.beside?.handle?.position ?: return@let null
            a.main!!.surfaceId to Selection(a.beside.route, position)
        }
        if (selectedSurface != null && selectedSurface != selection?.first) sink.select(selectedSurface!!, null)
        selection?.let { (surface, selected) -> sink.select(surface, selected) }
        selectedSurface = selection?.first

        _panes.value = arranged
        val depth = stack.depth - (if (arranged.split && !arranged.emptyPane) 1 else 0)
        if (depth > 0) engine.write(StateEngine.Target.Flow, Writer.SDK, FLOW_DEPTH, JsonPrimitive(depth))
        _state.update { it.copy(depth = depth) }
    }

    /** [entry] drawn in a pane of width class [pane], or full width when null: its renderer and its scope's `/window/pane`. */
    private fun setPane(entry: StackEntry, pane: SizeClass?) {
        sink.pane(entry.surfaceId, pane)
        if (!engine.setPane(entry.id, pane) || !shown(entry)) return
        engine.snapshot.value.surfaces[entry.id]?.read(WindowSize.PANE)?.let { sink.hydrate(entry.surfaceId, WindowSize.PANE, it) }
        hydrateDrafts(entry, entry.surfaceId, computedOnly = true)
    }

    /**
     * The empty-pane screen of [list] (canonical-layouts): the one already composed for it, or, once the
     * list's own load is committed, a new one composed as any surface is, with its own scope and view
     * model and no handle. Null when the list's route names none: the pane is then blank.
     */
    private fun emptyPaneOf(list: StackEntry): StackEntry? {
        emptyPane?.let { if (it.listId == list.id) return it.entry else disposeEmptyPane() }
        val screen = flow?.routes?.get(list.route)?.emptyPane ?: return null
        val session = sessions.session.value ?: return null
        if (committedOf(list) == null || engine.scopes.surface(screen.surface) == null) return null
        val entry = StackEntry("e${++entrySeq}", "", screen.surface)
        engine.openSurface(entry.id, entry.surfaceId)
        val gen = generation
        emptyPane = EmptyPane(list.id, entry)
        attachView(entry, session) { gen == generation && emptyPane?.entry === entry }
        return entry
    }

    private fun disposeEmptyPane() {
        val empty = emptyPane ?: return
        emptyPane = null
        val entry = empty.entry
        committedOf(entry)?.let { actions.forgetLoad(it.loadId) }
        entry.view?.dispose()
        engine.closeSurface(entry.id)
        sink.clear(entry.surfaceId)
        sink.pane(entry.surfaceId, null)
        presented -= entry.surfaceId
    }

    /** [surfaceId] is on screen: it reads the session's values from now on. */
    private fun present(surfaceId: String) {
        presented += surfaceId
        renderActions(actions.view.value)
        showAccount()
    }

    /**
     * The trust zone's values into the session scope; then what every presented surface reads. A lost
     * session ends here as on a load.
     */
    private fun onActionsChanged(view: ActionView) {
        if (view.notice?.kind == ActionNotice.Kind.SESSION_LOST) {
            actions.acknowledge(view.notice!!)
            return sessionLost()
        }
        val confirmed = view.confirmed
        if (confirmed != null && confirmed != writtenValues) {
            writtenValues = confirmed
            engine.write(StateEngine.Target.Session, confirmed.values.map { (path, value) -> Write(Writer.SERVER, path, value) })
        }
        renderActions(view)
        if (reloadHeld && !actions.answering) catchUp()
    }

    /** The session's values with the pending effects applied on every presented surface, and the lists whose overlay changed. */
    private fun renderActions(view: ActionView) {
        for ((path, value) in view.values) presented.forEach { sink.hydrate(it, "$SESSION_MOUNT$path", value) }
        for (gone in shownValues.keys - view.values.keys) presented.forEach { sink.hydrate(it, "$SESSION_MOUNT$gone", JsonNull) }
        shownValues = view.values
        for (entry in stack.toList()) {
            val load = committedOf(entry) ?: continue
            if (load.surfaceId !in presented) continue
            for (list in actionLists(load.surfaceId)) {
                val key = LoadList(load.loadId, list)
                val overlay = view.overlays[key]
                if (overlay == renderedOverlays[key]) continue
                renderedOverlays = if (overlay == null) renderedOverlays - key else renderedOverlays + (key to overlay)
                val scope = engine.snapshot.value.surfaces[entry.id] ?: continue
                (scope.read(list) as? JsonArray)?.let { sink.hydrate(load.surfaceId, list, view.shown(load.loadId, list, it)) }
                hydrateDrafts(entry, load.surfaceId, computedOnly = true)
            }
        }
    }

    /**
     * System back, or the top surface's own back action: pops the top surface; at the root it is the
     * host's. With a detail pane open it closes the pane; with a supporting pane open, system back
     * closes the main route and its supporting route together (canonical-layouts).
     */
    fun back(): Boolean = back(both = _panes.value.let { it.kind == Panes.Kind.SUPPORTING && !it.emptyPane && it.beside === stack.top })

    private fun back(both: Boolean): Boolean {
        var popped = false
        held {
            popped = pop() != null
            if (popped && both) pop()
        }
        if (!popped) return false
        catchUp()
        return true
    }

    /**
     * A surface's own back action: the one on top goes back as [back] does, except that a supporting
     * pane's own back closes only itself; the route a pane is open beside closes with its pane.
     */
    fun backFrom(surfaceId: String) {
        val layout = _panes.value
        when {
            stack.top?.surfaceId == surfaceId -> back(both = false)
            layout.split && !layout.emptyPane && layout.main?.surfaceId == surfaceId -> back(both = true)
        }
    }

    private fun pop(): StackEntry? {
        val popped = stack.pop() ?: return null
        committedOf(popped)?.let { actions.forgetLoad(it.loadId) }
        popped.view?.dispose()
        engine.closeSurface(popped.id)
        sink.clear(popped.surfaceId)
        sink.pane(popped.surfaceId, null)
        presented -= popped.surfaceId
        stack.top?.let { top -> rootScroll.reset(scrollOf(top)) }
        diagnostics.emit(AppEvent.SURFACE_POPPED)
        onStackChanged()
        return popped
    }

    private fun refuse(finding: Finding, session: Session, loadId: String) {
        diagnostics.emit(AppEvent.NAVIGATION_REFUSED, code = finding.name)
        scope.launch { reporter.report(session, loadId, finding.name) }
    }

    private fun onStackChanged() {
        if (holdArrange) return
        _entries.value = stack.toList()
        arrange()
    }

    companion object {
        /** How long a new session's root waits for a changed bundle to arrive and verify. */
        private val BUNDLE_WAIT = 2.seconds
        private const val VIEW_SCROLL = "/view/scroll"
        private const val FLOW_MOUNT = "/_flow"
        private const val FLOW_DEPTH = "/depth"
        private const val SESSION_SUBJECT = "/subject"
        /** Where a surface reads the session scope. */
        private const val SESSION_MOUNT = "/_session"
        /** No bundle is stored, shipped or served: nothing can be shown. */
        const val BUNDLE_UNAVAILABLE = "BUNDLE_UNAVAILABLE"
        private const val APP_BUNDLE = "/bundle"
        /** Where a surface reads the app scope, and the account's leaves in it. */
        private const val APP_MOUNT = "/_app"
        private const val ACCOUNT = "/account"
        /** How long what is saved of an account's session may be restored; whether it is still signed in is the sign-in service's answer. */
        private val ACCOUNT_KEPT = 30.days
        /**
         * Saved-state keys: the live session, the kept stack and the session's last applied sequence,
         * all forgotten when the session ends; and the host's request option, which is not part of it.
         */
        const val SAVED_SESSION = "orchel.session"
        const val SAVED_STACK = "orchel.stack"
        const val SAVED_SEQUENCE = "orchel.sequence"
        const val SAVED_SCENARIO = "host.scenario"

        /** How long the undo bar stays when touch exploration is off. */
        const val UNDO_MILLIS = 5_000L

        /** How long a notice of what was done stays (Material's short snackbar), and one of what was not (its long one). */
        const val NOTICE_MILLIS = 4_000L
        const val NOTICE_LONG_MILLIS = 10_000L

        /** The lifetime assumed when a session carries none (or a non-positive one): the fixture service's grant. */
        const val DEFAULT_SESSION_SECONDS = 900

        /**
         * Ends a session locally a little before the service would (by a tenth of its lifetime, at
         * most 30 s), so a request does not race the service's own expiry.
         */
        fun localLifetime(issuedSeconds: Int): Duration =
            (issuedSeconds * 1_000L - min(30_000L, issuedSeconds * 100L)).milliseconds
    }
}
