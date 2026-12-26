package com.orchel.core.profile

import com.orchel.core.media.MediaSource
import com.orchel.core.pack.PackRecipe
import com.orchel.core.pack.ResolvedPack
import com.orchel.core.expr.OwnFunctionHandler
import com.orchel.core.expr.OwnFunctions
import com.orchel.core.plugin.DeviceEvents
import com.orchel.core.plugin.OwnActions
import com.orchel.core.plugin.PluginName
import com.orchel.core.protocol.BundleRef
import com.orchel.core.protocol.ClientAdvertisement
import com.orchel.core.protocol.CompatibilityDeclaration
import com.orchel.core.protocol.CompositionEnvelope
import com.orchel.core.protocol.SdkInfo
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlin.concurrent.Volatile
import com.orchel.core.platform.CoreLock
import com.orchel.core.platform.withLock
import com.orchel.core.platform.PLATFORM_NAME

/**
 * What a binary's own components add to the base catalog (catalog-editor): its identity, the rules of
 * its components, and the recipes a pack compiled into the binary takes for them. Generated with the
 * components by the catalog compiler; a host hands it over through `OrchelCatalog.install`.
 */
interface CatalogRules {
    /** The wire identity, `<client>/<app>@<n>`. */
    val catalogId: String
    val components: Map<String, BaseProfile.ComponentRule>
    val recipeContracts: Map<String, BaseProfile.RecipeContract>
    val twoWay: List<BaseProfile.TwoWayInput>
    val privateText: Set<String>
    val defaultRecipes: Map<String, PackRecipe>

    /** The origins this app's media loads from (catalog-fixes), compiled in and never in a bundle; null keeps the base's. */
    val mediaOrigins: List<String>? get() = null

    /** The origins this app's links open, compiled in and never in a bundle; null keeps the base's. */
    val linkOrigins: List<String>? get() = null

    /** This app's own device actions (native-reach): each event, `app.<name>`, to its `deviceEvents` entry of the project's manifest, as JSON text ([OwnActions]). */
    val actions: Map<String, String> get() = emptyMap()

    /** This app's own functions (native-reach): each name to its `args` and `returns` as the project's manifest holds them, as JSON text ([OwnFunctions]). */
    val functions: Map<String, String> get() = emptyMap()
}

/**
 * The pinned catalog profile `com.orchel/base@16`, the one base version this build supports and
 * advertises, on the A2UI 1.0 wire (a2ui-1-0; [PROTOCOL]); its theme preset keeps
 * `com.orchel/base@1` ([THEME]). Values mirror
 * orchel-platform/packages/contracts/base-profile/manifest.json; `BaseProfileTest`
 * reads the manifest copy under test resources and fails when they drift. The component rules are
 * base plus what a host installed ([install]); with no install they are exactly the base's.
 */
object BaseProfile {
    /** The A2UI wire token the device validates and advertises: exactly 1.0 (a2ui-1-0); any other, `v0.9` included, is unsupported. */
    const val PROTOCOL = "1.0"
    const val CATALOG_ID = "com.orchel/base@16"
    const val THEME = "com.orchel/base@1"
    const val ENVELOPE_FORMAT = CompositionEnvelope.FORMAT
    /** The released version, `orchel.version` in gradle.properties (core/build.gradle.kts writes [ORCHEL_VERSION] from it). */
    const val SDK_VERSION = ORCHEL_VERSION
    /** The manifest profile hot bundles are published for. */
    const val BUNDLE_PROFILE = "base-v1"

