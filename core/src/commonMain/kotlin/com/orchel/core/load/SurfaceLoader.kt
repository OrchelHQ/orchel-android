package com.orchel.core.load

import com.orchel.core.account.Person
import com.orchel.core.action.DeclaredActions
import com.orchel.core.bundle.ReleaseFit
import com.orchel.core.diagnostics.AppEvent
import com.orchel.core.diagnostics.DevelopmentCheckpoints
import com.orchel.core.diagnostics.DevelopmentStage
import com.orchel.core.diagnostics.DiagnosticsSink
import com.orchel.core.hydration.HydrationOutcome
import com.orchel.core.hydration.Hydrator
import com.orchel.core.profile.BaseProfile
import com.orchel.core.profile.CatalogRefs
import com.orchel.core.profile.EnvelopeValidator
import com.orchel.core.profile.Finding
import com.orchel.core.profile.SessionContext
import com.orchel.core.profile.Verdict
import com.orchel.core.protocol.CompositionEnvelope
import com.orchel.core.protocol.FlowDocument
import com.orchel.core.protocol.NavigationHandle
import com.orchel.core.protocol.SurfaceLoadRequest
import com.orchel.core.state.ScopeSet
import com.orchel.core.transport.AppBackend
import com.orchel.core.transport.FailureCode
import com.orchel.core.transport.Fetched
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Value-free result of one surface load. Only [Committed] carries private values, and only to its caller. */
sealed interface LoadOutcome {
    /** The screen as it is to be shown; [envelope]'s load id is the backend's when it was asked. */
    data class Committed(val envelope: CompositionEnvelope, val hydrated: HydrationOutcome.Hydrated) : LoadOutcome

    /** The caller's identity or load sequence moved on while a step was in flight; nothing is committed. */
    data object Superseded : LoadOutcome

    /** There was no definition to draw. */
    data class NotComposed(val code: String) : LoadOutcome

    /** The backend did not answer the load, or refused it; the layout may be on screen. */
    data class TransportFailed(val code: FailureCode) : LoadOutcome {
        val signInLost: Boolean get() = code == FailureCode.UNAUTHORIZED

        /** Asking again would be refused the same way. */
        val permanent: Boolean get() = code == FailureCode.HANDLE_INVALID || code == FailureCode.LOAD_REFUSED || code == FailureCode.NO_BACKEND
    }

    /** The definition failed the profile validator: nothing was drawn and no data was asked for. */
    data class Rejected(val finding: Finding) : LoadOutcome

    /** A required value was missing or a value failed hydration; nothing is committed. */
    data class Denied(val code: String) : LoadOutcome

    /** The approved code shown to the person, or null for a committed or superseded load. */
    val displayCode: String?
        get() = when (this) {
            is Committed -> null
            Superseded -> null
            is NotComposed -> code
            is TransportFailed -> code.name
            is Rejected -> finding.name
            is Denied -> code
        }
}

/**
 * How every screen is loaded (device-composes): compose, validate, show the layout, ask for its data
 * once, hydrate. Only a fully accepted definition is drawn or asks for anything, and the whole required
 * result is checked before anything is returned. A definition that binds nothing, is opened by no handle
 * and raises none of the app's actions asks for nothing at all. [isCurrent][loadSurface] is re-checked
 * after every await, so a cancelled or superseded load can complete late without changing what is shown.
 */
