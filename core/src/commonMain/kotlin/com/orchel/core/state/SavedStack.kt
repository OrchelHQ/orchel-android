package com.orchel.core.state

import com.orchel.core.flow.BackStack
import com.orchel.core.protocol.FlowDocument
import com.orchel.core.protocol.NavigationHandle
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import com.orchel.core.platform.codePointCount

/** One entry of a saved back stack: its route, surface, the handle it was opened with, and its kept values by pointer. */
data class SavedEntry(
    val route: String,
    val surface: String,
    val handle: NavigationHandle?,
    val values: Map<String, JsonElement>,
)

/** A back stack and its surfaces' drafts and presentation, as written under one profile and scope-schema version. */
data class SavedStack(val profile: String, val scopeVersion: Int, val entries: List<SavedEntry>)

/**
 * What survives process death (persistence-and-restoration; FR-K-23, FR-K-09). Decided by writer,
 * with no schema keyword of its own: a surface scope keeps the paths the person writes (drafts) and
 * those the SDK writes outside server data (presentation, such as a scroll position). Server data
 * is never kept, nor SDK paths inside it (a load's positions), because every
 * restored surface is loaded again; a `sensitive` or `secret` value is never kept
 * whoever writes it, since the system holds the document outside the app; the flow, session and app scopes are derived, read again or on
 * disk already. Every value is bounded, and the whole document too.
 *
 * The document is checked like any input when read back (decision 6): another profile or
 * scope-schema version, an undeclared path, a path the server writes, or a value over its bound
 * discards it whole; an entry whose route or handle the active flow does not allow ends the stack
 * beneath it. Refusals are value-free codes.
 *
 * The document is internal to the device (`orchel.saved/1`) and never leaves it.
 */
object SavedStacks {
    const val FORMAT = "orchel.saved/1"
    const val MAX_VALUE_CHARS = 1_024
    const val MAX_BYTES = 16 * 1_024

    /** Why a saved document, or an entry of one, was not restored. Approved codes; nothing about a value. */
    enum class Refusal {
        /** Not a saved document this build reads. */
        RESTORE_FORMAT,
        /** Written for another profile. */
        RESTORE_PROFILE,
        /** Written under another scope-schema version than the active one. */
        RESTORE_VERSION,
        /** A path no active scope declares, or one a writer other than the person or the SDK writes, or inside server data. */
        RESTORE_PATH,
        /** A value of another type or over its bound, or a document over [MAX_BYTES]. */
        RESTORE_BOUND,
        /** A route, edge or handle the active flow does not allow, or a route that is off (screen-availability); the stack ends beneath it. */
        RESTORE_ROUTE,
    }

    sealed interface Read {
        /** The entries to restore, bottom first; [cut] says why entries above them were dropped, if any were. */
        data class Ok(val stack: SavedStack, val cut: Refusal?) : Read
        /** Nothing from the document may be restored. */
        data class Discarded(val refusal: Refusal) : Read
    }

    /**
     * The values of [state] that survive process death, by pointer. [except] are paths never kept
     * whoever writes them: a declared action's arguments stay out of saved state (consequential-actions).
     */
    fun keep(state: ScopeState, except: Set<String> = emptySet()): Map<String, JsonElement> = buildMap {
        fun walk(node: JsonObject?, value: JsonElement?, pointer: String) {
            // A computed path is derived again on restore, never kept (expressions-and-local-actions).
            if (node == null || value == null || value is JsonNull || StatePaths.COMPUTED in node || pointer in except) return
            // The window is the device's, measured again on restore and never saved (window-size).
            if (WindowSize.isWindowPath(pointer)) return
            when (node.string("type")) {
                "object" -> {
                    val properties = node["properties"] as? JsonObject ?: return
                    val obj = value as? JsonObject ?: return
                    for ((key, child) in properties) walk(child as? JsonObject, obj[key], "$pointer/$key")
                }
                // A list holding server data belongs to one load; the SDK's own paths in it go with it.
                "array" -> if (!holdsServerData(node)) {
                    (value as? JsonArray)?.forEachIndexed { i, item -> walk(node["items"] as? JsonObject, item, "$pointer/$i") }
                }
                else -> if (StatePaths.writerOf(node) in KEPT_WRITERS && StatePaths.classOf(node) !in StatePaths.PRIVATE && withinBound(value)) put(pointer, value)
            }
        }
        walk(state.schema.schema, state.root, "")
    }

