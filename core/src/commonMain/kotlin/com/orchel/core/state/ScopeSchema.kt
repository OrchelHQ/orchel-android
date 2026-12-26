package com.orchel.core.state

import com.orchel.core.expr.Expressions
import com.orchel.core.profile.Finding

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** The data class of a leaf (FR-A-01): where it may go. */
enum class DataClass(val wire: String) {
    PUBLIC("public"),
    INTERNAL("internal"),
    PERSONAL("personal"),
    SENSITIVE("sensitive"),
    SECRET("secret"),
    DEVICE_ONLY("device-only"),
    ;

    /** May be placed in a request body: only public and internal values ever leave the device. */
    val mayLeaveDevice: Boolean get() = this == PUBLIC || this == INTERNAL

    companion object {
        fun of(wire: String?): DataClass? = entries.firstOrNull { it.wire == wire }
    }
}

/** The one writer a leaf declares (FR-K-20). */
enum class Writer(val wire: String) {
    SERVER("server"),
    USER("user"),
    SDK("sdk"),
    HOST("host"),
    ;

    companion object {
        fun of(wire: String?): Writer? = entries.firstOrNull { it.wire == wire }
    }
}

enum class ScopeKind(val wire: String) {
    SURFACE("surface"),
    FLOW("flow"),
    SESSION("session"),
    APP("app"),
    ;

    companion object {
        fun of(wire: String?): ScopeKind? = entries.firstOrNull { it.wire == wire }
    }
}

/**
 * One reviewed scope schema (state-scope.schema.json): which paths a scope has, and for every
 * leaf its class, zone and writer. [schema] is kept as the JSON node tree the contract defines.
 */
class ScopeSchema(
    val id: String,
    val kind: ScopeKind,
    val version: Int,
    /** The surface a surface scope belongs to. */
    val surface: String?,
    /** The flow a flow scope belongs to. */
    val flow: String?,
    val schema: JsonObject,
    /** The document as received, for digests and equality with the contract files. */
    val raw: JsonObject,
) {
    /**
     * The computed nodes (expressions-and-local-actions): pointer to expression, in document
     * order. The SDK evaluates each over this scope after every write and writes it as `sdk`.
     */
    val computed: Map<String, JsonElement> = StatePaths.computed(schema)

    /** Whether any leaf is `sensitive` or `secret`: a screen on this scope stays out of the system's pictures of the app. */
    val holdsPrivate: Boolean = StatePaths.leaves(schema).any { StatePaths.classOf(it) in StatePaths.PRIVATE }

    /** Whether [pointer] is a computed node or inside one. */
    fun isComputed(pointer: String): Boolean = computed.keys.any { pointer == it || pointer.startsWith("$it/") }

    companion object {
        const val FORMAT = "orchel.scope/1"

        /**
         * The finding a scope document's reserved paths draw, or null: a surface scope that declares
         * `window` at its root is refused (`RESERVED_PATH`, path `/window`), since the base profile
         * declares that node in every surface scope (window-size). Flow, session and app scopes have
         * no `window`; a member of that name there is an ordinary path.
         */
        fun reservedFinding(raw: JsonObject): Finding? {
            if (ScopeKind.of(raw.string("kind")) != ScopeKind.SURFACE) return null
            val properties = (raw["schema"] as? JsonObject)?.get("properties") as? JsonObject ?: return null
            return Finding.RESERVED_PATH.takeIf { WindowSize.ROOT in properties }
        }

        /**
         * The scope a contract document declares, or null when it is not one this build reads. A
         * surface scope gets the reserved `window` node injected here ([WindowSize.node]); [raw] stays
         * the document as received. [lacking] names the app's own functions the release calls and this build
         * lacks or holds at another digest (native-reach): they answer null here, and the screens that
         * need them ask for an update.
         */
        fun parse(raw: JsonObject, lacking: Set<String> = emptySet()): ScopeSchema? {
            if (raw.string("scope") != FORMAT) return null
            val kind = ScopeKind.of(raw.string("kind")) ?: return null
            if (reservedFinding(raw) != null) return null
            val declared = raw["schema"] as? JsonObject ?: return null
            val schema = if (kind == ScopeKind.SURFACE) withWindow(declared) else declared
            val surface = raw.string("surface")
            val flow = raw.string("flow")
            // A surface scope names its surface, a flow scope its flow; the others name neither.
            val targets = when (kind) {
                ScopeKind.SURFACE -> surface != null && flow == null
                ScopeKind.FLOW -> flow != null && surface == null
                else -> surface == null && flow == null
            }
            if (!targets || schema.string("type") != "object") return null
            if (!StatePaths.leaves(schema).all(StatePaths::wellFormedLeaf)) return null
            if (!StatePaths.computedWellFormed(schema, lacking)) return null
            return ScopeSchema(
                id = raw.string("id") ?: return null,
                kind = kind,
                version = (raw["version"] as? JsonPrimitive)?.intOrNull ?: return null,
                surface = surface,
                flow = flow,
                schema = schema,
                raw = raw,
            )
        }

        /** [schema] with the reserved window node at its root, after the members it declares. */
        private fun withWindow(schema: JsonObject): JsonObject {
            val properties = schema["properties"] as? JsonObject ?: return schema
            return JsonObject(schema + ("properties" to JsonObject(properties + (WindowSize.ROOT to WindowSize.node))))
        }
    }
}

