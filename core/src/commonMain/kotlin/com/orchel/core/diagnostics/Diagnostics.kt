package com.orchel.core.diagnostics

import com.orchel.core.bundle.BundleRefusal

/**
 * Approved app diagnostic codes (design D9). A sink receives a code and, at most, a load id. No
 * exception text, body, reference, record or hydrated state ever goes through here.
 */
enum class AppEvent {
    SESSION_SIGNED_IN,
    SESSION_SIGNED_OUT,
    /** The host's local clock ended the session before the service rejected it. */
    SESSION_EXPIRED,
    SESSION_REQUIRED,
    LOAD_STARTED,
    LOAD_SUPERSEDED,
    COMPOSITION_FAILED,
    COMPOSITION_REJECTED,
    /** A rejected definition was reported to the service by load id and finding code (FR-K-17). */
    FINDING_REPORTED,
    /** The report could not be delivered; the rejection stands either way. */
    FINDING_REPORT_FAILED,
    BINDINGS_FAILED,
    HYDRATION_DENIED,
    /** The flow's root surface was committed. */
    ROOT_COMMITTED,
    /** A surface above the root was committed (state-scopes-and-flow). */
    SURFACE_COMMITTED,
    /** A surface was pushed on the flow's back stack. */
    SURFACE_PUSHED,
    /** The top surface was popped; its view model and scope were discarded. */
    SURFACE_POPPED,
    /** A navigate went nowhere (code FLOW_TARGET_UNKNOWN, FLOW_STACK_LIMIT or FLOW_ROUTE_OFF); nothing was requested. */
    NAVIGATION_REFUSED,
    RENDERER_FAILED,
    ACTION_UNREGISTERED,
    OUTBOUND_SUPPRESSED,
    /** The transport's egress guard refused a destination outside the configured origins. */
    EGRESS_BLOCKED,
    /** A fetched bundle verified, validated and became the active one (hot-bundle-delivery). */
    BUNDLE_ACTIVATED,
    /** An activated bundle changed the theme; the host was told once (style-packs, FR-K-18). */
    THEME_CHANGED,
    /**
     * A fetched bundle was refused (code BUNDLE_SIGNATURE, BUNDLE_INCOMPATIBLE, BUNDLE_RULES or
     * BUNDLE_LIMIT); the active one stays. A signature or rules refusal carries its rule and pointer, a
     * limit its limit's name and numbers ([DiagnosticsSink.emitRefusal]).
     */
    BUNDLE_REFUSED,
    /** The Registry's current bundle could not be fetched (a bundle over the bound is BUNDLE_REFUSED, code BUNDLE_LIMIT); the active one stays. */
    BUNDLE_UNAVAILABLE,
    /** The day's install check-in got no `2xx` (code: a transport failure code); the next session that day sends it again (device-counts). */
    CHECK_IN_FAILED,
    /** The installed Tier 0 template is shown because nothing from the service could be. */
    FALLBACK_SHOWN,
    /**
     * A screen of the active release names components this build lacks, or holds at another digest
     * (native-components, D5): it is shown as "Update the app to use this" and reported to the service
     * (code: the components lacking, comma-separated names, never content).
     */
    SCREEN_UPDATE_REQUIRED,
    /** The trust zone confirmed a declared action (generic-actions). No value, position or revision. */
    ACTION_APPLIED,
    /** A declared action was undone: confirmed by the trust zone, or cancelled before it was sent. */
    ACTION_UNDONE,
    /** A declared action was refused or failed twice (code: the refusal or failure code); it was rolled back. */
    ACTION_REFUSED,
    /** A consequential action's sheet opened (consequential-actions). No value, label or ticket. */
    ACTION_PREPARED,
    /** The person closed the sheet: nothing further was sent. */
    ACTION_CANCELLED,
    /** A confirm got no answer, twice: it may or may not have happened, so it is never reported as failed. */
    ACTION_OUTCOME_UNKNOWN,
    /** The device read the trust zone's session values after a refusal or failure. */
    ACTION_RECONCILED,
    /** An answer named a session value the session scope does not declare as server-written; it was dropped. */
    SESSION_VALUE_DROPPED,
    /** A session and back stack came back after process death (persistence-and-restoration). */
    STATE_RESTORED,
    /** Saved state, or part of it, was not restored (code: a RESTORE_* refusal). Nothing about a value. */
    RESTORE_DISCARDED,
    /**
     * A local action or an input changed nothing (code: a write refusal, or FUNCTION_ARGS for one
     * that cannot apply, such as a toggle of a non-boolean); nothing was requested
     * (expressions-and-local-actions).
     */
    LOCAL_ACTION_REFUSED,
    /** A declared action or a navigate was tapped while its surface reloads: its load may be superseded, so it was ignored and nothing was requested (refresh-after-action). */
    TAP_DURING_RELOAD,
    /** A pushed surface's reload failed (code: a load outcome's code). The surface stays as it was and tries again when next revealed. */
    SURFACE_RELOAD_FAILED,
    /** A built-in account request did not go through (code: an `AccountCode`; backend-sign-in). */
    ACCOUNT_REFUSED,
}

interface DiagnosticsSink {
    fun emit(event: AppEvent, code: String? = null, loadId: String? = null)

    /**
     * A refused bundle (catalog-reach): [code] its finding and [detail] the rule that broke with a
     * JSON pointer into the bundle document, which names the document's own keys and never a value
     * from its data, and for a limit its name and numbers. A sink that keeps only codes takes the default, which drops the detail.
     */
    fun emitRefusal(event: AppEvent, code: String, detail: BundleRefusal?) = emit(event, code)
}

object NoopDiagnostics : DiagnosticsSink {
    override fun emit(event: AppEvent, code: String?, loadId: String?) = Unit
}

/**
 * Codes that arrive from outside the app (the resolver, the A2UI processor) pass through here
 * before they reach diagnostics or the screen. Only exact members of a known set survive; anything
 * else becomes [UNRECOGNIZED]. A pattern filter would not do: an opaque token or a short record
 * value can look like a code.
 */
object ApprovedCodes {
    const val UNRECOGNIZED = "UNRECOGNIZED"

    /** `DenialCode` in `binding-resolve.schema.json`; `ApprovedCodesTest` checks it against the schema. */
    val denials: Set<String> = setOf("REF_UNKNOWN", "REF_OUT_OF_SCOPE", "REF_EXPIRED", "LOAD_SUPERSEDED", "FIELD_UNDECLARED")

    /**
     * Codes of AndroidX A2UI 1.0.0-alpha03's exceptions, the only source of its client error codes
     * (`A2uiValidationException`, `A2uiRuntimeException`; read from the library bytecode, 2026-10-27;
     * `A2uiException.kt` unchanged in alpha03's sources, 2026-12-16).
     * Recheck on every A2UI upgrade.
     */
    val renderer: Set<String> = setOf("VALIDATION_FAILED", "RUNTIME_ERROR")

    fun denial(code: String?): String = code?.takeIf { it in denials } ?: UNRECOGNIZED

    fun renderer(code: String?): String = code?.takeIf { it in renderer } ?: UNRECOGNIZED
}
