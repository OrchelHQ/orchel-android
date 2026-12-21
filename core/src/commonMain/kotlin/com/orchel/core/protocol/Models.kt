package com.orchel.core.protocol

import com.orchel.core.pack.ResolvedPack
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Hand-written mirrors of orchel-platform/packages/contracts/schemas. Contract tests check them
 * against the golden envelopes exported by the fixture service.
 */

@Serializable
data class CompositionEnvelope(
    val envelope: String,
    val loadId: String,
    val requestId: String? = null,
    /** The non-secret reference of the session this envelope belongs to; any other is `SESSION_MISMATCH`. */
    val session: String,
    /** Per-session composition counter; one not greater than the last applied is `SEQUENCE_STALE`. */
    val sequence: Int,
    val compatibility: CompatibilityDeclaration,
    val surfaceId: String,
    val bindings: List<BindingDescriptor>,
    /** Tier 1 fill slots: the only data-model paths a server `updateDataModel` may write. */
    val fills: List<FillDescriptor> = emptyList(),
    /** Standard A2UI v0.9 messages, kept raw: the validator inspects them, the renderer parses them. */
    val messages: List<JsonObject>,
) {
    companion object {
        const val FORMAT = "orchel.composition/1"
    }
}

@Serializable
data class CompatibilityDeclaration(
    val protocol: String,
    val catalogId: String,
    val theme: String,
    /** The scope-schema version the definition needs (state-scopes-and-flow); absent means 1. */
    val state: Int? = null,
)

@Serializable
enum class BindingType {
    @SerialName("text") TEXT,
    /** One record: an object of the surface's scope. */
    @SerialName("record") RECORD,
    /** A list of records: an array of objects of the surface's scope. Each item gets the position the SDK gives it. */
    @SerialName("recordList") RECORD_LIST,
}

@Serializable
data class BindingDescriptor(
    val ref: String,
    val field: String,
    val dataPath: String,
    val type: BindingType,
    val required: Boolean,
)

@Serializable
enum class FillType {
    @SerialName("text") TEXT,
}

/** A slot the server fills with model-written copy, already checked by the Conductor. Never a private value. */
@Serializable
data class FillDescriptor(val dataPath: String, val type: FillType, val maxLength: Int)

@Serializable
data class BindingResolveRequest(val loadId: String, val refs: List<String>)

@Serializable
data class BindingResolveResponse(val loadId: String, val results: List<BindingResult>)

@Serializable
data class BindingResult(
    val ref: String,
    val status: String,
    val value: JsonObject? = null,
    val code: String? = null,
) {
    val isResolved: Boolean get() = status == "resolved" && value != null
}

/** One bundle version of one profile (session-open.schema.json, bundle.schema.json). */
@Serializable
data class BundleRef(val profile: String, val version: Int) {
    override fun toString(): String = "$profile@$version"
}

/** What the installed build supports, sent once when a session opens (session-open.schema.json). */
@Serializable
data class ClientAdvertisement(
    val envelopes: List<String>,
    val protocols: List<String>,
    /**
     * The identity of the catalog compiled into the build, the base's or the app's own
     * (native-components): metadata for people, echoed by the session contract as `catalogId`, and
     * never a fit rule.
     */
    val catalog: String,
    /**
     * Every component compiled into the build, base and the app's own, to its contract digest
     * (native-components, D5): generated at build time ([com.orchel.core.profile.BaseComponentDigests]
     * and the app's `AppCatalog.componentDigests`), never computed here. A screen of a release is
     * drawable when every component it needs is advertised at the digest the release requires.
     */
    val components: Map<String, String>,
    val themes: List<String>,
    /** Action event names the host handles; a template needing any other is never served. */
    val actions: List<String>,
    /** The effect classes this build honours; an app's declared action runs only under one of them. */
    val effects: List<String>,
    val sdk: SdkInfo,
    /**
     * The release the device has active, left out when it holds none (bundle-parts-device). The surface
     * server composes from it, not from the version the contract names, until the device reports the new one.
     */
    val activeBundle: BundleRef? = null,
    /**
     * The device's locale, one BCP 47 tag (screen-selectors): the surface server matches a screen's
     * locale alternates against it, exactly or by language. Absent, no locale alternate matches.
     */
    val locale: String? = null,
    /**
     * The optional runtime features this build supports (canonical-layouts): `panes`, the list-detail
     * and supporting panes a compiled flow may mark. The Registry and the surface server name a bundle
     * requiring a feature only to a build that advertises it. Absent, the build advertises none.
     */
    val features: List<String>? = null,
    /**
     * The plugins this build installed (device-capabilities), sorted; never which permissions were
     * granted. A bundle requiring a plugin a build lacks is never named to it. Absent, the build has none.
     */
    val plugins: List<String>? = null,
)

