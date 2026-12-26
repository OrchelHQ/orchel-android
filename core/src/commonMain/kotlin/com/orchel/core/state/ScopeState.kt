package com.orchel.core.state

import com.orchel.core.expr.Expressions

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import com.orchel.core.platform.codePointCount

/** Why the engine refused a write. Approved codes; nothing about the value. */
enum class WriteRefusal {
    /** No leaf of the scope's schema is at the path. */
    STATE_UNDECLARED,
    /** A leaf the value would set declares another writer. */
    STATE_WRITER,
    /** The value is not of the declared type, or over its declared bounds. */
    VALUE_SHAPE,
}

/** One write: [writer] sets [pointer] to [value]. */
data class Write(val writer: Writer, val pointer: String, val value: JsonElement)

sealed interface WriteResult {
    data class Committed(val state: ScopeState) : WriteResult
    data class Refused(val refusal: WriteRefusal) : WriteResult
}

/**
 * One scope's state: an immutable JSON tree its schema governs (state-scopes-and-flow, decision
 * 5). A write copies only the nodes from the root to the changed one, so states share structure
 * and a state handed out never changes.
 *
 * A write is checked before it commits: the path is declared, every leaf the value sets declares
 * the writer, and the value has the declared type and bounds. A server value is read tolerantly:
 * object members the schema does not declare are dropped, so a newer server's extra field never
 * fails a surface (FR-K-19). Every other writer is held to the schema exactly.
 */
class ScopeState private constructor(val schema: ScopeSchema, val root: JsonObject) {
    fun read(pointer: String): JsonElement? {
        if (pointer.isEmpty()) return root
        var node: JsonElement? = root
        for (part in pointer.removePrefix("/").split("/")) {
            node = when (node) {
                is JsonObject -> node[part]
                is JsonArray -> part.toIntOrNull()?.let { node.getOrNull(it) }
                else -> null
            }
        }
        return node
    }

    fun write(writer: Writer, pointer: String, value: JsonElement): WriteResult = commit(listOf(Write(writer, pointer, value)))

    /** Applies [writes] in order as one unit: all of them commit, or none. */
    fun commit(writes: List<Write>): WriteResult {
        var tree = root
        for (write in writes) {
            if (!write.pointer.startsWith("/")) return WriteResult.Refused(WriteRefusal.STATE_UNDECLARED)
            // A computed node has one writer: the SDK, evaluating it below.
            if (schema.isComputed(write.pointer)) return WriteResult.Refused(WriteRefusal.STATE_WRITER)
            val node = StatePaths.nodeAt(schema.schema, write.pointer) ?: return WriteResult.Refused(WriteRefusal.STATE_UNDECLARED)
            val checked = when (val c = conform(node, write.value, write.writer)) {
                is Conformed.Ok -> c.value
                is Conformed.No -> return WriteResult.Refused(c.refusal)
            }
            tree = set(tree, write.pointer.substring(1).split("/"), checked) as? JsonObject
                ?: return WriteResult.Refused(WriteRefusal.STATE_UNDECLARED)
        }
        return WriteResult.Committed(ScopeState(schema, recompute(tree)))
    }

    /**
     * Takes [pointers], leaves [writer] writes, out of the scope, as one unit: a value the person
     * entered that has done its job (a declared action's arguments, consequential-actions). There is
     * no write of "nothing", since null is not a value a schema allows; this is the only way out.
     */
    fun clear(writer: Writer, pointers: List<String>): WriteResult {
        var tree = root
        for (pointer in pointers) {
            val node = StatePaths.nodeAt(schema.schema, pointer) ?: return WriteResult.Refused(WriteRefusal.STATE_UNDECLARED)
            if (schema.isComputed(pointer) || StatePaths.writerOf(node) != writer) return WriteResult.Refused(WriteRefusal.STATE_WRITER)
            tree = without(tree, pointer.substring(1).split("/")) as? JsonObject ?: tree
        }
        return WriteResult.Committed(ScopeState(schema, recompute(tree)))
    }

