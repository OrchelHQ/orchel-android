package com.orchel.core.shell

import com.orchel.core.account.Person
import com.orchel.core.diagnostics.AppEvent
import com.orchel.core.diagnostics.DiagnosticsSink
import com.orchel.core.hydration.HydrationOutcome
import com.orchel.core.hydration.Hydrator
import com.orchel.core.load.LoadOutcome
import com.orchel.core.load.SurfaceLoader
import com.orchel.core.load.SurfaceWrites
import com.orchel.core.protocol.CompositionEnvelope
import com.orchel.core.protocol.NavigationHandle
import com.orchel.core.state.StateEngine
import com.orchel.core.state.WriteResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull

/**
 * The controller of one entry above the root of the back stack (generic-shell; FR-K-07), whatever
 * its route: it runs in a child of the shell's scope that [dispose] cancels when the entry is popped
 * or the person changes, so its pending load is cancelled with it. Every load's result is re-checked
 * after every await in case cancelled work completes late, so a result for a popped surface, somebody
 * else or a load since replaced is never committed anywhere.
 *
 * It loads the route's [surfaceId] by its [handle], or without one when the route takes none, through
 * the same pipeline as the root: the layout is drawn at once ([visible]), with nothing in the places its
 * data goes, and what the backend answered is committed into its entry's surface scope
 * ([SurfaceWrites]), then into the renderer. A load that is not answered leaves the layout with a
 * message and [retry] (device-composes).
 *
 * Once committed, it loads again only by [reload] (refresh-after-action): [status] stays
 * [RouteStatus.Ready] and the surface stays on screen until the new load commits in place, and a
 * failure leaves everything as it was, since the save that asked for it worked.
 */