    /** The document for [stack], or null when it would exceed [MAX_BYTES]. */
    fun encode(stack: SavedStack): String? {
        val document = buildJsonObject {
            put("saved", FORMAT)
            put("profile", stack.profile)
            put("scopeVersion", stack.scopeVersion)
            put("entries", buildJsonArray {
                for (entry in stack.entries) add(buildJsonObject {
                    put("route", entry.route)
                    put("surface", entry.surface)
                    entry.handle?.let { put("handle", buildJsonObject { put("loadId", it.loadId); put("position", it.position) }) }
                    put("values", JsonObject(entry.values))
                })
            })
        }
        return Json.encodeToString(JsonObject.serializer(), document).takeIf { it.encodeToByteArray().size <= MAX_BYTES }
    }

    /**
     * The saved stack in [text], checked against the active [profile], [scopes] and [flow]. The
     * root entry must be the flow's root, or (tab-routes) one of [replaceTargets], the routes a
     * declared action of the active bundle replaces the stack with, taking no handle; every entry
     * above it must follow an edge of [flow], with a handle exactly when its route takes one. With no
     * flow nothing can be restored. A route in [off] (screen-availability: one that is off now, of
     * either form) is one the flow no longer allows: the stack is cut at it, and a stack that starts at
     * one is not restored.
     */
    fun read(
        text: String,
        profile: String,
        scopes: ScopeSet,
        flow: FlowDocument?,
        replaceTargets: Set<String> = emptySet(),
        off: Set<String> = emptySet(),
    ): Read {
        if (text.encodeToByteArray().size > MAX_BYTES) return Read.Discarded(Refusal.RESTORE_BOUND)
        val document = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull()
            ?: return Read.Discarded(Refusal.RESTORE_FORMAT)
        if (document.string("saved") != FORMAT) return Read.Discarded(Refusal.RESTORE_FORMAT)
        if (document.string("profile") != profile) return Read.Discarded(Refusal.RESTORE_PROFILE)
        if ((document["scopeVersion"] as? JsonPrimitive)?.intOrNull != scopes.version) return Read.Discarded(Refusal.RESTORE_VERSION)
        val raw = document["entries"] as? JsonArray ?: return Read.Discarded(Refusal.RESTORE_FORMAT)
        if (raw.isEmpty() || raw.size > BackStack.MAX_DEPTH) return Read.Discarded(Refusal.RESTORE_FORMAT)

        val entries = raw.map { parseEntry(it as? JsonObject ?: return Read.Discarded(Refusal.RESTORE_FORMAT)) ?: return Read.Discarded(Refusal.RESTORE_FORMAT) }
        // Values first, for every entry: one bad value discards the whole document.
        for (entry in entries) {
            // An entry without values is checked by the flow below; a surface no scope declares is cut there.
            if (entry.values.isEmpty()) continue
            val schema = scopes.surface(entry.surface) ?: return Read.Discarded(Refusal.RESTORE_PATH)
            for ((pointer, value) in entry.values) checkValue(schema, pointer, value)?.let { return Read.Discarded(it) }
        }
        val rootEntry = entries.first()
        if (flow == null) return Read.Discarded(Refusal.RESTORE_ROUTE)
        val rootRoute = flow.routes[rootEntry.route]
        val rooted = rootEntry.route == flow.root || (rootEntry.route in replaceTargets && rootRoute?.handle == null)
        if (!rooted || rootEntry.surface != rootRoute?.surface || rootEntry.handle != null || rootEntry.route in off) return Read.Discarded(Refusal.RESTORE_ROUTE)
        // Above the root: the first entry the flow does not allow ends the stack beneath it.
        val kept = mutableListOf(rootEntry)
        for (entry in entries.drop(1)) {
            if (entry.route in off || !allowed(flow, rootEntry.route, kept.last().route, entry)) return Read.Ok(SavedStack(profile, scopes.version, kept), Refusal.RESTORE_ROUTE)
            kept += entry
        }
        if (kept.size > flow.maxDepth) return Read.Ok(SavedStack(profile, scopes.version, kept.take(flow.maxDepth)), Refusal.RESTORE_ROUTE)
        return Read.Ok(SavedStack(profile, scopes.version, kept), null)
    }

