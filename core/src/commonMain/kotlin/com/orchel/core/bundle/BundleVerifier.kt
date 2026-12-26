package com.orchel.core.bundle

import com.orchel.core.action.DeclaredActions
import com.orchel.core.expr.Expressions
import com.orchel.core.pack.PackValidator
import com.orchel.core.pack.StyleNames
import com.orchel.core.pack.ResolvedPack
import com.orchel.core.profile.EnvelopeValidator
import com.orchel.core.profile.BaseProfile
import com.orchel.core.profile.DrawnSize
import com.orchel.core.profile.Finding
import com.orchel.core.profile.Verdict
import com.orchel.core.protocol.A2ui
import com.orchel.core.protocol.BindingDescriptor
import com.orchel.core.protocol.BundleDocument
import com.orchel.core.protocol.BundlePacks
import com.orchel.core.protocol.BundleRef
import com.orchel.core.protocol.BundleTemplate
import com.orchel.core.protocol.ClientAdvertisement
import com.orchel.core.protocol.CompatibilityDeclaration
import com.orchel.core.protocol.CompositionEnvelope
import com.orchel.core.protocol.FlowDocument
import com.orchel.core.protocol.FlowEdge
import com.orchel.core.protocol.FlowRoute
import com.orchel.core.protocol.Template
import com.orchel.core.flow.BackStack
import com.orchel.core.flow.ScreenRules
import com.orchel.core.icons.BundleIcons
import com.orchel.core.icons.IconValues
import com.orchel.core.icons.ReleaseIcons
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
     * The bundle requires a format, protocol, theme, action, feature or plugin this build did not
     * advertise, or carries packs but none for Android (project-style): it is for other devices.
     * Components are no fit rule (native-components, D5): a screen naming one this build lacks, or
     * holds at another digest, is shown as "Update the app to use this" ([VerifiedBundle.lacking]).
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
    /**
     * The release is over a bound (bundle-caps-removed): its detail is [BundleRule.LIMIT] naming the
     * [BundleLimit], the most it may be and, when known, what it has: an index or a part over one
     * download ([com.orchel.core.profile.BaseProfile.Budgets.BUNDLE_BYTES]) or past the bytes its
     * index states, or more than the device has room for (`storage`).
     */
    BUNDLE_LIMIT,
    /**
     * A version this device switched to never drew a first screen in two starts (bundle-parts-device):
     * the previous one is back, and this one is refused until the Registry names another.
     */
    BUNDLE_START,
}

/**
 * A bundle that verified, validated and fits this build; the only kind that can be activated or shown.
 * Either a whole document (a render job's, or a test's), or a release opened in parts (lazy-release):
 * then [document] is its head alone (what every screen shares: requirements, flow, scopes, actions,
 * packs and icons, with no templates) and each template is read from its screens part when first
 * asked for ([template]), never all at once.
 */
