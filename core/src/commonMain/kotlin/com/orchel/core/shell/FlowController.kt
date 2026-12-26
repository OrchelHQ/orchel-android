package com.orchel.core.shell

import com.orchel.core.account.AccountEvents
import com.orchel.core.account.AccountRequest
import com.orchel.core.account.AccountState
import com.orchel.core.account.PeopleSource
import com.orchel.core.account.Person
import com.orchel.core.account.ProviderSignIn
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
import com.orchel.core.bundle.SyncOutcome
import com.orchel.core.channel.ChannelOutcome
import com.orchel.core.diagnostics.AppEvent
import com.orchel.core.diagnostics.DevelopmentCheckpoints
import com.orchel.core.diagnostics.DevelopmentStage
import com.orchel.core.diagnostics.DiagnosticsSink
import com.orchel.core.expr.Expressions
import com.orchel.core.expr.LocalActions
import com.orchel.core.expr.Visibility
import com.orchel.core.files.AppFiles
import com.orchel.core.files.FileProblem
import com.orchel.core.files.FileSending
import com.orchel.core.files.FilesFirst
import com.orchel.core.files.StoredFile
import com.orchel.core.files.StoredFiles
import com.orchel.core.flow.BackStack
import com.orchel.core.flow.Navigator
import com.orchel.core.flow.Panes
import com.orchel.core.flow.ScreenRules
import com.orchel.core.hydration.Hydrator
import com.orchel.core.load.LoadOutcome
import com.orchel.core.load.ReleaseComposer
import com.orchel.core.load.SurfaceComposer
import com.orchel.core.load.SurfaceLoader
import com.orchel.core.load.SurfaceWrites
import com.orchel.core.pack.ResolvedPack
import com.orchel.core.profile.BaseProfile
import com.orchel.core.profile.Finding
import com.orchel.core.profile.ValueType
import com.orchel.core.protocol.BundleRef
import com.orchel.core.protocol.CompositionEnvelope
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
import com.orchel.core.state.string
import com.orchel.core.state.StatePaths
import com.orchel.core.state.WindowClasses
import com.orchel.core.state.WindowSize
import com.orchel.core.state.Write
import com.orchel.core.state.WriteResult
import com.orchel.core.state.Writer
import com.orchel.core.transport.AppBackend
import com.orchel.core.transport.FailureCode
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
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
 * The SDK's host of one flow (generic-shell; FR-T-03, FR-K-07): owner of whom it is open for, load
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
 * A screen (device-composes) is composed on the phone from the release it holds and drawn at once;
 * only one that has data asks the app's backend, once ([SurfaceLoader]). While that answer is on its
 * way, or when it does not come, the layout stays with a message and retry. The first screen waits for
 * nothing on a network: the channel, the wake of the backend and the credential go out beside it
 * ([AppWatch]), and only when the channel gives this install another release does the root's data wait
 * for it, for at most [BUNDLE_WAIT].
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
 * An action whose arguments are picked files has them sent first (app-files; [files]). From the press
 * until its answer the control is busy, and [sending] says how far the files have got. Leaving the
 * screen does not take the press back, as it does not for an action in flight: the files go on, whatever
 * is on screen, and then the action, by the load it was pressed on, so nothing that arrived is lost. Two
 * things end it: [cancelSending], and leaving a consequential action's screen, whose sheet would
 * otherwise open over another one. A load is good for an hour, so after a long upload the trust zone may
 * no longer know it: the screen then loads again and the action goes once more, without sending its
 * files again, if the same person still has that screen on top with the same arguments in it; otherwise a
 * notice says the change was not made. While files are on their way their own screen does not load again;
 * every other one does.
 *
 * Across process death (persistence-and-restoration) whose the stack is, its routes and
 * handles and each surface's drafts and presentation are kept in [saved], the platform's saved
 * state, and nowhere else: nothing that proves who they are, and nothing for anybody else. Restoring loads every surface again by its handle, the ones above the
 * root first, and never invokes an action: pending invocations and undo offers are not kept.
 *
 * A route may be off (screen-availability): the release's signed rules say when, and the bundle manager
 * judges them on the phone by the channel it holds ([ScreenRules]). An `onWhen` route that is off is
 * never navigated to (`FLOW_ROUTE_OFF`) and the controls that lead to it are not drawn
 * ([hiddenRoutes]); an `offWhen` route that is off takes its place on the stack as
 * [RouteStatus.Unavailable], with no load. Every channel heard, and every release adopted, judges the
 * stack again.
 *
 * [people] decides whom the shell is open for ([Person]; backend-sign-in): it shows the flow's root for
 * whoever [AccountState] says is signed in, and for nobody the flow's signed-out route, or the root when
 * the flow names none or the app makes its guests silently. A change of it replaces the whole stack and
 * what is saved; only the guest made silently for nobody goes on with what nobody had open.
 */