    /**
     * The rules this process runs under, fixed by the first read, so nothing derived from them can go
     * stale: [install] after that throws. A binary has one catalog.
     */
    private class ActiveRules(own: CatalogRules?, ownDigests: Map<String, String>, ownHandlers: Map<String, OwnFunctionHandler>) {
        val catalogId: String = own?.catalogId ?: CATALOG_ID
        /** The base's device events and the app's own actions (native-reach). */
        val deviceEvents: Map<String, DeviceEvents.Event> = DeviceEvents.base + own?.actions.orEmpty().mapValues { (name, entry) -> OwnActions.parse(name, entry) }
        /** The app's own functions, each with the handler that answers it. */
        val ownFunctions: Map<String, OwnFunctions.Installed> = ownHandlers.mapValues { (name, handler) -> OwnFunctions.Installed(OwnFunctions.parse(name, own!!.functions.getValue(name)), handler) }
        // An own function's whole number is a number to the engines, as the base's `count` is.
        val functionReturnTypes: Map<String, String> = BaseCatalogRules.functionReturnTypes + ownFunctions.mapValues { it.value.shape.returns.let { type -> if (type == "integer") "number" else type } }
        /** Everything compiled in, base and own, to its contract digest (native-components, D5): components, and the app's own actions and functions (native-reach). */
        val componentDigests: Map<String, String> = BaseComponentDigests.components + ownDigests
        val components: Map<String, ComponentRule> = BaseCatalogRules.components + own?.components.orEmpty()
        val recipeContracts: Map<String, RecipeContract> = BaseCatalogRules.recipeContracts + own?.recipeContracts.orEmpty()
        val twoWay: List<TwoWayInput> = BaseCatalogRules.twoWay + own?.twoWay.orEmpty()
        val privateText: Set<String> = BaseCatalogRules.privateText + own?.privateText.orEmpty()
        /**
         * The base's sizeable marks, and every own component's [COMMON_SIZEABLE] it declares (base-refresh):
         * the properties every component gets take a size map whatever catalog the component is in.
         */
        val sizeable: Set<String> = BaseCatalogRules.sizeable + own?.components.orEmpty().flatMap { (name, rule) ->
            COMMON_SIZEABLE.filter { it in rule.properties }.map { "$name.$it" }
        }
        val defaultRecipes: Map<String, PackRecipe> = own?.defaultRecipes.orEmpty()
        val mediaOrigins: List<String> = own?.mediaOrigins ?: BaseCatalogRules.mediaOrigins
        val linkOrigins: List<String> = own?.linkOrigins ?: BaseCatalogRules.linkOrigins
        val declaration = CompatibilityDeclaration(PROTOCOL, catalogId, THEME)
        val twoWayDestinations: Map<String, ValueType> = twoWay.associate { it.destination to it.valueType }
        val listDestinations = destinationsWhere { it is PropertyRule.ListBinding }
        /** List bindings whose items are strings. */
        val stringListDestinations = destinationsWhere { (it as? PropertyRule.ListBinding)?.item == "string" }
        /**
         * catalog-gaps: every property that binds a list of the server's records by naming item
         * leaves, `Component.property` -> the leaf keys beside `@path`: an object list that may bind
         * (`ChoicePicker.options`: `label`, `value`) and a list binding with leaves (`Calendar.available`,
         * `Calendar.marked`: `date`).
         */
        val leafBindings: Map<String, Set<String>> = components.flatMap { (name, rule) ->
            rule.properties.mapNotNull { (key, property) ->
                when {
                    (property as? PropertyRule.ObjectList)?.allowBinding == true -> "$name.$key" to OPTIONS_KEYS
                    property is PropertyRule.ListBinding && property.leaves.isNotEmpty() -> "$name.$key" to property.leaves.toSet()
                    else -> null
                }
            }
        }.toMap()
        val mediaDestinations = destinationsWhere { (it as? PropertyRule.MediaUrl)?.allowBinding == true }
        val conditionDestinations: Set<String> = destinationsWhere { it is PropertyRule.DynamicBoolean } -
            components.keys.map { "$it.$VISIBLE" }.toSet() - privateText
        val callDestinations = destinationsWhere { (it as? PropertyRule.BindableText)?.allowCall == true || (it as? PropertyRule.DynamicBoolean)?.allowCall == true }

        private fun destinationsWhere(test: (PropertyRule) -> Boolean): Set<String> =
            components.flatMap { (name, rule) -> rule.properties.filterValues(test).keys.map { "$name.$it" } }.toSet()
    }

    private var installed: CatalogRules? = null
    private var installedDigests: Map<String, String> = emptyMap()
    private var installedFunctions: Map<String, OwnFunctionHandler> = emptyMap()

    @Volatile
    private var resolved: ActiveRules? = null
    private val lock = CoreLock()

    private val rules: ActiveRules
        get() = resolved ?: lock.withLock { resolved ?: ActiveRules(installed, installedDigests, installedFunctions).also { resolved = it } }

    /**
     * Adds a binary's own components, device actions and functions to the catalog, once, before anything
     * reads it, with each one's contract digest ([digests], generated with them as
     * `AppCatalog.componentDigests`: a component by its name, an action as `app.<name>`, a function by
     * its name), which the build advertises beside the base's (native-components, D5; native-reach), and
     * the handler that answers each function. Installing the same rules again does nothing; other rules,
     * a read before the install, a name of the base's, a rule that does not parse, or digests or
     * handlers that are not exactly the own ones' throw.
     */
    fun install(own: CatalogRules, digests: Map<String, String>, functions: Map<String, OwnFunctionHandler> = emptyMap()) = lock.withLock {
        if (installed === own) return@withLock
        val names = own.components.keys + own.actions.keys + own.functions.keys
        require(digests.keys == names) { "the contract digests ${digests.keys.sorted()} don't match the catalog's own ${names.sorted()}" }
        require(digests.values.all { DIGEST.matches(it) }) { "a contract digest is not sha256: and 32 hex characters" }
        require(functions.keys == own.functions.keys) { "the function handlers ${functions.keys.sorted()} don't match the functions ${own.functions.keys.sorted()}" }
        check(installed == null) { "this binary already has the catalog ${installed?.catalogId}" }
        check(resolved == null) { "the catalog was read before it was installed: install ${own.catalogId} first, when the app starts" }
        val clashes = own.components.keys intersect BaseCatalogRules.components.keys
        require(clashes.isEmpty()) { "$clashes are base components" }
        own.actions.forEach { (name, entry) -> OwnActions.parse(name, entry) }
        own.functions.forEach { (name, declared) -> OwnFunctions.parse(name, declared) }
        installed = own
        installedDigests = digests.toMap()
        installedFunctions = functions.toMap()
    }

    /** Tests only: back to no install and nothing read, for a platform without reflection (Kotlin/Native). */
    internal fun forgetForTests() = lock.withLock {
        installed = null
        installedDigests = emptyMap()
        installedFunctions = emptyMap()
        resolved = null
    }