class VerifiedBundle private constructor(
    val ref: BundleRef,
    /** A whole document, or a release's head with no templates: read a template through [template]. */
    val document: BundleDocument,
    /** The bundle's scope schemas. */
    val scopes: ScopeSet,
    /** The bundle's declared actions. */
    val actions: DeclaredActions,
    /**
     * The style pack this device draws with: the bundle's entry for this platform
     * ([BundleDocument.packFor]), validated; null without one, and the host's fallback pack draws.
     */
    val pack: ResolvedPack?,
    /** A release's screens parts, opened on first use; null for a whole document. */
    internal val screens: ReleaseScreens?,
    /**
     * The components the build it was judged for advertised, name to digest (native-components, D5):
     * what [lacking] and [drawable] read. This binary's own by default.
     */
    val advertised: Map<String, String> = BaseProfile.componentDigests,
) {
    constructor(
        ref: BundleRef,
        document: BundleDocument,
        scopes: ScopeSet,
        actions: DeclaredActions = DeclaredActions.NONE,
        pack: ResolvedPack? = document.packFor(PLATFORM_NAME)?.pack,
        advertised: Map<String, String> = BaseProfile.componentDigests,
    ) : this(ref, document, scopes, actions, pack, null, advertised)

    /**
     * The icons this release draws (sdk-icons-from-data): its roles and every icon its templates
     * name, from its icons parts. Null only for a document the whole-bundle rules never judged.
     */
    val icons: ReleaseIcons? = document.icons?.let(::ReleaseIcons)

    /** Every template id the bundle carries: a release's from its index, without opening a part. */
    val templateIds: Set<String> get() = screens?.ids ?: document.templates.keys

    /**
     * The template [name] as this build draws it, its fallbacks resolved ([ReleaseFit.resolve]); null
     * when the bundle has none, when the build cannot draw it ([lacking]: the screen asks for an update
     * instead), or when its part or the template itself failed its check on opening (then the release is
     * refused from the next start; lazy-release).
     */
    fun template(name: String): Template? {
        val raw = rawTemplate(name) ?: return null
        if (lackingOf(raw).isNotEmpty()) return null
        return drawn(raw)
    }

    /**
     * What the screen [name] needs that this build lacks or holds at another digest than the release
     * requires, sorted (native-components, D5): components, and the app's own actions and functions, its
     * scope's computed values' included (native-reach); empty when it is drawable, or when the bundle has
     * no such template or it failed its check. A screen with any is shown as "Update the app to use this".
     */
    fun lacking(name: String): List<String> = rawTemplate(name)?.let(::lackingOf).orEmpty()

    /** Whether this build draws [component] as the release requires it: held, at the digest the release names. */
    fun drawable(component: String): Boolean = ReleaseFit.drawable(component, document.requires.components, advertised)

    /** The template as the bundle carries it, judged by the template rules, before its fallbacks are resolved. */
    internal fun rawTemplate(name: String): Template? = if (screens != null) screens.template(this, name) else document.templates[name]?.template

    internal fun lackingOf(template: Template): List<String> = ReleaseFit.lackingComponents(
        ReleaseFit.hardComponents(template.components) + scopes.surface(template.surface)?.computed?.values.orEmpty().flatMap(Expressions::ownCalls),
        document.requires.components, advertised,
    )

    /** [template] with each fallback resolved for this build. */
    internal fun drawn(template: Template): Template {
        val resolved = ReleaseFit.resolve(template.components, ::drawable)
        return if (resolved === template.components) template else template.copy(components = resolved)
    }

    /** The rules the release's layouts and screens are chosen by; none for a document that carries none. */
    val rules: Map<String, com.orchel.core.protocol.SurfaceRules> get() = document.rules.orEmpty()

    /** The bundle's one flow, or null: then every navigate goes nowhere (FLOW_TARGET_UNKNOWN). */
    val flow: FlowDocument? get() = document.flows?.values?.singleOrNull()?.flow

    /** This bundle, judged on its head, reading its templates from [screens]. */
    internal fun opening(screens: ReleaseScreens): VerifiedBundle =
        VerifiedBundle(ref, document.copy(templates = emptyMap()), scopes, actions, pack, screens, advertised)
}

/**
 * The whole-bundle rules in the three steps a release opened in parts takes them (lazy-release):
 * [head] at start, over what every screen shares; [template] for each template, when it is first
 * drawn or when the background check reaches it; and [flows] once every template has passed, over
 * the templates' surfaces alone. [BundleVerifier] holds the rules; a test may judge the head alone,
 * and then every template and the flow are accepted.
 */
fun interface ReleaseChecks {
    /** [head], a bundle document with no templates whose bytes are trusted: the bundle it makes, or the refusal. */
    fun head(ref: BundleRef, head: BundleDocument, advertised: ClientAdvertisement): BundleVerdict

    /** The template [name] of [bundle] (a head that passed): null when it passes, else the rule and path that broke. */
    fun template(bundle: VerifiedBundle, name: String, entry: BundleTemplate): BundleRefusal? = null

    /** [bundle]'s flows against every template's surface ([surfaces], by template id): null when they hold. */
    fun flows(bundle: VerifiedBundle, surfaces: Map<String, String>): BundleRefusal? = null
}