class FlowController(
    /** The app's backend; the transport answers `NO_BACKEND` for an app that has none. */
    backend: AppBackend,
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
    /** Waits until the channel is due again; a test gives one it ends itself. */
    wait: suspend (Duration) -> Unit = { delay(it) },
    /**
     * The clock the time since the last channel, and the time away, are measured on. A device gives one
     * that keeps counting in deep sleep (Android's elapsed realtime, iOS's continuous time).
     */
    now: () -> Duration,
    /** The style pack to draw with before any bundle or a bundle with none is active: the fallback (style-packs). */
    private val fallbackPack: ResolvedPack,
    /** Told once when an activated bundle changes the theme, with the pack now in effect (FR-K-18); not for the bundle the app starts from. */
    private val onThemeChanged: (ResolvedPack) -> Unit = {},
    /**
     * Where the app's people come from; the transport is given the same one. Null for an app that signs
     * nobody in, whose screens then ask for no data of anybody's.
     */
    private val people: PeopleSource? = null,
    /** The Google sheet, from the optional `account-google` module; null where the app has none. */
    google: ProviderSignIn? = null,
    /** Apple's sheet, from the iOS SDK's `OrchelAccountApple` library; null where the app has none, and on Android. */
    apple: ProviderSignIn? = null,
    /** The device capabilities the host installed (device-capabilities); none by default, so a device event answers `unavailable`. */
    private val plugins: ShellPlugins = ShellPlugins(),
    /** Where definitions come from: the release the phone holds. */
    composer: SurfaceComposer = ReleaseComposer(bundles),
    /** The root's scroll container, as the platform holds it. */
    private val rootScroll: RootScroll = RootScroll.Memory(),
    /** The files the app's actions send and its records hold (app-files); null sends and opens none. */
    private val files: AppFiles? = null,
) {
    private val _state = MutableStateFlow(ShellUiState())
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

    private val _minimumAppVersion = MutableStateFlow<Long?>(null)

    /** The oldest store build the environment still serves, as the last good channel says; null when it asks for none (store-release). */
    val minimumAppVersion: StateFlow<Long?> = _minimumAppVersion.asStateFlow()

    /** Another channel or another release: which routes have no way in, and the oldest build served. */
    private fun availabilityChanged() {
        _hiddenRoutes.value = bundles.offRoutes().filterValues { it == ScreenRules.ON_WHEN }.keys
        _minimumAppVersion.value = bundles.minimumAppVersion()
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
    val actions = ActionQueue(backend, { person }, scope, { engine.scopes.ofKind(ScopeKind.SESSION) }, this.diagnostics)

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

    /** True once a release the phone holds has been verified and adopted: the theme draws its pack from the first frame. */
    val bundleRestored: StateFlow<Boolean> = _bundleRestored.asStateFlow()

    /** Compose, validate, draw, ask, hydrate: the one pipeline lives in core so the privacy suite drives the same code. */
    private val loader = SurfaceLoader(
        composer, backend, this.diagnostics, { engine.scopes }, { bundles.activeFlow() }, { bundles.activeActions() },
        drawable = { name -> bundles.activeBundle()?.drawable(name) ?: (name in BaseProfile.componentDigests) },
        onRejected = bundles::reportRefused,
        onAnswered = {
            guestTaken = true
            bundles.backendAnswered()
        },
    )

    private val accountRequests = people?.accounts?.let { AccountRequests(it, google, apple, scope, this.diagnostics) }

    private val watch = AppWatch(scope, now, wait, readChannel = ::hearChannel, wake = backend::wake)

    /** The device events of the surfaces on the stack; what a plugin answers, and what is computed from it (native-reach), is shown on its entry while that entry is drawn. */
    private val devices = DeviceRequests(plugins, scope, engine, ::openStored) { entry, written ->
        stack.toList().firstOrNull { it.id == entry && shown(it) }?.let { on ->
            for ((path, value) in written) sink.hydrate(on.surfaceId, path, value)
            hydrateDrafts(on, on.surfaceId, computedOnly = true)
        }
    }

    init {
        // The build's plugins are what a release's requirements are judged against (device-capabilities).
        BaseProfile.installPlugins(plugins.installed.keys)
    }

    /** What the built-in account requests show; for an app without accounts, nobody. */
    val account: StateFlow<AccountView> = accountRequests?.view ?: MutableStateFlow(AccountView())

    /** Whom the shell is open for: nobody until [PeopleSource.known] says. Another sign-in is another one, the same account's too. */
    private var person = Person(null)

    /** The sign-in [person] is for; null while they are nobody. */
    private var followed: AccountState.Present? = null

    /**
     * Whether the app's service has ever taken the guest who is here: one kept from an earlier run was
     * made and used then, and one made in this run once a load was answered for them.
     */
    private var guestTaken = false

    /** Whether a silent guest the service ended was replaced since the app started: it is done by itself once. */
    private var guestReplaced = false

    /** The person asked to be signed out of a source of people that has no accounts. */
    private var leaving = false

    /** Whether the session's values were asked for since [person] signed in: only a screen that reads one asks, once. */
    private var sessionValuesRead = false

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
    /** The root's committed load, which navigation handles point into; null before one. */
    private var rootLoad: CommittedLoad? = null

    /** The root's layout, drawn before its first load was committed. */
    private var rootLayout: CommittedLoad? = null

    /** The root's surface in the renderer, whole or its layout alone. */
    private var rootDrawn: String? = null

    /** The release the root was last composed from. */
    private var rootRelease: BundleRef? = null

    private var generation = 0
    private var loadSeq = 0
    private var loadJob: Job? = null
    private var restoreJob: Job? = null
    /** A stale entry on top waits for the action queue to go idle; see [catchUp]. */
    private var reloadHeld = false
    /** Sequence of the last definition committed for [person]; a definition not newer is stale. */
    private var lastSequence = 0

    /** The first screen, or what was restored, has been asked for. */
    private var opened = false

    /** Runs while the root's data waits for the release the channel gives this install. */
    private var arriving: Job? = null

    /** The flow that decides the stack: the active bundle's, or none. */
    private val flow: FlowDocument? get() = bundles.activeFlow()

    /** The route of the stack's first entry, or the flow's root before there is one. */
    private val rootRoute: String? get() = stack.root?.route ?: flow?.root

    private var started = false

    /**
     * Starts the shell, once: verifies the release the phone holds, then shows whoever the device keeps
     * signed in what they had open, or the first screen. The channel, the wake and the credential go out
     * beside it. The platform calls it right after construction (Android in its view model's `init`),
     * on [scope]'s thread.
     */
    fun start() {
        if (started) return
        started = true
        // The release on disk is verified again before anything trusts it (hot-bundle-delivery);
        // saved state is read against its scopes and flow, and written only once it has been read.
        scope.launch {
            bundles.restore()
            adoptBundle(announce = false)
            _bundleRestored.value = true
            watch.start()
            open(people?.known() ?: AccountState.SignedOut)
            combine(engine.snapshot, _entries) { _, _ -> }.collect { saveStack() }
        }
        scope.launch { actions.view.collect(::onActionsChanged) }
        if (accountRequests != null) scope.launch { accountRequests.view.collect { showAccount() } }
    }

    /** The first screen of [known]: what they had open when the process ended, or the root. */
    private suspend fun open(known: AccountState) {
        accountRequests?.signedIn(known)
        if (known is AccountState.Present) {
            become(known)
            guestTaken = true
        }
        val gen = generation
        // Another sign-in ends a restore still waiting on a surface; saving starts after either.
        val restoring = scope.launch { restoreSaved(gen) }
        restoreJob = restoring
        if (people != null) {
            scope.launch { people.state.collect(::follow) }
            // Renewed now when it is about to end, so a load finds it fresh.
            if (known is AccountState.Present) scope.launch { people.access(known.subject) }
        }
        restoring.join()
        restoreJob = null
        opened = true
    }

    /** The app is in front of the person again: the channel is read and the backend woken when they were away 4 minutes or more. */
    fun onForeground() = watch.returned()

    /** The person left the app. */
    fun onBackground() = watch.left()

    /** Signs out through the app's own source of people, which the shell then follows. */
    fun signOut() {
        if (accountRequests != null) return accountRequests.run(AccountRequest.SignOut) { null }
        leaving = true
        scope.launch { people?.signOut() }
    }

    /**
     * The channel, read once: its flags, its rules and its oldest build are in force at once, and the
     * release it gives this install is fetched, checked and adopted off the main thread. The root's data
     * waits for that for at most [BUNDLE_WAIT], so that a release's first screen is drawn whole in its
     * pack and not half in the last one (style-packs); past that the release held goes on serving, and
     * the new one is drawn by the loads after it arrives.
     */
    private suspend fun hearChannel(opening: Boolean) {
        if (bundles.readChannel() == ChannelOutcome.Heard || bundles.overdue) {
            availabilityChanged()
            judgeStack()
        }
        val named = bundles.named()
        if (named == null || bundles.isCurrent(named)) return checkpoint(SyncOutcome.Unchanged)
        val sync = scope.launch {
            val outcome = bundles.sync()
            checkpoint(outcome)
            if (outcome is SyncOutcome.Activated) adoptBundle()
        }
        // Somebody in the middle of a screen keeps it; the app opening does not wait on what a tick heard.
        if (opening) {
            val waiting = scope.launch { withTimeoutOrNull(BUNDLE_WAIT) { sync.join() } }
            arriving = waiting
            waiting.join()
            if (arriving === waiting) arriving = null
            // In time, while the person has only the first screen: it is drawn again from the new release.
            if (sync.isCompleted && opened && flow != null && stack.depth <= 1 && rootRelease != bundles.activeRef()) load()
        }
        sync.join()
    }

    private fun checkpoint(outcome: SyncOutcome) {
        val sink = diagnostics as? DevelopmentCheckpoints ?: return
        when (outcome) {
            is SyncOutcome.Activated -> sink.checkpoint(DevelopmentStage.BUNDLE_OFFER_ACTIVATED)
            is SyncOutcome.Refused -> sink.checkpoint(DevelopmentStage.BUNDLE_OFFER_REFUSED, outcome.finding.name)
            is SyncOutcome.Unavailable -> sink.checkpoint(DevelopmentStage.BUNDLE_OFFER_UNAVAILABLE)
            SyncOutcome.Unchanged -> sink.checkpoint(if (bundles.named() == null) DevelopmentStage.BUNDLE_NO_OFFER else DevelopmentStage.BUNDLE_ALREADY_ACTIVE)
        }
    }

    /**
     * Every entry on the stack judged by the rules in force (screen-availability). A live screen that is
     * off now stays in its place as unavailable, with a way back, and one that is on again loads. A
     * screen that is not released any more, or that the flow of a release just adopted no longer has,
     * goes, with whatever is open over it; when it is the root,
     * which an action's replace opened, the flow's own root opens.
     */
    private fun judgeStack() {
        val routes = flow?.routes ?: return
        val closed = stack.toList().firstOrNull { offForm(it.route) == ScreenRules.ON_WHEN || routes[it.route]?.surface != it.surfaceId }
        if (closed != null && closed === stack.root) {
            held {
                while (pop() != null) Unit
                dropRoot()
            }
            return load()
        }
        if (closed != null) {
            held {
                while (stack.top !== closed && stack.depth > 1) pop()
                pop()
            }
        }
        for (entry in stack.toList()) {
            val off = offForm(entry.route) == ScreenRules.OFF_WHEN
            val view = entry.view
            when {
                view == null && off -> if (_state.value.status != ShellStatus.Unavailable) rootUnavailable()
                view == null -> if (_state.value.status == ShellStatus.Unavailable) load()
                off -> {
                    committedOf(entry)?.let { actions.forgetLoad(it.loadId) }
                    presented -= entry.surfaceId
                    view.turnOff()
                }
                else -> view.turnOn()
            }
        }
        if (closed != null) catchUp()
    }

    /**
     * The active bundle's scope schemas replace the engine's, its reference goes into the app scope,
     * and its pack takes effect for the chrome and the next surface. [announce] tells the host of a
     * change of theme; what the app starts from is not one.
     */
    private fun adoptBundle(announce: Boolean = true) {
        adoptPack(announce)
        adoptIcons()
        engine.adopt(bundles.activeScopes())
        val ref = bundles.activeRef()?.toString()
        ref?.let { engine.write(StateEngine.Target.App, Writer.SDK, APP_BUNDLE, JsonPrimitive(it)) }
        _state.update { it.copy(bundle = ref) }
        // Another flow or another version: which routes are off is judged again (screen-availability).
        availabilityChanged()
        if (announce) judgeStack()
        // The session's values are judged by the session scope, which came with this bundle: what was
        // written before it is written again.
        person.subject?.let { engine.write(StateEngine.Target.Session, Writer.HOST, SESSION_SUBJECT, JsonPrimitive(it)) }
        if (announce && sessionValuesRead) actions.refresh()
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

    /** The native retry action: one new load of the root. */
    fun retry() = load()

    /**
     * The route a stack without a root starts from: for nobody the flow's signed-out route, when the app
     * signs people in by a screen and the flow names one that needs no handle; else the flow's root.
     */
    private fun firstRoute(flow: FlowDocument): String {
        return flow.signInRoute?.takeIf { person.subject == null && people != null && !people.silent } ?: flow.root
    }

    /** Loads the root (refresh, retry, a new person); what is on screen stays until the new load commits. */
    fun load() {
        val myGeneration = generation
        val mySeq = ++loadSeq
        loadJob?.cancel()
        stack.root?.stale = false
        // A root an action's replace opened whose route is off (screen-availability): nothing is loaded.
        if (stack.root?.let { offForm(it.route) } == ScreenRules.OFF_WHEN) return rootUnavailable()
        rootRelease = bundles.activeRef()
        _state.update { it.copy(status = ShellStatus.Loading) }
        loadJob = scope.launch {
            // No release is held, neither a kept one nor a baseline: only the channel can still give the app one.
            if (flow == null) {
                watch.heard()
                if (!isCurrent(myGeneration, mySeq)) return@launch
                rootRelease = bundles.activeRef()
            }
            val flow = flow ?: return@launch fail(ShellStatus.Failure(BUNDLE_UNAVAILABLE))
            val route = stack.root?.route ?: firstRoute(flow)
            // native-components: a root screen this build cannot draw asks for an update; nothing is loaded.
            updateRequired(route)?.let { return@launch rootUpdateRequired(it) }
            runLoad(route, flow.routes.getValue(route).surface, myGeneration, mySeq)
        }
    }

    private fun isCurrent(gen: Int, seq: Int) = gen == generation && seq == loadSeq

    private suspend fun runLoad(route: String, surface: String, gen: Int, seq: Int) {
        val outcome = loader.loadSurface(
            person, surface, null, { lastSequence }, { isCurrent(gen, seq) },
            ready = {
                arriving?.join()
                // Drawn from the release before the one that came: this load gives way to one of the new release.
                if (isCurrent(gen, seq) && rootRelease != bundles.activeRef()) load()
            },
            onLayout = { presentRoot(route, it) },
        )
        if (!isCurrent(gen, seq)) return
        when (outcome) {
            LoadOutcome.Superseded -> Unit
            is LoadOutcome.TransportFailed -> when {
                outcome.signInLost -> signInLost()
                outcome.code == FailureCode.SIGN_IN_REQUIRED -> {
                    diagnostics.emit(AppEvent.SESSION_REQUIRED)
                    failed(ShellStatus.SessionRequired)
                }
                outcome.permanent -> failed(ShellStatus.Unsupported(outcome.code.name))
                else -> failed(ShellStatus.Failure(outcome.code.name))
            }
            is LoadOutcome.NotComposed -> failed(ShellStatus.Unsupported(outcome.code))
            is LoadOutcome.Rejected -> failed(ShellStatus.Unsupported(outcome.finding.name))
            is LoadOutcome.Denied -> failed(ShellStatus.Unsupported(outcome.code))
            is LoadOutcome.Committed -> commitRoot(route, outcome)
        }
    }

    /** The root's layout goes on screen while its data is asked for, unless something of it is there already. */
    private fun presentRoot(route: String, envelope: CompositionEnvelope) {
        if (rootLoad != null) return
        val root = rootEntry(route)
        val next = CommittedLoad.of(envelope)
        drawRoot(envelope, next)
        rootLayout = next
        for ((path, value) in SurfaceWrites.empty(envelope)) sink.hydrate(envelope.surfaceId, path, value)
        hydrateDrafts(root, envelope.surfaceId)
        present(next)
        _state.update { it.copy(rootVisible = true) }
        bundleDrawn()
        arrange()
    }

    /** [envelope]'s definition in the renderer: opened, replaced in place, or left alone when it is what is drawn. */
    private fun drawRoot(envelope: CompositionEnvelope, next: CommittedLoad) {
        when {
            rootDrawn != envelope.surfaceId -> {
                rootDrawn?.let { sink.clear(it) }
                sink.present(envelope.messages)
            }
            rootLoad == null && rootLayout?.components == next.components -> Unit
            else -> sink.replace(envelope.surfaceId, envelope.messages)
        }
        rootDrawn = envelope.surfaceId
    }

    /**
     * What the bindings resolved into the root's scope, with the positions the SDK gives list items (a
     * handle names one), and the computed paths evaluated over it; then the definition, and the values
     * locally. The person's drafts stay as typed.
     */
    private fun commitRoot(route: String, loaded: LoadOutcome.Committed) {
        val envelope = loaded.envelope
        val hydrated = loaded.hydrated
        val root = rootEntry(route)
        val written = engine.write(StateEngine.Target.Surface(root.id), SurfaceWrites.of(hydrated, engine.scopes.surface(envelope.surfaceId)))
        if (written !is WriteResult.Committed) return failed(ShellStatus.Unsupported(Hydrator.VALUE_SHAPE))
        val load = CommittedLoad.of(envelope)
        drawRoot(envelope, load)
        if (rootLayout != null) for (path in SurfaceWrites.missing(envelope, hydrated)) sink.hydrate(envelope.surfaceId, path, JsonNull)
        val opened = rootLoad == null
        rootLoad?.let { actions.forgetLoad(it.loadId) }
        rootLoad = load
        rootLayout = null
        applied(envelope.sequence)
        for (path in SurfaceWrites.paths(hydrated)) {
            written.state.read(path)?.let { sink.hydrate(envelope.surfaceId, path, it) }
        }
        hydrateDrafts(root, envelope.surfaceId)
        present(load)
        diagnostics.emit(AppEvent.ROOT_COMMITTED, loadId = envelope.loadId)
        _state.update { it.copy(status = ShellStatus.Ready, rootVisible = true) }
        bundleDrawn()
        // The root opening at expanded width opens its supporting route beside it (canonical-layouts); a reload does not.
        if (opened && stack.top === root) held { openSupporting(root) } else arrange()
    }

    private fun fail(status: ShellStatus) {
        _state.update { it.copy(status = status) }
    }

    /** The root's load ended without a commit: what is on screen stays, its layout or what was there, and the root loads again when it is next asked for. */
    private fun failed(status: ShellStatus) {
        stack.root?.stale = true
        fail(status)
    }

    /**
     * The components [route]'s screen lacks on this build, sorted and once, when none of its templates
     * is drawable (native-components, D5); null when it is drawable. Each layout is in the diagnostics once
     * per release and process (`SCREEN_UPDATE_REQUIRED`, with the names), and the screen is reported to the Registry. Never a crash, never an empty hole.
     */
    private fun updateRequired(route: String): List<String>? {
        val lacking = bundles.routeLacking(route) ?: return null
        val bundle = bundles.activeRef()
        for ((screen, names) in lacking) {
            if (bundle == null || !reportedScreens.add("$bundle/$screen")) continue
            diagnostics.emit(AppEvent.SCREEN_UPDATE_REQUIRED, code = names.joinToString(","))
        }
        // The Registry is told of the screen, not of each of its layouts: the first is the one every phone can fall back to.
        lacking.entries.firstOrNull()?.let { (screen, names) -> bundles.reportUpdateRequired(screen, names) }
        return lacking.values.flatten().distinct().sorted()
    }

    /** The layouts the diagnostics already said need an update, by release and template id. */
    private val reportedScreens = HashSet<String>()

    /** The root's screen cannot be drawn on this build: what was drawn goes, and the shell asks for an update. */
    private fun rootUpdateRequired(components: List<String>) = rootGone(ShellStatus.UpdateRequired(components))

    /** The root's route is off: its surface, if one was drawn, leaves the renderer, and the shell says it is not available. */
    private fun rootUnavailable() {
        loadSeq++
        loadJob?.cancel()
        rootGone(ShellStatus.Unavailable)
    }

    private fun rootGone(status: ShellStatus) {
        clearRoot()
        _state.update { it.copy(status = status, rootVisible = false) }
        arrange()
    }

    /** The root's surface leaves the renderer, and its load is forgotten. */
    private fun clearRoot() {
        rootDrawn?.let { sink.clear(it); sink.pane(it, null); presented -= it }
        rootDrawn = null
        rootLoad?.let { actions.forgetLoad(it.loadId) }
        rootLoad = null
        rootLayout = null
    }

    /**
     * The backend refused the credential (401) and it could not be renewed: everything of the person goes,
     * as on a sign-out. When the app's source of people still says they are signed in, they may try again.
     */
    private fun signInLost() {
        val still = people?.state?.value as? AccountState.Present
        if (still == null) return nobodyHere()
        endPerson()
        become(still)
        _state.update { ShellUiState(subject = person.subject, bundle = it.bundle, status = ShellStatus.Failure(FailureCode.UNAUTHORIZED.name)) }
    }

    /** Nobody is signed in any more: the first screen of nobody opens. */
    private fun nobodyHere() {
        val opens = opensForNobody()
        endPerson()
        diagnostics.emit(AppEvent.SESSION_SIGNED_OUT)
        _state.update { ShellUiState(bundle = it.bundle) }
        if (opens) load() else fail(ShellStatus.Failure(FailureCode.UNAUTHORIZED.name))
    }

    /**
     * Whether the first screen opens by itself now that whoever was here is gone; else the failure and its
     * retry. It does, but where the service ended a silent guest: one it had taken (kept while the app was
     * away and deleted meanwhile, or ended while it was open) gives way to a new one, once a start. One
     * made in this run and never taken does not, and nor does the one after that once, so a service that
     * refuses every guest is not asked for one after another.
     */
    private fun opensForNobody(): Boolean {
        val gone = followed
        if (people?.silent != true || gone?.guest != true || leaving || accountRequests?.leaving == true) return true
        if (!guestTaken || guestReplaced) return false
        guestReplaced = true
        return true
    }

    /** Ends what the shell is open for: all pending work of it, and every private value. Nobody is here until [become]. */
    private fun endPerson() {
        generation++
        loadJob?.cancel()
        restoreJob?.cancel()
        reloadHeld = false
        lastSequence = 0
        sessionValuesRead = false
        actions.clear()
        files?.signedOut()
        sends.values.forEach { it.job?.cancel() }
        sends.clear()
        _sending.value = emptyList()
        barRule.clear()
        writtenValues = null
        shownValues = emptyMap()
        renderedOverlays = emptyMap()
        clearStack()
        forgetSaved()
        person = Person(null)
        followed = null
    }

    /** [present] is here, in nobody's place. */
    private fun become(present: AccountState.Present) {
        person.become(present.subject)
        followed = present
        guestTaken = false
        leaving = false
        _state.update { it.copy(subject = present.subject) }
        engine.write(StateEngine.Target.Session, Writer.HOST, SESSION_SUBJECT, JsonPrimitive(present.subject))
        diagnostics.emit(AppEvent.SESSION_SIGNED_IN)
    }

    /** A sign-in replaces the stack with the flow's root, and a sign-out with the signed-out route, as a declared `replace` does. */
    private fun follow(state: AccountState) {
        accountRequests?.signedIn(state)
        when (state) {
            AccountState.Unknown -> Unit
            is AccountState.Present -> when {
                followed?.number == state.number -> Unit
                // The guest a load just made for nobody: the screen that asked for it stays, and its answer is theirs.
                people?.silent == true && state.guest && person.subject == null -> become(state)
                else -> {
                    endPerson()
                    become(state)
                    _state.update { ShellUiState(subject = person.subject, bundle = it.bundle) }
                    load()
                }
            }
            AccountState.SignedOut -> if (person.subject != null) nobodyHere()
        }
    }

    // -- saved state across process death (persistence-and-restoration) ---------------------------

    /** Whose the stack is, its routes and handles and each surface's kept values; nothing when there is no stack, or only the signed-out screen. */
    private fun saveStack() {
        val entries = stack.toList()
        if (entries.isEmpty() || (person.subject == null && entries.first().route == flow?.signedOut)) return forgetSaved()
        val surfaces = engine.snapshot.value.surfaces
        val stack = SavedStack(
            profile = BaseProfile.BUNDLE_PROFILE,
            scopeVersion = engine.scopes.version,
            entries = entries.map { e ->
                val kept = surfaces[e.id]?.let { SavedStacks.keep(it, except = bundles.activeActions().argumentPathsOf(e.surfaceId) + accountPathsOf(e) + DeviceEvents.transientLeaves(it.schema.schema)) }
                SavedEntry(e.route, e.surfaceId, e.handle, kept.orEmpty())
            },
        )
        // Over its bound, nothing of the stack is kept: a restore then opens the root as a new load.
        val text = SavedStacks.encode(stack) ?: return forgetSaved()
        saved.putString(SAVED_PERSON, person.subject.orEmpty())
        saved.putString(SAVED_STACK, text)
    }

    private fun forgetSaved() {
        saved.remove(SAVED_PERSON)
        saved.remove(SAVED_STACK)
    }

    /**
     * After process death: the kept stack, when it is [person]'s. The entries above the root are loaded
     * again first, in stack order and by their handles, because a handle points into the person's latest
     * root load and a new root load would supersede it. The root is loaded only once it is on top again
     * (it stays [StackEntry.stale] until then), so the handles kept for the entries above it stay valid
     * for another process death. The first entry that cannot be loaded ends the stack beneath it. Nothing
     * the server wrote was kept, so nothing from before shows; no action is invoked (the session values
     * are read again). With nothing of theirs kept, the first screen opens.
     */
    private suspend fun restoreSaved(gen: Int) {
        val theirs = saved.string(SAVED_PERSON) == person.subject.orEmpty()
        if (!theirs) forgetSaved()
        val read = saved.string(SAVED_STACK)?.takeIf { flow != null }?.let {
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
                    val entry = pushEntry(savedEntry.route, savedEntry.surface, savedEntry.handle)
                    if (entry == null) {
                        diagnostics.emit(AppEvent.RESTORE_DISCARDED, code = SavedStacks.Refusal.RESTORE_ROUTE.name)
                        break
                    }
                    writeKept(entry, savedEntry)
                    // Its first answer, or the entry gone: popped by the person, or somebody else signed in.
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
        if (read is SavedStacks.Read.Ok) diagnostics.emit(AppEvent.STATE_RESTORED)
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
     * The person goes: every entry above the root goes with its controller, the root's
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
        rootDrawn?.let { sink.clear(it) }
        rootDrawn = null
        rootLoad = null
        rootLayout = null
        rootScroll.reset(0)
        _state.update { it.copy(rootVisible = false, depth = 0) }
    }

    /**
     * The root entry, pushed with the flow's scope when a person's first root is drawn: route [name], the
     * flow's root, its signed-out route, the one an action's `after.replace` opened or a restored stack's.
     */
    private fun rootEntry(name: String): StackEntry {
        stack.root?.let { return it }
        // A root is only ever drawn or restored under a flow.
        val flow = checkNotNull(flow)
        val entry = StackEntry("e${++entrySeq}", name, flow.routes.getValue(name).surface)
        engine.openFlow(flow.scope)
        engine.openSurface(entry.id, entry.surfaceId)
        stack.push(entry)
        onStackChanged()
        return entry
    }

    // -- accounts (backend-sign-in) ----------------------------------------------------------------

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
        val hidden = drawnOf(top)?.let { hiddenInputs(it, scope) }.orEmpty()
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
        val hidden = drawnOf(top)?.let { hiddenInputs(it, scope) }.orEmpty()
        if (!devices.run(top.id, name, context) { path -> AccountEvents.typed(scope, path, hidden) } && !devices.busy(top.id)) {
            diagnostics.emit(AppEvent.ACTION_UNREGISTERED)
        }
    }

    fun cancelAccountDelete() = accountRequests?.cancelDelete() ?: Unit

    /**
     * Whether a screen now drawn holds something private: a `sensitive` or `secret` leaf in its scope, or
     * a password or one-time-code field. The shells keep it out of the system's pictures of the app (the
     * app switcher's).
     */
    fun screenIsPrivate(): Boolean {
        val layout = _panes.value
        return (if (layout.main == null) listOfNotNull(stack.top) else listOfNotNull(layout.main, layout.beside)).any(::isPrivate)
    }

    /** [screenIsPrivate] for one [entry]. */
    fun isPrivate(entry: StackEntry): Boolean =
        engine.scopes.surface(entry.surfaceId)?.holdsPrivate == true || drawnOf(entry)?.components.orEmpty().any {
            it.string("component") == "TextField" && it.string("variant") in PRIVATE_FIELDS
        }

    private fun accountPathsOf(entry: StackEntry): Set<String> =
        if (accountRequests == null) emptySet() else drawnOf(entry)?.let { AccountEvents.paths(it.components) }.orEmpty()

    /**
     * The account's state in the app scope, at the [ACCOUNT] leaves the bundle declares written by the
     * `sdk`, and on every presented surface at `/_app`. A leaf it does not declare is not written.
     */
    private fun showAccount() {
        if (accountRequests == null) return
        val view = account.value
        val leaves = mapOf(
            "busy" to JsonPrimitive(view.busy),
            "code" to JsonPrimitive(view.code?.name.orEmpty()),
            "signedIn" to JsonPrimitive(view.signedIn),
            "guest" to JsonPrimitive(view.guest),
            "waitSeconds" to JsonPrimitive(view.waitSeconds),
            "google" to JsonPrimitive(view.google),
            "apple" to JsonPrimitive(view.apple),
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
        if (reloading(top)) return diagnostics.emit(AppEvent.TAP_DURING_RELOAD)
        // A layout still without its data opens what takes no handle; it holds no item to open by one.
        val loadId = drawnOf(top)?.loadId ?: return
        val scope = engine.snapshot.value.surfaces[top.id]
        val flow = flow
        // How many items the tapped list holds: the list the target route's handle names, in the top's scope.
        val list = flow?.routes?.get(route)?.handle?.list
        val listed = list?.let { (scope?.read(it) as? JsonArray)?.size } ?: 0
        val step = Navigator.navigate(flow, top.route, route, loadId, position, listed)
        if (step is Navigator.Step.Refused) return refuse(step.finding)
        // An `onWhen` route that is off is not opened (screen-availability); an `offWhen` one opens as unavailable ([pushEntry]).
        if (offForm(route) == ScreenRules.ON_WHEN) return refuseOff()
        if (step is Navigator.Step.Switch) return switchTo(top, step)
        step as Navigator.Step.Push
        // The handle leaves the device: only the position, a value classed internal, may be in it.
        val handle = step.handle
        if (handle != null && (scope == null || !StateEgress.mayLeaveDevice(scope, "$list/${handle.position}/position"))) {
            return refuse(Finding.FLOW_TARGET_UNKNOWN)
        }
        if (engine.scopes.surface(step.target.surface) == null) return refuse(Finding.FLOW_TARGET_UNKNOWN)
        // From the surface beside which a pane is open (canonical-layouts), a route that sits beside it takes the pane's place.
        val pane = stack.top?.takeIf { it !== top && Panes.beside(flow, top.route, step.route) != null }
        if (pane != null && pane.route == step.route && step.handle == null) return
        if (pane == null && stack.depth >= (flow?.maxDepth ?: BackStack.MAX_DEPTH)) return refuse(Finding.FLOW_STACK_LIMIT)

        if (top === stack.root) rootScroll.position.let { engine.write(StateEngine.Target.Surface(top.id), Writer.SDK, VIEW_SCROLL, JsonPrimitive(it)) }
        held {
            if (pane != null) pop()
            val entry = pushEntry(step.route, step.target.surface, step.handle) ?: return@held refuse(Finding.FLOW_STACK_LIMIT)
            openSupporting(entry)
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
    private fun switchTo(top: StackEntry, step: Navigator.Step.Switch) {
        val flow = flow ?: return refuse(Finding.FLOW_TARGET_UNKNOWN)
        if (engine.scopes.surface(step.target.surface) == null) return refuse(Finding.FLOW_TARGET_UNKNOWN)
        // The stack's first entry is the root: the flow's, or the route an action's after.replace opened.
        val root = rootRoute ?: flow.root
        val toRoot = step.route == root
        if (!toRoot && flow.maxDepth == 1) return refuse(Finding.FLOW_STACK_LIMIT)
        val kept = if (toRoot) listOf(root) else listOf(root, step.route)
        val routes = stack.toList().map { it.route }
        val rest = routes.drop(kept.size)
        if (routes.take(kept.size) == kept && (rest.isEmpty() || rest == listOfNotNull(flow.routes[kept.last()]?.supporting))) return

        if (top === stack.root) rootScroll.position.let { engine.write(StateEngine.Target.Surface(top.id), Writer.SDK, VIEW_SCROLL, JsonPrimitive(it)) }
        held {
            while (pop() != null) Unit
            if (!toRoot) {
                val entry = pushEntry(step.route, step.target.surface, null) ?: return@held refuse(Finding.FLOW_STACK_LIMIT)
                openSupporting(entry)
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
    private fun openSupporting(main: StackEntry) {
        if (!Panes.paned(windowClass)) return
        val flow = flow ?: return
        val name = flow.routes[main.route]?.supporting ?: return
        val target = flow.routes[name]?.takeIf { it.handle == null } ?: return
        if (stack.depth >= flow.maxDepth) return
        pushEntry(name, target.surface, null)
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
    private fun pushEntry(route: String, surfaceId: String, handle: NavigationHandle?): StackEntry? {
        val target = flow?.routes?.get(route) ?: return null
        if (target.surface != surfaceId || (target.handle == null) != (handle == null)) return null
        if (engine.scopes.surface(surfaceId) == null) return null
        val off = offForm(route)
        if (off == ScreenRules.ON_WHEN) return null
        val entry = StackEntry("e${++entrySeq}", route, surfaceId, handle)
        if (stack.push(entry) is BackStack.Push.Refused) return null
        engine.openSurface(entry.id, entry.surfaceId)
        val gen = generation
        attachView(entry, available = off == null) { gen == generation && live(entry) }
        diagnostics.emit(AppEvent.SURFACE_PUSHED)
        onStackChanged()
        return entry
    }

    /**
     * Whether [entry] may take what it asked for, by the stack's shape: on top, or directly under a route
     * that sits beside it (canonical-layouts); and one covered while only its layout was drawn, whose
     * first load nothing above it names. Not by the width, so a load does not fail because the window turned.
     */
    private fun live(entry: StackEntry): Boolean {
        val top = stack.top ?: return false
        if (top === entry) return true
        if (entry.view?.committed == null) return stack.toList().any { it === entry }
        val list = stack.toList()
        return list.size >= 2 && list[list.size - 2] === entry && Panes.beside(flow, entry.route, top.route) != null
    }

    /**
     * [entry]'s own [RouteController], which loads [entry]'s surface by its handle while [isLive]; or,
     * when the route's screen names components this build cannot draw (native-components, D5), shows
     * "Update the app to use this" with no load, reported once.
     */
    private fun attachView(entry: StackEntry, available: Boolean = true, isLive: () -> Boolean) {
        val lacking = if (available) updateRequired(entry.route) else null
        entry.view = RouteController(
            loader = loader,
            sink = sink,
            engine = engine,
            diagnostics = this.diagnostics,
            person = person,
            surfaceId = entry.surfaceId,
            handle = entry.handle,
            entry = entry.id,
            parent = scope,
            lastSequence = { lastSequence },
            onApplied = ::applied,
            isLive = isLive,
            onSignInLost = ::signInLost,
            onLayout = { layout ->
                present(layout)
                hydrateDrafts(entry, layout.surfaceId)
            },
            onCommitted = { load, replaced ->
                replaced?.let { actions.forgetLoad(it.loadId) }
                present(load)
                hydrateDrafts(entry, load.surfaceId)
                // Marked while its first load ran, whose answer may predate the action.
                catchUp()
                // A list committed at expanded width may now show its empty pane.
                if (replaced == null) arrange()
            },
            onReloadFailed = { entry.stale = true },
            available = available,
            updateRequired = lacking,
        )
    }

    /** A surface applied [sequence]: an older definition is stale from now on. */
    private fun applied(sequence: Int) {
        lastSequence = maxOf(lastSequence, sequence)
    }

    /** The committed load of [entry]'s surface: a handle points into it, and an action names it. */
    private fun committedOf(entry: StackEntry): CommittedLoad? = if (entry === stack.root) rootLoad else entry.view?.committed

    /** What [entry] has on screen: its committed load, or its layout while there is none. */
    private fun drawnOf(entry: StackEntry): CommittedLoad? = if (entry === stack.root) rootLoad ?: rootLayout else entry.view?.drawn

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
        if (reloading(top)) return none(AppEvent.TAP_DURING_RELOAD)
        val action = bundles.activeActions()[name]?.takeIf { surfaceId in it.surfaces }
            ?: return none(AppEvent.ACTION_UNREGISTERED)
        val load = committedOf(top) ?: return null
        val scope = engine.snapshot.value.surfaces[top.id] ?: return null
        (diagnostics as? DevelopmentCheckpoints)?.checkpoint(DevelopmentStage.ACTION_INVOKED, loadId = load.loadId, action = action.name)
        val item = when (action.target) {
            ActionTarget.LOAD -> if (position != null) return none(AppEvent.ACTION_UNREGISTERED) else null
            ActionTarget.ITEM -> {
                val list = action.list
                if (position == null || list == null) return none(AppEvent.ACTION_UNREGISTERED)
                if (!StateEgress.mayLeaveDevice(scope, "$list/$position/${BaseProfile.Handle.ITEM_PROPERTY}")) return null
                scope.read("$list/$position") as? JsonObject ?: return null
            }
        }
        val press = Press(top, action, load.loadId, position, item, argumentsOf(action, load, scope))
        val handles = ActionArguments.files(action).filterTo(mutableSetOf()) { it in press.arguments }
        val id = if (handles.isEmpty()) invoke(press, press.arguments) else sendFirst(press, handles)
        return id?.let { InvocationWait(it, action, actions.view) }
    }

    /** A declared action as the person raised it: on what, and with what they had typed and picked then. */
    private class Press(
        val entry: StackEntry,
        val action: DeclaredAction,
        val loadId: String,
        val position: Int?,
        val item: JsonObject?,
        val arguments: Map<String, JsonPrimitive>,
    ) {
        /** The same press by the load [loadId] of its screen, or null when the item or the arguments there are others. */
        fun by(loadId: String, item: JsonObject?, arguments: Map<String, JsonPrimitive>): Press? =
            Press(entry, action, loadId, position, item, arguments).takeIf { arguments == this.arguments && said(item) == said(this.item) }

        /** What an item says: a stored file in it has an address of its own in each load. */
        private fun said(item: JsonObject?): String? = item?.let { StoredFiles.withoutLoads(it.toString()) }
    }

    private fun argumentsOf(action: DeclaredAction, load: CommittedLoad, scope: ScopeState): Map<String, JsonPrimitive> =
        ActionArguments.read(action, scope, if (action.arguments.isEmpty()) emptySet() else hiddenInputs(load, scope))

    private fun invoke(press: Press, arguments: Map<String, JsonPrimitive>, sent: Long? = null, onLoadGone: (() -> Unit)? = null): Long? = actions.invoke(
        press.action, press.loadId, press.position, press.item, arguments,
        onUndone = { settled(press.entry, press.action) },
        sending = sent,
        onLoadGone = onLoadGone,
        onSucceeded = {
            // By what was picked, not by the ids it was sent with: that is what an upload is kept under.
            if (sent != null) files?.uploads?.answered(press.action.name, press.arguments)
            if (sent != null) clearSent(press)
            // A long upload's action does not take the person away from where they went meanwhile.
            onSucceeded(press.entry, press.action, opens = sent == null || stack.top === press.entry)
        },
    )

    // -- an action's files first (app-files) --------------------------------------------------------

    private class Sending(val press: Press) {
        val files = FileSending()
        var job: Job? = null

        /** The files arrived, and the screen loads again for the action. */
        var again = false
    }

    private val sends = linkedMapOf<Long, Sending>()
    private val _sending = MutableStateFlow<List<ActionSending>>(emptyList())

    /** The pressed actions whose files are on their way and how far they have got, oldest first. */
    val sending: StateFlow<List<ActionSending>> = _sending.asStateFlow()

    private val barRule = SendingBarRule(scope)

    /** What to draw of [sending], over all of it: null while there is nothing to say. Its Cancel is [cancelNewestSending]. */
    val sendingBar: StateFlow<SendingBar?> get() = barRule.bar

    /** The person gave up on the files of invocation [id]: nothing more of them is sent, what arrived is dropped, and the action does not run. */
    fun cancelSending(id: Long) {
        val one = sends[id] ?: return
        one.files.cancel()
        // Its files are there already, and it waits for its screen.
        if (one.again) {
            one.job?.cancel()
            notSent(id)
        }
    }

    /** [sendingBar]'s Cancel: gives up on the press made last of those on their way. */
    fun cancelNewestSending() {
        sends.filterValues { it.again || !it.files.ended }.keys.maxOrNull()?.let(::cancelSending)
    }

    /** What a record's file field came to (app-files): a picture draws it, and `device.open` shows it. */
    suspend fun openStored(value: String?): StoredFile = files?.stored?.open(person, value) ?: StoredFile.NotAFile

    /**
     * Sends the files of [press], its arguments [handles], and then invokes it; the id is the invocation's
     * from now on. It stays in [sends] until the action is with the queue, or is not to be.
     */
    private fun sendFirst(press: Press, handles: Set<String>): Long? {
        val uploads = files?.uploads ?: return null.also { actions.notSent(press.action, FileProblem.FILE_REFUSED.name) }
        if (sends.values.any { it.press.entry === press.entry && it.press.action.name == press.action.name && it.press.position == press.position }) return null
        val id = actions.startSending(press.action, press.loadId, press.position, press.arguments) ?: return null
        val gen = generation
        val one = Sending(press)
        sends[id] = one
        showSending()
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val progress = launch { one.files.progress.collect { showSending() } }
            val first = try {
                uploads.sendFirst(person, press.action.name, press.arguments, handles, one.files)
            } finally {
                progress.cancel()
            }
            if (gen != generation) return@launch
            when (first) {
                is FilesFirst.Ready -> invokeSent(id, press, first.arguments) { invokeAgain(id, one, first.arguments) }
                is FilesFirst.NotSent -> when (first.problem) {
                    FileProblem.CANCELLED -> notSent(id)
                    FileProblem.SIGN_IN_REQUIRED -> signInLost()
                    else -> notSent(id, first.problem.name)
                }
            }
        }
        one.job = job
        job.start()
        return id
    }

    private fun showSending(arrived: Long? = null) {
        _sending.value = sends.map { (id, one) -> one.files.progress.value.let { ActionSending(id, one.press.action.name, it?.sent ?: 0, it?.total ?: 0) } }
        barRule.update(_sending.value, arrived)
    }

    private fun notSent(id: Long, code: String? = null) {
        sends -= id
        showSending()
        actions.stopSending(id, code)
    }

    private fun invokeSent(id: Long, press: Press, arguments: Map<String, JsonPrimitive>, onLoadGone: (() -> Unit)? = null) {
        sends -= id
        showSending(arrived = id)
        if (invoke(press, arguments, id, onLoadGone) == null) actions.stopSending(id)
    }

    /**
     * The files of [one] arrived but its load is gone: its screen loads again, once, and the action goes by
     * the new load with the files the backend has ([arguments]), if it is still what the person sees.
     */
    private fun invokeAgain(id: Long, one: Sending, arguments: Map<String, JsonPrimitive>) {
        val gen = generation
        val press = one.press
        val entry = press.entry
        if (stack.top !== entry) return notSent(id, FailureCode.HANDLE_INVALID.name)
        one.again = true
        sends[id] = one
        showSending()
        one.job = scope.launch {
            val load = loadedAgain(entry)
            if (gen != generation) return@launch
            val held = engine.snapshot.value.surfaces[entry.id]
            val fresh = if (load == null || held == null || stack.top !== entry) null else {
                val item = press.position?.let { held.read("${press.action.list}/$it") as? JsonObject }
                press.by(load.loadId, item, argumentsOf(press.action, load, held))
            }
            if (fresh == null) notSent(id, FailureCode.HANDLE_INVALID.name) else invokeSent(id, fresh, arguments)
        }
    }

    /** [entry], on top, loads again now, whatever waits for it; its new load, or null when none was committed. */
    private suspend fun loadedAgain(entry: StackEntry): CommittedLoad? {
        val before = committedOf(entry) ?: return null
        entry.stale = false
        val view = entry.view
        if (view == null) {
            load()
            _state.first { it.status != ShellStatus.Loading }
        } else {
            view.reload()
            view.reloading.first { !it }
        }
        return committedOf(entry)?.takeIf { it !== before }
    }

    /**
     * [entry] left the stack: a consequential action pressed on it opens no sheet over what is there now,
     * and one that waits for [entry] to load again can wait no more.
     */
    private fun left(entry: StackEntry) {
        for ((id, one) in sends.toMap()) {
            if (one.press.entry !== entry || !one.again && one.press.action.effect != BaseProfile.Effect.CONSEQUENTIAL) continue
            one.job?.cancel()
            notSent(id, FailureCode.HANDLE_INVALID.name.takeIf { one.again })
        }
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
        val surface = stack.top?.takeIf { person.subject != null && committedOf(it) != null && !reloading(it) }?.surfaceId
        return DevelopmentProjection.checkpoint(nonce, bundles.activeRef()?.toString(), surface, person.subject, expectedSurface, expectedSubject)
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
            person.subject == null -> "no-session"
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
    private fun onSucceeded(entry: StackEntry, action: DeclaredAction, opens: Boolean) {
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
        settled(entry, action) { action.after?.takeIf { opens }?.let { after -> openAfter(after, action) } }
    }

    /**
     * The files [press] sent are the record's now (app-files): what the form held of each goes, its name and
     * status with it, or the next press would send it again. One picked in its place meanwhile stays.
     */
    private fun clearSent(press: Press) {
        val entry = press.entry
        val state = engine.snapshot.value.surfaces[entry.id] ?: return
        val schema = state.schema.schema
        val targets = ActionArguments.files(press.action).filter { it in press.arguments }.mapNotNull { name ->
            press.action.arguments.getValue(name).path.takeIf { DeviceEvents.isPickedFile(schema, it) && state.read(it) == press.arguments[name] }
        }.map { it.substringBeforeLast('/') + "/" }
        val paths = DeviceEvents.targetLeaves(schema).filter { leaf -> targets.any(leaf::startsWith) }
        if (paths.isEmpty() || engine.clear(StateEngine.Target.Surface(entry.id), Writer.SDK, paths) !is WriteResult.Committed) return
        for (path in paths) sink.hydrate(entry.surfaceId, path, JsonNull)
        hydrateDrafts(entry, entry.surfaceId, computedOnly = true)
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
        // Files on their way end in an action that names their own screen's load, and no other's (app-files).
        if (!actions.view.value.idle || sends.values.any { it.press.entry === top }) {
            reloadHeld = true
            return
        }
        val view = top.view
        if (view == null) {
            (diagnostics as? DevelopmentCheckpoints)?.checkpoint(DevelopmentStage.REFRESH_STARTED, loadId = committedOf(top)?.loadId)
            return load()
        }
        if (view.committed == null) return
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
        val target = flow?.routes?.get(after.route) ?: return
        // An `onWhen` route that is off is not opened, and nothing is popped for it (screen-availability).
        if (offForm(after.route) == ScreenRules.ON_WHEN) return refuseOff()
        if (after.replace) return replaceWith(after.route, target)
        if (!after.reset && stack.top?.surfaceId !in action.surfaces) return
        // Nothing popped to loads: the route goes over the root at once. A root left uncovered by a refused push loads below.
        held {
            if (after.reset) while (stack.depth > 1) pop()
            val entry = pushEntry(after.route, target.surface, null)
            if (entry == null) diagnostics.emit(AppEvent.NAVIGATION_REFUSED, code = Finding.FLOW_STACK_LIMIT.name) else openSupporting(entry)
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
        left(root)
        clearRoot()
        engine.closeSurface(root.id)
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

    /** Whether [entry]'s surface is in the renderer, whole or its layout alone. */
    private fun shown(entry: StackEntry): Boolean = if (entry === stack.root) rootDrawn != null else entry.view?.drawn != null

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
        if (committedOf(list) == null || engine.scopes.surface(screen.surface) == null) return null
        val entry = StackEntry("e${++entrySeq}", "", screen.surface)
        engine.openSurface(entry.id, entry.surfaceId)
        val gen = generation
        emptyPane = EmptyPane(list.id, entry)
        attachView(entry) { gen == generation && emptyPane?.entry === entry }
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

    /** [load]'s surface is on screen: it reads the session's values from now on, which are asked for the first time a screen names one. */
    private fun present(load: CommittedLoad) {
        presented += load.surfaceId
        if (!sessionValuesRead && readsSession(load)) {
            sessionValuesRead = true
            actions.refresh()
        }
        renderActions(actions.view.value)
        showAccount()
    }

    /** Whether [load]'s definition names a session value the trust zone writes, and there is somebody to read it for. */
    private fun readsSession(load: CommittedLoad): Boolean {
        if (person.subject == null && people?.silent != true) return false
        val schema = engine.scopes.ofKind(ScopeKind.SESSION)?.schema ?: return false
        return SESSION_PATH.findAll(load.components.toString()).any { found ->
            StatePaths.nodeAt(schema, found.groupValues[1])?.let(StatePaths::writerOf) == Writer.SERVER
        }
    }

    /**
     * The trust zone's values into the session scope; then what every presented surface reads. A lost
     * session ends here as on a load.
     */
    private fun onActionsChanged(view: ActionView) {
        if (view.notice?.kind == ActionNotice.Kind.SESSION_LOST) {
            actions.acknowledge(view.notice!!)
            return signInLost()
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
        left(popped)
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

    private fun refuse(finding: Finding) = diagnostics.emit(AppEvent.NAVIGATION_REFUSED, code = finding.name)

    private fun onStackChanged() {
        if (holdArrange) return
        _entries.value = stack.toList()
        arrange()
    }

    companion object {
        /** How long the root waits for the release the channel gives this install to arrive and verify. */
        private val BUNDLE_WAIT = 2.seconds
        private const val VIEW_SCROLL = "/view/scroll"
        /** The `TextField` variants whose text nobody else should read off the screen. */
        private val PRIVATE_FIELDS = setOf("password", "oneTimeCode")
        private const val FLOW_MOUNT = "/_flow"
        private const val FLOW_DEPTH = "/depth"
        private const val SESSION_SUBJECT = "/subject"
        /** Where a surface reads the session scope. */
        private const val SESSION_MOUNT = "/_session"
        private val SESSION_PATH = Regex("/_session((?:/[A-Za-z0-9_-]+)+)")
        /** No release is kept, shipped or named: nothing can be shown. */
        const val BUNDLE_UNAVAILABLE = "BUNDLE_UNAVAILABLE"
        private const val APP_BUNDLE = "/bundle"
        /** Where a surface reads the app scope, and the account's leaves in it. */
        private const val APP_MOUNT = "/_app"
        private const val ACCOUNT = "/account"
        /** Saved-state keys, both forgotten when the person goes: whose the stack is (an opaque id, empty for nobody), and the stack. */
        const val SAVED_PERSON = "orchel.person"
        const val SAVED_STACK = "orchel.stack"

        /** How long the undo bar stays when touch exploration is off. */
        const val UNDO_MILLIS = 5_000L

        /** How long a notice of what was done stays (Material's short snackbar), and one of what was not (its long one). */
        const val NOTICE_MILLIS = 4_000L
        const val NOTICE_LONG_MILLIS = 10_000L
    }
}
