package com.orchel.core.bundle

import com.orchel.core.action.DeclaredActions
import com.orchel.core.pack.PackValidator
import com.orchel.core.pack.ResolvedPack
import com.orchel.core.profile.EnvelopeValidator
import com.orchel.core.profile.BaseProfile
import com.orchel.core.protocol.BindingDescriptor
import com.orchel.core.protocol.BundleDocument
import com.orchel.core.protocol.BundlePacks
import com.orchel.core.protocol.BundleRef
import com.orchel.core.protocol.ClientAdvertisement
import com.orchel.core.protocol.CompatibilityDeclaration
import com.orchel.core.protocol.CompositionEnvelope
import com.orchel.core.protocol.FlowDocument
import com.orchel.core.protocol.FlowEdge
import com.orchel.core.protocol.FlowRoute
import com.orchel.core.protocol.Template
import com.orchel.core.flow.BackStack
import com.orchel.core.state.ScopeKind
import com.orchel.core.state.ScopeSet
import com.orchel.core.state.StatePaths
import com.orchel.core.transport.SignedBundle
import com.orchel.core.platform.Base64Standard
import com.orchel.core.platform.PLATFORM_NAME
import com.orchel.core.platform.verifyEcdsaP256Sha256
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/** Why a bundle was refused. Same names as the service's reference verifier; reported by bundle reference. */
enum class BundleFinding {
    /**
     * The signature does not verify over the bytes received under a trusted key: the key it names is
     * neither pinned nor reachable through verified endorsements, the keys document could not be read,
     * or the signature is wrong (registry-signing-keys).
     */
    BUNDLE_SIGNATURE,
    /**
     * The bundle requires a catalog, format, protocol, theme, action, feature or plugin this build did
     * not advertise, or carries packs but none for Android (project-style): it is for other devices.
     */
    BUNDLE_INCOMPATIBLE,
    /**
     * Not a well-formed bundle for the requested reference, a template that fails the profile's
     * rules, or templates, flows, scopes and declarations that disagree (a bound path no scope
     * declares, a route, template or scope a flow names that the bundle lacks, a declaration its
     * scopes do not hold), or an Android pack that names drawers this binary lacks or fails
     * validation, an older bundle's one pack that is not the one `requires.theme` names (style-packs,
     * decision 6), or mixed shapes: `packs` beside `pack` or `requires.theme`, empty `packs`, or a
     * bundle with no pack that names no theme (project-style). Another platform's entry is never judged.
     */
    BUNDLE_RULES,
}

/** The bundle the host app ships (generic-actions): verified like any other, and started from when nothing newer is stored. */
class BundleSeed(val bytes: ByteArray, val signature: ByteArray)

/** A bundle that verified, validated and fits this build; the only kind that can be activated or shown. */
class VerifiedBundle(
    val ref: BundleRef,
    val document: BundleDocument,
    val signed: SignedBundle,
    /** The bundle's scope schemas. */
    val scopes: ScopeSet,
    /** The bundle's declared actions. */
    val actions: DeclaredActions = DeclaredActions.NONE,
    /**
     * The style pack this device draws with: the bundle's entry for this platform
     * ([BundleDocument.packFor]), validated; null without one, and the host's fallback pack draws.
     */
    val pack: ResolvedPack? = document.packFor(PLATFORM_NAME)?.pack,
) {
    fun template(name: String): Template? = document.templates[name]?.template

    /** The bundle's one flow, or null: then every navigate goes nowhere (FLOW_TARGET_UNKNOWN). */
    val flow: FlowDocument? get() = document.flows?.values?.singleOrNull()?.flow

}

sealed interface BundleVerdict {
    data class Accepted(val bundle: VerifiedBundle) : BundleVerdict
    data class Refused(val finding: BundleFinding) : BundleVerdict
}

/**
 * Verifies a fetched bundle (hot-bundle-delivery, decision 2): the signature over the exact bytes
 * received first, before anything is parsed; then the shape; then that the bundle requires only
 * what the build advertised; then its declared actions against its scopes; then every template
 * against the profile's own rules, through the same validator every served definition passes. Digests are the server's concern: the signature
 * already covers every byte.
 */
object BundleVerifier {
    private val json = Json { ignoreUnknownKeys = false; explicitNulls = false }

