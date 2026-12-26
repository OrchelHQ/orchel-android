package com.orchel.core.profile

import com.orchel.core.account.AccountEvents
import com.orchel.core.action.ActionTarget
import com.orchel.core.action.DeclaredActions
import com.orchel.core.expr.Expressions
import com.orchel.core.expr.LocalActions
import com.orchel.core.expr.SizeMaps
import com.orchel.core.media.MediaPolicy
import com.orchel.core.plugin.DeviceEvents
import com.orchel.core.protocol.BindingType
import com.orchel.core.protocol.CompositionEnvelope
import com.orchel.core.protocol.A2ui
import com.orchel.core.protocol.FlowDocument
import com.orchel.core.state.ScopeSet
import com.orchel.core.state.DataClass
import com.orchel.core.state.StatePaths
import com.orchel.core.state.StateRules
import com.orchel.core.state.Writer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import com.orchel.core.platform.CoreLock
import com.orchel.core.platform.withLock
import kotlin.math.floor

/**
 * Approved finding codes. Same names as `orchel_fixture/profile.py` in the platform repo; the
 * golden fixtures pin which code each negative scenario produces on both sides.
 */
enum class Finding {
    BUDGET_BYTES,
    ENVELOPE_SCHEMA,
    COMPAT_PROTOCOL,
    COMPAT_CATALOG,
    COMPAT_THEME,
    /** The envelope's session reference is not the current session's. */
    SESSION_MISMATCH,
    /** The envelope's sequence is not greater than the last definition applied in the session. */
    SEQUENCE_STALE,
    BUDGET_MESSAGES,
    MESSAGE_VERSION,
    MESSAGE_SCHEMA,
    SURFACE_RULES,
    SERVER_DATA_MODEL,
    FILL_RULES,
    GRAPH_DUPLICATE_ID,
    GRAPH_NO_ROOT,
    GRAPH_DANGLING,
    /**
     * A slot holding a component of a type it does not accept (catalog-accepts); a template slot is
     * judged by its template component's type.
     */
    CHILD_NOT_ACCEPTED,
    GRAPH_CYCLE,
    /**
     * A component no reference from `root` reaches, through any slot the profile names (list
     * templates included): an orphan, which A2UI 1.0 refuses in strict mode (a2ui-conformance).
     */
    GRAPH_UNREACHABLE,
    BUDGET_DEPTH,
    BINDING_UNDECLARED,
    BINDING_DESTINATION,
    /** The definition needs a scope-schema version above the active one (state-scopes-and-flow). */
    STATE_VERSION,
    /** A bound path no active scope schema declares. */
    STATE_UNDECLARED,
    /** A two-way input on a path the user does not write (any mount included), or server data over a draft. */
    STATE_WRITER,
    /**
     * A navigate whose handle does not match its route in the active flow: a position for a route
     * that takes none, none for a route that takes one, or one from a list the route does not name.
     */
    FLOW_HANDLE,
    /** Raised on the device: a navigate to a route or edge the active flow lacks, or with no flow. */
    FLOW_TARGET_UNKNOWN,
    /** Raised on the device: a push beyond the flow's back stack bound. */
    FLOW_STACK_LIMIT,
    /** Raised on the device: a navigate, switch, replace or declared `after` to a route that is off (screen-availability). */
    FLOW_ROUTE_OFF,
    /**
     * An expression over the bounds (more than 64 calls, nesting deeper than 8), or a scope with more
     * than 16 computed paths (expressions-and-local-actions).
     */
    EXPRESSION_BOUND,
    /** A call to a function the catalog does not declare, or an expression function called as an action. */
    FUNCTION_UNKNOWN,
    /** A call whose arguments are missing, unknown or outside their enum or size. */
    FUNCTION_ARGS,
    /** A function call in an event's context, which goes to the server. */
    FUNCTION_IN_EVENT,
    /** A computed path, or a path a local action writes, of a lower class than a path its value reads. */
    COMPUTED_CLASS,
    /** Raised by the project service: a computed path inside an array or outside a surface scope. */
    COMPUTED_PLACE,
    /**
     * `visible` where position counts (conditional-display): on `root`, or on a direct child of a
     * `List`, `Grid`, `Carousel` or `ButtonGroup`, fixed or templated, which number, chunk, count or
     * shape their children by position.
     */
    VISIBLE_PLACEMENT,
    /** A `Scaffold` anywhere but the root (catalog-fixes): it fills its slot, so nothing can hold one. */
    SCAFFOLD_NOT_ROOT,
    /**
     * A surface scope declaring a path the base profile reserves (window-size): `window` at its root,
     * which the SDK injects and writes. Raised where scopes are loaded; the definition never gets here.
     */
    RESERVED_PATH,
    /** A per-size map on a property the catalog does not mark sizeable, or a malformed one (window-size). */
    SIZE_MAP_UNSUPPORTED,
    /** An account event names a path the surface's own scope does not declare as a string the person writes (account-events). */
    ACCOUNT_PATH,
    /** A device event's context breaks a literal rule of the base profile's `deviceEvents` table, or names a key it does not take (device-capabilities). */
    EVENT_CONTEXT,
    /** A device event's typed path is not a string the surface's own scope has the person write, or its URL is not an `https` one (device-capabilities). */
    DEVICE_CONTEXT,
    /** A device event's `into` is not a literal path to an object of the surface's own scope that its plugin writes, with every child it writes (device-capabilities). */
    DEVICE_TARGET,
    /** catalog-range: a component holds none or more than one of properties of which it takes exactly one (`catalog.rules` `exactlyOne`). */
    PROPERTY_ONE_OF,
    /** catalog-range: a component holds some but not all of properties that come together (`together`). */
    PROPERTY_PAIR,
    /** catalog-range: a property a component holds needs another it lacks, or one with other values (`if` with `then`). */
    PROPERTY_DEPENDS,
    /** catalog-range: a component outside the slots it may sit in (`onlyIn`), or needing a root Scaffold slot the surface lacks (`rootHas`). */
    SLOT_PLACEMENT,
    /**
     * style-vocabulary (base@14): a component holds a property its `style` or `look` replaces (`if` with
     * `excludes`): a Row with `style` and `spacing`. The platform's finding names both; the device's
     * verdict carries the code alone, as every finding does.
     */
    PROPERTY_EXCLUDES,
    /**
     * t3-gaps (base@14, re-sealed): a part slot names a type its rule does not list (`part` with `is`
     * and `holding`): a TopAppBar's `leading` that is a Text, or a Button holding a Text.
     */
    LEADING_PART,
}

