package com.orchel.shell

import com.orchel.core.plugin.ShellPlugins
import com.orchel.core.plugin.DeviceFiles
import android.os.SystemClock
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orchel.catalog.ActionWait
import com.orchel.catalog.CatalogPack
import com.orchel.catalog.Material3Pack
import com.orchel.catalog.NavigationSelection
import com.orchel.catalog.catalogPackOf
import com.orchel.core.action.ActionNotice
import com.orchel.core.action.ActionQueue
import com.orchel.core.action.ActionView
import com.orchel.core.bundle.BundleManager
import com.orchel.core.diagnostics.DiagnosticsSink
import com.orchel.core.flow.Panes
import com.orchel.core.pack.ResolvedPack
import com.orchel.core.shell.FlowController
import com.orchel.core.shell.RootScroll
import com.orchel.core.shell.SavedStateStore
import com.orchel.core.shell.Selection
import com.orchel.core.shell.SurfaceSink
import com.orchel.core.state.SizeClass
import com.orchel.core.state.StateEngine
import com.orchel.core.state.WindowClasses
import com.orchel.core.transport.ActionClient
import com.orchel.core.transport.BindingResolver
import com.orchel.core.transport.CompositionClient
import com.orchel.core.transport.FindingReporter
import com.orchel.core.transport.SessionProvider
import com.orchel.core.update.MinimumVersionSource
import com.orchel.renderer.SurfaceRenderer
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import com.orchel.core.shell.PaneLayout as CorePaneLayout
import com.orchel.core.shell.ShellStatus as CoreShellStatus
import com.orchel.core.shell.ShellUiState as CoreShellUiState
import com.orchel.core.shell.StackEntry as CoreStackEntry

/**
 * Value-free status of the root surface; the retained root stays visible through refresh and failure.
 * Android's own copy of the core's [CoreShellStatus], which hosts name case by case (a type alias
 * cannot reach nested cases).
 */
sealed interface ShellStatus {
    data object SessionRequired : ShellStatus
    data object Loading : ShellStatus
    data object Ready : ShellStatus
    data class Failure(val code: String) : ShellStatus
    data class Unsupported(val code: String) : ShellStatus
    /** Nothing from the service could be shown; the installed Tier 0 template is, without any value (hot-bundle-delivery). */
    data class Fallback(val code: String) : ShellStatus
    /** The root's route is off (screen-availability): a live screen the server stopped, which an action's replace made the root. */
    data object Unavailable : ShellStatus
    /** The root's screen names components this build lacks (native-components, D5): "Update the app to use this", with the store link. */
    data class UpdateRequired(val components: List<String>) : ShellStatus
}

/** The core's [CoreShellUiState], with Android's [ShellStatus]. */
data class ShellUiState(
    val subject: String? = null,
    /** The session contract the service agreed to, as one line of identifiers; null without a session. */
    val contract: String? = null,
    /** The active hot bundle, e.g. base-v1@1; null when none is installed. */
    val bundle: String? = null,
    /** The host's request option for the root's composition (the fixture service's scenario); null for the server's default. */
    val scenario: String? = null,
    val status: ShellStatus = ShellStatus.SessionRequired,
    /** True when a validated, hydrated root surface is committed to the renderer. */
    val rootVisible: Boolean = false,
    /** Surfaces on the flow's back stack; 0 before a root is committed. */
    val depth: Int = 0,
)

/**
 * One surface on the back stack, as the screen draws it: the core's entry ([CoreStackEntry]), one
 * object for as long as the entry lives, with its [RouteViewModel] for every surface but the root.
 */
class StackEntry internal constructor(internal val core: CoreStackEntry) {
    val id: String get() = core.id
    val route: String get() = core.route
    val surfaceId: String get() = core.surfaceId

    /** The handle the entry was opened with, kept so it can be loaded again after process death; null for a route that takes none. */
    val handle get() = core.handle

    private var cached: RouteViewModel? = null

    /** The entry's view model, over its [com.orchel.core.shell.RouteController]; null for the root, whose view model is the shell. */
    val view: RouteViewModel?
        get() = core.view?.let { controller -> cached?.takeIf { it.controller === controller } ?: RouteViewModel(controller).also { cached = it } }

    /** What it shows may be out of date: it loads again when next on top (refresh-after-action). Never saved. */
    internal var stale: Boolean
        get() = core.stale
        set(value) {
            core.stale = value
        }
}

/** The Android entry of [this] core entry: the same object every time. */
internal val CoreStackEntry.android: StackEntry
    get() = attachment as? StackEntry ?: StackEntry(this).also { attachment = it }