/**
 * Which check refused a bundle (catalog-reach; `bundle-refusal.schema.json`), in the order [BundleVerifier]
 * checks: stable codes, the same on both SDKs.
 */
enum class BundleRule {
    SIGNATURE, SCHEMA, FORMAT, PACKS_SHAPE, PACK_SCHEMA, PACK_THEME, PACK_RULES, STATES,
    CHART_DATA_DESCRIPTION, ACTIONS, TEMPLATE_REQUIRES, TEMPLATE, FLOW,
    /** Over a bound: a [BundleRefusal] of this rule names its [BundleLimit] (bundle-caps-removed). */
    LIMIT,
    /**
     * A part of a release (bundle-parts-device): its hash, length or schema is wrong, a kind is missing
     * or doubled, or a screen is in two parts; [BundleRefusal.part] names its position in the index.
     */
    PART,
    /**
     * bundle-icons: a template names an icon the release's icons parts do not carry (the path the
     * icon property's pointer, `/templates/<id>/template/…`), or a drawing holds more than 8,192 bytes
     * of path data (`/icons/icons/<name>` or `/icons/roles/<role>`).
     */
    ICON,
    /**
     * style-vocabulary: a template's `style` or `look` names a colour, type style or elevation
     * (`sys.color.…`, `sys.type.…`, `sys.elevation.…`) that the pack this device takes from the bundle
     * lacks ([com.orchel.core.pack.StyleNames]); the path is the name's pointer
     * (`/templates/<id>/template/components/<n>/style/…`). Refused as a unit, so nothing is ever drawn
     * in a fallback colour.
     */
    STYLE_NAME,
}

/** Which bound a [BundleRule.LIMIT] refusal broke, by its name in `bundle-refusal.schema.json`. */
enum class BundleLimit(val wire: String) {
    /** One part: past the bytes its index states, or over one download. */
    PART_BYTES("partBytes"),
    INDEX_BYTES("indexBytes"),
    SCREEN_BYTES("screenBytes"),
    DEPTH("depth"),
    STORAGE("storage"),
}

/**
 * Why a bundle was refused (catalog-reach): the [rule] that broke and an RFC 6901 [path] into the
 * bundle document to what broke it, the empty string for the whole document. A pointer's segments
 * are the document's own keys (a template's or a scope's id, a property's name), never a value from
 * the bundle's data. A [BundleRule.LIMIT] refusal also names the [limit], the [most] it allows and,
 * when known, what the bundle [has]: numbers only, nothing of the bundle's content. A refusal of one
 * part of a release (rule [BundleRule.PART], a part's limit, or a part that did not arrive) names its
 * [part]: its 0-based position in the index's parts (across child indexes, in order).
 */
data class BundleRefusal(
    val rule: BundleRule,
    val path: String,
    val limit: BundleLimit? = null,
    val most: Long? = null,
    val has: Long? = null,
    val part: Int? = null,
) {
    companion object {
        /** The pointer of [segments], each escaped as RFC 6901 says (`~` as `~0`, `/` as `~1`). */
        fun pointer(vararg segments: String): String = segments.joinToString("") { "/" + it.replace("~", "~0").replace("/", "~1") }
    }
}

sealed interface BundleVerdict {
    data class Accepted(val bundle: VerifiedBundle) : BundleVerdict

    /**
     * A refused bundle: its [finding], and for [BundleFinding.BUNDLE_SIGNATURE] and
     * [BundleFinding.BUNDLE_RULES] the [detail] saying which rule broke where (catalog-reach), which
     * reaches the diagnostics and the render worker's answer. The detail explains the verdict and is
     * not part of it: two refusals of one finding are equal.
     */
    data class Refused(val finding: BundleFinding) : BundleVerdict {
        var detail: BundleRefusal? = null
            private set

        constructor(finding: BundleFinding, detail: BundleRefusal?) : this(finding) {
            this.detail = detail
        }
    }
}