/**
 * What the device holds a definition to beyond this build's own rules: the reference of the sign-in it
 * was composed for and the sequence of the last definition applied under it (0 before any).
 */
data class SessionContext(val ref: String, val lastSequence: Int)

data class Verdict(val findings: List<Finding>) {
    val accepted: Boolean get() = findings.isEmpty()
    val first: Finding? get() = findings.firstOrNull()

    companion object {
        val ACCEPTED = Verdict(emptyList())
        fun of(finding: Finding) = Verdict(listOf(finding))
    }
}

/**
 * Validates a decoded envelope against the base profile (design D4). Order: compatibility ->
 * budgets -> per-message shape against the component allowlist -> surface rules -> fill rules
 * (server data updates only at declared fill slots) -> graph (ids, root, references, accepted
 * children, depth and cycles, every component reachable from root) -> where `visible` may stand -> binding
 * declarations and destinations -> actions (every event is a built-in or an active declared action, for this surface,
 * under an effect class this build honours, an item action's handle sits in its list, a navigate
 * carries a handle exactly when the active flow declares one for its route, from the list that
 * handle names) -> state (every bound path declared by the surface's
 * scope or a mount, inputs only on paths the user writes). The scope-schema version is checked with the compatibility
 * declaration, against [ScopeSet.version] of the active scopes. Only an accepted envelope may
 * trigger private retrieval.
 *
 * The byte budget is enforced earlier, while the body is read; `ENVELOPE_SCHEMA` is produced by
 * the decoder when the outer shape does not parse.
 */
object EnvelopeValidator {
    /** The classes an account event's typed path may never name (account-events). */
    private val NEVER_TYPED = setOf(DataClass.SECRET, DataClass.DEVICE_ONLY)

    private val messageKinds = setOf("createSurface", "updateComponents", "updateDataModel", "deleteSurface")
    private val sessionRefPattern = Regex("^sr_[A-Za-z0-9_-]{16,64}$")