@Serializable
data class SdkInfo(val platform: String, val version: String)

/**
 * The one format, protocol, catalog and theme every definition of a session uses, chosen by the
 * service from the advertisement. The device accepts a definition only if it declares exactly these.
 */
@Serializable
data class SessionContract(
    val envelope: String,
    val protocol: String,
    val catalogId: String,
    val theme: String,
    /** The Registry's current bundle, when it answered. Not negotiated: the device fetches it when its active one differs. */
    val bundle: BundleRef? = null,
    /**
     * The composition server's own environment (device-counts): the device checks in under it once a
     * day and names it on bundle fetches. Absent from an older server; a value outside
     * [ENVIRONMENTS] is kept but never sent, as if absent.
     */
    val environment: String? = null,
    /**
     * The routes that are off for this session (screen-availability), sorted: the server's answer to
     * every availability rule of the version it composes from. Sent, possibly empty, only to a build
     * that advertises `availability`; absent when the server could not judge, and the device then keeps
     * the answer it had ([com.orchel.core.flow.Availability]). A route named here whose signed flow
     * entry carries no rule is ignored.
     */
    val off: List<String>? = null,
) {
    /** [environment] when it is one the device sends; null otherwise. */
    val knownEnvironment: String? get() = environment?.takeIf { it in ENVIRONMENTS }

    companion object {
        /** session-open.schema.json's environments. */
        val ENVIRONMENTS: Set<String> = setOf("development", "staging", "production")
    }
}

/**
 * The device's report of a rejected definition by load id, or of a refused bundle by its reference,
 * with the finding code (FR-K-17). Nothing else.
 */
@Serializable
data class DeviceFindingReport(
    val loadId: String? = null,
    val code: String,
    val bundle: BundleRef? = null,
    /** With `SCREEN_UPDATE_REQUIRED` only (native-components): the template id this build cannot draw. */
    val screen: String? = null,
    /** With `SCREEN_UPDATE_REQUIRED` only: the components it lacks or holds at another digest, sorted. Names, never content. */
    val components: List<String>? = null,
)

// -- hot bundles (bundle.schema.json, template.schema.json) -----------------------------------------

/** A hot bundle: one profile's Tier 0 templates, unchanged from the reviewed artifacts. No code, no values. */
@Serializable
data class BundleDocument(
    val bundle: String,
    val profile: String,
    val version: Int,
    val requires: BundleRequires,
    val templates: Map<String, BundleTemplate>,
    /** The profile's flows by id (state-scopes-and-flow); a bundle without them still activates. */
    val flows: Map<String, BundleFlow>? = null,
    /** The profile's scope schemas, all at one version; kept raw, parsed by `ScopeSet`. */
    val states: BundleStates? = null,
    /** The app's declared actions, by document id (generic-actions); kept raw, parsed by `DeclaredActions`. */
    val actions: Map<String, BundleActions>? = null,
    /**
     * The style pack each platform draws with, keyed by platform (project-style). The device reads
     * only its own entry, through [packFor]; never with [pack] or `requires.theme` beside it.
     */
    val packs: BundlePacks? = null,
    /**
     * The one style pack a bundle from before project-style draws with, resolved for Android and
     * named by `requires.theme` (style-packs, decision 6). Still read, never beside [packs].
     */
    val pack: BundlePack? = null,
    /**
     * The icons the release uses (bundle-icons; FR-S-36): the project's set, its roles and every icon
     * the templates name, drawn as data, one member for both platforms. Required by the whole-bundle
     * rules (rule ICON); nothing compiled draws in its place.
     */
    val icons: com.orchel.core.icons.BundleIcons? = null,
) {
    /**
     * The pack a device of [platform] draws with: its own `packs` entry, or on Android an older
     * bundle's one [pack], which was resolved for Android and serves no other platform. Null when
     * the bundle has none for [platform]. Throws when the entry is not a pack (the bundle's rules).
     */
    fun packFor(platform: String): BundlePack? =
        if (platform == BundlePacks.ANDROID) packs?.entry(platform) ?: pack else packs?.entry(platform)

    companion object {
        const val FORMAT = "orchel.bundle/1"
    }
}

/**
 * A bundle's packs by platform (project-style). Each entry is kept opaque until a device of its
 * platform reads it ([entry]), so nothing in another platform's entry can refuse the bundle on this one.
 */