class RouteController internal constructor(
    private val loader: SurfaceLoader,
    private val sink: SurfaceSink,
    private val engine: StateEngine,
    private val diagnostics: DiagnosticsSink,
    private val person: Person,
    /** The surface the entry's route composes, from the flow. */
    val surfaceId: String,
    /** The handle the entry was opened with; null for a route that takes none. */
    private val handle: NavigationHandle?,
    /** The stack entry this surface is; its scope in [engine] is keyed by it. */
    val entry: String,
    /** The shell's scope: this controller's work runs in a child of it, on the same thread. */
    parent: CoroutineScope,
    /** Sequence of the last definition applied for the person, and the report of a newer one. */
    private val lastSequence: () -> Int,
    private val onApplied: (Int) -> Unit,
    /** Whether this entry may still take what it asked for, for the person it was pushed for. */
    private val isLive: () -> Boolean,
    private val onSignInLost: () -> Unit,
    /** The layout is drawn and its data is being asked for: the session's values and the drafts go into it. */
    private val onLayout: (CommittedLoad) -> Unit = {},
    /** The committed load and the one it replaced, for the shell to hydrate the session's values, the overlays and the drafts into. */
    private val onCommitted: (load: CommittedLoad, replaced: CommittedLoad?) -> Unit = { _, _ -> },
    /** A reload ended without a commit. */
    private val onReloadFailed: () -> Unit = {},
    /** False for a route that is off when the entry is pushed (screen-availability): it is [RouteStatus.Unavailable] and nothing is loaded. */
    available: Boolean = true,
    /**
     * The components the route's screen lacks on this build (native-components, D5), or null when it is
     * drawable: then it is [RouteStatus.UpdateRequired] and nothing is loaded.
     */
    updateRequired: List<String>? = null,
) {
    /**
     * A child of the shell's scope, supervised as a view model's own scope is, so one failed load does
     * not end the shell; [dispose] cancels it. A platform may tie its own work for the entry to it
     * (Android's `RouteViewModel` takes it as its `viewModelScope`).
     */
    val scope: CoroutineScope = CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext[Job]))

    private val _status = MutableStateFlow<RouteStatus>(
        when {
            !available -> RouteStatus.Unavailable
            updateRequired != null -> RouteStatus.UpdateRequired(updateRequired)
            else -> RouteStatus.Loading
        },
    )
    val status: StateFlow<RouteStatus> = _status.asStateFlow()

    private val _visible = MutableStateFlow(false)

    /** Whether the surface is in the renderer: its layout alone while its data is on its way or could not be had, or whole. */
    val visible: StateFlow<Boolean> = _visible.asStateFlow()

    private val _reloading = MutableStateFlow(false)

    /** True while the committed surface on screen is being loaded again. */
    val reloading: StateFlow<Boolean> = _reloading.asStateFlow()

    /** The committed load; null until one is committed. */
    var committed: CommittedLoad? = null
        private set

    /** The layout drawn before its first load was committed; it names no load of the backend's. */
    private var layout: CommittedLoad? = null

    /** What is on screen: the committed load, or the layout alone. */
    val drawn: CommittedLoad? get() = committed ?: layout

    /** The committed load's id, which a handle or an action from this surface names. */
    val loadId: String? get() = committed?.loadId

    private var loadSeq = 0
    private var loadJob: Job? = null
    private var disposed = false

    init {
        if (available && updateRequired == null) load()
    }

    fun retry() {
        if (_status.value is RouteStatus.Failure) load()
    }

    /** Loads the committed surface again; a reload still running gives way, as its answer may predate what asked for this one. */
    fun reload() {
        if (committed == null) return
        _reloading.value = true
        load()
    }

    /** The route is off from now on (screen-availability): what was drawn leaves the renderer, and nothing loads again until [turnOn]. */
    fun turnOff() {
        if (_status.value == RouteStatus.Unavailable) return
        loadSeq++
        loadJob?.cancel()
        if (drawn != null) sink.clear(surfaceId)
        committed = null
        layout = null
        _visible.value = false
        _reloading.value = false
        _status.value = RouteStatus.Unavailable
    }

    /** The route is on again: an entry that was off loads as if it had just been opened. */
    fun turnOn() {
        if (_status.value == RouteStatus.Unavailable) load()
    }

    private fun load() {
        val mySeq = ++loadSeq
        val isCurrent = { mySeq == loadSeq && isLive() }
        if (committed == null) _status.value = RouteStatus.Loading
        loadJob?.cancel()
        loadJob = scope.launch {
            val outcome = loader.loadSurface(person, surfaceId, handle, lastSequence, isCurrent, onLayout = ::present)
            if (mySeq != loadSeq) return@launch
            if (!isLive()) return@launch reloadEnded()
            when (outcome) {
                LoadOutcome.Superseded -> reloadEnded()
                is LoadOutcome.TransportFailed -> when {
                    outcome.signInLost -> onSignInLost()
                    outcome.permanent -> refused(RouteStatus.Unsupported(outcome.code.name), outcome.code.name)
                    else -> refused(RouteStatus.Failure(outcome.code.name), outcome.code.name)
                }
                is LoadOutcome.NotComposed -> refused(RouteStatus.Unsupported(outcome.code), outcome.code)
                is LoadOutcome.Rejected -> refused(RouteStatus.Unsupported(outcome.finding.name), outcome.finding.name)
                is LoadOutcome.Denied -> refused(RouteStatus.Unsupported(outcome.code), outcome.code)
                is LoadOutcome.Committed -> commit(outcome.envelope, outcome.hydrated)
            }
        }
    }

    /** A first load keeps its layout, if it got that far, with its status; a reload keeps the surface that is on screen. */
    private fun refused(status: RouteStatus, code: String) {
        if (committed == null) {
            _status.value = status
        } else {
            diagnostics.emit(AppEvent.SURFACE_RELOAD_FAILED, code = code)
            reloadEnded()
        }
    }

    private fun reloadEnded() {
        if (committed == null) return
        _reloading.value = false
        onReloadFailed()
    }

    /** The layout goes on screen while its data is asked for, unless something is there already. */
    private fun present(envelope: CompositionEnvelope) {
        if (committed != null) return
        val next = CommittedLoad.of(envelope)
        draw(envelope, next)
        layout = next
        for ((path, value) in SurfaceWrites.empty(envelope)) sink.hydrate(surfaceId, path, value)
        _visible.value = true
        onLayout(next)
    }

    /** [envelope]'s definition in the renderer: opened, replaced in place, or left alone when it is what is drawn. */
    private fun draw(envelope: CompositionEnvelope, next: CommittedLoad) {
        val shown = drawn
        when {
            shown == null -> {
                sink.clear(envelope.surfaceId)
                sink.present(envelope.messages)
            }
            committed == null && shown.components == next.components -> Unit
            else -> sink.replace(envelope.surfaceId, envelope.messages)
        }
    }

    private fun commit(envelope: CompositionEnvelope, hydrated: HydrationOutcome.Hydrated) {
        // The scope first: the renderer shows what the surface scope holds.
        val written = engine.write(StateEngine.Target.Surface(entry), SurfaceWrites.of(hydrated, engine.scopes.surface(envelope.surfaceId)))
        if (written !is WriteResult.Committed) return refused(RouteStatus.Unsupported(Hydrator.VALUE_SHAPE), Hydrator.VALUE_SHAPE)
        onApplied(envelope.sequence)
        val replaced = committed
        val load = CommittedLoad.of(envelope)
        draw(envelope, load)
        if (layout != null) for (path in SurfaceWrites.missing(envelope, hydrated)) sink.hydrate(envelope.surfaceId, path, JsonNull)
        for (path in SurfaceWrites.paths(hydrated)) {
            written.state.read(path)?.let { sink.hydrate(envelope.surfaceId, path, it) }
        }
        for ((path, value) in written.state.computedValues()) sink.hydrate(envelope.surfaceId, path, value)
        committed = load
        layout = null
        _visible.value = true
        _reloading.value = false
        onCommitted(load, replaced)
        diagnostics.emit(AppEvent.SURFACE_COMMITTED, loadId = envelope.loadId)
        _status.value = RouteStatus.Ready
    }

    /** The entry goes: its work is cancelled and its surface leaves the renderer; its scope is discarded by the shell. Once. */
    fun dispose() {
        if (disposed) return
        disposed = true
        scope.cancel()
        sink.clear(surfaceId)
    }
}