    /**
     * The compatibility declaration is checked against what this build compiles; with a [session], the
     * sign-in's reference and sequence follow. Without a [flow], a
     * navigate's handle is not checked here; the device refuses the navigate on tap
     * (`FLOW_TARGET_UNKNOWN`). An event that is no built-in must be one of the bundle's [actions].
     */
    fun validate(
        envelope: CompositionEnvelope,
        session: SessionContext? = null,
        scopes: ScopeSet,
        flow: FlowDocument? = null,
        actions: DeclaredActions = DeclaredActions.NONE,
    ): Verdict {
        if (envelope.envelope != CompositionEnvelope.FORMAT) return Verdict.of(Finding.ENVELOPE_SCHEMA)
        if (envelope.messages.size > BaseProfile.Budgets.MESSAGES_PER_SURFACE) return Verdict.of(Finding.BUDGET_MESSAGES)
        if (envelope.messages.isEmpty() || envelope.bindings.size > 16) return Verdict.of(Finding.ENVELOPE_SCHEMA)
        if (envelope.sequence < 1 || !sessionRefPattern.matches(envelope.session)) return Verdict.of(Finding.ENVELOPE_SCHEMA)
        if (envelope.fills.size > 4 || envelope.fills.any { it.maxLength !in 1..512 || !BaseProfile.absolutePathPattern.matches(it.dataPath) }) {
            return Verdict.of(Finding.ENVELOPE_SCHEMA)
        }

        val expected = BaseProfile.declaration
        val compat = buildList {
            if (envelope.compatibility.protocol != expected.protocol) add(Finding.COMPAT_PROTOCOL)
            if (envelope.compatibility.catalogId != expected.catalogId) add(Finding.COMPAT_CATALOG)
            if (envelope.compatibility.theme != expected.theme) add(Finding.COMPAT_THEME)
        }
        if (compat.isNotEmpty()) return Verdict(compat)
        if ((envelope.compatibility.state ?: 1) > scopes.version) return Verdict.of(Finding.STATE_VERSION)
        if (session != null) {
            if (envelope.session != session.ref) return Verdict.of(Finding.SESSION_MISMATCH)
            if (envelope.sequence <= session.lastSequence) return Verdict.of(Finding.SEQUENCE_STALE)
        }

        val messageFindings = linkedSetOf<Finding>()
        for (message in envelope.messages) {
            val version = message["version"].asString()
            if (version != BaseProfile.PROTOCOL) {
                messageFindings += Finding.MESSAGE_VERSION
            } else if (sizeMapFinding(message) != null) {
                messageFindings += Finding.SIZE_MAP_UNSUPPORTED
            } else if (callFinding(message) != null) {
                messageFindings += callFinding(message)!!
            } else if (!isWellFormedMessage(message, envelope.surfaceId, actions)) {
                messageFindings += Finding.MESSAGE_SCHEMA
            }
        }
        if (messageFindings.isNotEmpty()) return Verdict(messageFindings.toList())

        val surfaceFindings = linkedSetOf<Finding>()
        val create = envelope.messages.first()["createSurface"] as? JsonObject
        // A 1.0 createSurface carries its surface and catalog ids only (a2ui-1-0): inline components,
        // data model and metadata are refused, and `theme` is gone from the wire (a schema finding).
        val createOk = create != null &&
            create["surfaceId"].asString() == envelope.surfaceId &&
            create["catalogId"].asString() == BaseProfile.catalogId &&
            (create["sendDataModel"]?.let { (it as? JsonPrimitive)?.booleanOrNull } ?: false) == false &&
            surfaceExtras.none { it in create } &&
            envelope.messages.drop(1).none { "createSurface" in it }
        if (!createOk) surfaceFindings += Finding.SURFACE_RULES
        for (message in envelope.messages.drop(1)) {
            if ("updateDataModel" in message && envelope.fills.isEmpty()) surfaceFindings += Finding.SERVER_DATA_MODEL
            val body = (message["updateComponents"] ?: message["updateDataModel"] ?: message["deleteSurface"]) as? JsonObject
            if (body?.get("surfaceId").asString() != envelope.surfaceId) surfaceFindings += Finding.SURFACE_RULES
        }
        if (surfaceFindings.isNotEmpty()) return Verdict(surfaceFindings.toList())
        val updates = envelope.messages.drop(1).mapNotNull { it["updateDataModel"] as? JsonObject }
        if (envelope.fills.isNotEmpty() && !fillsValid(envelope, updates)) return Verdict.of(Finding.FILL_RULES)
        val fillPaths = envelope.fills.mapTo(mutableSetOf()) { it.dataPath }

        val components = linkedMapOf<String, JsonObject>()
        for (message in envelope.messages.drop(1)) {
            val list = (message["updateComponents"] as? JsonObject)?.get("components") as? JsonArray ?: continue
            for (element in list) {
                val component = element as JsonObject
                val id = component["id"].asString()!!
                if (components.put(id, component) != null) return Verdict.of(Finding.GRAPH_DUPLICATE_ID)
            }
        }
        if (BaseProfile.ROOT_COMPONENT_ID !in components) return Verdict.of(Finding.GRAPH_NO_ROOT)
        if (components.any { (id, component) -> component["component"].asString() == BaseProfile.SCAFFOLD && id != BaseProfile.ROOT_COMPONENT_ID }) {
            return Verdict.of(Finding.SCAFFOLD_NOT_ROOT)
        }
        for (component in components.values) {
            if (CatalogRefs.children(component).any { it !in components }) return Verdict.of(Finding.GRAPH_DANGLING)
        }
        // What each slot takes, by the type of the component it names: a template slot's, its template's.
        for (component in components.values) {
            val type = component["component"].asString()
            for (ref in CatalogRefs.refs(component)) {
                val accepted = BaseProfile.accepts["$type.${ref.slot}"] ?: continue
                if (components.getValue(ref.id)["component"].asString() !in accepted) return Verdict.of(Finding.CHILD_NOT_ACCEPTED)
            }
        }
        // catalog-range: the rules across a component's properties and its place, from the manifest's table.
        CrossRules.finding(components)?.let { return Verdict.of(it) }

        // Which list template each node sits inside, by the list's data path; a template over a
        // computed path takes the declared list it mirrors.
        val computed = scopes.surface(envelope.surfaceId)?.computed.orEmpty()
        val templateScope = mutableMapOf<String, String>()
        val onPath = mutableSetOf<String>()
        val visited = mutableSetOf<String>()
        val repeats = DrawnSize.Repeats(components)
        fun dfs(id: String, depth: Int, within: String?): Finding? {
            if (depth > BaseProfile.Budgets.GRAPH_DEPTH) return Finding.BUDGET_DEPTH
            if (!onPath.add(id)) return Finding.GRAPH_CYCLE
            // A component named from two places is drawn in both, which doubles at every level that does it.
            if (!visited.add(id) && repeats.pastBound(id)) return Finding.BUDGET_BYTES
            if (within != null) templateScope[id] = within
            val component = components.getValue(id)
            for (ref in CatalogRefs.refs(component)) {
                // A relative template path is a field of the items of the list around it, and only there.
                val list = ref.listPath?.let { StatePaths.listUnder(it, within) ?: return Finding.BINDING_UNDECLARED }
                dfs(ref.id, depth + 1, list?.let { mirrored(it, computed) } ?: within)?.let { return it }
            }
            onPath -= id
            return null
        }
        dfs(BaseProfile.ROOT_COMPONENT_ID, 1, null)?.let { return Verdict.of(it) }
        // Every component hangs from root: one the walk never reached is an orphan.
        if (visited.size != components.size) return Verdict.of(Finding.GRAPH_UNREACHABLE)
        if (visibleMisplaced(components)) return Verdict.of(Finding.VISIBLE_PLACEMENT)

        // Each descriptor's path holds its type's shape in the surface's scope.
        val surfaceSchema = scopes.surface(envelope.surfaceId)?.schema
        val declaredPaths = mutableMapOf<String, BindingType>()
        for (binding in envelope.bindings) {
            if (!bindingShapeHolds(StatePaths.nodeAt(surfaceSchema, binding.dataPath), binding.type)) return Verdict.of(Finding.BINDING_UNDECLARED)
            declaredPaths[binding.dataPath] = binding.type
        }
        // Declared lists by data path: a templated children list may only name one, and a relative
        // path inside its template only one of its server-written item properties.
        val listFields = declaredPaths.filterValues { it == BindingType.RECORD_LIST }.mapValues { (path, _) -> serverProperties(StatePaths.nodeAt(surfaceSchema, path)) }
        // A list inside a declared list's items reads as that list does, and the scope bounds it too.
        val nestedLists = templateScope.values.filter(StatePaths::isNestedList).toSet()
        val itemFields = listFields + nestedLists.associateWith { list ->
            val node = StatePaths.nodeAt(surfaceSchema, list)
            if (node == null || list.substringBefore("/*/") !in listFields) return Verdict.of(Finding.BINDING_UNDECLARED)
            if (!StateRules.withinRecordsBudget(node)) return Verdict.of(Finding.BINDING_DESTINATION)
            serverProperties(node)
        }
        // A declared record's server-written properties, as absolute paths under its data path.
        val recordPaths = declaredPaths.filterValues { it == BindingType.RECORD }
            .flatMap { (path, _) -> serverProperties(StatePaths.nodeAt(surfaceSchema, path)).map { "$path/$it" } }.toSet()
        for ((id, component) in components) {
            val type = component["component"].asString()!!
            val rules = BaseProfile.components.getValue(type).properties
            val shown = BaseProfile.displayedInputs(component)
            for ((key, value) in component) {
                if (key == "id" || key == "component") continue
                if (key == BaseProfile.VISIBLE || "$type.$key" in BaseProfile.conditionDestinations) {
                    // Model-written copy never decides what shows; the rest is the scope's rule (state stage below).
                    if (entries(type, key, value).flatMap(Expressions::absolutePaths).any { "$it/".startsWith(BaseProfile.Fills.PATH_PREFIX) }) return Verdict.of(Finding.BINDING_DESTINATION)
                    continue
                }
                val rule = rules[key]
                val paths = mutableListOf<String>()
                collectBindings(value, paths)
                for (path in paths) {
                    val destination = "$type.$key"
                    if (rule is BaseProfile.PropertyRule.ListBinding || (rule as? BaseProfile.PropertyRule.MediaUrl)?.allowBinding == true) {
                        // A list binding reads a declared array of the scope, a media binding a public or
                        // internal string, absolute or (catalog-gaps) relative inside a list template: the
                        // state stage checks both.
                        if (rule is BaseProfile.PropertyRule.ListBinding && !path.startsWith("/")) return Verdict.of(Finding.BINDING_DESTINATION)
                        continue
                    }
                    if ((rule as? BaseProfile.PropertyRule.BindableText)?.classes != null) {
                        // catalog-range (`Countdown.to`): a declared string of one of the rule's classes, absolute or
                        // relative inside a list template; its class and type are the state stage's. Never private text.
                        if (!path.startsWith("/") && templateScope[id] == null) return Verdict.of(Finding.BINDING_DESTINATION)
                        continue
                    }
                    if (rule == BaseProfile.PropertyRule.ChildList && value is JsonObject) {
                        if (mirrored(path, computed) !in listFields) return Verdict.of(Finding.BINDING_UNDECLARED)
                        continue
                    }
                    if (destination in StateRules.inputDestinations && key !in shown) {
                        // Which path an input may write is the scope's rule (state stage below).
                        if (!path.startsWith("/")) return Verdict.of(Finding.BINDING_DESTINATION)
                        continue
                    }
                    if (destination in BaseProfile.Handle.DESTINATIONS) {
                        // A handle: the SDK-written position of an item of the list it sits in. The SDK
                        // numbers a declared list's items, not those of a list inside them.
                        if (path != BaseProfile.Handle.ITEM_PROPERTY || templateScope[id]?.takeUnless(StatePaths::isNestedList) == null) return Verdict.of(Finding.BINDING_DESTINATION)
                        continue
                    }
                    if (destination !in BaseProfile.privateTextDestinations) return Verdict.of(Finding.BINDING_DESTINATION)
                    if (path.startsWith("/") && path in fillPaths) {
                        if (destination !in BaseProfile.Fills.destinations) return Verdict.of(Finding.BINDING_DESTINATION)
                    } else if (path.startsWith("/") && (path in recordPaths || BaseProfile.mounts.any { path.startsWith("$it/") })) {
                        continue
                    } else if (path.startsWith("/")) {
                        // A displayed input's path is declared by its scope (the state stage's).
                        if (declaredPaths[path] != BindingType.TEXT && key !in shown) return Verdict.of(Finding.BINDING_UNDECLARED)
                    } else if (path !in (templateScope[id]?.let(itemFields::get) ?: emptySet())) {
                        return Verdict.of(Finding.BINDING_UNDECLARED)
                    }
                }
            }
        }
        actionFinding(components, templateScope, flow, actions)?.let { return Verdict.of(it) }
        // An account event's typed paths are string leaves the surface's own scope has the person write,
        // of a class that may be typed and sent (never secret or device-only).
        for (path in AccountEvents.paths(components.values.toList())) {
            val node = StatePaths.nodeAt(surfaceSchema, path)
            if (node == null || node["type"].asString() != "string" || StatePaths.writerOf(node) != Writer.USER ||
                StatePaths.classOf(node) in NEVER_TYPED
            ) {
                return Verdict.of(Finding.ACCOUNT_PATH)
            }
        }
        deviceFinding(components, surfaceSchema, templateScope)?.let { return Verdict.of(it) }
        StateRules.bindingFinding(
            scopes,
            envelope.surfaceId,
            components.values.toList(),
            envelope.bindings.map { it.dataPath } + fillPaths.sorted(),
        )?.let { return Verdict.of(it) }
        return Verdict.ACCEPTED
    }