@Serializable
data class BundlePacks(val android: JsonElement? = null, val ios: JsonElement? = null) {
    /** [platform]'s entry, decoded strictly; null when there is none. Throws when it is not a pack. */
    fun entry(platform: String): BundlePack? {
        val element = when (platform) {
            ANDROID -> android
            IOS -> ios
            else -> null
        }
        return element?.takeUnless { it is JsonNull }?.let { strict.decodeFromJsonElement(BundlePack.serializer(), it) }
    }

    /** The platforms with an entry. */
    val platforms: Set<String> get() = buildSet {
        if (android != null && android !is JsonNull) add(ANDROID)
        if (ios != null && ios !is JsonNull) add(IOS)
    }

    companion object {
        const val ANDROID = "android"
        const val IOS = "ios"
        private val strict = kotlinx.serialization.json.Json { ignoreUnknownKeys = false; explicitNulls = false }
    }
}

@Serializable
data class BundleFlow(val sha256: String, val flow: FlowDocument)

@Serializable
data class BundleStates(val version: Int, val scopes: Map<String, BundleScope>)

@Serializable
data class BundleScope(val sha256: String, val scope: JsonObject)

@Serializable
data class BundleActions(val sha256: String, val actions: JsonObject)

@Serializable
data class BundlePack(val sha256: String, val pack: ResolvedPack)

// -- flows (flow.schema.json) ---------------------------------------------------------------------

/** A stack flow: its root route, the surface and templates each route composes, and the actions between them. */
@Serializable
data class FlowDocument(
    val flow: String,
    val id: String,
    val profile: String,
    val version: Int,
    val kind: String,
    val root: String,
    val maxDepth: Int,
    /** The id of the flow's own scope, mounted at `/_flow`. */
    val scope: String,
    val routes: Map<String, FlowRoute>,
    val actions: FlowActions,
    val description: String? = null,
    /** The route shown while nobody is signed in (account-events): a route with no handle whose templates need no load. */
    val signedOut: String? = null,
) {
    companion object {
        const val FORMAT = "orchel.flow/1"
    }
}

@Serializable
data class FlowRoute(
    val surface: String,
    val templates: List<String>,
    /** How the route is addressed: by a handle into the list of the named route's committed load. */
    val handle: FlowHandle? = null,
    /**
     * `"detail"` (canonical-layouts): at expanded width the route opens in a pane beside the route its
     * [handle] names instead of being pushed over it. The only value; absent, the route is pushed.
     */
    val pane: String? = null,
    /** The screen the detail pane shows while nothing is open beside this route (canonical-layouts); a screen with no route. */
    val emptyPane: FlowPaneScreen? = null,
    /** A route of the same flow composed into a pane at the end edge when this one opens at expanded width (canonical-layouts). */
    val supporting: String? = null,
    /**
     * The form of the availability rule of the route's screen (screen-availability): `"onWhen"`, a
     * screen not yet released, off until the server says otherwise, or `"offWhen"`, a live screen the
     * server may turn off. Only the form: the rule's condition never reaches a device. Only a route
     * that carries it can be off ([com.orchel.core.flow.Availability]); never the root or the
     * signed-out route. Absent keeps the document's bytes.
     */
    val availability: String? = null,
) {
    companion object {
        /** The one value of [pane]. */
        const val PANE_DETAIL = "detail"
    }
}

/** A screen a flow names without a route (canonical-layouts' `emptyPane`): the surface and its templates, the default first. */
@Serializable
data class FlowPaneScreen(val surface: String, val templates: List<String>)

@Serializable
data class FlowHandle(val route: String, val list: String)

@Serializable
data class FlowActions(val navigate: FlowNavigate, val back: FlowBack)

@Serializable
data class FlowNavigate(val event: String, val edges: List<FlowEdge>)

/**
 * One declared pair of routes. [mode] is `"push"` (absent, the default) or `"switch"` (tab-routes):
 * a switch edge leads to a top-level destination, so the stack is popped to the flow's root and the
 * target pushed unless it is the root. Absent keeps the document's bytes.
 */
@Serializable
data class FlowEdge(val from: String, val to: String, val mode: String? = null) {
    val switches: Boolean get() = mode == MODE_SWITCH

    companion object {
        const val MODE_PUSH = "push"
        const val MODE_SWITCH = "switch"
    }
}

@Serializable
data class FlowBack(val event: String)