/** JSON pointers over scope schemas, as `orchel_contracts/state.py` walks them. */
object StatePaths {
    /**
     * The scope path of a list template's [path] written inside the list [within]: an absolute path
     * as it is, and a relative one as a field of [within]'s items (a list inside a list's item), or
     * null where there is no item for it to be a field of.
     */
    fun listUnder(path: String, within: String?): String? = when {
        path.startsWith("/") -> path
        within != null -> "$within/*/$path"
        else -> null
    }

    /** Whether the list [path] is a field of another list's items. */
    fun isNestedList(path: String): Boolean = "/*/" in path

    /** The schema node [pointer] names; `*` or an index steps into an array's items. */
    fun nodeAt(root: JsonObject?, pointer: String): JsonObject? {
        if (pointer.isEmpty()) return root
        if (!pointer.startsWith("/")) return null
        var node = root
        for (part in pointer.substring(1).split("/")) {
            node = when (node?.string("type")) {
                "object" -> (node["properties"] as? JsonObject)?.get(part) as? JsonObject
                "array" -> if (part == "*" || part.all(Char::isDigit) && part.isNotEmpty()) node["items"] as? JsonObject else null
                else -> null
            }
            if (node == null) return null
        }
        return node
    }

    /** Every scalar node under [node], itself included. */
    fun leaves(node: JsonObject?): List<JsonObject> = buildList {
        fun walk(n: JsonObject?) {
            when (n?.string("type")) {
                null -> Unit
                "object" -> (n["properties"] as? JsonObject)?.values?.forEach { walk(it as? JsonObject) }
                "array" -> walk(n["items"] as? JsonObject)
                else -> add(n)
            }
        }
        walk(node)
    }

    fun classOf(leaf: JsonObject): DataClass? = DataClass.of(leaf.string("x-orchel-class"))

    /** The highest class of [node]'s leaves, as a list or an object read whole is classed; null when it has none. */
    fun highestClass(node: JsonObject?): DataClass? = leaves(node).mapNotNull(::classOf).maxOrNull()

    /**
     * Whether a value made from [read] may land in [target], so a copy never goes where the original
     * could not: the target's class is at least the highest class of what is read, and where a list or an
     * object is read whole, each of its leaves lands in one of at least its own class. Mirrors
     * `may_hold` in `orchel_contracts/expressions.py`.
     */
    fun mayHold(target: JsonObject?, read: Collection<JsonObject?>): Boolean {
        val highest = read.mapNotNull(::highestClass).maxOrNull() ?: return true
        if ((highestClass(target) ?: return true) < highest) return false
        val into = leafClasses(target)
        return read.all { node ->
            leafClasses(node).all { (name, kind) -> name.isEmpty() || (into[name] ?: kind) >= kind }
        }
    }