    // -- visible ----------------------------------------------------------------------------------

    /** Whether `visible` stands on `root`, or on a direct child of a parent that goes by position ([positionalParents]). */
    private fun visibleMisplaced(components: Map<String, JsonObject>): Boolean {
        fun conditional(id: String) = components[id]?.containsKey(BaseProfile.VISIBLE) == true
        if (conditional(BaseProfile.ROOT_COMPONENT_ID)) return true
        return components.values.any { component ->
            component["component"].asString() in positionalParents && CatalogRefs.listed(component).any(::conditional)
        }
    }

    /**
     * Parents a hidden child would break (conditional-display): a `List` announces its children's
     * count and its `empty` would never show, a `Grid` chunks them into columns, a `Carousel` counts
     * slides, and a connected `ButtonGroup` rounds its first and last by index, so a hidden end leaves
     * the next button's squared corner at the group's end.
     */
    private val positionalParents = setOf("List", "Grid", "Carousel", "ButtonGroup")

    // -- actions ----------------------------------------------------------------------------------

    /**
     * A declared action carries exactly its declared context: an item action the handle position,
     * inside the template of its list, a load action none (`BINDING_DESTINATION`). A navigate carries
     * a handle exactly when the active [flow] declares one for its route, from the list that handle
     * names (`FLOW_HANDLE`). A route the flow lacks is left to the tap, which refuses it. The names,
     * surfaces and effect classes were checked with the message shape.
     */
    private fun actionFinding(components: Map<String, JsonObject>, templateScope: Map<String, String>, flow: FlowDocument?, actions: DeclaredActions): Finding? {
        for ((id, component) in components) for (action in CatalogRefs.actions(component)) {
            val event = (action as? JsonObject)?.get("event") as? JsonObject ?: continue
            val context = event["context"] as? JsonObject
            val name = event["name"].asString()
            if (name == BaseProfile.NAVIGATE_EVENT) {
                val target = flow?.routes?.get(context?.get("route").asString()) ?: continue
                val handle = target.handle
                if ((handle == null) != (context?.containsKey("position") != true)) return Finding.FLOW_HANDLE
                if (handle != null && templateScope[id] != handle.list) return Finding.FLOW_HANDLE
                continue
            }
            val declared = name?.let(actions::get) ?: continue
            when (declared.target) {
                ActionTarget.LOAD -> if (!context.isNullOrEmpty()) return Finding.BINDING_DESTINATION
                ActionTarget.ITEM -> {
                    if (context?.keys != setOf("position") || !isHandlePosition(context["position"])) return Finding.BINDING_DESTINATION
                    if (templateScope[id] != declared.list) return Finding.BINDING_DESTINATION
                }
            }
        }
        return null
    }