    /**
     * [tree] with every computed node evaluated again over it (expressions-and-local-actions). A
     * value that does not fit its node, or null, leaves the node absent: nothing derived is shown
     * from a value the schema would refuse. Item members the node does not declare are dropped,
     * as for server data, since a computed list copies its source's items.
     */
    private fun recompute(tree: JsonObject): JsonObject {
        var out = tree
        for ((pointer, expression) in schema.computed) {
            val node = StatePaths.nodeAt(schema.schema, pointer) ?: continue
            val value = Expressions.evaluate(expression, out)
            val parts = pointer.substring(1).split("/")
            val conformed = (conform(node, value, Writer.SDK, lenient = true) as? Conformed.Ok)?.value?.takeUnless { value is JsonNull }
            out = (if (conformed == null) without(out, parts) else set(out, parts, conformed)) as? JsonObject ?: out
        }
        return out
    }

    /** [tree] without the member at [parts], copying only the nodes on the way. */
    private fun without(tree: JsonElement?, parts: List<String>): JsonElement? {
        val obj = tree as? JsonObject ?: return tree
        val head = parts.first()
        if (head !in obj) return obj
        return JsonObject(LinkedHashMap(obj).also { if (parts.size == 1) it.remove(head) else it[head] = without(obj[head], parts.drop(1)) ?: return obj })
    }

    /**
     * Every computed node's value, pointer to value, as a renderer shows it: an absent computed
     * list (its expression gave null, or a value its schema refuses) is an empty one, an absent
     * leaf null.
     */
    fun computedValues(): Map<String, JsonElement> = schema.computed.keys.associateWith { pointer ->
        read(pointer) ?: if (StatePaths.nodeAt(schema.schema, pointer)?.string("type") == "array") JsonArray(emptyList()) else JsonNull
    }

    /**
     * [computedValues] as a surface shows them when the lists in [shown], by pointer, read otherwise
     * than the scope holds them (what the person did to their items, generic-actions): a computed
     * list that takes the first item of a list takes the first one still shown. Nothing is stored.
     */
    fun computedValues(shown: Map<String, JsonArray>): Map<String, JsonElement> =
        if (shown.isEmpty()) computedValues() else ScopeState(schema, shownTree(shown)).computedValues()

    /**
     * This scope's tree as a surface shows it: the values in [shown], by pointer, over what it holds,
     * and its computed nodes evaluated over that. Nothing is stored, and [shown] is not checked: it
     * holds what the action overlays already show.
     */
    fun shownTree(shown: Map<String, JsonElement>): JsonObject {
        if (shown.isEmpty()) return root
        return recompute(shown.entries.fold(root) { tree, (pointer, value) -> set(tree, pointer.substring(1).split("/"), value) as? JsonObject ?: tree })
    }

    /** The data class of the leaf or subtree at [pointer]: the most restrictive of its leaves. */
    fun classOf(pointer: String): DataClass? =
        StatePaths.leaves(StatePaths.nodeAt(schema.schema, pointer.replace(indexSegment, "/*")))
            .mapNotNull(StatePaths::classOf).maxByOrNull { it.ordinal }

    private sealed interface Conformed {
        data class Ok(val value: JsonElement) : Conformed
        data class No(val refusal: WriteRefusal) : Conformed
    }