/**
 * The whole-bundle rules (hot-bundle-delivery, decision 2): that the bundle requires only what the
 * build advertised; then its declared actions against its scopes; then every template against the
 * profile's own rules, through the same validator every served definition passes. A device takes them
 * in the three steps of [ReleaseChecks] over a release's parts (lazy-release), once each part's hash
 * and the index's signature hold; the native preview runs [verify] over a render job's whole signed
 * document, which [check] judges in the same three steps. Digests inside are the server's concern: the
 * signature already covers every byte.
 */
object BundleVerifier : ReleaseChecks {
    private val json = Json { ignoreUnknownKeys = false; explicitNulls = false }

    private fun refused(finding: BundleFinding, rule: BundleRule, vararg path: String) =
        BundleVerdict.Refused(finding, BundleRefusal(rule, BundleRefusal.pointer(*path)))

    private fun rules(rule: BundleRule, vararg path: String) = refused(BundleFinding.BUNDLE_RULES, rule, *path)

    private fun at(rule: BundleRule, vararg path: String) = BundleRefusal(rule, BundleRefusal.pointer(*path))

    /**
     * A whole signed bundle document (a render job's): [signed] verifies under the key its
     * [SignedBundle.keyId] names, which [trust] must already trust (registry-signing-keys), is a
     * bundle document of the requested reference, and passes [check]. A key [trust] does not hold is
     * `BUNDLE_SIGNATURE`.
     */
    fun verify(
        signed: SignedBundle,
        advertised: ClientAdvertisement,
        trust: BundleTrust,
    ): BundleVerdict {
        val publicKey = trust.publicKey(signed.keyId) ?: return refused(BundleFinding.BUNDLE_SIGNATURE, BundleRule.SIGNATURE)
        if (!signatureValid(signed.bytes, signed.signature, publicKey)) return refused(BundleFinding.BUNDLE_SIGNATURE, BundleRule.SIGNATURE)
        BundleParts.nestingProblem(signed.bytes)?.let { return BundleVerdict.Refused(it.finding, it.detail) }
        val document = try {
            json.decodeFromString<BundleDocument>(signed.bytes.decodeToString())
        } catch (_: SerializationException) {
            return rules(BundleRule.SCHEMA)
        } catch (_: IllegalArgumentException) {
            return rules(BundleRule.SCHEMA)
        }
        if (document.bundle != BundleDocument.FORMAT) return rules(BundleRule.FORMAT, "bundle")
        if (document.profile != signed.ref.profile) return rules(BundleRule.FORMAT, "profile")
        if (document.version != signed.ref.version) return rules(BundleRule.FORMAT, "version")
        return check(signed.ref, document, advertised)
    }

    /**
     * [document] (the bundle of [ref], whose bytes are already trusted) passes every whole-bundle
     * rule for a build that [advertised] what it supports: its head, then each template in order, then
     * its flows, as a device takes them over a release's parts.
     */
    fun check(ref: BundleRef, document: BundleDocument, advertised: ClientAdvertisement): BundleVerdict {
        val head = when (val verdict = head(ref, document.copy(templates = emptyMap()), advertised)) {
            is BundleVerdict.Refused -> return verdict
            is BundleVerdict.Accepted -> verdict.bundle
        }
        for ((name, entry) in document.templates) {
            template(head, name, entry)?.let { return BundleVerdict.Refused(BundleFinding.BUNDLE_RULES, it) }
        }
        flows(head, document.templates.mapValues { it.value.template.surface })?.let { return BundleVerdict.Refused(BundleFinding.BUNDLE_RULES, it) }
        return BundleVerdict.Accepted(VerifiedBundle(ref, document, head.scopes, head.actions, head.pack, advertised.components))
    }

    /**
     * The rules that need no template: the packs' shape, that the build fits what the bundle requires,
     * its pack, its scopes, its declared actions, and its icons' drawings within their bound.
     */
    override fun head(ref: BundleRef, head: BundleDocument, advertised: ClientAdvertisement): BundleVerdict = try {
        judgedHead(ref, head, advertised)
    } catch (_: Exception) {
        // A rule that cannot judge a document refuses it: a release never ends the app.
        rules(BundleRule.SCHEMA)
    }