    /** Whether the scope node at a binding's data path has the shape its type resolves to. */
    private fun bindingShapeHolds(node: JsonObject?, type: BindingType): Boolean = when (type) {
        BindingType.TEXT -> node?.get("type").asString() == "string"
        BindingType.RECORD -> node?.get("type").asString() == "object"
        BindingType.RECORD_LIST -> node?.get("type").asString() == "array" && (node?.get("items") as? JsonObject)?.get("type").asString() == "object"
    }

    /** The properties a binding may read of a record or of a list's items: those the server writes, not an item's position. */
    private fun serverProperties(node: JsonObject?): Set<String> {
        val holder = if (node?.get("type").asString() == "array") node?.get("items") as? JsonObject else node
        val properties = holder?.get("properties") as? JsonObject ?: return emptySet()
        return properties.filterValues { (it as? JsonObject)?.let(StatePaths::writerOf) == Writer.SERVER }.keys
    }

    // -- fill slots -------------------------------------------------------------------------------

    /**
     * Fill descriptors within the profile, and exactly one string update per declared slot. A fill
     * never touches a private value: its path is under the fill prefix and apart from every binding
     * path; the state stage keeps it off every path the
     * person writes.
     */
    private fun fillsValid(envelope: CompositionEnvelope, updates: List<JsonObject>): Boolean {
        if (envelope.fills.size > BaseProfile.Fills.MAX_SLOTS) return false
        val protected = envelope.bindings.map { it.dataPath }
        val limits = mutableMapOf<String, Int>()
        for (fill in envelope.fills) {
            val path = fill.dataPath
            if (!path.startsWith(BaseProfile.Fills.PATH_PREFIX) ||
                '/' in path.removePrefix(BaseProfile.Fills.PATH_PREFIX) ||
                fill.maxLength > BaseProfile.Fills.MAX_LENGTH ||
                path in limits ||
                protected.any { overlaps(path, it) }
            ) {
                return false
            }
            limits[path] = fill.maxLength
        }
        val written = mutableSetOf<String>()
        for (update in updates) {
            val target = update["path"].asString() ?: return false
            val value = update["value"].asString() ?: return false
            val limit = limits[target] ?: return false
            if (!written.add(target) || value.isEmpty() || codePoints(value) > limit) return false
        }
        return written == limits.keys
    }

    /** Two JSON pointers overlap when one equals or contains the other. */
    private fun overlaps(a: String, b: String) = a == b || a.startsWith("$b/") || b.startsWith("$a/")

    /** Length in code points, as the server counts it (a surrogate pair is one character). */
    private fun codePoints(value: String): Int =
        value.length - (1 until value.length).count { value[it].isLowSurrogate() && value[it - 1].isHighSurrogate() }

    // -- message shape ----------------------------------------------------------------------------

    /**
     * The A2UI 1.0 message shape (a2ui-1-0). The function-call messages (`callRendererFunction`,
     * `agentFunctionResponse`) are not among [messageKinds], so they are refused here, as is any key
     * the v0.9 wire the device draws through cannot say ([saysOnlyWhatV09Can]). A `createSurface`'s
     * `components`, `dataModel` and `metadata` are well formed and refused by the surface rules; it
     * has no `theme` in 1.0. An `updateDataModel` always carries `value` (null deletes).
     */
    private fun isWellFormedMessage(message: JsonObject, surfaceId: String, actions: DeclaredActions): Boolean {
        val kinds = message.keys.filter { it in messageKinds }
        if (kinds.size != 1 || message.keys.any { it != "version" && it !in messageKinds }) return false
        if (!saysOnlyWhatV09Can(message)) return false
        val body = message[kinds.single()] as? JsonObject ?: return false
        return when (kinds.single()) {
            "createSurface" -> body.keys.all { it in setOf("surfaceId", "catalogId", "sendDataModel") || it in surfaceExtras } &&
                body["surfaceId"].asString() != null && body["catalogId"].asString() != null &&
                (body["sendDataModel"] == null || (body["sendDataModel"] as? JsonPrimitive)?.booleanOrNull != null) &&
                (body["components"] == null || (body["components"] as? JsonArray)?.takeIf { it.isNotEmpty() }?.all { isWellFormedComponent(it, surfaceId, actions) } == true) &&
                (body["dataModel"] == null || body["dataModel"] is JsonObject) &&
                (body["metadata"] == null || body["metadata"] is JsonObject)
            "updateComponents" -> body.keys.all { it in setOf("surfaceId", "components") } &&
                body["surfaceId"].asString() != null &&
                (body["components"] as? JsonArray)?.takeIf { it.isNotEmpty() }?.all { isWellFormedComponent(it, surfaceId, actions) } == true
            "updateDataModel" -> body.keys.all { it in setOf("surfaceId", "path", "value") } && "value" in body && body["surfaceId"].asString() != null
            "deleteSurface" -> body.keys == setOf("surfaceId") && body["surfaceId"].asString() != null
            else -> false
        }
    }