    private fun conform(node: JsonObject, value: JsonElement, writer: Writer, lenient: Boolean = writer == Writer.SERVER): Conformed {
        return when (node.string("type")) {
            "object" -> {
                val obj = value as? JsonObject ?: return Conformed.No(WriteRefusal.VALUE_SHAPE)
                val properties = node["properties"] as? JsonObject ?: return Conformed.No(WriteRefusal.VALUE_SHAPE)
                val out = linkedMapOf<String, JsonElement>()
                for ((key, member) in obj) {
                    val child = properties[key] as? JsonObject
                    if (child == null) {
                        // A newer server's extra member is dropped; anyone else is held to the schema.
                        if (lenient) continue
                        return Conformed.No(WriteRefusal.STATE_UNDECLARED)
                    }
                    when (val c = conform(child, member, writer, lenient)) {
                        is Conformed.Ok -> out[key] = c.value
                        is Conformed.No -> return c
                    }
                }
                Conformed.Ok(JsonObject(out))
            }
            "array" -> {
                val array = value as? JsonArray ?: return Conformed.No(WriteRefusal.VALUE_SHAPE)
                val max = (node["maxItems"] as? JsonPrimitive)?.longOrNull
                if (max != null && array.size > max) return Conformed.No(WriteRefusal.VALUE_SHAPE)
                val items = node["items"] as? JsonObject ?: return Conformed.No(WriteRefusal.VALUE_SHAPE)
                val out = ArrayList<JsonElement>(array.size)
                for (item in array) {
                    when (val c = conform(items, item, writer, lenient)) {
                        is Conformed.Ok -> out += c.value
                        is Conformed.No -> return c
                    }
                }
                Conformed.Ok(JsonArray(out))
            }
            else -> {
                if (StatePaths.writerOf(node) != writer) return Conformed.No(WriteRefusal.STATE_WRITER)
                if (leafValid(node, value)) Conformed.Ok(value) else Conformed.No(WriteRefusal.VALUE_SHAPE)
            }
        }
    }

    /** [tree] with [value] at [parts], copying only the nodes on the way; null when the path cannot exist. */
    private fun set(tree: JsonElement?, parts: List<String>, value: JsonElement): JsonElement? {
        if (parts.isEmpty()) return value
        val head = parts.first()
        val rest = parts.drop(1)
        return when (tree) {
            is JsonArray -> {
                val index = head.toIntOrNull()?.takeIf { it in 0..tree.size } ?: return null
                val updated = set(tree.getOrNull(index), rest, value) ?: return null
                JsonArray(if (index == tree.size) tree + updated else tree.toMutableList().also { it[index] = updated })
            }
            null -> set(if (head.all(Char::isDigit)) JsonArray(emptyList()) else JsonObject(emptyMap()), parts, value)
            is JsonObject -> {
                val obj = tree
                val updated = set(obj[head], rest, value) ?: return null
                JsonObject(LinkedHashMap(obj).also { it[head] = updated })
            }
            else -> null
        }
    }

    companion object {
        private val indexSegment = Regex("/\\d+(?=/|$)")

        fun empty(schema: ScopeSchema): ScopeState = ScopeState(schema, JsonObject(emptyMap()))
    }
}

/** catalog-reach: a number or integer leaf that may hold null (`state-scope.schema.json`). */
internal const val NULLABLE = "x-orchel-nullable"

private const val MAX_NUMBER_CHARS = 400

/** Whether [value] is a valid leaf for [node]: its declared type and bounds. Shared by writes and the saved-state check. */
internal fun leafValid(node: JsonObject, value: JsonElement): Boolean {
    val primitive = value as? JsonPrimitive ?: return false
    // catalog-reach: a number or integer leaf marked `x-orchel-nullable` may hold null, a value
    // still to come (a chart's point drawn as a stub, announced with no value).
    if (primitive is JsonNull) return node.string("type") in setOf("integer", "number") && (node[NULLABLE] as? JsonPrimitive)?.booleanOrNull == true
    fun bound(key: String) = (node[key] as? JsonPrimitive)?.doubleOrNull
    return when (node.string("type")) {
        "string" -> primitive.isString && (bound("maxLength")?.let { codePointCount(primitive.content) <= it } ?: true)
        "integer", "number" -> {
            // As many characters as any number a double holds is written in, so none takes long to read.
            if (primitive.isString || primitive.content.length > MAX_NUMBER_CHARS) return false
            val number = (if (node.string("type") == "integer") primitive.longOrNull?.toDouble() else primitive.doubleOrNull)?.takeIf { it.isFinite() } ?: return false
            (bound("minimum")?.let { number >= it } ?: true) && (bound("maximum")?.let { number <= it } ?: true)
        }
        "boolean" -> !primitive.isString && primitive.booleanOrNull != null
        else -> false
    }
}
