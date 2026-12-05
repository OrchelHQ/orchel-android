package com.orchel.core.expr

import com.orchel.core.profile.BaseProfile
import com.orchel.core.protocol.A2ui
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import com.orchel.core.platform.codePoints
import kotlin.math.abs
import kotlin.math.floor

/**
 * The expression layer (expressions-and-local-actions; FR-T-02): A2UI 1.0 dynamic values (a2ui-1-0)
 * whose calls name the functions the `base-v1` catalog declares. An expression is a literal, a path
 * `{"@path": p}` or a call `{"@call": name, "args": {…}}`, which carries no `returnType`: its type is
 * the catalog function's ([BaseProfile.functionReturnTypes]). Evaluation is total: every function
 * returns a value for every input, `null` for a wrong type, and nothing here throws on data.
 *
 * [check] runs before anything is evaluated and refuses an expression as a unit; [evaluate] then
 * reads a data model (a surface's, mounts included) and, inside `filter`, `sort` and `some`, the
 * current item through relative paths. The cases both this evaluator and the Studio preview's pass
 * are `packages/contracts/expressions/conformance.json`.
 */
object Expressions {
    const val MAX_CALLS = 64
    const val MAX_DEPTH = 8
    /** The profile's records bound: a list function over more items is null. */
    const val MAX_LIST_ITEMS = 100
    const val MAX_STRING_LENGTH = 4096
    const val MAX_COMPUTED_PATHS = 16

    /** Refusal codes, shared with the fixture service's checks and the project service. */
    const val EXPRESSION_BOUND = "EXPRESSION_BOUND"
    const val FUNCTION_UNKNOWN = "FUNCTION_UNKNOWN"
    const val FUNCTION_ARGS = "FUNCTION_ARGS"

    /** Each expression function's arguments: all it accepts, and those it requires. Its type is the catalog's ([returnType]). */
    private class Shape(val allowed: Set<String>, val required: Set<String> = allowed)

    private val functions: Map<String, Shape> = mapOf(
        "and" to Shape(setOf("values")),
        "or" to Shape(setOf("values")),
        "not" to Shape(setOf("value")),
        "if" to Shape(setOf("condition", "then", "else")),
        "equals" to Shape(setOf("a", "b")),
        "compare" to Shape(setOf("a", "b", "op")),
        "contains" to Shape(setOf("text", "part")),
        "concat" to Shape(setOf("parts")),
        "count" to Shape(setOf("list")),
        "filter" to Shape(setOf("list", "where")),
        "sort" to Shape(setOf("list", "by", "order"), setOf("list", "by")),
        "take" to Shape(setOf("list", "n")),
        "some" to Shape(setOf("list", "where")),
        "pluralize" to Shape(setOf("value", "zero", "one", "other"), setOf("value", "other")),
    )

    /** The type the catalog declares for the function [name], or null for one it leaves out. */
    fun returnType(name: String): String? = BaseProfile.functionReturnTypes[name]

    val names: Set<String> get() = functions.keys

    /** The argument names [name] takes, or null for a function the catalog leaves out. */
    fun arguments(name: String): Set<String>? = functions[name]?.allowed

    /** The list functions whose [itemArguments] read the current item through relative paths. */
    val itemReaders: Set<String> = setOf("filter", "sort", "some")
    val itemArguments: Set<String> = setOf("where", "by")

    /** The list functions whose result holds items of their `list`, unchanged (the manifest's `listMirrors`). */
    val listMirrors: Set<String> = setOf("filter", "sort", "take")

    private val compareOps = setOf("lt", "le", "gt", "ge")
    private val orders = setOf("asc", "desc")

    /** Whether [value] is a call object. */
    fun isCall(value: JsonElement?): Boolean = A2ui.isCall(value)

    /** Whether [value] is a call anywhere inside, at any depth. */
    fun containsCall(value: JsonElement?): Boolean = when (value) {
        is JsonObject -> A2ui.CALL in value || value.values.any(::containsCall)
        is JsonArray -> value.any(::containsCall)
        else -> false
    }

    /** What a function the catalog types `any` can be told it answers (a2ui-1-0's v0.9 adapter). */
    val answerTypes: List<String> = listOf("string", "boolean", "number")

    /**
     * The engine-only name of [name] answering [type] (`if` answering a string is `ifString`). The
     * v0.9 engine takes a call where a string, a boolean or a number stands only from a function
     * registered with that return type, and a function has one, so one the catalog types `any` is
     * registered once more per type. The name is never on the wire and never in a catalog.
     */
    fun typedName(name: String, type: String): String = name + type.replaceFirstChar(Char::uppercaseChar)