    private fun judgedHead(ref: BundleRef, head: BundleDocument, advertised: ClientAdvertisement): BundleVerdict {
        val document = head
        val requires = document.requires
        // project-style, decision 3: `packs` with no theme, or the older `pack` and its theme, never
        // mixed; a bundle with no pack names the theme it draws with.
        val packs = document.packs
        val shaped = if (packs != null) {
            document.pack == null && requires.theme == null && packs.platforms.isNotEmpty()
        } else {
            requires.theme != null
        }
        if (!shaped) return if (packs != null) rules(BundleRule.PACKS_SHAPE, "packs") else rules(BundleRule.PACKS_SHAPE)
        // A bundle's own pack is its theme; the build is judged by whether it can draw it, below. The
        // rule and its order are the Registry's (`rollout.fits`): with no pack at all the theme must be
        // advertised, otherwise the bundle must carry a pack for this platform ([platformFits]).
        val platform = advertised.sdk.platform
        // Where this platform's pack sits: its `packs` entry, or an older bundle's one `pack`.
        val packPath = if (packs != null) arrayOf("packs", platform, "pack") else arrayOf("pack", "pack")
        val pack = try {
            document.packFor(platform)?.pack
        } catch (_: SerializationException) {
            return rules(BundleRule.PACK_SCHEMA, *packPath)
        } catch (_: IllegalArgumentException) {
            return rules(BundleRule.PACK_SCHEMA, *packPath)
        }
        val carriesPack = packs != null || document.pack != null
        val themeFits = when {
            !carriesPack -> requires.theme in advertised.themes
            pack != null -> true
            else -> !platformFits(platform)
        }
        // The release-level rule, the Registry's (`rollout.missing`, held to it by ReleaseFitConformanceTest):
        // never the catalog id, never the components (native-components, D5). The one device exception is
        // iOS's leniency for a release with packs but none for iOS ([platformFits]).
        val lacking = ReleaseFit.missing(ReleaseFit.Requirements.of(requires), packs?.platforms?.toList() ?: if (document.pack != null) listOf(BundlePacks.ANDROID) else emptyList(), advertised)
            .filterNot { carriesPack && themeFits && it == "packs.$platform" }
        if (lacking.isNotEmpty()) return BundleVerdict.Refused(BundleFinding.BUNDLE_INCOMPATIBLE)
        if (document.pack != null && document.pack.pack.id != requires.theme) return rules(BundleRule.PACK_THEME, "pack", "pack", "id")
        if (pack != null && PackValidator.validate(pack) != null) return rules(BundleRule.PACK_RULES, *packPath)
        val states = document.states ?: return rules(BundleRule.STATES, "states")
        // native-reach: a function the release names and this build has not (or at another digest) refuses no release.
        val absent = requires.components.filter { (name, digest) -> advertised.components[name] != digest }.keys
        val scopes = ScopeSet.of(states.version, states.scopes.map { (id, entry) -> entry.scope.takeIf { it.string("id") == id } ?: return rules(BundleRule.STATES, "states", "scopes", id) }, absent)
            ?: return rules(BundleRule.STATES, "states", "scopes")
        val builtIns = BaseProfile.effects.keys
        val actions = DeclaredActions.parse(document.actions.orEmpty().values.map { it.actions })
            ?: return rules(BundleRule.ACTIONS, "actions")
        if (actions.problem(scopes, builtIns, document.flows.orEmpty().values.map { it.flow }) != null) return rules(BundleRule.ACTIONS, "actions")
        // bundle-icons, rule ICON: each drawing within its bound; that the release carries every icon its templates name is each template's.
        val icons = document.icons ?: return rules(BundleRule.SCHEMA, "icons")
        drawingProblem(icons)?.let { return rules(BundleRule.ICON, *it.toTypedArray()) }
        return BundleVerdict.Accepted(VerifiedBundle(ref, document, scopes, actions, pack, advertised = advertised.components))
    }

