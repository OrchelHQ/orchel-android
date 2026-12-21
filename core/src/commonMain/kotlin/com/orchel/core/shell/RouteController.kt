package com.orchel.core.shell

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
import com.orchel.core.transport.FailureCode
import com.orchel.core.transport.Session
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What the shell did with an entry whose load was refused `ROUTE_OFF` (screen-availability). */
enum class RouteOff {
    /** An `onWhen` route: the entry was popped, and its controller disposed. */
    POPPED,
    /** An `offWhen` route: the entry stays, as [RouteStatus.Unavailable]. */
    UNAVAILABLE,
    /** The signed flow gives the route no rule: an ordinary refused load. */
    UNJUDGED,
}

/**
 * The controller of one entry above the root of the back stack (generic-shell; FR-K-07), whatever
 * its route: it runs in a child of the shell's scope that [dispose] cancels when the entry is popped
 * or the session ends, so its pending load is cancelled with it. Every load's result is re-checked
 * after every await in case cancelled work completes late, so a result for a popped surface, an ended
 * session or a load since replaced is never committed anywhere.
 *
 * It composes the route's [surfaceId] by its [handle], or without one when the route takes none,
 * through the same pipeline as the root, and commits what the definition's bindings resolved into
 * its entry's surface scope ([SurfaceWrites]), then into the renderer.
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
    private val session: Session,
    /** The surface the entry's route composes, from the flow. */
    val surfaceId: String,
    /** The handle the entry was opened with; null for a route that takes none. */
    private val handle: NavigationHandle?,
    /** The stack entry this surface is; its scope in [engine] is keyed by it. */
    val entry: String,
    /** The shell's scope: this controller's work runs in a child of it, on the same thread. */
    parent: CoroutineScope,
    private val newId: () -> String,
    /** Sequence of the last definition the session applied, and the report of a newer one. */
    private val lastSequence: () -> Int,
    private val onApplied: (Int) -> Unit,
    /** Whether this entry is still on top, in the session it was pushed in. */
    private val isLive: () -> Boolean,
    private val onSessionLost: () -> Unit,
    /** The committed load and the one it replaced, for the shell to hydrate the session's values, the overlays and the drafts into. */
    private val onCommitted: (load: CommittedLoad, replaced: CommittedLoad?) -> Unit = { _, _ -> },
    /** A reload ended without a commit. */
    private val onReloadFailed: () -> Unit = {},
    /** False for a route that is off when the entry is pushed (screen-availability): it is [RouteStatus.Unavailable] and no load is asked. */
    available: Boolean = true,
    /** A load was refused `ROUTE_OFF` (screen-availability): what the shell did with the entry. */
    private val onRouteOff: () -> RouteOff = { RouteOff.UNJUDGED },
    /**
     * The components the route's screen lacks on this build (native-components, D5), or null when it is
     * drawable: then it is [RouteStatus.UpdateRequired] and no load is asked.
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

    private val _reloading = MutableStateFlow(false)

    /** True while the committed surface on screen is being loaded again. */
    val reloading: StateFlow<Boolean> = _reloading.asStateFlow()

    /** The committed load; null until one is committed. */
    var committed: CommittedLoad? = null
        private set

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

    private fun load() {
        val mySeq = ++loadSeq
        val isCurrent = { mySeq == loadSeq && isLive() }
        if (committed == null) _status.value = RouteStatus.Loading
        loadJob?.cancel()
        loadJob = scope.launch {
            val outcome = loader.loadSurface(session, surfaceId, handle, null, newId(), lastSequence(), isCurrent)
            if (mySeq != loadSeq) return@launch
            if (!isLive()) return@launch reloadEnded()
            when (outcome) {
                LoadOutcome.Superseded -> reloadEnded()
                is LoadOutcome.TransportFailed -> when {
                    outcome.sessionLost -> onSessionLost()
                    // The route's screen is off (screen-availability): the shell popped the entry, or it stays as unavailable.
                    outcome.code == FailureCode.ROUTE_OFF -> when (onRouteOff()) {
                        RouteOff.POPPED -> Unit
                        RouteOff.UNAVAILABLE -> unavailable()
                        RouteOff.UNJUDGED -> refused(RouteStatus.Unsupported(outcome.code.name), outcome.code.name)
                    }
                    // The trust zone refused the handle, or this build cannot run the surface: retrying fails the same way.
                    outcome.code == FailureCode.HANDLE_INVALID || outcome.code == FailureCode.INCOMPATIBLE ->
                        refused(RouteStatus.Unsupported(outcome.code.name), outcome.code.name)
                    else -> refused(RouteStatus.Failure(outcome.code.name), outcome.code.name)
                }
                is LoadOutcome.Rejected -> refused(RouteStatus.Unsupported(outcome.finding.name), outcome.finding.name)
                is LoadOutcome.Denied -> refused(RouteStatus.Unsupported(outcome.code), outcome.code)
                is LoadOutcome.Committed -> commit(outcome.envelope, outcome.hydrated)
            }
        }
    }

    /** A first load has only its status page to show; a reload keeps the surface that is on screen. */
    private fun refused(status: RouteStatus, code: String) {
        if (committed == null) {
            _status.value = status
        } else {
            diagnostics.emit(AppEvent.SURFACE_RELOAD_FAILED, code = code)
            reloadEnded()
        }
    }

    /** The route is off from now on: what was committed leaves the renderer, and nothing loads again. */
    private fun unavailable() {
        if (committed != null) sink.clear(surfaceId)
        committed = null
        _reloading.value = false
        _status.value = RouteStatus.Unavailable
    }

    private fun reloadEnded() {
        if (committed == null) return
        _reloading.value = false
        onReloadFailed()
    }

    private fun commit(envelope: CompositionEnvelope, hydrated: HydrationOutcome.Hydrated) {
        // The scope first: the renderer shows what the surface scope holds.
        val written = engine.write(StateEngine.Target.Surface(entry), SurfaceWrites.of(hydrated, engine.scopes.surface(envelope.surfaceId)))
        if (written !is WriteResult.Committed) return refused(RouteStatus.Unsupported(Hydrator.VALUE_SHAPE), Hydrator.VALUE_SHAPE)
        onApplied(envelope.sequence)
        val replaced = committed
        if (replaced == null) {
            sink.clear(envelope.surfaceId)
            sink.present(envelope.messages)
        } else {
            sink.replace(envelope.surfaceId, envelope.messages)
        }
        for (path in SurfaceWrites.paths(hydrated)) {
            written.state.read(path)?.let { sink.hydrate(envelope.surfaceId, path, it) }
        }
        for ((path, value) in written.state.computedValues()) sink.hydrate(envelope.surfaceId, path, value)
        val load = CommittedLoad.of(envelope)
        committed = load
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