    /** What a 1.0 `createSurface` may carry that this profile refuses (a2ui-1-0; `SURFACE_RULES`). */
    private val surfaceExtras = setOf("components", "dataModel", "metadata")

    /**
     * Whether every object in [value] keeps to what the v0.9 wire the device draws through can say
     * (a2ui-1-0): the only `@` keys are a binding's `@path` and a call's `@call`. An escaped `@@` key (a
     * plain key that starts with `@`), and a component's `@accessibility`, `@checks`, `@catalogId` or
     * `@metadata` anywhere the allowlist would not already refuse them, have no v0.9 form; a call to
     * `@index` is a `FUNCTION_UNKNOWN` (no catalog function has that name).
     */
    private fun saysOnlyWhatV09Can(value: JsonElement): Boolean = when (value) {
        is JsonObject -> value.keys.all { !it.startsWith("@") || it == A2ui.PATH || it == A2ui.CALL } && value.values.all(::saysOnlyWhatV09Can)
        is JsonArray -> value.all(::saysOnlyWhatV09Can)
        else -> true
    }

    private fun isWellFormedComponent(element: JsonElement, surfaceId: String, actions: DeclaredActions): Boolean {
        val component = element as? JsonObject ?: return false
        val id = component["id"].asString() ?: return false
        if (!BaseProfile.componentIdPattern.matches(id)) return false
        val type = component["component"].asString() ?: return false
        val rule = BaseProfile.components[type] ?: return false
        if (!component.keys.all { it == "id" || it == "component" || it in rule.properties }) return false
        if (!rule.required.all { it in component }) return false
        // style-vocabulary: `atLeastOne` is a required property with an alternative (a Row's children, or its style), judged as one.
        if (BaseProfile.crossRules.any { it is BaseProfile.CrossRule.AtLeastOne && it.component == type && it.properties.none(component::containsKey) }) return false
        val shown = BaseProfile.displayedInputs(component)
        return rule.properties.all { (key, propertyRule) ->
            val value = component[key] ?: return@all true
            when {
                key in shown -> isPathBinding(value, allowRelative = true)
                else -> entries(type, key, value).all { literalExtension(type, key, it) || isValidProperty(it, propertyRule, surfaceId, actions) }
            }
        }
    }

    // -- per-size maps (window-size) --------------------------------------------------------------

    /**
     * A per-size map on a property the catalog does not mark sizeable (`SIZE_MAP_UNSUPPORTED`), named
     * by component and property where the platform's validator reports it; the device's verdict carries
     * the code only. The values inside a sizeable property's map are checked as its ordinary values.
     */
    private fun sizeMapFinding(message: JsonObject): Finding? {
        val list = (message["updateComponents"] as? JsonObject)?.get("components") as? JsonArray ?: return null
        for (component in list.filterIsInstance<JsonObject>()) {
            val type = component["component"].asString() ?: continue
            for ((key, value) in component) {
                if (key != "id" && key != "component" && SizeMaps.isMap(value) && !SizeMaps.sizeable(type, key)) return Finding.SIZE_MAP_UNSUPPORTED
            }
        }
        return null
    }

    /** The ordinary values a property holds: each entry of a sizeable property's size map, else the value itself. */
    private fun entries(type: String, key: String, value: JsonElement): Collection<JsonElement> =
        if (SizeMaps.sizeable(type, key) && SizeMaps.isMap(value)) (value as JsonObject).values else listOf(value)

    /** `"auto"` where the catalog allows it (`Grid.columns`, window-size): as many columns as the pack's minimum item width allows. */
    private fun literalExtension(type: String, key: String, value: JsonElement): Boolean =
        "$type.$key" in BaseProfile.autoDestinations && value.asString() == BaseProfile.AUTO_COLUMNS

