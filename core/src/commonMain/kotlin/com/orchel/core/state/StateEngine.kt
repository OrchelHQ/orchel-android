package com.orchel.core.state

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlin.concurrent.Volatile

/**
 * Every device scope of one app process (state-scopes-and-flow; FR-K-19, FR-K-23): the app scope
 * for the process, the session scope until sign-out or session loss, the flow scope while any of
 * its surfaces is on the stack, and one surface scope per stack entry while that entry is on it.
 * The trust-zone scope is the resolver and never lives here.
 *
 * Every read hands out an immutable [Snapshot]; every write goes through the scope's checks and
 * replaces the snapshot as a unit, so observers see a committed state or the one before it.
 */
class StateEngine(scopes: ScopeSet) {
    @Volatile
    var scopes: ScopeSet = scopes
        private set

    private val _snapshot = MutableStateFlow(Snapshot(app = empty(ScopeKind.APP), session = empty(ScopeKind.SESSION), flow = null, surfaces = emptyMap()))
    val snapshot: StateFlow<Snapshot> = _snapshot.asStateFlow()

    /**
     * The scopes of every scope, at one moment. [surfaces] are keyed by stack entry, not by
     * surface: two entries of one surface hold two scopes.
     */
    data class Snapshot(val app: ScopeState?, val session: ScopeState?, val flow: ScopeState?, val surfaces: Map<String, ScopeState>) {
        /**
         * The surface's data model as the renderer holds it: its own scope with the flow, session and
         * app scopes mounted read-only at `/_flow`, `/_session` and `/_app` (decision 2).
         */
        fun dataModel(entry: String): JsonObject? {
            val own = surfaces[entry] ?: return null
            val mounted = LinkedHashMap<String, JsonElement>(own.root)
            mounted["_flow"] = flow?.root ?: JsonObject(emptyMap())
            mounted["_session"] = session?.root ?: JsonObject(emptyMap())
            mounted["_app"] = app?.root ?: JsonObject(emptyMap())
            return JsonObject(mounted)
        }
    }

    /** Replaces the schemas (a new bundle activated). Scopes whose schema id is gone start empty. */
    fun adopt(next: ScopeSet) {
        scopes = next
        _snapshot.update { s ->
            Snapshot(
                app = rebase(s.app, next.ofKind(ScopeKind.APP)),
                session = rebase(s.session, next.ofKind(ScopeKind.SESSION)),
                flow = s.flow?.let { rebase(it, next.scopes[it.schema.id]) },
                surfaces = s.surfaces.mapNotNull { (entry, state) ->
                    next.surface(state.schema.surface!!)?.let { entry to withWindow(entry, rebase(state, it) ?: return@mapNotNull null) }
                }.toMap(),
            )
        }
    }

    /**
     * The window's size classes the host last measured (window-size), written into every surface scope
     * as `sdk` at `/window/width` and `/window/height`; null until the host first measures.
     */
    @Volatile
    var window: WindowClasses? = null
        private set

    /**
     * The host window's size classes, measured before the first frame and again in the frame they
     * change: written into every open surface scope as one unit, and into each scope opened later.
     * Only the two window paths are written (and the computed paths that read them evaluated again);
     * nothing else in any scope changes. True when anything changed.
     */
    fun setWindow(classes: WindowClasses): Boolean {
        if (window == classes) return false
        window = classes
        _snapshot.update { s -> s.copy(surfaces = s.surfaces.mapValues { (entry, state) -> withWindow(entry, state) }) }
        return true
    }

    /** The width class of the pane each surface entry is drawn in (canonical-layouts); an entry not named is drawn full width. */
    @Volatile
    private var panes: Map<String, SizeClass> = emptyMap()

    /**
     * The width class of the pane [entry]'s surface is drawn in (canonical-layouts), or null for one
     * drawn full width: written at `/window/pane` as `sdk` (the window's width class when null), now
     * and with every later window. Nothing else changes. True when the scope's value changed.
     */
    fun setPane(entry: String, pane: SizeClass?): Boolean {
        panes = if (pane == null) panes - entry else panes + (entry to pane)
        val before = _snapshot.value.surfaces[entry] ?: return false
        val after = withWindow(entry, before)
        if (after === before) return false
        _snapshot.update { s -> s.surfaces[entry]?.let { s.copy(surfaces = s.surfaces + (entry to withWindow(entry, it))) } ?: s }
        return true
    }

    /** [state] with the current window written in, or as it is before the host has measured. */
    private fun withWindow(entry: String, state: ScopeState): ScopeState {
        val classes = window ?: return state
        val writes = WindowSize.writes(classes, panes[entry])
        if (writes.all { state.read(it.pointer) == it.value }) return state
        return (state.commit(writes) as? WriteResult.Committed)?.state ?: state
    }