    /** The identity this binary advertises and validates: [CATALOG_ID], or the installed catalog's. */
    val catalogId: String get() = rules.catalogId

    /**
     * Every component this binary holds, base and own, and every own action (`app.<name>`) and own
     * function (native-reach), to its contract digest (native-components, D5): [BaseComponentDigests] and the installed catalog's, generated at build time and never computed
     * here. What [advertisement] sends as `components` and what a release's screens are judged by.
     */
    val componentDigests: Map<String, String> get() = rules.componentDigests

    /** The device events this build runs, by name ([DeviceEvents.table]). */
    internal val deviceEvents: Map<String, DeviceEvents.Event> get() = rules.deviceEvents

    /** The app's own functions with their handlers, by name (native-reach). */
    internal val ownFunctions: Map<String, OwnFunctions.Installed> get() = rules.ownFunctions

    /** A contract digest's shape: `sha256:` and 32 lowercase hex characters. */
    private val DIGEST = Regex("^sha256:[0-9a-f]{32}$")

    /** How bundles are signed (hot-bundle-delivery, decision 2); the key is the manifest's `signing.publicKey`. */
    object Signing {
        const val ALGORITHM = "ecdsa-p256-sha256"
        /** SubjectPublicKeyInfo DER, base64: the development key's public half. */
        const val PUBLIC_KEY = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAExDZHt7PLhTqBsnvaRY/P/ixTUTeb01RUNB03NbTJl5NMbbSt5oKwWMqaDWj67ZXSQU5swyqEnXfsR8wTNUXC4A=="
        /**
         * The development key's id (registry-signing-keys): what a bundle names when the Registry sends
         * no `X-Orchel-Key-Id`, and the one key an app with no pins trusts ([com.orchel.core.bundle.BundleTrust]).
         */
        const val KEY_ID = "35612788a74f82eecdea260978ff4c70"
    }

    /**
     * What this build supports, which a release's requirements are judged against on the phone
     * ([com.orchel.core.bundle.ReleaseFit], [com.orchel.core.channel.ReleaseSelection]): the one format,
     * protocol, catalog and theme compiled in, the built-in events the shell handles, the effect classes
     * it honours (an app's own actions are declared by its bundle, under them), the optional runtime
     * [features] and the plugins the host installed. Sent nowhere.
     */
    fun advertisement(theme: String = THEME, installed: Set<PluginName> = installedPlugins): ClientAdvertisement = ClientAdvertisement(
        envelopes = listOf(ENVELOPE_FORMAT),
        protocols = listOf(PROTOCOL),
        catalog = catalogId,
        components = componentDigests,
        themes = listOf(theme),
        actions = advertisedActions(installed),
        effects = honouredEffects.map { it.name.lowercase() },
        sdk = SdkInfo(PLATFORM_NAME, SDK_VERSION),
        features = features,
        plugins = advertisedPlugins(installed),
    )

    // -- device capabilities (device-capabilities) -------------------------------------------------

    /**
     * The plugins this build's shell was given ([installPlugins]), which [advertisement] names unless
     * told otherwise: a build property, the same for every session of the process.
     */
    @Volatile
    var installedPlugins: Set<PluginName> = emptySet()
        private set

    /** The shell's plugins, recorded when it is constructed, so the transport and the bundle check advertise them. */
    fun installPlugins(installed: Set<PluginName>) {
        installedPlugins = installed
    }

    /** The built-in events a build with [installed] plugins runs: every base event but a device event whose plugin is missing. */
    fun advertisedActions(installed: Set<PluginName>): List<String> {
        val runnable = DeviceEvents.runnable(installed)
        return effects.keys.filter { it !in DeviceEvents.names || it in runnable }
    }

    /** The installed plugins' names, sorted; absent for none, so a build without plugins keeps its bytes. Never which permissions were granted, and never an own action, which is advertised by its digest (native-reach). */
    fun advertisedPlugins(installed: Set<PluginName>): List<String>? = installed.filterNot { it.own }.map { it.wire }.sorted().takeIf { it.isNotEmpty() }

    /** `panes` (canonical-layouts): this build draws a flow's list-detail and supporting panes. */
    const val FEATURE_PANES = "panes"

    /** `flow.switch` (tab-routes): this build follows a flow edge's `mode: "switch"`, popping to the root before it pushes. */
    const val FEATURE_FLOW_SWITCH = "flow.switch"

    /**
     * `flow.replace` (tab-routes): this build follows a declared action's `after.replace`, clearing the
     * stack, root included, and opening the route as its only entry, the stack's root from then on.
     */
    const val FEATURE_FLOW_REPLACE = "flow.replace"

    /** `accounts` (account-events): this build runs the five account events and shows a flow's `signedOut` route. */
    const val FEATURE_ACCOUNTS = "accounts"

    /**
     * `availability` (screen-availability): this build judges the availability rules of a release and
     * keeps a route that is off closed. A bundle whose flow carries one requires it.
     */
    const val FEATURE_AVAILABILITY = "availability"

