package com.orchel.core.action

import com.orchel.core.plugin.DeviceEvents
import com.orchel.core.profile.BaseProfile
import com.orchel.core.protocol.FlowDocument
import com.orchel.core.state.DataClass
import com.orchel.core.state.ScopeKind
import com.orchel.core.state.ScopeSet
import com.orchel.core.state.ScopeState
import com.orchel.core.state.StatePaths
import com.orchel.core.state.Writer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

/** What an action names: the surface's committed load, or an item of it by its SDK-written position. */
enum class ActionTarget { LOAD, ITEM }

/**
 * One optimistic effect as declared (generic-actions): applied over confirmed values when a surface
 * reads them, until the trust zone answers. Never stored, never sent.
 */
sealed interface DeclaredEffect {
    /** Add [by] to a number of the session scope. */
    data class Adjust(val path: String, val by: Int) : DeclaredEffect

    /** Add the integer [field] of the targeted item to a number of the session scope, or subtract it when [negate]. */
    data class AdjustByItem(val path: String, val field: String, val negate: Boolean) : DeclaredEffect

    /** Set a value of the session scope. */
    data class Set(val path: String, val value: JsonPrimitive) : DeclaredEffect

    /** Leave the targeted item out of its list. */
    data object HideItem : DeclaredEffect

    /** Set a field of the targeted item. */
    data class SetItem(val field: String, val value: JsonPrimitive) : DeclaredEffect
}

/**
 * What the person typed that an action's request carries: a leaf of the surface scope they write. A
 * [file] argument (app-files) holds a picked file's handle, which never leaves: the file is sent first
 * ([com.orchel.core.files.FileUploads.sendFirst]) and the request carries the id the backend gave it.
 */
data class DeclaredArgument(val path: String, val required: Boolean, val file: Boolean = false)

/** One row of the sheet: the declaration's [label], and the [value] key the trust zone fills. */
data class ConfirmationLine(val label: String, val value: String)

/** The native sheet a consequential action runs through (FR-K-08). Words from the signed declaration; values only from the trust zone. */
data class DeclaredConfirmation(
    val title: String,
    val confirm: String,
    val lines: List<ConfirmationLine>,
    /** The device's owner check (biometrics, else the passcode) before Confirm sends anything (device-capabilities); needs the `biometrics` plugin. */
    val authenticate: Boolean = false,
)

/**
 * A route opened on success; [reset] pops every route above the stack's first entry first. With
 * [replace] (tab-routes) every entry is popped, the first included, and the route becomes the
 * stack's only entry, its root from then on.
 */
data class DeclaredAfter(val route: String, val reset: Boolean, val replace: Boolean = false)

/** One app action as its bundle declares it. Nothing here names an app; every word the person sees is the declaration's. */
data class DeclaredAction(
    val name: String,
    val effect: BaseProfile.Effect,
    val target: ActionTarget,
    /** The surface-scope array holding the item; only for an [ActionTarget.ITEM] action. */
    val list: String? = null,
    val surfaces: Set<String>,
    val undo: Boolean = false,
    val optimistic: List<DeclaredEffect> = emptyList(),
    /** The undo bar's text; for an action with no undo, the notice on success. */
    val applied: String? = null,
    /** The notice for a refusal code; any other code shows the shell's neutral copy. */
    val refused: Map<String, String> = emptyMap(),
    /** What the request carries of what the person typed, by name. */
    val arguments: Map<String, DeclaredArgument> = emptyMap(),
    /** The sheet; a consequential action has one and nothing else may. */
    val confirmation: DeclaredConfirmation? = null,
    /** The route opened on success. */
    val after: DeclaredAfter? = null,
    /** The notice when a required argument is empty and nothing was sent. */
    val incomplete: String? = null,
)

/**
 * A declared action's arguments as the surface scope holds them. They are read when the action is
 * invoked and go in that one call's body, nowhere else: an event carries only the handle position,
 * so a template or a model has nowhere to put a literal.
 */