    /**
     * One template's rules: a chart's data array described, its requirements consistent with the
     * bundle's, the template accepted by the profile's validator with the bundle's flow, every icon it
     * names carried by the release, and (style-vocabulary) every name its styles and looks hold one of
     * the bundle's pack for this platform. Judged as this build draws it, its fallbacks resolved
     * (native-components, D5); a template this build cannot draw ([VerifiedBundle.lackingOf]) is not
     * judged by its rules, which do not know its components: it is never drawn here, and its screen asks
     * for an update.
     */
    override fun template(bundle: VerifiedBundle, name: String, entry: BundleTemplate): BundleRefusal? = try {
        judgedTemplate(bundle, name, entry)
    } catch (_: Exception) {
        at(BundleRule.TEMPLATE, "templates", name, "template")
    }

    private fun judgedTemplate(bundle: VerifiedBundle, name: String, entry: BundleTemplate): BundleRefusal? {
        val document = bundle.document
        val requires = document.requires
        if (entry.template.template == Template.FORMAT && entry.template.id == name && bundle.lackingOf(entry.template).isNotEmpty()) return null
        val template = bundle.drawn(entry.template)
        chartDataUndescribed(template, document, bundle.scopes)?.let { return at(BundleRule.CHART_DATA_DESCRIPTION, *it.toTypedArray()) }
        val builtIns = BaseProfile.effects.keys
        val consistent = template.template == Template.FORMAT && template.id == name &&
            template.requires.envelope == requires.envelope &&
            template.requires.actions.all { it in builtIns || it in bundle.actions.all }
        if (!consistent) return at(BundleRule.TEMPLATE_REQUIRES, "templates", name, "template")
        val verdict = templateVerdict(template, document, bundle.scopes, bundle.flow, bundle.actions)
        if (Finding.BUDGET_BYTES in verdict.findings) {
            // What a screen draws when its components are named again and again, past one download.
            return BundleRefusal(BundleRule.LIMIT, BundleRefusal.pointer("templates", name), BundleLimit.SCREEN_BYTES, DrawnSize.MOST, DrawnSize.of(template.components))
        }
        if (!verdict.accepted) return at(BundleRule.TEMPLATE, "templates", name, "template")
        val icons = document.icons ?: return at(BundleRule.SCHEMA, "icons")
        for ((icon, path) in IconValues.of(template.components)) {
            if (icon !in icons.icons) return at(BundleRule.ICON, *(listOf("templates", name, "template") + path).toTypedArray())
        }
        // style-vocabulary: every name a style or look holds is one of this platform's pack. A bundle with
        // no pack for this platform draws with the host's own; its names are the renderer's to resolve.
        bundle.pack?.let { pack -> StyleNames.unknown(template.components, pack) }?.let {
            return at(BundleRule.STYLE_NAME, *(listOf("templates", name, "template") + it).toTypedArray())
        }
        return null
    }