    /** The optional runtime features this build supports, which it advertises and a bundle's `requires.features` is checked against. */
    val features: List<String> = listOf(FEATURE_PANES, FEATURE_FLOW_SWITCH, FEATURE_FLOW_REPLACE, FEATURE_ACCOUNTS, FEATURE_AVAILABILITY)

    /** The protocol, catalog and theme every definition this build draws declares. */
    val declaration: CompatibilityDeclaration get() = rules.declaration
    const val ROOT_COMPONENT_ID = "root"
    const val REFRESH_EVENT = "surface.refresh"
    /** Push a route of the active flow, with a load-scoped handle exactly when the route takes one (state-scopes-and-flow). */
    const val NAVIGATE_EVENT = "flow.navigate"
    /** Pop the top surface of the active flow. */
    const val BACK_EVENT = "flow.back"
    /**
     * What an action does in the trust zone (generic-actions): `read` changes nothing,
     * `reversible` is applied at once and offered undo when it declares one, `consequential` needs a native
     * confirmation sheet, which this build lacks, so it refuses any definition binding one.
     */
    enum class Effect { READ, REVERSIBLE, CONSEQUENTIAL }

    /** The built-in events, the only ones the manifest knows; every other event is an app's declared action. */
    val effects: Map<String, Effect> = mapOf(
        REFRESH_EVENT to Effect.READ,
        NAVIGATE_EVENT to Effect.READ,
        BACK_EVENT to Effect.READ,
        "account.request-code" to Effect.REVERSIBLE,
        "account.sign-in" to Effect.REVERSIBLE,
        "account.sign-out" to Effect.REVERSIBLE,
        "account.sign-out-everywhere" to Effect.REVERSIBLE,
        "account.delete" to Effect.CONSEQUENTIAL,
        // device-capabilities: the four that read the device, then the three that change it reversibly.
        DeviceEvents.PHOTO to Effect.READ,
        DeviceEvents.LOCATION to Effect.READ,
        DeviceEvents.BLUETOOTH_SCAN to Effect.READ,
        DeviceEvents.NOTIFY to Effect.REVERSIBLE,
        DeviceEvents.NOTIFY_CANCEL to Effect.REVERSIBLE,
        DeviceEvents.SHARE to Effect.REVERSIBLE,
        // base-reach: two read the device; the others open a sheet or an app the person acts in, or buzz.
        DeviceEvents.CALL to Effect.REVERSIBLE,
        DeviceEvents.COMPOSE to Effect.REVERSIBLE,
        DeviceEvents.DIRECTIONS to Effect.REVERSIBLE,
        DeviceEvents.SCAN to Effect.READ,
        DeviceEvents.HAPTIC to Effect.REVERSIBLE,
        DeviceEvents.AUTHENTICATE to Effect.READ,
        DeviceEvents.REVIEW to Effect.REVERSIBLE,
        // app-files: a document read from the phone, and a record's file shown in its own viewer.
        DeviceEvents.FILE to Effect.READ,
        DeviceEvents.OPEN to Effect.REVERSIBLE,
    )

    /** The effect classes this build honours; an event outside them is `MESSAGE_SCHEMA`. */
    val honouredEffects: Set<Effect> = setOf(Effect.READ, Effect.REVERSIBLE, Effect.CONSEQUENTIAL)

    /**
     * The two-way inputs (catalog-base-components): every `input` property of the catalog, with the
     * type of value it writes. Each may bind any path its surface's scope declares the person writes
     * with that type; which path is the scope's rule. The profile names no path of its own.
     * Generated from the manifest's `destinations.twoWay`.
     */
    object TwoWay {
        val inputs: List<TwoWayInput> get() = rules.twoWay

        /** `Component.property` to the value type it writes. */
        val destinations: Map<String, ValueType> get() = rules.twoWayDestinations
    }

    /**
     * One two-way input: [component]'s [property] writes a [valueType] as the person; a string list
     * may instead write one string where the component's own properties are as [stringWhen] says
     * (catalog-gaps).
     */
    data class TwoWayInput(val component: String, val property: String, val valueType: ValueType, val stringWhen: Map<String, String>? = null) {
        val destination: String get() = "$component.$property"

        /** Whether [component], as a document writes it, may bind this input to one string leaf. */
        fun takesString(component: JsonObject): Boolean =
            stringWhen != null && stringWhen.all { (key, value) -> (component[key] as? JsonPrimitive)?.takeIf { it.isString }?.content == value }
    }

    /** Media sources (catalog-base-components): the manifest's `media`, generated, or what the installed catalog declares. */
    object Media {
        val origins: List<String> get() = rules.mediaOrigins
        val linkOrigins: List<String> get() = rules.linkOrigins
        const val ASSET_SCHEME: String = BaseCatalogRules.ASSET_SCHEME
    }

    /**
     * Each function the base catalog declares (its expression functions and local actions), with its
     * `returnType` (a2ui-1-0): a 1.0 call carries no type, so its type is always the catalog's.
     */
    val functionReturnTypes: Map<String, String> get() = rules.functionReturnTypes

    /**
     * Whether [name] is in the form the catalog's `$defs.IconName` takes (base@13, project-icons): an
     * icon of the project's set, lower-case words joined by hyphens, at most 64 characters. Which
     * names a release may use is its icons part's (rule ICON), never a list here.
     */
    fun isIconName(name: String): Boolean = name.length <= BaseCatalogRules.ICON_NAME_MAX && BaseCatalogRules.ICON_NAME.matches(name)

