package com.orchel.core.state

import com.orchel.core.plugin.DeviceEvents

import com.orchel.core.protocol.A2ui
import com.orchel.core.expr.Expressions
import com.orchel.core.expr.LocalActions
import com.orchel.core.profile.Finding
import com.orchel.core.profile.CatalogRefs
import com.orchel.core.profile.BaseProfile
import com.orchel.core.profile.ValueType
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * One profile's device scopes at one scope-schema version: a surface scope per surface, one flow
 * scope, the session and the app scope (state-scopes-and-flow). Mirrors `ScopeSet` in
 * `orchel_contracts/state.py`; the two answer the same lookups with the same codes.
 */
class ScopeSet(val version: Int, val scopes: Map<String, ScopeSchema>) {
    /** The first surface scope of each surface, and the first scope of each kind: a lookup costs the same however many screens the app has. */
    private val bySurface: Map<String?, ScopeSchema> by lazy {
        buildMap { for (scope in scopes.values) if (scope.kind == ScopeKind.SURFACE && scope.surface !in this) put(scope.surface, scope) }
    }
    private val byKind: Map<ScopeKind, ScopeSchema> by lazy {
        buildMap { for (scope in scopes.values) if (scope.kind !in this) put(scope.kind, scope) }
    }

    fun surface(surfaceId: String): ScopeSchema? = bySurface[surfaceId]

    fun ofKind(kind: ScopeKind): ScopeSchema? = byKind[kind]

    /** The schema node an absolute [path] names for [surfaceId], and whether it is under a mount. */
    fun lookup(surfaceId: String, path: String): Lookup {
        for ((mount, kind) in MOUNTS) {
            if (path == mount || path.startsWith("$mount/")) {
                return Lookup(StatePaths.nodeAt(ofKind(kind)?.schema, path.removePrefix(mount)), mounted = true)
            }
        }
        return Lookup(StatePaths.nodeAt(surface(surfaceId)?.schema, path), mounted = false)
    }

    data class Lookup(val node: JsonObject?, val mounted: Boolean)

    /**
     * The declared list a computed list [path] of [surfaceId]'s scope mirrors (catalog-gaps): the
     * source of its chain of `filter`, `sort` and `take`, a list of the same scope that is not
     * computed and whose items declare the same properties; null when [path] is no such list.
     * Mirrors `computed_list_mirrors` in `orchel_contracts/expressions.py`.
     */
    fun mirroredList(surfaceId: String, path: String): String? {
        val scope = surface(surfaceId) ?: return null
        var expression = scope.computed[path] ?: return null
        val own = StatePaths.nodeAt(scope.schema, path)?.takeIf { it.string("type") == "array" } ?: return null
        var calls = 0
        while (Expressions.isCall(expression)) {
            val call = expression as JsonObject
            if ((call[A2ui.CALL] as? JsonPrimitive)?.content !in Expressions.listMirrors) return null
            expression = (call["args"] as? JsonObject)?.get("list") ?: return null
            calls++
        }
        val source = A2ui.path(expression)?.takeIf { calls > 0 && it.startsWith("/") && !scope.isComputed(it) } ?: return null
        val target = StatePaths.nodeAt(scope.schema, source)?.takeIf { it.string("type") == "array" } ?: return null
        fun names(list: JsonObject) = ((list["items"] as? JsonObject)?.get("properties") as? JsonObject)?.keys.orEmpty()
        return source.takeIf { names(own) == names(target) }
    }

    /** Whether [path] is, or is under, a computed node of [surfaceId]'s scope. */
    fun isComputed(surfaceId: String, path: String): Boolean =
        surface(surfaceId)?.computed?.keys?.any { path == it || path.startsWith("$it/") } == true