    /** The class of each leaf of [node] by its place in it, a list's items' as the items' own: what is read of a list lands item by item. */
    private fun leafClasses(node: JsonObject?): Map<String, DataClass> = buildMap {
        fun walk(n: JsonObject?, place: String) {
            when (n?.string("type")) {
                null -> Unit
                "object" -> (n["properties"] as? JsonObject)?.forEach { (key, child) -> walk(child as? JsonObject, "$place/$key") }
                "array" -> walk(n["items"] as? JsonObject, place)
                else -> classOf(n)?.let { put(place, it) }
            }
        }
        walk(node, "")
    }

    fun writerOf(leaf: JsonObject): Writer? = Writer.of(leaf.string("x-orchel-writer"))

    /**
     * The pointers of the leaves under [root] the person writes, outside any array, and of the lists
     * of scalars the person writes whole (a string list input's value, catalog-base-components): a
     * surface's drafts.
     */
    fun userLeaves(root: JsonObject): List<String> = buildList {
        fun walk(node: JsonObject, pointer: String) {
            when (node.string("type")) {
                "object" -> (node["properties"] as? JsonObject)?.forEach { (key, child) -> (child as? JsonObject)?.let { walk(it, "$pointer/$key") } }
                "array" -> (node["items"] as? JsonObject)?.takeIf { it.string("type") !in setOf("object", "array") && writerOf(it) == Writer.USER }?.let { add(pointer) }
                else -> if (writerOf(node) == Writer.USER) add(pointer)
            }
        }
        walk(root, "")
    }

    /** The computed nodes under [root], pointer to expression; never inside an array. */
    fun computed(root: JsonObject): Map<String, JsonElement> = buildMap {
        fun walk(node: JsonObject, pointer: String) {
            node[COMPUTED]?.let { put(pointer, it); return }
            if (node.string("type") != "object") return
            (node["properties"] as? JsonObject)?.forEach { (key, child) -> (child as? JsonObject)?.let { walk(it, "$pointer/$key") } }
        }
        walk(root, "")
    }

    /**
     * Computed nodes this build evaluates: at most [Expressions.MAX_COMPUTED_PATHS], none inside an
     * array, every leaf written by `sdk`, an expression that passes the static check and reads only
     * declared, non-computed paths of its own scope, none of a higher class than the node's own. The project service refuses the rest first.
     */
    internal fun computedWellFormed(root: JsonObject, lacking: Set<String> = emptySet()): Boolean {
        val computed = computed(root)
        if (computed.size > Expressions.MAX_COMPUTED_PATHS) return false
        if (inArray(root)) return false
        return computed.all { (pointer, expression) ->
            leaves(nodeAt(root, pointer)).all { writerOf(it) == Writer.SDK } &&
                Expressions.check(expression, lacking) == null &&
                Expressions.absolutePaths(expression).let { reads ->
                    reads.all { read -> nodeAt(root, read) != null && computed.keys.none { read == it || read.startsWith("$it/") } } &&
                        mayHold(nodeAt(root, pointer), reads.map { nodeAt(root, it) })
                }
        }
    }

    private fun inArray(node: JsonObject, within: Boolean = false): Boolean {
        if (within && COMPUTED in node) return true
        return when (node.string("type")) {
            "object" -> (node["properties"] as? JsonObject)?.values?.any { (it as? JsonObject)?.let { c -> inArray(c, within) } == true } == true
            "array" -> (node["items"] as? JsonObject)?.let { inArray(it, within = true) } == true
            else -> false
        }
    }

    const val COMPUTED = "x-orchel-computed"

    /** The classes a person's own typed or shown secrets carry: never in saved state, nor in a picture of the app. */
    internal val PRIVATE = setOf(DataClass.SENSITIVE, DataClass.SECRET)

    internal fun wellFormedLeaf(leaf: JsonObject): Boolean =
        leaf.string("type") in setOf("string", "integer", "number", "boolean") &&
            classOf(leaf) != null && writerOf(leaf) != null &&
            leaf.string("x-orchel-zone") in setOf("device", "zone", "model")
}

internal fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