    /**
     * The roles every icons part draws (the icon library's `sets.json` `roles`): the icons the
     * components draw themselves (close, check, the chevrons, star …), by role name.
     */
    val iconRoles: List<String> get() = BaseCatalogRules.iconRoles

    /** The roles that flip in a right-to-left layout (`sets.json` `mirroredRoles`). */
    val mirroredRoles: Set<String> get() = BaseCatalogRules.mirroredRoles

    /**
     * Each status family's glyph by role (`icons/status.json`, core-components, project-icons): what a
     * Banner's disc and a Toast's glyph draw for a tone, the release's own drawing of that role.
     */
    val statusIcons: Map<String, String> get() = BaseCatalogRules.statusIcons

    object Budgets {
        /**
         * One download, of any kind, is at most this many bytes (twenty-eighth decision D7): a composed
         * screen and a bundle alike. A screen is bounded by its bytes, never by a count of its components.
         */
        const val DOWNLOAD_BYTES = 1_048_576
        const val SURFACE_RESPONSE_BYTES = DOWNLOAD_BYTES
        const val MESSAGES_PER_SURFACE = 16
        const val GRAPH_DEPTH = 16
        const val PRIVATE_RESPONSE_BYTES = 262_144
        const val PRIVATE_RECORDS = 100
        const val COMPOSITION_DEADLINE_MS = 8_000L
        const val BINDING_DEADLINE_MS = 5_000L
        /** A declared action or a session-state read; a timeout is retried once with the same key. */
        const val ACTION_DEADLINE_MS = 5_000L
        /** A release's index and each of its parts is one download; anything larger is refused as `BUNDLE_LIMIT` (`indexBytes`, `partBytes`). */
        const val BUNDLE_BYTES = DOWNLOAD_BYTES
        const val BUNDLE_DEADLINE_MS = 8_000L
    }

    /** Component.property pairs that may carry a private data binding (generated from the manifest). */
    val privateTextDestinations: Set<String> get() = rules.privateText

    /** `Component.property` of every `listBinding` property. */
    internal val listDestinations: Set<String> get() = rules.listDestinations

    /** `Component.property` of every `mediaUrl` property that may bind. */
    internal val mediaDestinations: Set<String> get() = rules.mediaDestinations

    /** `Component.property` of every `listBinding` of strings (catalog-gaps). */
    internal val stringListDestinations: Set<String> get() = rules.stringListDestinations

    /** `Component.property` -> the leaf keys of every leaf binding to a list of the server's records (catalog-gaps). */
    internal val leafBindings: Map<String, Set<String>> get() = rules.leafBindings

    /** Every key a leaf binding may name beside `@path`, in any property (the v0.9 adapter's test). */
    val leafBindingKeys: Set<String> get() = rules.leafBindings.values.flatten().toSet()

    /**
     * Booleans that take `visible`'s value rule without its placement rule (catalog-gaps): every
     * `dynamicBoolean` but `visible` that `destinations.privateText` does not name, so a Button's
     * `enabled` and `busy` and (catalog-range) the `enabled` of a TextField, ChoicePicker, Stepper and
     * SplitButton, a ListItem's `selected` and an Image's `muted`. A direct path binds a boolean, of
     * any writer at an absolute path, a server-written one of a list's item. Mirrors
     * `condition_properties`.
     */
    val conditionDestinations: Set<String> get() = rules.conditionDestinations

    /** The keys of an options binding besides its path (catalog-gaps): the item leaves of its label and value. */
    val OPTIONS_KEYS: Set<String> = setOf("label", "value")

    /** `Component.property` of every property a function call may compute. */
    internal val callDestinations: Set<String> get() = rules.callDestinations

    /**
     * A handle's destinations: a Button's or a ListItem's action context may bind exactly the item
     * property [ITEM_PROPERTY], the SDK-written position of an item of the list it sits in, and
     * nothing else.
     */
    object Handle {
        /**
         * The manifest's `destinations.handle`: a Button's and a ListItem's `action`, and (catalog-range)
         * its `places`, whose actions may carry the handle as a ListItem's own does: a ListItem's swipe
         * actions, a Stepper's increment and decrement, a Card's action.
         */
        val DESTINATIONS: Set<String> get() = BaseCatalogRules.handleDestinations
        const val ITEM_PROPERTY = BaseCatalogRules.HANDLE_ITEM_PROPERTY
    }

    /**
     * The property every component may carry to show or hide itself from data (conditional-display):
     * a literal, a path or a call, where only `true` shows and absent means shown.
     */
    const val VISIBLE = "visible"

    /** `Grid.columns: "auto"` (window-size): max(1, min(6, floor(available width / `sys.layout.minItemWidth`))). */
    const val AUTO_COLUMNS = "auto"

    /**
     * The properties every component gets that take a per-size map wherever a component declares them,
     * an app's own included (base-refresh): the platform marks an own component's `visible` and
     * `weight` sizeable, as it does every base component's, while the compiled app catalog carries no
     * sizeable set of its own.
     */
    val COMMON_SIZEABLE: Set<String> = setOf(VISIBLE, "weight")