/** The core's [CorePaneLayout] (canonical-layouts), with the screen's entries; see it for what each field means. */
data class PaneLayout(
    val main: StackEntry? = null,
    val beside: StackEntry? = null,
    val kind: Panes.Kind? = null,
    val emptyPane: Boolean = false,
    val mainPane: SizeClass? = null,
    val besidePane: SizeClass? = null,
) {
    /** Whether two panes are drawn. */
    val split: Boolean get() = kind != null
}

/**
 * The SDK's host of one flow on Android (generic-shell; FR-T-03, FR-K-07): a view model over the
 * core's [FlowController], which holds every decision (session generation and expiry, the root load
 * and its guards, the back stack, panes, declared actions with undo and confirm, accounts,
 * restoration, the installed-template fallback; see it for the rules). This layer gives it what is
 * Android's: [viewModelScope] on the main thread, the [SavedStateHandle] as its saved state, elapsed
 * realtime as its clock, the Compose [renderer] as its sink, the [CatalogPack] each resolved pack draws
 * with, the root's [ScrollState], and the wait a raised action ties to its Button.
 *
 * Process death keeps what the controller saves in [saved] and nothing else.
 */
class FlowShell(
    sessions: SessionProvider,
    compositions: CompositionClient,
    resolver: BindingResolver,
    reporter: FindingReporter,
    actionClient: ActionClient,
    bundles: BundleManager,
    diagnostics: DiagnosticsSink,
    /** Waits out a session's local lifetime; a test can substitute a timer it fires itself. */
    expiryTimer: suspend (Duration) -> Unit = { delay(it) },
    /**
     * The clock the session's deadline is kept on. Elapsed realtime keeps counting in deep sleep;
     * the timer above does not (the main dispatcher delays on uptime), so it can fire late.
     */
    now: () -> Duration = { SystemClock.elapsedRealtime().milliseconds },
    /** The platform's saved state: what comes back after process death, on the device only. */
    saved: SavedStateHandle = SavedStateHandle(),
    /** The host's request option for the root's composition until it selects another; see [selectScenario]. */
    scenario: String? = null,
    /** The style pack to draw with before any bundle or a bundle with none is active: the fallback (style-packs). */
    private val fallbackPack: CatalogPack = Material3Pack,
    /** Told once when an activated bundle changes the theme, with the pack now in effect (FR-K-18); not for the bundle the app starts from. */
    onThemeChanged: (CatalogPack) -> Unit = {},
    /** The app's accounts, when it has them; the transport is given the same session. */
    accounts: ShellAccounts? = null,
    /**
     * The device capabilities the host installed (device-capabilities): each `capabilities-<name>`
     * module's plugin, by name. None by default, so a device event answers `unavailable`.
     */
    plugins: ShellPlugins = ShellPlugins(),
    /** The app's store of the photos its device events keep, which an Image bound to a photo target draws from; the camera and photo plugins are given the same one. */
    val files: DeviceFiles? = null,
    /** The nearby-device list the shell's screen draws; the Bluetooth plugin is given the same one. */
    val picker: DevicePicker = DevicePicker.shared,
    /**
     * Where the environment's minimum app version is read (store-release): by default the transport
     * itself when it reads the Registry, so a host has nothing to set. Null reads none.
     */
    minimumVersion: MinimumVersionSource? = sessions as? MinimumVersionSource,
) : ViewModel() {

    internal val diagnostics: DiagnosticsSink = developmentSink(diagnostics) { bundles.activeActions().all }

    /** The active release's pictures, which [FlowShellScreen] provides to every surface (release-pictures). */
    val assets: com.orchel.catalog.media.OrchelAssets = com.orchel.catalog.media.OrchelAssets.fromRelease(bundles)

    private val _activePack = MutableStateFlow(fallbackPack)

    /** The pack in effect: the active bundle's, or the fallback. The chrome and the next surface draw in it; [Theme] provides it to the host. */
    val activePack: StateFlow<CatalogPack> = _activePack.asStateFlow()

    private val _activeIcons = MutableStateFlow<com.orchel.catalog.icons.IconBook?>(null)

    /** The active release's icons (sdk-icons-from-data), which the chrome's catalog components draw with; null before any release. */
    val activeIcons: StateFlow<com.orchel.catalog.icons.IconBook?> = _activeIcons.asStateFlow()

    /** The root's scroll position, kept while another surface is on top so back returns to the same place. */
    var rootScroll: ScrollState = ScrollState(0)
        private set

    /** The wait of the declared action [onAction] just started (catalog-gaps), taken by the renderer right after the call. */
    private var raised: ActionWait? = null

    /** The wait [onAction] last started, once: the renderer takes it right after the call, which ties it to the Button that raised the action. */
    internal fun takeActionWait(): ActionWait? = raised.also { raised = null }

    /** Changes as the action queue's view does, so a busy Button reading a wait redraws when it ends; the truth is the queue's own value. */
    private val actionsDrawn = mutableIntStateOf(0)

    val renderer: SurfaceRenderer = SurfaceRenderer(
        scope = viewModelScope,
        onRefresh = ::refresh,
        diagnostics = this.diagnostics,
        onNavigate = ::navigate,
        onBack = ::backFrom,
        onAction = ::onAction,
        onAccount = ::accountEvent,
        onDevice = ::deviceEvent,
        onLocalAction = ::localAction,
        pack = fallbackPack,
        actionWait = ::takeActionWait,
        leaves = { surfaceId, path -> controller.declaredInput(surfaceId, path) },
        route = { surfaceId -> controller.routeOf(surfaceId) },
    )

    /** The renderer as the controller drives it; a resolved pack draws with its compiled drawers, the same object while it is unchanged. */
    private val sink: SurfaceSink = object : SurfaceSink {
        override fun present(messages: List<JsonObject>) = renderer.present(messages)
        override fun replace(surfaceId: String, messages: List<JsonObject>) = renderer.replace(surfaceId, messages)
        override fun clear(surfaceId: String) = renderer.clear(surfaceId)
        override fun hydrate(surfaceId: String, path: String, value: JsonElement) = renderer.hydrate(surfaceId, path, value)
        override fun pane(surfaceId: String, pane: SizeClass?) = renderer.pane(surfaceId, pane)
        override fun select(surfaceId: String, selection: Selection?) =
            renderer.select(surfaceId, selection?.let { NavigationSelection(it.route, it.position) })
        override fun window(classes: WindowClasses) = renderer.window(classes)
        override fun activate(pack: ResolvedPack) {
            val current = _activePack.value
            val next = when (pack) {
                current.resolved -> current
                fallbackPack.resolved -> fallbackPack
                else -> catalogPackOf(pack)
            }
            _activePack.value = next
            renderer.activate(next)
        }
        override fun icons(icons: com.orchel.core.icons.ReleaseIcons?) {
            renderer.icons(icons)
            _activeIcons.value = icons?.let(com.orchel.catalog.icons.IconBook::of)
        }
    }

    private val scroll = object : RootScroll {
        override val position: Int get() = rootScroll.value
        override fun reset(position: Int) {
            rootScroll = ScrollState(position)
        }
    }

    private val controller: FlowController = FlowController(
        sessions, compositions, resolver, reporter, actionClient, bundles, this.diagnostics,
        sink = sink,
        scope = viewModelScope,
        saved = HandleStore(saved),
        expiryTimer = expiryTimer,
        now = now,
        scenario = scenario,
        fallbackPack = fallbackPack.resolved,
        onThemeChanged = { onThemeChanged(_activePack.value) },
        accounts = accounts,
        plugins = plugins,
        newId = { UUID.randomUUID().toString() },
        rootScroll = scroll,
    )

    val state: StateFlow<ShellUiState> = controller.state.mapState { it.android() }

    /** Every device scope of the app; the active bundle's schemas. */
    val engine: StateEngine get() = controller.engine

    /** The bundle's declared actions: applied at once, sent in order, offered undo as declared. */
    val actions: ActionQueue get() = controller.actions

    /** What the actions show and offer; the screen draws the undo bar and the notice from it. */
    val actionView: StateFlow<ActionView> get() = controller.actionView

    /** True once the stored release or the app's baseline has been verified and adopted: a sign-in advertises it, and [Theme] draws its pack from the first frame. */
    internal val bundleRestored: StateFlow<Boolean> get() = controller.bundleRestored

    /** What the built-in account requests show; for an app without accounts, nobody. */
    val account: StateFlow<AccountView> get() = controller.account

    /** The back stack, bottom first; the screen shows the top entry. */
    val entries: StateFlow<List<StackEntry>> = controller.entries.mapState { list -> list.map { it.android } }

    /**
     * How the top of the stack is drawn (canonical-layouts): one surface, or two side by side at
     * expanded width. The stack itself never changes with the width; only this does.
     */
    val panes: StateFlow<PaneLayout> = controller.panes.mapState { it.android() }

    private val _minimumAppVersion = MutableStateFlow<Long?>(null)

    /**
     * The minimum Android version code of the session's environment, or null (store-release). Read
     * each time a session opens under a different bundle profile or environment; the screen compares
     * it with the installed version and offers Play's update or blocks the app ([UpdateGate]).
     */
    val minimumAppVersion: StateFlow<Long?> = _minimumAppVersion.asStateFlow()

    init {
        controller.start()
        viewModelScope.launch { controller.actionView.collect { actionsDrawn.intValue++ } }
        // The routes whose controls are not drawn (screen-availability), as the controller judges them.
        viewModelScope.launch { controller.hiddenRoutes.collect(renderer::hide) }
        if (minimumVersion != null) {
            viewModelScope.launch {
                sessions.session
                    .map { session -> session?.contract?.let { c -> c.bundle?.profile?.let { p -> c.knownEnvironment?.let { e -> p to e } } } }
                    .distinctUntilChanged()
                    .collect { where ->
                        if (where != null) _minimumAppVersion.value = minimumVersion.minimumAppVersion(where.first, where.second, UPDATE_PLATFORM)
                    }
            }
        }
    }

    /** The host's request option for the root's composition, kept across process death; it is not part of the session. */
    fun selectScenario(scenario: String?) = controller.selectScenario(scenario)

    /** Opens a session for [subject] through the client's own sign-in ([SessionProvider]). */
    fun signIn(subject: String) = controller.signIn(subject)

    fun signOut() = controller.signOut()

    /** The host's report that the session ended on its own clock (design D6). Clears exactly as logout does. */
    fun onSessionExpired() = controller.onSessionExpired()

    /** Ends the session if its local deadline has passed, whether or not the timer has fired. The screen calls this when it starts again. */
    fun checkLocalExpiry(): Boolean = controller.checkLocalExpiry()

    /** The native retry action: a new load for the current session, or a new session when the last one was refused. */
    fun retry() = controller.retry()

    /** Loads the root again for the current session (refresh); the committed root stays until the new one commits. */
    fun load() = controller.load()

    /** The root's scroll position once it settles while the root is on top, into its scope (when declared), so it is kept across process death. */
    fun onRootScrolled(value: Int) = controller.onRootScrolled(value)

    /** A built-in account event from the surface on top; see [FlowController.accountEvent]. */
    internal fun accountEvent(surfaceId: String, name: String, context: Map<String, Any?>) = controller.accountEvent(surfaceId, name, context)

    /** A built-in device event from the surface on top; see [FlowController.deviceEvent]. */
    internal fun deviceEvent(surfaceId: String, name: String, context: JsonObject) = controller.deviceEvent(surfaceId, name, context)

    fun confirmAccountDelete() = controller.confirmAccountDelete()

    fun cancelAccountDelete() = controller.cancelAccountDelete()

    /** A local action from the surface on top, or what the person typed into one of its text fields; see [FlowController.localAction]. */
    internal fun localAction(surfaceId: String, call: JsonObject) = controller.localAction(surfaceId, call)

    /** A navigate from the surface on top, along an edge of the active flow only; see [FlowController.navigate]. */
    internal fun navigate(surfaceId: String, route: String, position: Int?) = controller.navigate(surfaceId, route, position)

    /** A declared action from the surface on top; the wait it starts is taken by the renderer right after ([takeActionWait]). */
    internal fun onAction(surfaceId: String, name: String, position: Int?) {
        raised = null
        raised = controller.raiseAction(surfaceId, name, position)?.let { wait ->
            ActionWait {
                actionsDrawn.intValue
                wait.waiting()
            }
        }
    }

    internal fun checkpointDevelopment(nonce: String, expectedSurface: String, expectedSubject: String): JsonObject =
        controller.checkpointDevelopment(nonce, expectedSurface, expectedSubject)

    internal fun developmentLoad(surface: String): String? = controller.developmentLoad(surface)

    internal fun inspectDevelopment(nonce: String, surface: String, id: String, digest: String, paths: List<String>): JsonObject {
        val facts = controller.inspectSelection(nonce, surface, id, digest, paths)
        return developmentEvents(diagnostics)?.let { JsonObject(facts + ("trace" to it)) } ?: facts
    }

    /** `surface.refresh`, or the host's own control: the surface on top loads again, and only that one. */
    fun refresh() = controller.refresh()

    /** The person approved the sheet. */
    fun confirm() = controller.confirm()

    /** The person closed the sheet, by Cancel, the scrim or back: nothing further is sent. */
    fun cancelApproval() = controller.cancelApproval()

    /** Asks about an unknown outcome with the same ticket and key. */
    fun checkAgain() = controller.checkAgain()

    fun undo(id: Long) = controller.undo(id)

    fun dismissUndo(id: Long) = controller.dismissUndo(id)

    /** The undo bar shows offer [id]; unless touch exploration is on ([timed] false), it closes after [UNDO_MILLIS]. */
    fun undoShown(id: Long, timed: Boolean) = controller.undoShown(id, timed)

    fun acknowledge(notice: ActionNotice) = controller.acknowledge(notice)

    /** The bar shows [notice]; unless touch exploration is on ([timed] false), it closes after [NOTICE_MILLIS] or [NOTICE_LONG_MILLIS]. */
    fun noticeShown(notice: ActionNotice, timed: Boolean) = controller.noticeShown(notice, timed)

    /** The host window's size classes and width in dp (window-size), measured by the screen before its first frame and again in the frame they change. */
    fun onWindow(classes: WindowClasses, widthDp: Float? = null) = controller.onWindow(classes, widthDp)

    /** System back, or the top surface's own back action; at the root it is the host's. */
    fun back(): Boolean = controller.back()

    /** A surface's own back action; see [FlowController.backFrom]. */
    internal fun backFrom(surfaceId: String) = controller.backFrom(surfaceId)

    companion object {
        /** No bundle is stored, shipped or served: nothing can be shown. */
        const val BUNDLE_UNAVAILABLE = FlowController.BUNDLE_UNAVAILABLE

        /** Saved-state keys; see [FlowController.SAVED_SESSION]. */
        const val SAVED_SESSION = FlowController.SAVED_SESSION
        const val SAVED_STACK = FlowController.SAVED_STACK
        const val SAVED_SEQUENCE = FlowController.SAVED_SEQUENCE
        const val SAVED_SCENARIO = FlowController.SAVED_SCENARIO

        /** How long the undo bar stays when touch exploration is off. */
        const val UNDO_MILLIS = FlowController.UNDO_MILLIS

        /** How long a notice of what was done stays (Material's short snackbar), and one of what was not (its long one). */
        const val NOTICE_MILLIS = FlowController.NOTICE_MILLIS
        const val NOTICE_LONG_MILLIS = FlowController.NOTICE_LONG_MILLIS

        /** The lifetime assumed when a session carries none (or a non-positive one): the fixture service's grant. */
        const val DEFAULT_SESSION_SECONDS = FlowController.DEFAULT_SESSION_SECONDS

        /** Ends a session locally a little before the service would; see [FlowController.localLifetime]. */
        fun localLifetime(issuedSeconds: Int): Duration = FlowController.localLifetime(issuedSeconds)
    }
}