    /**
     * The flow names only what the bundle carries ([flowConsistent]), with each template known by its
     * surface alone, and the release's rules agree with it ([ScreenRules.problem]; release-channel).
     */
    override fun flows(bundle: VerifiedBundle, surfaces: Map<String, String>): BundleRefusal? {
        val flows = bundle.document.flows.orEmpty()
        if (flows.size > 1) return at(BundleRule.FLOW, "flows")
        flows.entries.firstOrNull { (id, entry) -> !flowConsistent(id, entry.flow, bundle.document, bundle.scopes, surfaces) }?.let { return at(BundleRule.FLOW, "flows", it.key) }
        return bundle.document.rules?.let { ScreenRules.problem(it, bundle.flow) }?.let { at(BundleRule.FLOW, "rules", it) }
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

    /** ECDSA P-256 with SHA-256 over [bytes], DER signature, against a base64 SubjectPublicKeyInfo of a P-256 key ([BundleTrust.isP256]). */
    fun signatureValid(bytes: ByteArray, signature: ByteArray, publicKey: String): Boolean = try {
        BundleTrust.isP256(publicKey) && verifyEcdsaP256Sha256(Base64Standard.decode(publicKey), bytes, signature)
    } catch (_: IllegalArgumentException) {
        false
    }

    /**
     * The pointer segments to the first scope array a `Chart` of [template] binds as its `data` that
     * declares no `description` (catalog-reach, `CHART_DATA_DESCRIPTION`): a chart's points are read
     * aloud as a list, and the array's description says what they are. Only the template's own surface
     * scope is looked in; a path under a mount or one no scope declares is the template check's to
     * refuse. Null when every chart's data array is described.
     */
    private fun chartDataUndescribed(template: Template, document: BundleDocument, scopes: ScopeSet): List<String>? {
        if (template.components.none { it.string("component") == CHART }) return null
        val scope = scopes.surface(template.surface) ?: return null
        val scopeKey = document.states?.scopes?.entries?.firstOrNull { it.value.scope.string("id") == scope.id }?.key ?: return null
        for (component in template.components) {
            if (component.string("component") != CHART) continue
            val path = A2ui.path(component["data"])?.takeIf { it.startsWith("/") } ?: continue
            if (ScopeSet.MOUNTS.keys.any { path == it || path.startsWith("$it/") }) continue
            val node = StatePaths.nodeAt(scope.schema, path)?.takeIf { it.string("type") == "array" } ?: continue
            if (node.string("description").isNullOrBlank()) return listOf("states", "scopes", scopeKey, "scope", "schema") + schemaSegments(scope.schema, path)
        }
        return null
    }

    private const val CHART = "Chart"

    /**
     * Rule ICON for the drawings (the platform's `bundle_icons.icons_problem`): the pointer segments to
     * a drawing past [ReleaseIcons.PATH_BYTES] of path data, or one no renderer could draw
     * ([ReleaseIcons.drawable]), roles first, then icons; null when each holds. That a template names only icons [icons] carries is [template]'s.
     */
    private fun drawingProblem(icons: BundleIcons): List<String>? {
        if (!ReleaseIcons.boxed(icons.box)) return listOf("icons", "box")
        for ((kind, drawings) in listOf("roles" to icons.roles, "icons" to icons.icons)) {
            drawings.entries.firstOrNull { ReleaseIcons.pathBytes(it.value) > ReleaseIcons.PATH_BYTES || !ReleaseIcons.drawable(it.value) }?.let { return listOf("icons", kind, it.key) }
        }
        return null
    }

    /** The segments from a scope's schema root to the node at the declared [path]: `properties/<name>` per object, `items` per array. */
    private fun schemaSegments(root: JsonObject, path: String): List<String> {
        var node: JsonObject? = root
        return path.removePrefix("/").split('/').flatMap { part ->
            val step = if (node?.string("type") == "array") listOf("items") else listOf("properties", part)
            node = StatePaths.nodeAt(node, "/$part")
            step
        }
    }

    /**
     * A flow names only what the bundle carries: its root and every edge are routes, every route's
     * templates are in the bundle and compose that route's surface, which a scope declares, its
     * own scope is a flow scope for it, its events are ones the bundle requires, and a handle names an
     * array of the scope of the route it comes from; an edge's mode is one the flow format has, a
     * switch edge leads to a route without a handle, and no pair of routes is listed twice; a route's
     * `availability` (screen-availability) is one of the two forms, and neither the root nor the
     * signed-out route carries one. A template is known by its surface alone ([surfaces], by id).
     */
    private fun flowConsistent(id: String, flow: FlowDocument, document: BundleDocument, scopes: ScopeSet, surfaces: Map<String, String>): Boolean {
        if (flow.flow != FlowDocument.FORMAT || flow.id != id || flow.root !in flow.routes) return false
        if (flow.maxDepth !in 1..BackStack.MAX_DEPTH) return false
        val own = scopes.scopes[flow.scope]
        if (own == null || own.kind != ScopeKind.FLOW || own.flow != flow.id) return false
        if (!document.requires.actions.containsAll(listOf(flow.actions.navigate.event, flow.actions.back.event))) return false
        for ((name, route) in flow.routes) {
            if (scopes.surface(route.surface) == null) return false
            if (route.templates.any { surfaces[it] != route.surface }) return false
            if (!panesConsistent(name, route, flow, scopes, surfaces)) return false
            val handle = route.handle ?: continue
            val from = flow.routes[handle.route]?.surface?.let(scopes::surface) ?: return false
            if ((StatePaths.nodeAt(from.schema, handle.list)?.get("type") as? JsonPrimitive)?.content != "array") return false
        }
        // screen-availability: a form the flow format has, and never on the root or the signed-out
        // route, which are never off (the compiler's AVAILABILITY_ROUTE).
        if (flow.routes.values.any { it.availability != null && it.availability !in ScreenRules.FORMS }) return false
        if (flow.routes.getValue(flow.root).availability != null) return false
        if (flow.signedOut?.let { flow.routes[it]?.availability } != null) return false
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
    private fun panesConsistent(name: String, route: FlowRoute, flow: FlowDocument, scopes: ScopeSet, surfaces: Map<String, String>): Boolean {
        if (route.pane != null && (route.pane != FlowRoute.PANE_DETAIL || route.handle == null)) return false
        route.supporting?.let { supporting ->
            if (supporting !in flow.routes || supporting == name) return false
            if (flow.actions.navigate.edges.none { it.from == name && it.to == supporting }) return false
        }
        val empty = route.emptyPane ?: return true
        if (empty.templates.isEmpty() || scopes.surface(empty.surface) == null) return false
        if (flow.routes.values.any { it.surface == empty.surface }) return false
        return empty.templates.all { surfaces[it] == empty.surface }
    }

    /**
     * The template, wrapped as the definition the server would send, passes the profile validator,
     * with its navigates checked against the bundle's own [flow].
     */
    private fun templateVerdict(template: Template, document: BundleDocument, scopes: ScopeSet, flow: FlowDocument?, actions: DeclaredActions): Verdict =
        EnvelopeValidator.validate(envelopeFor(template, document.requires.protocol), scopes = scopes, flow = flow, actions = actions)

    /**
     * [template] as [envelopeOf] composes it, under placeholder references and with one reviewed string
     * per fill slot. The bundle check validates it; the gallery tests render it (catalog-base-components).
     */
    fun envelopeFor(template: Template, protocol: String = BaseProfile.PROTOCOL, theme: String = BaseProfile.THEME): CompositionEnvelope {
        val composed = envelopeOf(template, "ld_" + "0".repeat(16), "sr_" + "0".repeat(20), 1, protocol, theme)
        val fills = template.fills.map { fill ->
            buildJsonObject {
                put("version", protocol)
                put("updateDataModel", buildJsonObject { put("surfaceId", template.surface); put("path", fill.dataPath); put("value", "Reviewed") })
            }
        }
        return composed.copy(messages = composed.messages + fills)
    }

    /**
     * [template] wrapped as a definition (device-composes): its two standard messages, its bindings and
     * its fill slots, for the sign-in [session] with number [sequence]. A Tier 0 template's fill slots
     * hold no text: only a composer that writes some fills them.
     */
    fun envelopeOf(
        template: Template,
        loadId: String,
        session: String,
        sequence: Int,
        protocol: String = BaseProfile.PROTOCOL,
        theme: String = BaseProfile.THEME,
    ): CompositionEnvelope =
        CompositionEnvelope(
            envelope = template.requires.envelope,
            loadId = loadId,
            session = session,
            sequence = sequence,
            // native-components: the build's own catalog; a template's own `requires.catalog` is
            // authoring metadata, never a fit rule.
            compatibility = CompatibilityDeclaration(protocol, BaseProfile.catalogId, theme, template.requires.state),
            surfaceId = template.surface,
            bindings = template.bindings.map { BindingDescriptor("pb_" + "0".repeat(22), it.field, it.dataPath, it.type, it.required) },
            fills = template.fills,
            messages = messagesFor(template, protocol),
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
