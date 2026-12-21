package com.orchel.core.load

import com.orchel.core.action.DeclaredActions
import com.orchel.core.diagnostics.AppEvent
import com.orchel.core.diagnostics.DevelopmentCheckpoints
import com.orchel.core.diagnostics.DevelopmentStage
import com.orchel.core.diagnostics.DiagnosticsSink
import com.orchel.core.hydration.HydrationOutcome
import com.orchel.core.hydration.Hydrator
import com.orchel.core.profile.EnvelopeValidator
import com.orchel.core.profile.Finding
import com.orchel.core.profile.SessionContext
import com.orchel.core.profile.Verdict
import com.orchel.core.protocol.FlowDocument
import com.orchel.core.protocol.NavigationHandle
import com.orchel.core.state.ScopeSet
import com.orchel.core.protocol.BindingResolveRequest
import com.orchel.core.protocol.BindingResolveResponse
import com.orchel.core.protocol.CompositionEnvelope
import com.orchel.core.transport.BindingResolver
import com.orchel.core.transport.CompositionClient
import com.orchel.core.transport.FailureCode
import com.orchel.core.transport.Fetched
import com.orchel.core.transport.FindingReporter
import com.orchel.core.bundle.ReleaseFit
import com.orchel.core.profile.BaseProfile
import com.orchel.core.transport.Session

/** Value-free result of one surface load. Only [Committed] carries private values, and only to its caller. */
sealed interface LoadOutcome {
    data class Committed(val envelope: CompositionEnvelope, val hydrated: HydrationOutcome.Hydrated) : LoadOutcome

    /** The caller's identity or load sequence moved on while a step was in flight; nothing is committed. */
    data object Superseded : LoadOutcome

    data class TransportFailed(val code: FailureCode) : LoadOutcome {
        val sessionLost: Boolean get() = code == FailureCode.UNAUTHORIZED
    }

    /** The definition failed the profile validator; no binding request was made, and the finding was reported. */
    data class Rejected(val finding: Finding) : LoadOutcome

    /** The resolver denied a required binding or the result failed hydration; nothing is committed. */
    data class Denied(val code: String) : LoadOutcome

    /** The approved code shown to the person, or null for a committed or superseded load. */
    val displayCode: String?
        get() = when (this) {
            is Committed -> null
            Superseded -> null
            is TransportFailed -> code.name
            is Rejected -> finding.name
            is Denied -> code
        }
}

/**
 * The load pipeline of the first slice: fetch -> validate -> resolve -> hydrate (design D4, D5).
 * Only a fully accepted definition may trigger private retrieval, and the whole required result
 * is validated before anything is returned. [isCurrent] is re-checked after every await so a
 * cancelled or superseded load can complete late without changing what is shown.
 */
class SurfaceLoader(
    private val compositions: CompositionClient,
    private val resolver: BindingResolver,
    private val reporter: FindingReporter,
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
    private val drawable: (String) -> Boolean = { it in BaseProfile.components },
) {
    /**
     * Any route's [surface] (generic-shell), by the route's [handle] when it takes one: the pipeline
     * the shell runs for every route. A definition for any other surface is rejected as
     * `SURFACE_RULES`. [lastSequence] is the sequence of the last definition the caller applied in
     * this session (0 before any): a definition that is not newer is rejected as `SEQUENCE_STALE`.
     */
    suspend fun loadSurface(
        session: Session,
        surface: String,
        handle: NavigationHandle?,
        scenario: String?,
        requestId: String,
        lastSequence: Int = 0,
        isCurrent: () -> Boolean = { true },
    ): LoadOutcome = run(session, surface, lastSequence, isCurrent) { compositions.fetchSurface(session, surface, handle, scenario, requestId) }

    private suspend fun run(
        session: Session,
        surface: String,
        lastSequence: Int,
        isCurrent: () -> Boolean,
        fetch: suspend () -> Fetched<CompositionEnvelope>,
    ): LoadOutcome {
        diagnostics.emit(AppEvent.LOAD_STARTED)

        val envelope: CompositionEnvelope = when (val fetched = fetch()) {
            is Fetched.Ok -> fetched.value.let { it.copy(messages = ReleaseFit.resolveMessages(it.messages, drawable)) }
            is Fetched.Failed -> {
                if (!isCurrent()) return superseded()
                diagnostics.emit(AppEvent.COMPOSITION_FAILED, code = fetched.code.name)
                return LoadOutcome.TransportFailed(fetched.code)
            }
        }
        if (!isCurrent()) return superseded()

        val validated = EnvelopeValidator.validate(envelope, SessionContext(session.ref, lastSequence, session.contract), scopes(), flow(), actions())
        val verdict = if (validated.accepted && envelope.surfaceId != surface) Verdict.of(Finding.SURFACE_RULES) else validated
        if (!verdict.accepted) {
            val finding = verdict.first!!
            diagnostics.emit(AppEvent.COMPOSITION_REJECTED, code = finding.name, loadId = envelope.loadId)
            // FR-K-17: the service records the defect between its versions and this build's. The
            // report carries the code and the load id only, and nothing waits on its outcome.
            when (reporter.report(session, envelope.loadId, finding.name)) {
                is Fetched.Ok -> diagnostics.emit(AppEvent.FINDING_REPORTED, code = finding.name, loadId = envelope.loadId)
                is Fetched.Failed -> diagnostics.emit(AppEvent.FINDING_REPORT_FAILED, code = finding.name, loadId = envelope.loadId)
            }
            return LoadOutcome.Rejected(finding)
        }

        val development = diagnostics as? DevelopmentCheckpoints
        development?.checkpoint(DevelopmentStage.VALIDATION_ACCEPTED, loadId = envelope.loadId)

        // Only a fully accepted definition may trigger private retrieval.
        // A surface that binds nothing has nothing to retrieve: the contract's request names at least one reference.
        val response = if (envelope.bindings.isEmpty()) {
            BindingResolveResponse(envelope.loadId, emptyList())
        } else {
            val request = BindingResolveRequest(envelope.loadId, envelope.bindings.map { it.ref })
            when (val fetched = resolver.resolve(session, request)) {
                is Fetched.Ok -> fetched.value
                is Fetched.Failed -> {
                    if (!isCurrent()) return superseded()
                    diagnostics.emit(AppEvent.BINDINGS_FAILED, code = fetched.code.name, loadId = envelope.loadId)
                    return LoadOutcome.TransportFailed(fetched.code)
                }
            }
        }
        if (!isCurrent()) return superseded()

        development?.checkpoint(if (envelope.bindings.isEmpty()) DevelopmentStage.BINDINGS_SKIPPED else DevelopmentStage.BINDINGS_ANSWERED, loadId = envelope.loadId)
        return when (val outcome = Hydrator.hydrate(envelope, response, scopes())) {
            is HydrationOutcome.Hydrated -> {
                development?.checkpoint(DevelopmentStage.HYDRATION_ACCEPTED, loadId = envelope.loadId)
                LoadOutcome.Committed(envelope, outcome)
            }
            is HydrationOutcome.Denied -> {
                diagnostics.emit(AppEvent.HYDRATION_DENIED, code = outcome.code, loadId = envelope.loadId)
                LoadOutcome.Denied(outcome.code)
            }
        }
    }

    private fun superseded(): LoadOutcome {
        diagnostics.emit(AppEvent.LOAD_SUPERSEDED)
        return LoadOutcome.Superseded
    }
}