    private val KEPT_WRITERS = setOf(Writer.USER, Writer.SDK)

    private fun holdsServerData(node: JsonObject): Boolean = StatePaths.leaves(node).any { StatePaths.writerOf(it) == Writer.SERVER }

    private fun withinBound(value: JsonElement): Boolean {
        val primitive = value as? JsonPrimitive ?: return false
        return codePointCount(primitive.content) <= MAX_VALUE_CHARS
    }

    private fun parseEntry(obj: JsonObject): SavedEntry? {
        val route = obj.string("route") ?: return null
        val surface = obj.string("surface") ?: return null
        val handle = when (val h = obj["handle"]) {
            null -> null
            is JsonObject -> {
                val loadId = h.string("loadId") ?: return null
                val position = (h["position"] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull ?: return null
                NavigationHandle(loadId, position)
            }
            else -> return null
        }
        val values = obj["values"] as? JsonObject ?: return null
        return SavedEntry(route, surface, handle, values)
    }

    /** Why [value] at [pointer] may not be restored into [schema]'s scope, or null. */
    private fun checkValue(schema: ScopeSchema, pointer: String, value: JsonElement): Refusal? {
        if (!pointer.startsWith("/")) return Refusal.RESTORE_PATH
        // Every ancestor on the way must be declared, and none may be a list of server data.
        var node: JsonObject? = schema.schema
        for (part in pointer.substring(1).split("/")) {
            val current = node ?: return Refusal.RESTORE_PATH
            if (StatePaths.COMPUTED in current) return Refusal.RESTORE_PATH
            node = when (current.string("type")) {
                "object" -> (current["properties"] as? JsonObject)?.get(part) as? JsonObject
                "array" -> {
                    if (holdsServerData(current) || part.toIntOrNull()?.takeIf { it >= 0 } == null) return Refusal.RESTORE_PATH
                    current["items"] as? JsonObject
                }
                else -> null
            }
        }
        val leaf = node ?: return Refusal.RESTORE_PATH
        if (leaf.string("type") in setOf("object", "array") || StatePaths.COMPUTED in leaf) return Refusal.RESTORE_PATH
        if (StatePaths.writerOf(leaf) !in KEPT_WRITERS || StatePaths.classOf(leaf) in StatePaths.PRIVATE) return Refusal.RESTORE_PATH
        // The declared type and bounds, as the engine checks a write, and the saved-state bound.
        if (!withinBound(value) || !leafValid(leaf, value)) return Refusal.RESTORE_BOUND
        return null
    }

    private fun allowed(flow: FlowDocument?, root: String, from: String, entry: SavedEntry): Boolean {
        if (flow == null) return false
        val route = flow.routes[entry.route] ?: return false
        if (route.surface != entry.surface) return false
        val edges = flow.actions.navigate.edges
        // A switch edge (tab-routes) leaves its target directly on the stack's first entry, whichever route it was pressed from.
        if (from == root && edges.any { it.switches && it.to == entry.route }) return route.handle == null && entry.handle == null
        if (edges.none { it.from == from && it.to == entry.route }) return false
        val takes = route.handle ?: return entry.handle == null
        return entry.handle != null && takes.route == from && entry.handle.position >= 0
    }
}