    /** The one argument a sealed call hands the engine: its real arguments, as JSON text. */
    const val SEALED_ARGS = "sealed"

    /**
     * [value] with every expression call's arguments sealed, for handing to an A2UI engine after the
     * validator has checked it. AndroidX A2UI `1.0.0-alpha02` resolves a call's arguments before
     * running it (`acceptsUnresolvedArguments` only lets it run when one comes out missing; read from
     * the engine's bytecode, 5 November 2026), which would work out a `where` once, with no item, and
     * make a list's records look like expressions. Text is a leaf to the engine, so [evaluate] sees
     * each call as written. A local action's `functionCall` stays as written: the renderer consumes
     * it unresolved. Never for a data model, whose values aren't expressions.
     */
    fun seal(value: JsonElement): JsonElement = when (value) {
        is JsonArray -> JsonArray(value.map(::seal))
        is JsonObject -> when {
            literal(value[A2ui.CALL]) in names ->
                JsonObject(value + ("args" to JsonObject(mapOf(SEALED_ARGS to JsonPrimitive(value["args"].toString())))))
            else -> JsonObject(value.mapValues { (key, inner) -> if (key == "functionCall") inner else seal(inner) })
        }
        else -> value
    }

    /**
     * The static check: null to accept, or the refusal code. Nothing is evaluated. The bounds are
     * counted over the whole expression first, so one over them is `EXPRESSION_BOUND` whatever else
     * is wrong in it.
     */
    fun check(expression: JsonElement): String? {
        if (overBounds(expression)) return EXPRESSION_BOUND
        fun walk(x: JsonElement, depth: Int): String? {
            when (x) {
                is JsonArray -> return x.firstNotNullOfOrNull { walk(it, depth) }
                is JsonObject -> {
                    if (A2ui.CALL in x) {
                        // A 1.0 call carries no returnType: its type is the catalog's.
                        if (x.keys.any { it !in setOf(A2ui.CALL, "args") }) return FUNCTION_ARGS
                        val name = (x[A2ui.CALL] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return FUNCTION_ARGS
                        val shape = functions[name] ?: return FUNCTION_UNKNOWN
                        val args = x["args"] ?: JsonObject(emptyMap())
                        if (args !is JsonObject) return FUNCTION_ARGS
                        if (args.keys.any { it !in shape.allowed } || shape.required.any { it !in args }) return FUNCTION_ARGS
                        argumentRule(name, args)?.let { return it }
                        return args.values.firstNotNullOfOrNull { walk(it, depth + 1) }
                    }
                    if (A2ui.PATH in x) return if (A2ui.path(x) != null) null else FUNCTION_ARGS
                    return FUNCTION_ARGS
                }
                else -> return null
            }
        }
        return walk(expression, 0)
    }

    /** Whether a checked call's own function can give a boolean: `count` or `concat` never can, `if` may. */
    fun mayReturnBoolean(call: JsonElement): Boolean =
        A2ui.callName(call)?.takeIf { it in functions }?.let(::returnType) in setOf("boolean", "any")

    private fun argumentRule(name: String, args: JsonObject): String? = when (name) {
        "compare" -> FUNCTION_ARGS.takeUnless { literal(args["op"]) in compareOps }
        "sort" -> FUNCTION_ARGS.takeIf { "order" in args && literal(args["order"]) !in orders }
        "and", "or" -> FUNCTION_ARGS.takeUnless { (args["values"] as? JsonArray)?.size in 2..8 }
        "concat" -> FUNCTION_ARGS.takeUnless { (args["parts"] as? JsonArray)?.size in 1..16 }
        else -> null
    }

    private fun overBounds(expression: JsonElement): Boolean {
        var calls = 0
        var deepest = 0
        fun walk(x: JsonElement, depth: Int) {
            when {
                x is JsonArray -> x.forEach { walk(it, depth) }
                x is JsonObject && A2ui.CALL in x -> {
                    calls++
                    deepest = maxOf(deepest, depth + 1)
                    (x["args"] as? JsonObject)?.values?.forEach { walk(it, depth + 1) }
                }
            }
        }
        walk(expression, 0)
        return calls > MAX_CALLS || deepest > MAX_DEPTH
    }

    private fun literal(value: JsonElement?): String? = (value as? JsonPrimitive)?.takeIf { it.isString }?.content

    /** Every absolute path [expression] reads, wherever it stands. */
    fun absolutePaths(expression: JsonElement): Set<String> = buildSet {
        fun walk(x: JsonElement) {
            when (x) {
                is JsonArray -> x.forEach(::walk)
                is JsonObject -> {
                    literal(x[A2ui.PATH])?.takeIf { it.startsWith("/") && A2ui.CALL !in x }?.let(::add)
                    (x["args"] as? JsonObject)?.values?.forEach(::walk)
                }
                else -> Unit
            }
        }
        walk(expression)
    }

    /**
     * The value of [expression] over [data] (a surface's data model), with [item] the current
     * item inside a list function. A checked expression never throws.
     */
    fun evaluate(expression: JsonElement, data: JsonElement, item: JsonElement? = null): JsonElement = eval(expression, data, item)

    private fun eval(e: JsonElement, data: JsonElement, item: JsonElement?): JsonElement = when (e) {
        is JsonArray -> JsonArray(e.map { eval(it, data, item) })
        is JsonObject -> when {
            A2ui.CALL in e -> call(literal(e[A2ui.CALL]), e["args"] as? JsonObject ?: JsonObject(emptyMap()), data, item)
            A2ui.PATH in e -> {
                val p = literal(e[A2ui.PATH]) ?: ""
                if (p.startsWith("/")) pointer(data, p) else if (item != null) pointer(item, p) else JsonNull
            }
            else -> JsonNull
        }
        else -> e
    }

    /** Reads a JSON pointer; a missing step is null. Relative paths read from [root] too. */
    fun pointer(root: JsonElement, path: String): JsonElement {
        // Walked segment by segment without splitting: this runs once per item per path in a filter.
        var cur: JsonElement = root
        var start = 0
        while (start <= path.length) {
            val end = path.indexOf('/', start).let { if (it < 0) path.length else it }
            if (end > start) {
                val seg = path.substring(start, end)
                cur = when (cur) {
                    is JsonObject -> cur[seg] ?: return JsonNull
                    is JsonArray -> seg.toIntOrNull()?.let { cur.jsonArray(it) } ?: return JsonNull
                    else -> return JsonNull
                }
                if (cur is JsonNull) return JsonNull
            }
            start = end + 1
        }
        return cur
    }

    private fun JsonElement.jsonArray(i: Int): JsonElement? = (this as JsonArray).getOrNull(i)

    private fun call(name: String?, a: JsonObject, data: JsonElement, item: JsonElement?): JsonElement {
        fun arg(k: String): JsonElement = a[k]?.let { eval(it, data, item) } ?: JsonNull
        return when (name) {
            "and", "or" -> {
                // One decisive value (false for and, true for or) settles it, beside anything else,
                // so the rest need not be evaluated: nothing an expression does has an effect.
                val values = a["values"] as? JsonArray ?: return JsonNull
                val decisive = name == "or"
                var unknown = false
                for (value in values) {
                    when (bool(eval(value, data, item))) {
                        decisive -> return JsonPrimitive(decisive)
                        null -> unknown = true
                        else -> Unit
                    }
                }
                if (unknown) JsonNull else JsonPrimitive(!decisive)
            }
            "not" -> bool(arg("value"))?.let { JsonPrimitive(!it) } ?: JsonNull
            "if" -> when (bool(arg("condition"))) {
                true -> arg("then")
                false -> arg("else")
                null -> JsonNull
            }
            "equals" -> JsonPrimitive(same(arg("a"), arg("b")))
            "compare" -> compare(arg("a"), arg("b"), literal(a["op"]))
            "contains" -> contains(arg("text"), arg("part"))
            "concat" -> concat((a["parts"] as? JsonArray)?.map { eval(it, data, item) })
            "count" -> (arg("list") as? JsonArray)?.let { JsonPrimitive(it.size) } ?: JsonNull
            "filter", "some" -> {
                val list = boundedList(arg("list")) ?: return JsonNull
                val where = a["where"] ?: return JsonNull
                val kept = list.filter { bool(eval(where, data, it)) == true }
                if (name == "filter") JsonArray(kept) else JsonPrimitive(kept.isNotEmpty())
            }
            "sort" -> sort(boundedList(arg("list")), a["by"], literal(a["order"]) ?: "asc", data)
            "take" -> {
                val list = arg("list") as? JsonArray ?: return JsonNull
                val n = number(arg("n"))?.takeIf { it >= 0 && it == floor(it) } ?: return JsonNull
                JsonArray(list.take(minOf(n, list.size.toDouble()).toInt()))
            }
            "pluralize" -> {
                val v = number(arg("value")) ?: return JsonNull
                when {
                    v == 0.0 && "zero" in a -> arg("zero")
                    v == 1.0 && "one" in a -> arg("one")
                    else -> arg("other")
                }
            }
            else -> JsonNull
        }
    }

    private fun boundedList(value: JsonElement): JsonArray? = (value as? JsonArray)?.takeIf { it.size <= MAX_LIST_ITEMS }

    private fun bool(v: JsonElement): Boolean? = (v as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull

    private fun number(v: JsonElement): Double? = (v as? JsonPrimitive)?.takeIf { !it.isString && it.booleanOrNull == null }?.doubleOrNull

    private fun string(v: JsonElement): String? = (v as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun same(x: JsonElement, y: JsonElement): Boolean {
        val nx = number(x)
        val ny = number(y)
        if (nx != null || ny != null) return nx != null && ny != null && nx == ny
        return when {
            x is JsonArray && y is JsonArray -> x.size == y.size && x.indices.all { same(x[it], y[it]) }
            x is JsonObject && y is JsonObject -> x.keys == y.keys && x.keys.all { same(x.getValue(it), y.getValue(it)) }
            x is JsonNull || y is JsonNull -> x is JsonNull && y is JsonNull
            x is JsonPrimitive && y is JsonPrimitive -> x.isString == y.isString && x.content == y.content
            else -> false
        }
    }

    private fun compare(x: JsonElement, y: JsonElement, op: String?): JsonElement {
        val order = order(x, y) ?: return JsonNull
        return when (op) {
            "lt" -> JsonPrimitive(order < 0)
            "le" -> JsonPrimitive(order <= 0)
            "gt" -> JsonPrimitive(order > 0)
            "ge" -> JsonPrimitive(order >= 0)
            else -> JsonNull
        }
    }

    /** Numbers by value, strings by code point; null for any other pair. */
    private fun order(x: JsonElement, y: JsonElement): Int? {
        val nx = number(x)
        val ny = number(y)
        if (nx != null && ny != null) return nx.compareTo(ny)
        val sx = string(x)
        val sy = string(y)
        if (sx != null && sy != null) return codePointOrder(sx, sy)
        return null
    }

    private fun codePointOrder(a: String, b: String): Int {
        val ca = codePoints(a)
        val cb = codePoints(b)
        for (i in 0 until minOf(ca.size, cb.size)) if (ca[i] != cb[i]) return ca[i].compareTo(cb[i])
        return ca.size.compareTo(cb.size)
    }

    private fun contains(text: JsonElement, part: JsonElement): JsonElement {
        if (part !is JsonNull && string(part) == null) return JsonNull
        val needle = string(part)?.trim().orEmpty()
        if (text !is JsonNull && string(text) == null) return JsonNull
        if (needle.isEmpty()) return JsonPrimitive(true)
        val hay = string(text) ?: return JsonPrimitive(false)
        return JsonPrimitive(hay.lowercase().contains(needle.lowercase()))
    }

    private fun concat(parts: List<JsonElement>?): JsonElement {
        parts ?: return JsonNull
        val out = StringBuilder()
        for (v in parts) {
            when {
                v is JsonNull -> Unit
                v !is JsonPrimitive -> return JsonNull
                v.isString -> out.append(v.content)
                v.booleanOrNull != null -> out.append(v.content)
                else -> {
                    val d = v.doubleOrNull ?: return JsonNull
                    if (d != floor(d) || abs(d) >= 9.007199254740992E15) return JsonNull
                    out.append(d.toLong())
                }
            }
            if (out.length > MAX_STRING_LENGTH) return JsonNull
        }
        return JsonPrimitive(out.toString())
    }

    private fun sort(list: JsonArray?, by: JsonElement?, order: String, data: JsonElement): JsonElement {
        list ?: return JsonNull
        by ?: return JsonNull
        if (order !in orders) return JsonNull
        val keys = list.map { eval(by, data, it) }
        val present = keys.filter { it !is JsonNull }
        val numbers = present.all { number(it) != null }
        val strings = present.all { string(it) != null }
        if (!numbers && !strings) return JsonNull
        val withKey = list.indices.filter { keys[it] !is JsonNull }
        val without = list.indices.filter { keys[it] is JsonNull }
        val comparator = Comparator<Int> { i, j -> order(keys[i], keys[j]) ?: 0 }
        // sortedWith is stable, so equal keys keep their order in both directions.
        val sorted = withKey.sortedWith(if (order == "desc") comparator.reversed() else comparator)
        return JsonArray((sorted + without).map { list[it] })
    }

    /** True when [value] is a JSON object with no path or call anywhere inside: a literal record. */
    fun isLiteralObject(value: JsonElement?): Boolean = value is JsonObject && !containsCall(value) && !containsPath(value)

    private fun containsPath(value: JsonElement): Boolean = when (value) {
        is JsonObject -> A2ui.PATH in value || value.values.any(::containsPath)
        is JsonArray -> value.any(::containsPath)
        else -> false
    }
}