    companion object {
        /** No bundle is active: no path is declared, and every definition is refused. */
        val NONE = ScopeSet(0, emptyMap())
        /** Mount point -> the scope it projects, read-only, into every surface's data model. */
        val MOUNTS: Map<String, ScopeKind> = linkedMapOf(
            "/_flow" to ScopeKind.FLOW,
            "/_session" to ScopeKind.SESSION,
            "/_app" to ScopeKind.APP,
        )

        /**
         * The scopes of a profile as one set, or null when they do not form one: every scope at
         * [version], one flow, one session and one app scope, and one scope per surface. [lacking] as
         * [ScopeSchema.parse] takes it.
         */
        fun of(version: Int, raw: Collection<JsonObject>, lacking: Set<String> = emptySet()): ScopeSet? {
            val parsed = raw.map { ScopeSchema.parse(it, lacking) ?: return null }
            if (parsed.any { it.version != version }) return null
            for (kind in listOf(ScopeKind.FLOW, ScopeKind.SESSION, ScopeKind.APP)) {
                if (parsed.count { it.kind == kind } != 1) return null
            }
            val surfaces = parsed.mapNotNull { it.surface }
            if (surfaces.size != surfaces.toSet().size || parsed.map { it.id }.toSet().size != parsed.size) return null
            return ScopeSet(version, parsed.associateBy { it.id })
        }
    }
}

/**
 * The state stage of profile validation (FR-K-19, FR-K-20): every path a definition binds is
 * declared by its surface's scope or under a mount, a two-way input binds only a path the user
 * writes, and server data (bindings and fills) never lands on a mount or a user's draft. Mirrors
 * `binding_finding` in `orchel_contracts/state.py`.
 */
object StateRules {
    /** Destinations that write what the person enters back into the data model: every two-way input (catalog-base-components). */
    val inputDestinations: Set<String> get() = BaseProfile.TwoWay.destinations.keys

    /**
     * Whether a scope [node] holds a [valueType]: a string, boolean or number leaf (an integer leaf is
     * a number), or for a string list an array of string leaves. Mirrors `value_type_matches`.
     */
    fun valueTypeMatches(node: JsonObject?, valueType: ValueType): Boolean {
        if (node == null) return false
        return when (valueType) {
            ValueType.STRING_LIST -> node.string("type") == "array" && (node["items"] as? JsonObject)?.string("type") == "string"
            ValueType.STRING -> node.string("type") == "string"
            ValueType.BOOLEAN -> node.string("type") == "boolean"
            ValueType.NUMBER -> node.string("type") in setOf("number", "integer")
        }
    }