    /** The properties that take a per-size map (window-size), `Component.property`: the base's, and an installed catalog's [COMMON_SIZEABLE]. */
    val sizeableDestinations: Set<String> get() = rules.sizeable

    /**
     * The component types a slot takes (catalog-accepts), by `Component.property`, or
     * `Component.property.field` for an objectList item's field; a slot not listed takes any type.
     * The base's only: an installed catalog's components declare none yet.
     */
    val accepts: Map<String, Set<String>> get() = BaseCatalogRules.accepts

    /** The number properties that also take [AUTO_COLUMNS] (window-size), `Component.property`. */
    val autoDestinations: Set<String> get() = BaseCatalogRules.allowAuto

    /** Read-only mounts of the flow, session and app scopes in every surface's data model. */
    val mounts: List<String> = listOf("/_flow", "/_session", "/_app")

    /** A navigate's literal route, as the catalog allows it. */
    val routePattern = Regex("^[a-z][a-zA-Z0-9]{0,31}$")

    /**
     * Tier 1 fill slots: where a server `updateDataModel` may write model copy. One segment under
     * [PATH_PREFIX], apart from every binding path and the filter, bound only from [destinations].
     */
    object Fills {
        const val PATH_PREFIX = "/fill/"
        const val MAX_SLOTS = 4
        const val MAX_LENGTH = 120
        val destinations: Set<String> = setOf("Text.text")
    }

    /**
     * What a property may hold, by the manifest's kind (catalog-base-components). The rules of the
     * catalog's components are generated into [BaseCatalogRules] by `scripts/generate-profile-rules.py`.
     */
    sealed interface PropertyRule {
        /**
         * One of [values]; where [allowBinding] (catalog-range: `Badge.tone`), or a path binding to a
         * string, judged as private text, whose value outside [values] draws the property's default.
         */
        data class Enum(val values: Set<String>, val allowBinding: Boolean = false) : PropertyRule
        /**
         * A `dynamicString` that may bind: a literal up to [maxLength] (matching [pattern] when given), a
         * path binding, or (where [allowCall]) an expression. With [classes] (catalog-range:
         * `Countdown.to`) a binding reads only a declared string of one of those classes, never private
         * text. A literal shorter than [minLength] (the catalog's own minimum, `Rating.label`'s 1) is
         * refused; a binding is not measured.
         */
        data class BindableText(val maxLength: Int, val allowCall: Boolean = false, val classes: Set<String>? = null, val pattern: String? = null, val minLength: Int = 0) : PropertyRule
        /** A literal string: a `literalString`, or a `dynamicString` that may not bind. */
        data class LiteralString(val minLength: Int, val maxLength: Int, val pattern: String? = null) : PropertyRule
        /** A literal number within its bounds; whole when [integer]. */
        data class Number(val minimum: Double?, val maximum: Double?, val integer: Boolean) : PropertyRule
        /** A literal number within its bounds, or a read-only path binding. */
        data class DynamicNumber(val minimum: Double?, val maximum: Double?, val integer: Boolean) : PropertyRule
        /** A literal boolean (`boolean`). */
        data object Flag : PropertyRule
        /** A literal boolean, a read-only path binding, or (where [allowCall]) an expression. */
        data class DynamicBoolean(val allowCall: Boolean = false) : PropertyRule
        data object ChildList : PropertyRule
        data object ComponentId : PropertyRule
        /**
         * One of the catalog's actions: refresh and back without context, navigate with a route and,
         * optionally, the handle position, an app's declared action, or a local action.
         */
        data object Action : PropertyRule
        /**
         * A two-way input's binding: one absolute path, declared `user` with the JSON type of [valueType].
         * With the property [readOnlyWhen] literally true, a read-only binding instead (catalog-fixes):
         * any writer, relative paths in a list included, still of [valueType]. With the document's
         * properties as [stringWhen] says (catalog-gaps: `variant: "mutuallyExclusive"`, `selection:
         * "single"`), a string list's binding may instead be one string leaf the person writes.
         */
        data class InputBinding(val valueType: ValueType, val readOnlyWhen: String? = null, val stringWhen: Map<String, String>? = null) : PropertyRule
        /** A media source by [com.orchel.core.media.MediaPolicy], of the kinds in [sources]. */
        data class MediaUrl(val sources: Set<MediaSource>, val allowBinding: Boolean) : PropertyRule
        /** A name of the catalog's `$defs.IconName`. */
        data object Icon : PropertyRule
        /**
         * A bounded literal array of objects whose members are [fields]; where [allowBinding]
         * (catalog-gaps: `ChoicePicker.options`), or an options binding `{"@path": list, "label":
         * leaf, "value": leaf}` to a declared list of objects the server writes.
         */
        data class ObjectList(val fields: Map<String, PropertyRule>, val required: Set<String>, val minItems: Int, val maxItems: Int, val allowBinding: Boolean = false) : PropertyRule
        /**
         * A read-only binding to a declared array of the surface's scope, within the records budget;
         * with [leaves] (catalog-gaps: `Calendar.available`, `Calendar.marked`) a leaf binding
         * `{"@path": list, <leaf>: name, …}` whose keys beside the path are exactly [leaves], each
         * naming a string leaf of the list's records.
         */
        data class ListBinding(val item: String, val leaves: List<String> = emptyList()) : PropertyRule
        data object Weight : PropertyRule
        /**
         * A literal object whose members are [fields], each optional (catalog-range: `ListItem.swipe`,
         * whose `leading` and `trailing` are object lists). It never binds as a whole.
         */
        data class Object(val fields: Map<String, PropertyRule>) : PropertyRule
        /**
         * style-vocabulary (base@14): a `style` or a `look`, a literal object judged by the catalog's own
         * `$defs` entry [def] (`ContainerStyle`, `ButtonLook`, …) as [StyleSchema] reads it: no binding,
         * call or size map anywhere in it, no key its definition lacks, every value of its shape.
         */
        data class Style(val def: String) : PropertyRule
    }