object ActionArguments {
    /**
     * What [action] carries from [scope], by name. An argument the person left empty is absent, and
     * so is one on a path in [hidden], whose every input is out of the composition
     * (conditional-display, [com.orchel.core.expr.Visibility]): what the person cannot see does not leave.
     */
    fun read(action: DeclaredAction, scope: ScopeState, hidden: Set<String> = emptySet()): Map<String, JsonPrimitive> = buildMap {
        for ((name, argument) in action.arguments) {
            if (argument.path in hidden) continue
            // The bundle's check, again on this path: only what the person writes ever leaves this way.
            val node = StatePaths.nodeAt(scope.schema.schema, argument.path) ?: continue
            if (!mayCarry(scope.schema.schema, argument, node)) continue
            val value = (scope.read(argument.path) as? JsonPrimitive)?.takeIf { it !is JsonNull } ?: continue
            if (value.isString && value.content.isBlank()) continue
            put(name, value)
        }
    }

    /** Whether [arguments], as [read] gave them, hold every argument [action] requires. */
    fun complete(action: DeclaredAction, arguments: Map<String, JsonPrimitive>): Boolean =
        action.arguments.none { (name, argument) -> argument.required && name !in arguments }

    /** The names of [action]'s file arguments: their values are handles, to be sent first and replaced. */
    fun files(action: DeclaredAction): Set<String> = action.arguments.filterValues { it.file }.keys

    /** The paths the action's success clears. */
    fun paths(action: DeclaredAction): List<String> = action.arguments.values.map { it.path }

    /**
     * Whether the leaf [node] of [schema] that [argument] names may be one: one the person writes, or
     * (device-capabilities) one a plugin wrote under its target, never secret or device-only. A picked
     * file's handle is device-only, so only a file argument may name it, since the handle itself stays:
     * a photo's or a document's ([DeviceEvents.isPickedFile]), and of what plugins write nothing else.
     */
    internal fun mayCarry(schema: JsonObject, argument: DeclaredArgument, node: JsonObject): Boolean {
        when (StatePaths.classOf(node)) {
            DataClass.SECRET -> return false
            DataClass.DEVICE_ONLY -> if (!argument.file) return false
            else -> Unit
        }
        return when (StatePaths.writerOf(node)) {
            Writer.USER -> true
            Writer.SDK ->
                if (StatePaths.classOf(node) == DataClass.DEVICE_ONLY) DeviceEvents.isPickedFile(schema, argument.path) else DeviceEvents.writerPlugin(schema, argument.path) != null
            else -> false
        }
    }
}

/**
 * The actions the active bundle declares (`actions.schema.json`; generic-actions). The manifest holds
 * only the built-in events; a template may raise anything else only if it is declared here, for its
 * surface, with the declared context. Mirrors `orchel_contracts/actions.py`: the rule names are the
 * same and carry no value.
 */
class DeclaredActions(val all: Map<String, DeclaredAction>) {
    operator fun get(name: String): DeclaredAction? = all[name]

    /** The item lists this surface's actions name: what its surface shows with the overlays applied. */
    fun listsOf(surfaceId: String): Set<String> =
        all.values.filter { surfaceId in it.surfaces && it.target == ActionTarget.ITEM }.mapNotNullTo(mutableSetOf()) { it.list }

    /**
     * Paths of [surfaceId]'s scope some action names as an argument: they are never kept in saved state. A
     * file's is not one of them (app-files): it holds a handle that says nothing outside this phone, and the
     * name and status beside it are kept, so a restored form still has the file it says it has.
     */
    fun argumentPathsOf(surfaceId: String): Set<String> =
        all.values.filter { surfaceId in it.surfaces }.flatMapTo(mutableSetOf()) { action -> action.arguments.values.filter { !it.file }.map { it.path } }

    /** The routes some action's `after.replace` makes the stack's only entry (tab-routes): a saved stack may start at one. */
    val replaceTargets: Set<String> get() = all.values.mapNotNullTo(mutableSetOf()) { a -> a.after?.takeIf { it.replace }?.route }

    /** The first rule any declaration breaks against [scopes], the [builtIns] and the bundle's [flows], or null. */
    fun problem(scopes: ScopeSet, builtIns: Set<String>, flows: Collection<FlowDocument> = emptyList()): String? {
        for ((name, action) in all) {
            // native-reach: `app.` names the app's own device actions, in this build or a newer one.
            if (name in builtIns || name.startsWith(DeviceEvents.OWN_PREFIX)) return "ACTION_BUILT_IN"
            problemOf(action, scopes, flows)?.let { return it }
        }
        return null
    }