    /** The first state finding of a definition for [surfaceId], or null. [dataPaths] are server-written. */
    fun bindingFinding(scopes: ScopeSet, surfaceId: String, components: List<JsonObject>, dataPaths: List<String>): Finding? {
        if (scopes.surface(surfaceId) == null) return Finding.STATE_UNDECLARED
        for (bound in boundPaths(components)) {
            val absolute = when {
                bound.path.startsWith("/") -> bound.path
                bound.list != null -> "${bound.list}/*/${bound.path}"
                else -> return Finding.STATE_UNDECLARED
            }
            val (node, mounted) = scopes.lookup(surfaceId, absolute)
            if (node == null) return Finding.STATE_UNDECLARED
            val valueType = BaseProfile.TwoWay.destinations[bound.destination]
            if (valueType != null) {
                // A list of strings is an array node; its leaves name the writer. An input that only shows the value takes any writer.
                val leaf = if (node.string("type") == "array") node["items"] as? JsonObject ?: node else node
                if (!bound.displayed && (mounted || StatePaths.writerOf(leaf) != Writer.USER)) return Finding.STATE_WRITER
                // catalog-gaps: a single choice may bind one string leaf instead of a list.
                if (!valueTypeMatches(node, valueType) && !(bound.single && valueTypeMatches(node, ValueType.STRING))) return Finding.BINDING_DESTINATION
            }
            if ((bound.property == BaseProfile.VISIBLE || bound.destination in BaseProfile.conditionDestinations) && !bound.inCall && !isCondition(node, bound.path)) {
                return Finding.BINDING_DESTINATION
            }
            // catalog-gaps: a filtered, sorted or shortened copy of a list is ruled as the list it mirrors.
            val listed = (if (bound.leaves != null) scopes.mirroredList(surfaceId, absolute) else null)?.let { scopes.lookup(surfaceId, it).node } ?: node
            serverListFinding(bound, listed, mounted)?.let { return it }
            if (bound.destination in BaseProfile.listDestinations && bound.destination !in BaseProfile.stringListDestinations && !withinRecordsBudget(node)) return Finding.BINDING_DESTINATION
            when (val rule = bound.rule) {
                // catalog-range: a bound enum (`Badge.tone`) reads a string; a value outside the enum draws its default.
                is BaseProfile.PropertyRule.Enum -> if (rule.allowBinding && !bound.inCall && node.string("type") != "string") return Finding.BINDING_DESTINATION
                // catalog-range (`Countdown.to`): a string of one of the property's classes.
                is BaseProfile.PropertyRule.BindableText -> rule.classes?.let { classes ->
                    if (node.string("type") != "string" || StatePaths.classOf(node)?.wire !in classes) return Finding.BINDING_DESTINATION
                }
                // catalog-range: an item's bound `selected` or `enabled` (Menu, ActionSheet, SplitButton) reads a boolean.
                is BaseProfile.PropertyRule.DynamicBoolean -> if (bound.property != BaseProfile.VISIBLE &&
                    bound.destination !in BaseProfile.conditionDestinations && !bound.inCall && node.string("type") != "boolean"
                ) {
                    return Finding.BINDING_DESTINATION
                }
                else -> Unit
            }
            if (bound.destination in BaseProfile.mediaDestinations) {
                // device-capabilities: an Image may show the photo a photo target holds, from the app's own files only.
                if (isDevicePhoto(bound.destination, scopes.surface(surfaceId)?.schema, absolute)) continue
                // catalog-gaps: a string the server writes, never personal: nothing personal reaches a URL.
                if (node.string("type") != "string") return Finding.BINDING_DESTINATION
                if (StatePaths.writerOf(node) != Writer.SERVER) return Finding.STATE_WRITER
                if (StatePaths.classOf(node) !in MEDIA_CLASSES) return Finding.BINDING_DESTINATION
            }
        }
        for (path in localActionPaths(components)) {
            val (node, mounted) = scopes.lookup(surfaceId, path)
            if (node == null) return Finding.STATE_UNDECLARED
            // The person writes it; in a list the SDK may write a member too (a handle's position).
            val writers = StatePaths.leaves(node).map(StatePaths::writerOf).toSet()
            val writable = (!mounted || path.startsWith("$FLOW_MOUNT/")) && Writer.USER in writers && writers.all { it == Writer.USER || it == Writer.SDK }
            if (!writable || scopes.isComputed(surfaceId, path)) return Finding.STATE_WRITER
        }
        // What a local action copies lands where it may be: never in a leaf of a lower class than what it reads.
        for (bound in boundPaths(components)) {
            val target = scopes.lookup(surfaceId, bound.copiedTo ?: continue).node
            val read = if (bound.path.startsWith("/")) bound.path else "${bound.list}/*/${bound.path}"
            if (!StatePaths.mayHold(target, listOf(scopes.lookup(surfaceId, read).node))) return Finding.COMPUTED_CLASS
        }
        for (path in dataPaths) {
            val (node, mounted) = scopes.lookup(surfaceId, path)
            if (node == null) return Finding.STATE_UNDECLARED
            if (mounted || StatePaths.leaves(node).any { StatePaths.writerOf(it) == Writer.USER }) return Finding.STATE_WRITER
        }
        return null
    }

    private const val FLOW_MOUNT = "/_flow"

    /** What a bound image source may be classed (catalog-gaps): public or internal, never personal. */
    private val MEDIA_CLASSES = setOf(DataClass.PUBLIC, DataClass.INTERNAL)

    /**
     * Whether [path] bound at [destination] is the one exception to the media rule (device-capabilities):
     * `Image.url` on the `file` child of a camera or photos target of the surface's own scope, which the
     * renderer resolves from the app's file store and never fetches.
     */
    private fun isDevicePhoto(destination: String, surface: JsonObject?, path: String): Boolean =
        destination == "Image.url" && DeviceEvents.isPhotoFile(surface, path)