    /**
     * How one property of a component is matched by a [CrossRule] (catalog-range): [Present], one of
     * literal values ([OneOf], present and equal to one), none of them ([NoneOf], absent or equal to
     * none), or (style-vocabulary) [Literal], present and a literal string, number or boolean, not a
     * binding or a call. The key is a property or (style-vocabulary) a dotted path into an object
     * property (`style.runs`), matched on the value there ([at]). Mirrors `_matches` in
     * `orchel_contracts/component_rules.py`.
     */
    sealed interface Match {
        fun matches(component: JsonObject, key: String): Boolean

        data object Present : Match {
            override fun matches(component: JsonObject, key: String): Boolean = at(component, key) != null
        }

        data class OneOf(val values: List<JsonPrimitive>) : Match {
            override fun matches(component: JsonObject, key: String): Boolean = at(component, key).let { it is JsonPrimitive && it in values }
        }

        data class NoneOf(val values: List<JsonPrimitive>) : Match {
            override fun matches(component: JsonObject, key: String): Boolean = at(component, key).let { it == null || it !in values }
        }

        data object Literal : Match {
            override fun matches(component: JsonObject, key: String): Boolean = at(component, key).let { it is JsonPrimitive && it !is JsonNull }
        }

        companion object {
            /** The value at [key] of [component]: a property, or a dotted path into one (`style.runs`); null when absent. */
            fun at(component: JsonObject, key: String): JsonElement? {
                if ('.' !in key) return component[key]
                var node: JsonElement? = component
                for (part in key.split('.')) node = (node as? JsonObject)?.get(part) ?: return null
                return node
            }
        }
    }

    /**
     * A rule across a component's properties or its place, one entry of the manifest's `catalog.rules`
     * (catalog-range; seam note 2), generated into [BaseCatalogRules.crossRules] and read by
     * [EnvelopeValidator] as the platform's `orchel_contracts.component_rules` reads the same table:
     * [ExactlyOne] (`PROPERTY_ONE_OF`), [Together] (`PROPERTY_PAIR`), [Depends] (`PROPERTY_DEPENDS`),
     * [OnlyIn] and [RootHas] (`SLOT_PLACEMENT`).
     */
    sealed interface CrossRule {
        val component: String

        /** Exactly one of [properties] is present: an Alert's, Modal's or BottomSheet's `trigger` or `open`, an Icon's `name` or `asset`. */
        data class ExactlyOne(override val component: String, val properties: List<String>) : CrossRule

        /** All of [properties] or none: a Stepper's `increment` and `decrement`. */
        data class Together(override val component: String, val properties: List<String>) : CrossRule

        /** When every property of [condition] matches, every property of [then] must. */
        data class Depends(override val component: String, val condition: Map<String, Match>, val then: Map<String, Match>) : CrossRule

        /** The component sits only in one of [slots], `Component.property`: a NavigationDrawer only in `Scaffold.drawer`. */
        data class OnlyIn(override val component: String, val slots: Set<String>) : CrossRule

        /** When [condition] matches, the surface's root is a Scaffold holding every one of [slots]: a `menu` bar needs a drawer. */
        data class RootHas(override val component: String, val condition: Map<String, Match>, val slots: List<String>) : CrossRule

        /**
         * style-vocabulary: at least one of [properties] is present, a Row's `children` unless its `style`
         * draws it as a shape. Judged with the component's shape (a missing required property's
         * `MESSAGE_SCHEMA` on the device; the platform's `PROPERTY_REQUIRED`).
         */
        data class AtLeastOne(override val component: String, val properties: List<String>) : CrossRule

        /** style-vocabulary: when [condition] matches, none of [excluded] is present (`PROPERTY_EXCLUDES`): a Row's `style` refuses its `spacing`. */
        data class Excludes(override val component: String, val condition: Map<String, Match>, val excluded: List<String>) : CrossRule

        /**
         * style-vocabulary: when [condition] matches, nothing the component holds, however deep, through
         * every reference the catalog's kinds name, is one of [types] (`PROPERTY_DEPENDS`): a part the
         * screen reader skips holds no control.
         */
        data class NoDescendant(override val component: String, val condition: Map<String, Match>, val types: Set<String>) : CrossRule