    private fun problemOf(action: DeclaredAction, scopes: ScopeSet, flows: Collection<FlowDocument>): String? {
        if (action.undo && action.effect != BaseProfile.Effect.REVERSIBLE) return "ACTION_UNDO"
        confirmationProblem(action)?.let { return it }
        val items = mutableListOf<JsonObject>()
        for (surface in action.surfaces) {
            val own = scopes.surface(surface) ?: return "ACTION_SURFACE"
            if (action.target != ActionTarget.ITEM) continue
            val listed = StatePaths.nodeAt(own.schema, action.list!!)
            val positioned = StatePaths.nodeAt(own.schema, "${action.list}/*/${BaseProfile.Handle.ITEM_PROPERTY}")
            if (listed?.get("type").text() != "array" || positioned == null) return "ACTION_LIST"
            (listed!!["items"] as? JsonObject)?.let(items::add)
        }
        val isItem = action.target == ActionTarget.ITEM
        for (effect in action.optimistic) {
            when (effect) {
                is DeclaredEffect.Adjust -> sessionProblem(effect.path, scopes, number = true)?.let { return it }
                is DeclaredEffect.Set -> sessionProblem(effect.path, scopes, number = false)?.let { return it }
                is DeclaredEffect.AdjustByItem -> {
                    sessionProblem(effect.path, scopes, number = true)?.let { return it }
                    if (!isItem) return "ACTION_ITEM_EFFECT"
                    if (items.any { item -> item.member(effect.field)?.get("type").text() != "integer" }) return "ACTION_ITEM_FIELD"
                }
                is DeclaredEffect.SetItem -> {
                    if (!isItem) return "ACTION_ITEM_EFFECT"
                    if (items.any { item -> item.member(effect.field) == null }) return "ACTION_ITEM_FIELD"
                }
                DeclaredEffect.HideItem -> if (!isItem) return "ACTION_ITEM_EFFECT"
            }
        }
        return argumentProblem(action, scopes) ?: afterProblem(action, flows)
    }

    /** A consequential action has its sheet and no optimistic effect, a sheet is on nothing else, and two lines never name one value. */
    private fun confirmationProblem(action: DeclaredAction): String? {
        val confirmation = action.confirmation
        if (action.effect != BaseProfile.Effect.CONSEQUENTIAL) return if (confirmation != null) "ACTION_CONFIRMATION" else null
        if (confirmation == null || action.optimistic.isNotEmpty()) return "ACTION_CONFIRMATION"
        val values = confirmation.lines.map { it.value }
        return if (values.toSet().size != values.size) "ACTION_CONFIRMATION" else null
    }

    /** Each argument is a scalar the person writes, on every surface the action names, never secret, and device-only for a file alone. */
    private fun argumentProblem(action: DeclaredAction, scopes: ScopeSet): String? {
        for (surface in action.surfaces) {
            val own = scopes.surface(surface)
            for (argument in action.arguments.values) {
                val node = own?.let { argumentNode(it.schema, argument.path) }
                if (own == null || node == null || !ActionArguments.mayCarry(own.schema, argument, node)) return "ACTION_ARGUMENT"
            }
        }
        return null
    }

    /** The scalar [path] names, reached through objects only: never one item of a list. */
    private fun argumentNode(schema: JsonObject, path: String): JsonObject? {
        var node: JsonObject = schema
        for (part in path.split("/").drop(1)) {
            if (node["type"].text() != "object") return null
            node = (node["properties"] as? JsonObject)?.get(part) as? JsonObject ?: return null
        }
        return node.takeIf { it["type"].text() in ARGUMENT_TYPES }
    }

    /** The route opened on success is a flow's, takes no handle, and is reached from every declared surface by an edge, or by popping to the root first. */
    private fun afterProblem(action: DeclaredAction, flows: Collection<FlowDocument>): String? {
        val after = action.after ?: return null
        val flow = flows.firstOrNull { after.route in it.routes }
        if (flow == null || flow.routes.getValue(after.route).handle != null) return "ACTION_AFTER"
        if (after.reset) return null
        val edges = flow.actions.navigate.edges
        val reached = action.surfaces.all { surface -> edges.any { it.to == after.route && flow.routes[it.from]?.surface == surface } }
        return if (reached) null else "ACTION_AFTER"
    }