    /**
     * catalog-gaps: a leaf binding (options from data, a calendar's dates) reads an absolute, declared
     * list of objects, and a list binding of strings a declared list of strings; both written by the
     * server (`STATE_WRITER` otherwise) and bounded by the records budget (`BINDING_DESTINATION`
     * otherwise). Each leaf a binding names must exist in the items (`STATE_UNDECLARED`), be a string
     * (`BINDING_DESTINATION`) and be the server's (`STATE_WRITER`). A leaf binding over a computed
     * list that mirrors one ([ScopeSet.mirroredList]) is given the mirrored list as [node].
     */
    private fun serverListFinding(bound: BoundPath, node: JsonObject, mounted: Boolean): Finding? {
        val leaves = bound.leaves
        val strings = bound.destination in BaseProfile.stringListDestinations
        if (leaves == null && !strings) return null
        if (!bound.path.startsWith("/") || node.string("type") != "array") return Finding.BINDING_DESTINATION
        if (StatePaths.leaves(node).any { StatePaths.writerOf(it) == Writer.USER }) return Finding.STATE_WRITER
        val items = node["items"] as? JsonObject ?: return Finding.BINDING_DESTINATION
        val max = (node["maxItems"] as? JsonPrimitive)?.content?.toIntOrNull()
        if (max == null || max > BaseProfile.Budgets.PRIVATE_RECORDS) return Finding.BINDING_DESTINATION
        if (leaves != null) {
            if (items.string("type") != "object") return Finding.BINDING_DESTINATION
            val properties = items["properties"] as? JsonObject ?: return Finding.STATE_UNDECLARED
            for (name in leaves) {
                val leaf = properties[name] as? JsonObject ?: return Finding.STATE_UNDECLARED
                if (leaf.string("type") != "string") return Finding.BINDING_DESTINATION
                if (StatePaths.writerOf(leaf) != Writer.SERVER) return Finding.STATE_WRITER
            }
        } else if (items.string("type") != "string") {
            return Finding.BINDING_DESTINATION
        }
        if (StatePaths.leaves(node).any { StatePaths.writerOf(it) != Writer.SERVER }) return Finding.STATE_WRITER
        return null
    }

    /**
     * What a `visible` binds directly (conditional-display): a boolean, of any writer at an absolute
     * path (so a switch's draft can reveal a field), and only a server-written one of a list's item.
     */
    private fun isCondition(node: JsonObject, path: String): Boolean =
        node.string("type") == "boolean" && (path.startsWith("/") || StatePaths.writerOf(node) == Writer.SERVER)

    /** A list binding's target: an array of objects the scope bounds at the records budget or under. */
    fun withinRecordsBudget(node: JsonObject): Boolean {
        val max = (node["maxItems"] as? JsonPrimitive)?.content?.toIntOrNull() ?: return false
        return node.string("type") == "array" && (node["items"] as? JsonObject)?.string("type") == "object" &&
            max <= BaseProfile.Budgets.PRIVATE_RECORDS
    }

    /**
     * The paths components' local actions write (expressions-and-local-actions): each must be
     * declared `user` in the surface's scope or its flow's (through `/_flow`), never a session, app
     * or computed path.
     */
    fun localActionPaths(components: List<JsonObject>): List<String> = components.flatMap { component ->
        CatalogRefs.actions(component).mapNotNull { action -> ((action as? JsonObject)?.get("functionCall") as? JsonObject)?.let(LocalActions::path) }
    }

    /**
     * A `{"@path": ...}` a component binds, at `Component.property`, under the templated list [list] if
     * any, whether a call reads it, and whether it is an input this component only shows.
     */
    data class BoundPath(
        val destination: String,
        val path: String,
        val list: String?,
        val inCall: Boolean = false,
        val displayed: Boolean = false,
        /** A two-way input that may bind one string (catalog-gaps: the component sets `variant`/`selection` so). */
        val single: Boolean = false,
        /**
         * The item leaves a leaf binding names (catalog-gaps): an options binding's label and value,
         * `{"@path", "label", "value"}`, or a date list's date, `{"@path", "date"}`.
         */
        val leaves: List<String>? = null,
        /**
         * The rule of the member that binds it (catalog-range): the property's own, or, inside an item
         * list or an object, the item field's (a Menu item's `selected`, held to a boolean).
         */
        val rule: BaseProfile.PropertyRule? = null,
        /** The path a local action writes the value read here to, itself or as part of an expression; null for every other read. */
        val copiedTo: String? = null,
    ) {
        val property: String get() = destination.substringAfter('.')
    }