/** What a device must have advertised for the bundle to be activated. */
@Serializable
data class BundleRequires(
    /**
     * Every component any template of the release names, to its contract digest (native-components,
     * D5), in place of one whole-catalog id: a build fits the release by the other requirements and
     * draws each screen whose needed components it advertises at these digests ([com.orchel.core.bundle.ReleaseFit]).
     */
    val components: Map<String, String>,
    val envelope: String,
    val protocol: String,
    /** The theme a bundle with no pack draws with, or an older bundle's one pack's id; absent beside `packs` (project-style). */
    val theme: String? = null,
    /** The built-in events its templates and flows raise; an app's own actions are declared in the bundle. */
    val actions: List<String>,
    /** The effect classes its templates and flows raise. */
    val effects: List<String>,
    /** The optional runtime features its flow uses (canonical-layouts: `panes`); absent when it uses none. */
    val features: List<String>? = null,
    /** The plugins its templates' device events and its declarations' owner checks need (device-capabilities); absent when none. */
    val plugins: List<String>? = null,
)

@Serializable
data class BundleTemplate(val sha256: String, val template: Template)

/** A Tier 0 template as an artifact: components, declarations without references, requirements. */
@Serializable
data class Template(
    val template: String,
    val id: String,
    val surface: String,
    val requires: TemplateRequires,
    val bindings: List<TemplateBinding>,
    val fills: List<FillDescriptor> = emptyList(),
    val components: List<JsonObject>,
) {
    companion object {
        const val FORMAT = "orchel.template/1"
    }
}

@Serializable
data class TemplateRequires(
    val catalog: String,
    val envelope: String,
    val actions: List<String>,
    /** The scope-schema version the template needs; absent means 1. */
    val state: Int = 1,
)

@Serializable
data class TemplateBinding(val field: String, val dataPath: String, val type: BindingType, val required: Boolean)

@Serializable
data class FixtureSessionRequest(val subject: String, val client: ClientAdvertisement)

@Serializable
data class FixtureSessionResponse(
    val session: String,
    val sessionRef: String,
    val subject: String,
    val expiresInSeconds: Int,
    val contract: SessionContract,
)

/**
 * What the device asks the composition server for: a [surface], with a [handle] when its route takes
 * one. Nothing private: the handle is a load id and a position.
 */
@Serializable
data class CompositionRequest(
    val scenario: String? = null,
    val surface: String? = null,
    val handle: NavigationHandle? = null,
)

/** A committed load and the item's position in that load's record list (state-scopes-and-flow, decision 3). */
@Serializable
data class NavigationHandle(val loadId: String, val position: Int)

// -- declared actions (action-invoke.schema.json; generic-actions) --------------------------------

/**
 * One declared action on a committed load, or on the item at [position] of it. Handles, never a record
 * field; [arguments] are what the person typed, by declared name, to the trust zone in this body only
 * (consequential-actions), and no [toString] of this says them.
 */
@Serializable
data class ActionInvokeRequest(
    val action: String,
    val loadId: String,
    val position: Int? = null,
    val idempotencyKey: String,
    val arguments: Map<String, JsonPrimitive>? = null,
) {
    override fun toString(): String = "ActionInvokeRequest(action=$action)"
}

/** Resolve a consequential action's exact transaction; it changes nothing. [arguments] as for an invocation. */
@Serializable
data class ActionPrepareRequest(
    val action: String,
    val loadId: String,
    val position: Int? = null,
    val arguments: Map<String, JsonPrimitive>? = null,
) {
    override fun toString(): String = "ActionPrepareRequest(action=$action)"
}

/** The transaction's single-use ticket, how long it lives, and the sheet's display values by declared key. Never in a log or a scope. */
@Serializable
data class ActionPrepareAnswer(val confirmation: String, val expiresInSeconds: Int, val values: Map<String, String>) {
    override fun toString(): String = "ActionPrepareAnswer(expiresInSeconds=$expiresInSeconds)"
}

/** The person approved what [confirmation] resolved. The same key answers the first answer, which is how an unknown outcome is checked. */
@Serializable
data class ActionConfirmRequest(val action: String, val loadId: String, val confirmation: String, val idempotencyKey: String)

/** Reverse [operation], if the trust zone still can. */
@Serializable
data class ActionUndoRequest(val operation: String, val idempotencyKey: String)

/** An invocation's or undo's answer: the operation's opaque id, which undo names, and session values by pointer. */
@Serializable
data class ActionAnswer(val operation: String, val revision: Long, val values: Map<String, JsonPrimitive>)

/** Every server-written session value, as the trust zone holds it now. */
@Serializable
data class SessionState(val revision: Long, val values: Map<String, JsonPrimitive>)