    /**
     * [signed] verifies under the key its [SignedBundle.keyId] names, which [trust] must already trust
     * (registry-signing-keys; [BundleManager] follows endorsements before calling this), and passes
     * every check above. A key [trust] does not hold is `BUNDLE_SIGNATURE`.
     */
    fun verify(
        signed: SignedBundle,
        advertised: ClientAdvertisement,
        trust: BundleTrust = BundleTrust.development(),
    ): BundleVerdict {
        val publicKey = trust.publicKey(signed.keyId) ?: return BundleVerdict.Refused(BundleFinding.BUNDLE_SIGNATURE)
        if (!signatureValid(signed.bytes, signed.signature, publicKey)) return BundleVerdict.Refused(BundleFinding.BUNDLE_SIGNATURE)
        val document = try {
            json.decodeFromString<BundleDocument>(signed.bytes.decodeToString())
        } catch (_: SerializationException) {
            return BundleVerdict.Refused(BundleFinding.BUNDLE_RULES)
        } catch (_: IllegalArgumentException) {
            return BundleVerdict.Refused(BundleFinding.BUNDLE_RULES)
        }
        if (document.bundle != BundleDocument.FORMAT || document.profile != signed.ref.profile || document.version != signed.ref.version) {
            return BundleVerdict.Refused(BundleFinding.BUNDLE_RULES)
        }
        val requires = document.requires
        // project-style, decision 3: `packs` with no theme, or the older `pack` and its theme, never
        // mixed; a bundle with no pack names the theme it draws with.
        val packs = document.packs
        val shaped = if (packs != null) {
            document.pack == null && requires.theme == null && packs.platforms.isNotEmpty()
        } else {
            requires.theme != null
        }
        if (!shaped) return BundleVerdict.Refused(BundleFinding.BUNDLE_RULES)
        // A bundle's own pack is its theme; the build is judged by whether it can draw it, below. The
        // rule and its order are the Registry's (`rollout.fits`): with no pack at all the theme must be
        // advertised, otherwise the bundle must carry a pack for this platform ([platformFits]).
        val platform = advertised.sdk.platform
        val pack = try {
            document.packFor(platform)?.pack
        } catch (_: SerializationException) {
            return BundleVerdict.Refused(BundleFinding.BUNDLE_RULES)
        } catch (_: IllegalArgumentException) {
            return BundleVerdict.Refused(BundleFinding.BUNDLE_RULES)
        }
        val carriesPack = packs != null || document.pack != null
        val themeFits = when {
            !carriesPack -> requires.theme in advertised.themes
            pack != null -> true
            else -> !platformFits(platform)
        }
        val fits = requires.catalog in advertised.catalogs &&
            requires.envelope in advertised.envelopes &&
            requires.protocol in advertised.protocols &&
            themeFits &&
            advertised.actions.containsAll(requires.actions) &&
            advertised.effects.containsAll(requires.effects) &&
            advertised.features.orEmpty().containsAll(requires.features.orEmpty()) &&
            // device-capabilities: after the features, every plugin it needs that this build installed (`rollout.missing`'s `plugins.<name>`).
            advertised.plugins.orEmpty().containsAll(requires.plugins.orEmpty())
        if (!fits) return BundleVerdict.Refused(BundleFinding.BUNDLE_INCOMPATIBLE)
        if (document.pack != null && document.pack.pack.id != requires.theme) return BundleVerdict.Refused(BundleFinding.BUNDLE_RULES)
        if (pack != null && PackValidator.validate(pack) != null) {
            return BundleVerdict.Refused(BundleFinding.BUNDLE_RULES)
        }
        val states = document.states ?: return BundleVerdict.Refused(BundleFinding.BUNDLE_RULES)
        val scopes = ScopeSet.of(states.version, states.scopes.map { (id, entry) -> entry.scope.takeIf { it.string("id") == id } ?: return BundleVerdict.Refused(BundleFinding.BUNDLE_RULES) })
            ?: return BundleVerdict.Refused(BundleFinding.BUNDLE_RULES)
        val builtIns = BaseProfile.effects.keys
        val actions = DeclaredActions.parse(document.actions.orEmpty().values.map { it.actions })
            ?: return BundleVerdict.Refused(BundleFinding.BUNDLE_RULES)
        if (actions.problem(scopes, builtIns, document.flows.orEmpty().values.map { it.flow }) != null) return BundleVerdict.Refused(BundleFinding.BUNDLE_RULES)
        val flow = document.flows?.values?.singleOrNull()?.flow
        for ((name, entry) in document.templates) {
            val template = entry.template
            val consistent = template.template == Template.FORMAT && template.id == name &&
                template.requires.catalog == requires.catalog && template.requires.envelope == requires.envelope &&
                template.requires.actions.all { it in builtIns || it in actions.all }
            if (!consistent || !templateAccepted(template, document, scopes, flow, actions)) {
                return BundleVerdict.Refused(BundleFinding.BUNDLE_RULES)
            }
        }
        val flows = document.flows.orEmpty()
        if (flows.size > 1 || flows.any { (id, entry) -> !flowConsistent(id, entry.flow, document, scopes) }) {
            return BundleVerdict.Refused(BundleFinding.BUNDLE_RULES)
        }
        return BundleVerdict.Accepted(VerifiedBundle(signed.ref, document, signed, scopes, actions, pack))
    }