    private fun sessionProblem(path: String, scopes: ScopeSet, number: Boolean): String? {
        val node = StatePaths.nodeAt(scopes.ofKind(ScopeKind.SESSION)?.schema, path) ?: return "ACTION_SESSION_PATH"
        if (StatePaths.writerOf(node) != Writer.SERVER) return "ACTION_SESSION_PATH"
        if (number && node["type"].text() !in setOf("integer", "number")) return "ACTION_SESSION_PATH"
        return null
    }

    private fun JsonObject.member(field: String): JsonObject? = (this["properties"] as? JsonObject)?.get(field) as? JsonObject

    companion object {
        const val FORMAT = "orchel.actions/1"

        val NONE = DeclaredActions(emptyMap())

        private val NAME = Regex("^[a-z][a-zA-Z0-9]*(\\.[a-z][a-zA-Z0-9]*)+$")
        private val POINTER = Regex("^(/[A-Za-z0-9_]+)+$")
        private val FIELD = Regex("^[a-zA-Z][a-zA-Z0-9_]{0,47}$")
        private val CODE = Regex("^[A-Z][A-Z0-9_]{0,47}$")
        private val ROUTE = Regex("^[a-z][a-zA-Z0-9]{0,31}$")
        private const val COPY_LENGTH = 120
        private const val CONFIRM_LENGTH = 40
        private const val LABEL_LENGTH = 60
        private val ARGUMENT_TYPES = setOf("string", "integer", "number", "boolean")
        private val ACTION_KEYS = setOf("effect", "target", "list", "surfaces", "undo", "optimistic", "arguments", "confirmation", "after", "copy")

        /** The actions of a bundle's declaration [documents], or null when one is malformed or two declare one name. */
        fun parse(documents: Collection<JsonObject>): DeclaredActions? {
            val found = linkedMapOf<String, DeclaredAction>()
            for (document in documents) {
                if (document["actions"].text() != FORMAT) return null
                val declarations = document["declarations"] as? JsonObject ?: return null
                for ((name, declaration) in declarations) {
                    if (!NAME.matches(name) || name in found) return null
                    found[name] = parseAction(name, declaration as? JsonObject ?: return null) ?: return null
                }
            }
            return DeclaredActions(found)
        }

        private fun parseAction(name: String, raw: JsonObject): DeclaredAction? {
            if (!ACTION_KEYS.containsAll(raw.keys)) return null
            val effect = when (raw["effect"].text()) {
                "reversible" -> BaseProfile.Effect.REVERSIBLE
                "consequential" -> BaseProfile.Effect.CONSEQUENTIAL
                else -> return null
            }
            val target = when (raw["target"].text()) {
                "load" -> ActionTarget.LOAD
                "item" -> ActionTarget.ITEM
                else -> return null
            }
            val list = raw["list"]?.let { it.text()?.takeIf(POINTER::matches) ?: return null }
            if ((target == ActionTarget.ITEM) != (list != null)) return null
            val surfaces = (raw["surfaces"] as? JsonArray)?.map { it.text() ?: return null }?.takeIf { it.isNotEmpty() }?.toSet() ?: return null
            val undo = (raw["undo"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull ?: return null
            val optimistic = (raw["optimistic"] ?: JsonArray(emptyList())).let { effects ->
                (effects as? JsonArray)?.map { parseEffect(it as? JsonObject ?: return null) ?: return null } ?: return null
            }
            // The schema's `optimistic: false`: an empty list would hide from the rule that any at all is wrong.
            if (effect == BaseProfile.Effect.CONSEQUENTIAL && "optimistic" in raw && optimistic.isEmpty()) return null
            val arguments = raw["arguments"]?.let { parseArguments(it as? JsonObject ?: return null) ?: return null } ?: emptyMap()
            val confirmation = raw["confirmation"]?.let { parseConfirmation(it as? JsonObject ?: return null) ?: return null }
            val after = raw["after"]?.let { parseAfter(it as? JsonObject ?: return null) ?: return null }
            val copy = raw["copy"]?.let { it as? JsonObject ?: return null } ?: JsonObject(emptyMap())
            if (!setOf("applied", "incomplete", "refused").containsAll(copy.keys)) return null
            val applied = copy["applied"]?.let { it.copyText() ?: return null }
            val incomplete = copy["incomplete"]?.let { it.copyText() ?: return null }
            if (undo && applied == null) return null
            val refused = (copy["refused"] ?: JsonObject(emptyMap())).let { codes ->
                (codes as? JsonObject)?.mapValues { (code, text) ->
                    if (!CODE.matches(code)) return null
                    text.copyText() ?: return null
                } ?: return null
            }
            return DeclaredAction(name, effect, target, list, surfaces, undo, optimistic, applied, refused, arguments, confirmation, after, incomplete)
        }

        private fun parseArguments(raw: JsonObject): Map<String, DeclaredArgument>? {
            if (raw.size !in 1..16) return null
            return raw.mapValues { (name, argument) ->
                if (!FIELD.matches(name)) return null
                val own = argument as? JsonObject ?: return null
                if (own.keys - "file" != setOf("path", "required")) return null
                val path = own["path"].text()?.takeIf(POINTER::matches) ?: return null
                val file = own["file"]?.let { (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.booleanOrNull ?: return null } ?: false
                DeclaredArgument(path, (own["required"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull ?: return null, file)
            }
        }

        private fun parseConfirmation(raw: JsonObject): DeclaredConfirmation? {
            if (!raw.keys.containsAll(setOf("title", "confirm", "lines")) || !setOf("title", "confirm", "lines", "authenticate").containsAll(raw.keys)) return null
            val authenticate = raw["authenticate"]?.let { (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.booleanOrNull ?: return null } ?: false
            val lines = (raw["lines"] as? JsonArray)?.takeIf { it.size in 1..8 }?.map { line ->
                val own = line as? JsonObject ?: return null
                if (own.keys != setOf("label", "value")) return null
                ConfirmationLine(
                    own["label"].text()?.takeIf { it.length in 1..LABEL_LENGTH } ?: return null,
                    own["value"].text()?.takeIf(FIELD::matches) ?: return null,
                )
            } ?: return null
            return DeclaredConfirmation(raw["title"].copyText() ?: return null, raw["confirm"].text()?.takeIf { it.length in 1..CONFIRM_LENGTH } ?: return null, lines, authenticate)
        }

        private fun parseAfter(raw: JsonObject): DeclaredAfter? {
            if ("route" !in raw || !setOf("route", "reset", "replace").containsAll(raw.keys)) return null
            val reset = raw["reset"]?.let { (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.booleanOrNull ?: return null } ?: false
            val replace = raw["replace"]?.let { (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.booleanOrNull ?: return null } ?: false
            return DeclaredAfter(raw["route"].text()?.takeIf(ROUTE::matches) ?: return null, reset, replace)
        }

        private fun parseEffect(raw: JsonObject): DeclaredEffect? {
            fun pointer() = raw["path"].text()?.takeIf(POINTER::matches)
            fun field(key: String) = raw[key].text()?.takeIf(FIELD::matches)
            fun value() = (raw["value"] as? JsonPrimitive)?.takeIf { it !is JsonNull }
            return when (raw["op"].text()) {
                "adjust" -> {
                    if (!setOf("op", "path", "by", "byItem", "negate").containsAll(raw.keys) || ("by" in raw) == ("byItem" in raw)) return null
                    val path = pointer() ?: return null
                    val by = raw["by"]
                    if (by != null) {
                        if ("negate" in raw) return null
                        val amount = (by as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull?.takeIf { it in -1000..1000 } ?: return null
                        DeclaredEffect.Adjust(path, amount)
                    } else {
                        val negate = raw["negate"]?.let { (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.booleanOrNull ?: return null } ?: false
                        DeclaredEffect.AdjustByItem(path, field("byItem") ?: return null, negate)
                    }
                }
                "set" -> if (raw.keys == setOf("op", "path", "value")) DeclaredEffect.Set(pointer() ?: return null, value() ?: return null) else null
                "hideItem" -> if (raw.keys == setOf("op")) DeclaredEffect.HideItem else null
                "setItem" -> if (raw.keys == setOf("op", "field", "value")) DeclaredEffect.SetItem(field("field") ?: return null, value() ?: return null) else null
                else -> null
            }
        }

        private fun JsonElement?.copyText(): String? = text()?.takeIf { it.length in 1..COPY_LENGTH }
    }
}

private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