    /** Opens a surface scope for a new stack [entry] of [surfaceId], holding only the window; false when no scope declares it. */
    fun openSurface(entry: String, surfaceId: String): Boolean {
        val schema = scopes.surface(surfaceId) ?: return false
        _snapshot.update { it.copy(surfaces = it.surfaces + (entry to withWindow(entry, ScopeState.empty(schema)))) }
        return true
    }

    /** Discards a popped entry's scope; the flow scope goes with the last surface. */
    fun closeSurface(entry: String) {
        panes = panes - entry
        _snapshot.update { s ->
            val surfaces = s.surfaces - entry
            s.copy(surfaces = surfaces, flow = s.flow.takeIf { surfaces.isNotEmpty() })
        }
    }

    /** Opens the flow scope of flow scope [scopeId] when the flow's root is pushed. */
    fun openFlow(scopeId: String): Boolean {
        val schema = scopes.scopes[scopeId]?.takeIf { it.kind == ScopeKind.FLOW } ?: return false
        _snapshot.update { it.copy(flow = it.flow?.takeIf { f -> f.schema.id == scopeId } ?: ScopeState.empty(schema)) }
        return true
    }

    /** Sign-out and session loss: every surface, flow and session scope goes; the app scope stays. */
    fun endSession() {
        panes = emptyMap()
        _snapshot.update { Snapshot(app = it.app, session = empty(ScopeKind.SESSION), flow = null, surfaces = emptyMap()) }
    }

    fun write(target: Target, writes: List<Write>): WriteResult {
        var outcome: WriteResult = WriteResult.Refused(WriteRefusal.STATE_UNDECLARED)
        _snapshot.update { s ->
            val current = s.at(target) ?: return@update s.also { outcome = WriteResult.Refused(WriteRefusal.STATE_UNDECLARED) }
            when (val result = current.commit(writes)) {
                is WriteResult.Refused -> s.also { outcome = result }
                is WriteResult.Committed -> s.with(target, result.state).also { outcome = result }
            }
        }
        return outcome
    }

    fun write(target: Target, writer: Writer, pointer: String, value: JsonElement): WriteResult =
        write(target, listOf(Write(writer, pointer, value)))

    /** Takes [pointers] out of [target], as [ScopeState.clear] does. */
    fun clear(target: Target, writer: Writer, pointers: List<String>): WriteResult {
        var outcome: WriteResult = WriteResult.Refused(WriteRefusal.STATE_UNDECLARED)
        _snapshot.update { s ->
            val current = s.at(target) ?: return@update s.also { outcome = WriteResult.Refused(WriteRefusal.STATE_UNDECLARED) }
            when (val result = current.clear(writer, pointers)) {
                is WriteResult.Refused -> s.also { outcome = result }
                is WriteResult.Committed -> s.with(target, result.state).also { outcome = result }
            }
        }
        return outcome
    }

    /** Which scope a write addresses. */
    sealed interface Target {
        data object App : Target
        data object Session : Target
        data object Flow : Target
        data class Surface(val entry: String) : Target
    }

    private fun Snapshot.at(target: Target): ScopeState? = when (target) {
        Target.App -> app
        Target.Session -> session
        Target.Flow -> flow
        is Target.Surface -> surfaces[target.entry]
    }

    private fun Snapshot.with(target: Target, state: ScopeState): Snapshot = when (target) {
        Target.App -> copy(app = state)
        Target.Session -> copy(session = state)
        Target.Flow -> copy(flow = state)
        is Target.Surface -> copy(surfaces = surfaces + (target.entry to state))
    }

    private fun empty(kind: ScopeKind): ScopeState? = scopes.ofKind(kind)?.let(ScopeState::empty)

    /** [state]'s tree under [schema], re-checked as server data would be; empty when it no longer fits. */
    private fun rebase(state: ScopeState?, schema: ScopeSchema?): ScopeState? {
        if (schema == null) return null
        if (state == null || state.schema.raw == schema.raw) return state ?: ScopeState.empty(schema)
        return ScopeState.empty(schema)
    }
}

/**
 * The egress guard over state (FR-K-21, FR-K-05): a value goes into a request body only if every
 * leaf it comes from is classed public or internal; `personal` and above never leave the device,
 * and `device-only` is never serialized for any destination.
 */
object StateEgress {
    fun mayLeaveDevice(state: ScopeState, pointer: String): Boolean =
        // The window is device-only whatever its class says (window-size).
        !WindowSize.isWindowPath(pointer) && state.classOf(pointer)?.mayLeaveDevice ?: false
}