    /**
     * Whether a bundle that carries packs but none for [platform] is incompatible there, as the
     * Registry's `rollout.fits` and bundle.schema.json say: true on Android, where it always was. On
     * iOS such a bundle is activated without a pack, and the host's fallback pack draws: no bundle
     * yet carries an iOS entry (the fixture project's style is common on material3, which serves
     * Android only; D6), the Registry never names one to an iOS build, and refusing it there would
     * leave a seeded iOS app with no templates at all. Once bundles carry `packs.ios`, iOS takes the
     * contract's rule too.
     */
    private fun platformFits(platform: String): Boolean = platform == BundlePacks.ANDROID

    /**
     * The host's [seed], under the reference it names, once its signature holds under one of the keys
     * [trust] holds (a seed names no key; registry-signing-keys); it then passes [verify] like any
     * bundle. A seed no trusted key signed is `BUNDLE_SIGNATURE`, and the app starts without it.
     */
    fun verifySeed(seed: BundleSeed, advertised: ClientAdvertisement, trust: BundleTrust = BundleTrust.development()): BundleVerdict {
        val keyId = trust.keys().entries.firstOrNull { (_, key) -> signatureValid(seed.bytes, seed.signature, key) }?.key
            ?: return BundleVerdict.Refused(BundleFinding.BUNDLE_SIGNATURE)
        val document = runCatching { Json.parseToJsonElement(seed.bytes.decodeToString()) as? JsonObject }.getOrNull()
        val profile = document?.string("profile")
        val version = (document?.get("version") as? JsonPrimitive)?.intOrNull
        if (profile == null || version == null) return BundleVerdict.Refused(BundleFinding.BUNDLE_RULES)
        return verify(SignedBundle(BundleRef(profile, version), seed.bytes, seed.signature, keyId), advertised, trust)
    }

    /** ECDSA P-256 with SHA-256 over [bytes], DER signature, against a base64 SubjectPublicKeyInfo. */
    fun signatureValid(bytes: ByteArray, signature: ByteArray, publicKey: String): Boolean = try {
        verifyEcdsaP256Sha256(Base64Standard.decode(publicKey), bytes, signature)
    } catch (_: IllegalArgumentException) {
        false
    }

    /**
     * A flow names only what the bundle carries: its root and every edge are routes, every route's
     * templates are in the bundle and compose that route's surface, which a scope declares, its
     * own scope is a flow scope for it, its events are ones the bundle requires, and a handle names an
     * array of the scope of the route it comes from; an edge's mode is one the flow format has, a
     * switch edge leads to a route without a handle, and no pair of routes is listed twice.
     */
    private fun flowConsistent(id: String, flow: FlowDocument, document: BundleDocument, scopes: ScopeSet): Boolean {
        if (flow.flow != FlowDocument.FORMAT || flow.id != id || flow.root !in flow.routes) return false
        if (flow.maxDepth !in 1..BackStack.MAX_DEPTH) return false
        val own = scopes.scopes[flow.scope]
        if (own == null || own.kind != ScopeKind.FLOW || own.flow != flow.id) return false
        if (!document.requires.actions.containsAll(listOf(flow.actions.navigate.event, flow.actions.back.event))) return false
        for ((name, route) in flow.routes) {
            if (scopes.surface(route.surface) == null) return false
            if (route.templates.any { document.templates[it]?.template?.surface != route.surface }) return false
            if (!panesConsistent(name, route, flow, document, scopes)) return false
            val handle = route.handle ?: continue
            val from = flow.routes[handle.route]?.surface?.let(scopes::surface) ?: return false
            if ((StatePaths.nodeAt(from.schema, handle.list)?.get("type") as? JsonPrimitive)?.content != "array") return false
        }
        val edges = flow.actions.navigate.edges
        if (!edges.all { it.from in flow.routes && it.to in flow.routes }) return false
        // tab-routes: a mode is push or switch, a switch edge's target takes no handle (SWITCH_HANDLE)
        // and a pair of routes is listed once (EDGE_MODE).
        if (edges.any { it.mode != null && it.mode != FlowEdge.MODE_PUSH && it.mode != FlowEdge.MODE_SWITCH }) return false
        if (edges.any { it.switches && flow.routes.getValue(it.to).handle != null }) return false
        return edges.distinctBy { it.from to it.to }.size == edges.size
    }