        /**
         * t3-gaps: the component the property [part] names is one of [kinds], and one of a type [holding]
         * lists holds exactly one child, of the types listed (`LEADING_PART`): a TopAppBar's `leading` is
         * an Avatar, an Icon, or a Button holding an Avatar or an Icon. A part naming no component is the
         * graph stage's to refuse.
         */
        data class Part(
            override val component: String,
            val part: String,
            val kinds: Set<String>,
            val holding: Map<String, Set<String>>,
        ) : CrossRule
    }

    /** The manifest's rules across properties and places (catalog-range), the base's only; none before base@10. */
    val crossRules: List<CrossRule> get() = BaseCatalogRules.crossRules

    data class ComponentRule(val properties: Map<String, PropertyRule>, val required: Set<String>)

    /** Every component the catalog declares, with its rules (generated from the synced catalog and manifest). */
    val components: Map<String, ComponentRule> get() = rules.components

    /** The component that fills its slot, with a body that scrolls and a bottom that stays: at the root only (catalog-fixes). */
    const val SCAFFOLD = "Scaffold"

    /**
     * The input properties [component] only shows (catalog-fixes): those whose `readOnlyWhen` property
     * is literally true here, or (catalog-range: `Stepper.value` with its `increment`) names an action
     * property that is present. Nothing writes such a path. Mirrors `displayed_inputs`.
     */
    fun displayedInputs(component: JsonObject): Set<String> {
        val rules = (component["component"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.let { components[it] } ?: return emptySet()
        return rules.properties.filter { (_, rule) ->
            val name = (rule as? PropertyRule.InputBinding)?.readOnlyWhen ?: return@filter false
            val held = component[name]
            val flag = held as? JsonPrimitive
            (flag != null && !flag.isString && flag.booleanOrNull == true) ||
                (rules.properties[name] == PropertyRule.Action && held != null)
        }.keys
    }

    /**
     * What a style pack's recipe for a component is held to (style-packs): the contract's [parts], each
     * with whether it is required, its [states], the catalog's [variants], the Android [floors] of
     * floored parts, and the contract's [interactiveFloor], 0 for a component with none. [iosFloors] and
     * [iosInteractiveFloor] are the contract's iOS column (liquid-glass-pack), Android's when a catalog
     * gives none; a binary is held to its own platform's ([compiledFloors]).
     */
    data class RecipeContract(
        val parts: Map<String, Boolean>,
        val states: List<String>,
        val variants: Set<String>,
        val floors: Map<String, Int>,
        val interactiveFloor: Int,
        val iosFloors: Map<String, Int> = floors,
        val iosInteractiveFloor: Int = interactiveFloor,
    )

    /** Every component's recipe contract (generated from the synced catalog). */
    val recipeContracts: Map<String, RecipeContract> get() = rules.recipeContracts

    /**
     * [pack] with the installed components' default recipes, for a pack compiled into the binary,
     * which can't know them (catalog-editor, decision 3). A pack in a bundle already holds them.
     */
    fun withDefaultRecipes(pack: ResolvedPack): ResolvedPack {
        val defaults = rules.defaultRecipes
        if (defaults.isEmpty()) return pack
        return pack.copy(recipes = pack.recipes + defaults, skinOrDraw = pack.skinOrDraw + defaults.mapValues { "draw" })
    }

    /**
     * The drawer sets this binary compiles (style-packs, decision 1), per platform (liquid-glass-pack):
     * `material` and `orchel` on Android, `orchel` and `liquid-glass` on iOS. `PackParityTest` holds
     * Android's to what the catalog registers.
     */
    val drawerSets: Set<String> = COMPILED_DRAWER_SETS

    /**
     * A font family this binary compiles in (font-set): unmodified, so its [sha256] is the file's.
     * Its axis draws [minWeight] to [maxWeight]. [axes] fixes other axes of the file for this family
     * (design-foundations): "Inter Display" is the Inter file at an optical size of 32.
     */
    data class CarriedFont(
        val family: String,
        val file: String,
        val license: String,
        val sha256: String,
        val minWeight: Int,
        val maxWeight: Int,
        val axes: Map<String, Float> = emptyMap(),
    )

    /** The manifest's `fonts` for this platform, generated from it, by family. `FontSetTest` holds the files to it. */
    val fonts: Map<String, CarriedFont> by lazy { BaseCatalogRules.fonts.associateBy { it.family } }

    /** The families a pack can name and be sure of on any device; the rest are a host's, or the device's. */
    val carriedFamilies: Set<String> get() = fonts.keys

    /**
     * A component id (child-list-uncapped): a UAX #31 identifier, as A2UI 1.0 requires of every
     * component id (`user_card`, never `user-card`), so the core refuses what upstream would.
     */
    val componentIdPattern = Regex("^[A-Za-z][A-Za-z0-9_]{0,63}$")
    val absolutePathPattern = Regex("^(/[A-Za-z0-9_-]+)+$")
    val relativePathPattern = Regex("^[A-Za-z][A-Za-z0-9_-]*$")
}

/** The value an `input` property writes (catalog-base-components), as the manifest names it. */
enum class ValueType(val wire: String) {
    STRING("string"),
    BOOLEAN("boolean"),
    NUMBER("number"),
    STRING_LIST("stringList"),
    ;

    companion object {
        fun of(wire: String?): ValueType? = entries.firstOrNull { it.wire == wire }
    }
}