/** The [SavedStateHandle] as the controller's saved state. */
private class HandleStore(private val handle: SavedStateHandle) : SavedStateStore {
    override fun string(key: String): String? = handle.get<String>(key)
    override fun int(key: String): Int? = handle.get<Int>(key)
    override fun putString(key: String, value: String?) {
        handle[key] = value
    }
    override fun putInt(key: String, value: Int) {
        handle[key] = value
    }
    override fun remove(key: String) {
        handle.remove<Any>(key)
    }
}

private fun CoreShellStatus.android(): ShellStatus = when (this) {
    CoreShellStatus.SessionRequired -> ShellStatus.SessionRequired
    CoreShellStatus.Loading -> ShellStatus.Loading
    CoreShellStatus.Ready -> ShellStatus.Ready
    is CoreShellStatus.Failure -> ShellStatus.Failure(code)
    is CoreShellStatus.Unsupported -> ShellStatus.Unsupported(code)
    is CoreShellStatus.Fallback -> ShellStatus.Fallback(code)
    CoreShellStatus.Unavailable -> ShellStatus.Unavailable
    is CoreShellStatus.UpdateRequired -> ShellStatus.UpdateRequired(components)
}

private fun CoreShellUiState.android() = ShellUiState(subject, contract, bundle, scenario, status.android(), rootVisible, depth)

private fun CorePaneLayout.android() = PaneLayout(main?.android, beside?.android, kind, emptyPane, mainPane, besidePane)

/**
 * [this] seen through [transform], as a state flow of its own with no scope: its value is read through
 * at once, so it is never behind the source, and collecting it collects the source's distinct values.
 */
@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
internal fun <T, R> StateFlow<T>.mapState(transform: (T) -> R): StateFlow<R> = object : StateFlow<R> {
    override val value: R get() = transform(this@mapState.value)
    override val replayCache: List<R> get() = listOf(value)
    override suspend fun collect(collector: FlowCollector<R>): Nothing {
        this@mapState.map(transform).distinctUntilChanged().collect(collector)
        awaitCancellation()
    }
}