    private fun isValidProperty(value: JsonElement, rule: BaseProfile.PropertyRule, surfaceId: String, actions: DeclaredActions): Boolean = when (rule) {
        is BaseProfile.PropertyRule.Enum -> value.asString()?.let { it in rule.values } ?: (rule.allowBinding && isPathBinding(value, allowRelative = true))
        is BaseProfile.PropertyRule.BindableText ->
            value.asString()?.let { it.length in rule.minLength..rule.maxLength && (rule.pattern == null || pattern(rule.pattern).matches(it)) }
                ?: (isPathBinding(value, allowRelative = true) || (rule.allowCall && Expressions.isCall(value)))
        is BaseProfile.PropertyRule.LiteralString ->
            value.asString()?.let { it.length in rule.minLength..rule.maxLength && (rule.pattern == null || pattern(rule.pattern).matches(it)) } ?: false
        is BaseProfile.PropertyRule.Number -> isNumber(value, rule.minimum, rule.maximum, rule.integer)
        is BaseProfile.PropertyRule.DynamicNumber ->
            isNumber(value, rule.minimum, rule.maximum, rule.integer) || isPathBinding(value, allowRelative = true)
        BaseProfile.PropertyRule.Flag -> isBoolean(value)
        is BaseProfile.PropertyRule.DynamicBoolean ->
            isBoolean(value) || isPathBinding(value, allowRelative = true) || (rule.allowCall && Expressions.isCall(value))
        is BaseProfile.PropertyRule.MediaUrl ->
            value.asString()?.let { media.problem(it, rule.sources) == null } ?: (rule.allowBinding && isPathBinding(value, allowRelative = true))
        BaseProfile.PropertyRule.Icon -> value.asString()?.let(BaseProfile::isIconName) == true
        is BaseProfile.PropertyRule.ObjectList -> if (value is JsonObject) rule.allowBinding && isLeafBinding(value, BaseProfile.OPTIONS_KEYS) else (value as? JsonArray)?.let { items ->
            items.size in rule.minItems..rule.maxItems && items.all { item ->
                val entry = item as? JsonObject ?: return@all false
                entry.keys.all { it in rule.fields } && rule.required.all { it in entry } &&
                    entry.all { (field, v) -> isValidProperty(v, rule.fields.getValue(field), surfaceId, actions) }
            }
        } ?: false
        is BaseProfile.PropertyRule.ListBinding ->
            if (rule.leaves.isEmpty()) isPathBinding(value, allowRelative = false) else value is JsonObject && isLeafBinding(value, rule.leaves.toSet())
        BaseProfile.PropertyRule.ComponentId -> value.asString()?.let(BaseProfile.componentIdPattern::matches) ?: false
        BaseProfile.PropertyRule.Weight -> (value as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.let { it > 0 && it <= 10 } ?: false
        BaseProfile.PropertyRule.ChildList -> when (value) {
            // child-list-uncapped: any number of children, bounded by the download and the depth alone.
            is JsonArray -> value.isNotEmpty() &&
                value.all { it.asString()?.let(BaseProfile.componentIdPattern::matches) ?: false }
            is JsonObject -> value.keys == setOf("componentId", "path") &&
                value["componentId"].asString()?.let(BaseProfile.componentIdPattern::matches) == true &&
                value["path"].asString()?.let { BaseProfile.absolutePathPattern.matches(it) || BaseProfile.relativePathPattern.matches(it) } == true
            else -> false
        }
        BaseProfile.PropertyRule.Action -> isAllowedAction(value, surfaceId, actions)
        is BaseProfile.PropertyRule.InputBinding -> isPathBinding(value, allowRelative = false)
        // catalog-range: a literal object of optional kinded fields (`ListItem.swipe`), never a binding.
        is BaseProfile.PropertyRule.Object -> value is JsonObject && A2ui.PATH !in value && A2ui.CALL !in value &&
            value.keys.all { it in rule.fields } && value.all { (field, v) -> isValidProperty(v, rule.fields.getValue(field), surfaceId, actions) }
        // style-vocabulary: the catalog's own definition decides; a binding, a call or a size map is no key of it.
        is BaseProfile.PropertyRule.Style -> StyleSchema.accepts(rule.def, value)
    }

    private val patterns = HashMap<String, Regex>()
    private val patternsLock = CoreLock()

    private fun pattern(source: String): Regex = patternsLock.withLock { patterns.getOrPut(source) { Regex(source) } }

    /** The media rule the validator applies; the same one the loader applies at request time. */
    private val media: MediaPolicy get() = MediaPolicy.DEFAULT

    private fun isNumber(value: JsonElement, minimum: Double?, maximum: Double?, integer: Boolean): Boolean {
        val number = (value as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull ?: return false
        return (!integer || number == floor(number) && !number.isInfinite()) &&
            (minimum == null || number >= minimum) && (maximum == null || number <= maximum)
    }

    private fun isBoolean(value: JsonElement): Boolean = (value as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull != null

    /**
     * An event is a built-in or an active declared action (generic-actions), under an effect class
     * this build honours. Refresh and back carry no context; navigate carries a literal route and at
     * most the handle position `{"@path": "position"}`. A declared action is checked for its surface
     * here and for its exact context with the other actions; a record field can never ride along. A
     * local action is a `functionCall` to one of [LocalActions.names], and makes no request
     * (expressions-and-local-actions).
     */
    private fun isAllowedAction(value: JsonElement, surfaceId: String, actions: DeclaredActions): Boolean {
        val action = value as? JsonObject ?: return false
        if (action.keys == setOf("functionCall")) return LocalActions.check(action["functionCall"]) == null
        val event = action["event"] as? JsonObject ?: return false
        if (action.keys != setOf("event")) return false
        val name = event["name"].asString() ?: return false
        val context = event["context"] as? JsonObject
        return when (name) {
            BaseProfile.REFRESH_EVENT, BaseProfile.BACK_EVENT -> event.keys == setOf("name")
            BaseProfile.NAVIGATE_EVENT -> {
                event.keys == setOf("name", "context") && context != null &&
                    (context.keys == setOf("route") || (context.keys == setOf("route", "position") && isHandlePosition(context["position"]))) &&
                    context["route"].asString()?.let(BaseProfile.routePattern::matches) == true
            }
            in AccountEvents.names -> {
                // account-events: literal strings only, exactly the method's keys; a `@path` object is no string.
                if (event.keys != setOf("name") && event.keys != setOf("name", "context")) return false
                val literals = context.orEmpty().mapValues { (_, v) -> (v as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return false }
                AccountEvents.read(name, literals) != null
            }
            // device-capabilities: the shape here; the context against the table and the surface's scope in [deviceFinding].
            in DeviceEvents.names -> event.keys == setOf("name", "context") && context != null
            else -> {
                val declared = actions[name] ?: return false
                surfaceId in declared.surfaces && declared.effect in BaseProfile.honouredEffects &&
                    (declared.effect != BaseProfile.Effect.CONSEQUENTIAL || declared.confirmation != null) &&
                    setOf("name", "context").containsAll(event.keys) && (event["context"] == null || context != null)
            }
        }
    }

    private fun isHandlePosition(value: JsonElement?): Boolean =
        A2ui.path(value) == BaseProfile.Handle.ITEM_PROPERTY

    /**
     * A leaf binding (catalog-gaps): `{"@path": list, <key>: leaf, …}` with exactly [keys] beside the
     * path (an options binding's `label` and `value`, a date list's `date`), the path absolute and each
     * leaf a property name. Its scope rule is the state stage's.
     */
    private fun isLeafBinding(value: JsonObject, keys: Set<String>): Boolean {
        if (value.keys != keys + A2ui.PATH) return false
        val path = value[A2ui.PATH].asString() ?: return false
        return BaseProfile.absolutePathPattern.matches(path) && keys.all { value[it].asString()?.let(ITEM_LEAF::matches) == true }
    }

    private val ITEM_LEAF = Regex("^[A-Za-z][A-Za-z0-9_-]*$")

    private fun isPathBinding(value: JsonElement, allowRelative: Boolean): Boolean {
        val path = A2ui.path(value) ?: return false
        return BaseProfile.absolutePathPattern.matches(path) || (allowRelative && BaseProfile.relativePathPattern.matches(path))
    }

    // -- function calls ---------------------------------------------------------------------------

    /**
     * The function-call finding of a message, before its shape is checked, so a call gets its own
     * code: in an event's context `FUNCTION_IN_EVENT`; as an action, the local-action check; in a
     * property that takes calls, the static check, and for `visible` a function that can return a
     * boolean (`FUNCTION_ARGS` otherwise); anywhere else `BINDING_DESTINATION`.
     */
    private fun callFinding(message: JsonObject): Finding? {
        val list = (message["updateComponents"] as? JsonObject)?.get("components") as? JsonArray ?: return null
        for (component in list.filterIsInstance<JsonObject>()) {
            val type = component["component"].asString() ?: continue
            val rules = BaseProfile.components[type]?.properties
            for ((key, value) in component) {
                if (key == "id" || key == "component") continue
                when (val rule = rules?.get(key) ?: if (key == "action") BaseProfile.PropertyRule.Action else null) {
                    BaseProfile.PropertyRule.Action -> actionCallFinding(value)?.let { return it }
                    is BaseProfile.PropertyRule.ObjectList, is BaseProfile.PropertyRule.Object -> itemCallFinding(value, rule)?.let { return it }
                    else -> for (entry in entries(type, key, value)) when {
                        !Expressions.containsCall(entry) -> Unit
                        "$type.$key" !in BaseProfile.callDestinations || !Expressions.isCall(entry) -> return Finding.BINDING_DESTINATION
                        else -> {
                            Expressions.check(entry)?.let { return finding(it) }
                            if (key == BaseProfile.VISIBLE && !Expressions.mayReturnBoolean(entry)) return Finding.FUNCTION_ARGS
                        }
                    }
                }
            }
        }
        return null
    }

    /**
     * The call finding inside an item list's or an object's members (catalog-range: swipe actions too): an
     * item's action is checked as a component's, a local action included, as the device has taken a Menu
     * item's since base@9 (the authoring path refuses one there; seam note 18); a call anywhere else in an
     * item is out of place.
     */
    private fun itemCallFinding(value: JsonElement, rule: BaseProfile.PropertyRule): Finding? {
        val (fields, entries) = when (rule) {
            is BaseProfile.PropertyRule.ObjectList -> rule.fields to (value as? JsonArray ?: return null).filterIsInstance<JsonObject>()
            is BaseProfile.PropertyRule.Object -> rule.fields to listOfNotNull(value as? JsonObject)
            else -> return null
        }
        for (entry in entries) for ((field, member) in entry) {
            when (val inner = fields[field]) {
                BaseProfile.PropertyRule.Action -> actionCallFinding(member)?.let { return it }
                is BaseProfile.PropertyRule.ObjectList, is BaseProfile.PropertyRule.Object -> itemCallFinding(member, inner)?.let { return it }
                else -> if (Expressions.containsCall(member)) return Finding.BINDING_DESTINATION
            }
        }
        return null
    }

    /** An action's call finding: a call in an event's context, or the local-action check of a `functionCall`. */
    private fun actionCallFinding(value: JsonElement): Finding? {
        val action = value as? JsonObject ?: return null
        return when {
            "event" in action -> Finding.FUNCTION_IN_EVENT.takeIf { Expressions.containsCall(action["event"]) }
            "functionCall" in action -> {
                if (action.keys != setOf("functionCall")) return Finding.FUNCTION_ARGS
                LocalActions.check(action["functionCall"])?.let(::finding)
            }
            else -> null
        }
    }

    private fun finding(code: String): Finding = Finding.valueOf(code)

    /** The declared list a computed list [path] mirrors (its `filter`, `sort` or `take` source), else [path]. */
    fun mirrored(path: String, computed: Map<String, JsonElement>): String {
        var expression = computed[path] ?: return path
        while (Expressions.isCall(expression)) expression = ((expression as JsonObject)["args"] as? JsonObject)?.get("list") ?: return path
        return A2ui.path(expression) ?: path
    }

    // -- device events (device-capabilities) -------------------------------------------------------

    /**
     * The first device event among [components]' actions whose context is not what the base profile's
     * `deviceEvents` table takes on this surface: `EVENT_CONTEXT`, `DEVICE_CONTEXT` or `DEVICE_TARGET`.
     */
    private fun deviceFinding(components: Map<String, JsonObject>, surfaceSchema: JsonObject?, templateScope: Map<String, String>): Finding? {
        for ((id, component) in components) for (action in CatalogRefs.actions(component)) {
            val event = (action as? JsonObject)?.get("event") as? JsonObject ?: continue
            val name = event["name"].asString()?.takeIf { it in DeviceEvents.names } ?: continue
            DeviceEvents.contextFinding(name, event["context"] as? JsonObject, surfaceSchema)?.let { return it }
            // base-reach: a row's value is the tapped row's, so the button stands in that list.
            val list = DeviceEvents.rowList(name, event["context"] as? JsonObject)
            if (list != null && templateScope[id] != list) return Finding.DEVICE_CONTEXT
        }
        return null
    }

    private fun isDeviceEvent(value: JsonObject): Boolean =
        ((value["event"] as? JsonObject)?.get("name")).asString() in DeviceEvents.names

    // -- graph helpers ----------------------------------------------------------------------------

    private fun collectBindings(value: JsonElement, out: MutableList<String>) {
        when (value) {
            is JsonObject -> {
                // A call's paths are checked against the scopes in the state stage.
                if (Expressions.isCall(value)) return
                // A device event's context holds literal paths, judged by [deviceFinding]; a binding there is its finding.
                if (isDeviceEvent(value)) return
                val path = A2ui.path(value)
                if (path != null) out += path else value.values.forEach { collectBindings(it, out) }
            }
            is JsonArray -> value.forEach { collectBindings(it, out) }
            else -> Unit
        }
    }

    private fun JsonElement?.asString(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
}