    /**
     * A route's pane marks (canonical-layouts) name only what the flow and the bundle hold: a detail
     * pane takes a handle into another route's list, a supporting route is another route the flow
     * has an edge to, and an empty pane is a screen with a scope and its own templates, on no route.
     * The compiler refuses the rest by its own codes; here a mark that dangles makes the bundle unusable.
     */
    private fun panesConsistent(name: String, route: FlowRoute, flow: FlowDocument, document: BundleDocument, scopes: ScopeSet): Boolean {
        if (route.pane != null && (route.pane != FlowRoute.PANE_DETAIL || route.handle == null)) return false
        route.supporting?.let { supporting ->
            if (supporting !in flow.routes || supporting == name) return false
            if (flow.actions.navigate.edges.none { it.from == name && it.to == supporting }) return false
        }
        val empty = route.emptyPane ?: return true
        if (empty.templates.isEmpty() || scopes.surface(empty.surface) == null) return false
        if (flow.routes.values.any { it.surface == empty.surface }) return false
        return empty.templates.all { document.templates[it]?.template?.surface == empty.surface }
    }

    /**
     * The template, wrapped as the definition the server would send, passes the profile validator,
     * with its navigates checked against the bundle's own [flow].
     */
    private fun templateAccepted(template: Template, document: BundleDocument, scopes: ScopeSet, flow: FlowDocument?, actions: DeclaredActions): Boolean =
        EnvelopeValidator.validate(envelopeFor(template, document.requires.protocol), scopes = scopes, flow = flow, actions = actions).accepted

    /**
     * [template] wrapped as the definition the server would send: its two standard messages, its
     * bindings and fill slots under placeholder references, and one reviewed string per fill. The
     * bundle check validates it; the gallery tests render it (catalog-base-components).
     */
    fun envelopeFor(template: Template, protocol: String = BaseProfile.PROTOCOL, theme: String = BaseProfile.THEME): CompositionEnvelope =
        CompositionEnvelope(
            envelope = template.requires.envelope,
            loadId = "ld_" + "0".repeat(16),
            session = "sr_" + "0".repeat(20),
            sequence = 1,
            compatibility = CompatibilityDeclaration(protocol, template.requires.catalog, theme, template.requires.state),
            surfaceId = template.surface,
            bindings = template.bindings.map { BindingDescriptor("pb_" + "0".repeat(22), it.field, it.dataPath, it.type, it.required) },
            fills = template.fills,
            messages = messagesFor(template, protocol, template.requires.catalog) +
                template.fills.map { fill ->
                    buildJsonObject {
                        put("version", protocol)
                        put("updateDataModel", buildJsonObject { put("surfaceId", template.surface); put("path", fill.dataPath); put("value", "Reviewed") })
                    }
                },
        )

    /** The two standard A2UI messages a Tier 0 template renders as, with no value in them. */
    fun messagesFor(template: Template, protocol: String = BaseProfile.PROTOCOL, catalogId: String = BaseProfile.catalogId): List<JsonObject> = listOf(
        buildJsonObject {
            put("version", protocol)
            put("createSurface", buildJsonObject { put("surfaceId", template.surface); put("catalogId", catalogId) })
        },
        buildJsonObject {
            put("version", protocol)
            put("updateComponents", buildJsonObject { put("surfaceId", template.surface); put("components", kotlinx.serialization.json.JsonArray(template.components)) })
        },
    )

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
}