class SurfaceLoader(
    private val composer: SurfaceComposer,
    private val backend: AppBackend,
    private val diagnostics: DiagnosticsSink,
    /** The active bundle's scope schemas; nothing is declared without one. */
    private val scopes: () -> ScopeSet,
    /** The active flow, the bundle's, against which a navigate's handle is checked; none without a bundle. */
    private val flow: () -> FlowDocument? = { null },
    /** The active bundle's declared actions: what a definition may raise beyond the built-ins. */
    private val actions: () -> DeclaredActions = { DeclaredActions.NONE },
    /**
     * Whether this build draws a component as the active release requires it (native-components, D5):
     * a node carrying a fallback is drawn as its fallback where this says no ([ReleaseFit.resolve]),
     * before the definition is validated, so what is judged is what is drawn.
     */
    private val drawable: (String) -> Boolean = { it in BaseProfile.componentDigests },
    /** Told the surface whose definition the validator refused. */
    private val onRejected: (surface: String) -> Unit = {},
    /** The backend answered the load's current caller with data: it takes the person the load was asked for. */
    private val onAnswered: () -> Unit = {},
) {
    /**
     * Any route's [surface] (generic-shell), by the route's [handle] when it takes one. A definition for
     * any other surface is rejected as `SURFACE_RULES`. [lastSequence] is the sequence of the last
     * definition the caller applied for this [person] (0 before any): one that is not newer is rejected
     * as `SEQUENCE_STALE`. [onLayout] is given an accepted definition whose data is about to be asked
     * for, before it is; [ready] is waited for between the two.
     */
    suspend fun loadSurface(
        person: Person,
        surface: String,
        handle: NavigationHandle? = null,
        lastSequence: () -> Int = { 0 },
        isCurrent: () -> Boolean = { true },
        ready: suspend () -> Unit = {},
        onLayout: (CompositionEnvelope) -> Unit = {},
    ): LoadOutcome {
        diagnostics.emit(AppEvent.LOAD_STARTED)
        val composed = composer.compose(CompositionRequest(person, surface, handle))
        if (!isCurrent()) return superseded()
        val envelope = when (composed) {
            is Composition.Unavailable -> return LoadOutcome.NotComposed(composed.code)
            is Composition.Composed -> composed.envelope.let { it.copy(messages = ReleaseFit.resolveMessages(it.messages, drawable)) }
        }

        val validated = EnvelopeValidator.validate(envelope, SessionContext(person.ref, lastSequence()), scopes(), flow(), actions())
        val verdict = if (validated.accepted && envelope.surfaceId != surface) Verdict.of(Finding.SURFACE_RULES) else validated
        verdict.first?.let { finding ->
            diagnostics.emit(AppEvent.COMPOSITION_REJECTED, code = finding.name, loadId = envelope.loadId)
            onRejected(surface)
            return LoadOutcome.Rejected(finding)
        }
        val development = diagnostics as? DevelopmentCheckpoints
        development?.checkpoint(DevelopmentStage.VALIDATION_ACCEPTED, loadId = envelope.loadId)

        if (!asksBackend(envelope, handle)) {
            development?.checkpoint(DevelopmentStage.BINDINGS_SKIPPED, loadId = envelope.loadId)
            return LoadOutcome.Committed(envelope, HydrationOutcome.Hydrated())
        }
        onLayout(envelope)
        ready()
        if (!isCurrent()) return superseded()

        val request = SurfaceLoadRequest(envelope.bindings.map { it.field }.distinct(), handle)
        val answer = when (val fetched = backend.load(person, surface, request)) {
            is Fetched.Ok -> fetched.value
            is Fetched.Failed -> {
                if (!isCurrent()) return superseded()
                diagnostics.emit(AppEvent.BINDINGS_FAILED, code = fetched.code.name, loadId = envelope.loadId)
                return LoadOutcome.TransportFailed(fetched.code)
            }
        }
        if (!isCurrent()) return superseded()
        onAnswered()

        val loaded = envelope.copy(loadId = answer.loadId)
        development?.checkpoint(DevelopmentStage.BINDINGS_ANSWERED, loadId = loaded.loadId)
        return when (val outcome = Hydrator.hydrate(loaded, answer.values, scopes())) {
            is HydrationOutcome.Hydrated -> {
                development?.checkpoint(DevelopmentStage.HYDRATION_ACCEPTED, loadId = loaded.loadId)
                LoadOutcome.Committed(loaded, outcome)
            }
            is HydrationOutcome.Denied -> {
                diagnostics.emit(AppEvent.HYDRATION_DENIED, code = outcome.code, loadId = loaded.loadId)
                LoadOutcome.Denied(outcome.code)
            }
        }
    }

    /** Whether the backend has to know this load: for its values, for the record its handle opens, or for the actions that will name it. */
    private fun asksBackend(envelope: CompositionEnvelope, handle: NavigationHandle?): Boolean {
        if (envelope.bindings.isNotEmpty() || handle != null) return true
        val declared = actions()
        return CatalogRefs.components(envelope.messages).any { component ->
            CatalogRefs.actions(component).any { action ->
                val name = (((action as? JsonObject)?.get("event") as? JsonObject)?.get("name") as? JsonPrimitive)?.content
                name != null && declared[name] != null
            }
        }
    }

    private fun superseded(): LoadOutcome {
        diagnostics.emit(AppEvent.LOAD_SUPERSEDED)
        return LoadOutcome.Superseded
    }
}