    fun boundPaths(components: List<JsonObject>): List<BoundPath> {
        val byId = components.associateBy { it.string("id") }
        val listOf = mutableMapOf<String, String?>()
        val stack = ArrayDeque<Pair<String, String?>>().apply { add("root" to null) }
        while (stack.isNotEmpty()) {
            val (id, within) = stack.removeLast()
            val component = byId[id] ?: continue
            if (id in listOf) continue
            listOf[id] = within
            for (ref in CatalogRefs.refs(component)) stack.add(ref.id to (ref.listPath?.let { StatePaths.listUnder(it, within) } ?: within))
        }
        return buildList {
            fun collect(value: JsonElement, destination: String, within: String?, inCall: Boolean = false, displayed: Boolean = false, single: Boolean = false, rule: BaseProfile.PropertyRule? = null, copiedTo: String? = null) {
                when (value) {
                    is JsonObject -> if (Expressions.isCall(value)) {
                        // Inside `filter`, `sort` and `some`, a relative path reads an item of the list argument.
                        val args = value["args"] as? JsonObject ?: return
                        val items = listBase(args["list"], within)
                        for ((key, arg) in args) {
                            val reader = A2ui.callName(value) in Expressions.itemReaders && key in Expressions.itemArguments
                            val target = copiedTo ?: LocalActions.path(value).takeIf { key == "value" && A2ui.callName(value) in LocalActions.names }
                            collect(arg, destination, if (reader) items else within, inCall = true, rule = rule, copiedTo = target)
                        }
                    } else {
                        val path = A2ui.path(value)
                        val leafKeys = BaseProfile.leafBindings[destination]
                        val leafPath = (value[A2ui.PATH] as? JsonPrimitive)?.takeIf { leafKeys != null && value.keys == leafKeys + A2ui.PATH && it.isString }?.content
                        when {
                            path != null -> add(BoundPath(destination, path, within, inCall, displayed, single, rule = rule, copiedTo = copiedTo))
                            leafPath != null -> add(BoundPath(destination, leafPath, within, leaves = leafKeys.orEmpty().mapNotNull { (value[it] as? JsonPrimitive)?.content }))
                            else -> value.values.forEach { collect(it, destination, within, inCall, displayed, single, rule, copiedTo) }
                        }
                    }
                    is JsonArray -> value.forEach { collect(it, destination, within, inCall, displayed, rule = rule, copiedTo = copiedTo) }
                    else -> Unit
                }
            }
            for (component in components) {
                val id = component.string("id") ?: continue
                val type = component.string("component") ?: continue
                val shown = BaseProfile.displayedInputs(component)
                for ((key, value) in component) {
                    if (key == "id" || key == "component") continue
                    val single = BaseProfile.TwoWay.inputs.firstOrNull { it.component == type && it.property == key }?.takesString(component) == true
                    val rule = BaseProfile.components[type]?.properties?.get(key)
                    fun members(rule: BaseProfile.PropertyRule?, value: JsonElement) {
                        // catalog-range: an item list's or an object's members bind with their own field's rule.
                        val fields = when (rule) {
                            is BaseProfile.PropertyRule.ObjectList -> rule.fields.takeIf { value is JsonArray }
                            is BaseProfile.PropertyRule.Object -> rule.fields.takeIf { value is JsonObject }
                            else -> null
                        }
                        if (fields == null) return collect(value, "$type.$key", listOf[id], displayed = key in shown, single = single, rule = rule)
                        val entries = if (value is JsonArray) value.filterIsInstance<JsonObject>() else listOf(value as JsonObject)
                        for (entry in entries) for ((field, member) in entry) members(fields[field], member)
                    }
                    members(rule, value)
                }
            }
        }
    }

    /** The absolute list a list argument reads, through `filter`, `sort` and `take`, or null. */
    private fun listBase(list: JsonElement?, within: String?): String? {
        var expression = list
        while (Expressions.isCall(expression)) expression = ((expression as JsonObject)["args"] as? JsonObject)?.get("list")
        val path = A2ui.path(expression) ?: return null
        return when {
            path.startsWith("/") -> path
            within != null -> "$within/*/$path"
            else -> null
        }
    }

}
