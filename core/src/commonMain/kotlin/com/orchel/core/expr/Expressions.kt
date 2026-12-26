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

    /** The work one evaluation may take before it is given up: a list function over 100 items inside another takes about 10,000 for each call in it. */
    const val MAX_STEPS = 250_000

    /** The characters read in one step. */
    const val CHARS_PER_STEP = 64

    /** Refusal codes, shared with the platform's checks and the project service. */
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
        // base-reach: exact arithmetic, dates and the phone's language.
        "add" to Shape(setOf("values")),
        "subtract" to Shape(setOf("a", "b")),
        "multiply" to Shape(setOf("values")),
        "divide" to Shape(setOf("a", "b", "places")),
        "round" to Shape(setOf("value", "places")),
        "sum" to Shape(setOf("list", "by"), setOf("list")),
        "min" to Shape(setOf("list", "by"), setOf("list")),
        "max" to Shape(setOf("list", "by"), setOf("list")),
        "number" to Shape(setOf("text")),
        "today" to Shape(emptySet()),
        "now" to Shape(emptySet()),
        "dateAdd" to Shape(setOf("date", "amount", "unit")),
        "dateDiff" to Shape(setOf("from", "to", "unit")),
        "dateCompare" to Shape(setOf("a", "b", "op")),
        "formatNumber" to Shape(setOf("value", "places", "style"), setOf("value")),
        "formatCurrency" to Shape(setOf("value", "currency")),
        "formatDate" to Shape(setOf("date", "style")),
    )

    /** The type the catalog declares for the function [name], or null for one it leaves out. */
    fun returnType(name: String): String? = BaseProfile.functionReturnTypes[name]

    /** Every function an expression may call: the catalog's and the app's own (native-reach). */
    val names: Set<String> get() = functions.keys + BaseProfile.ownFunctions.keys

    private fun isFunction(name: String?): Boolean = name in functions || name in BaseProfile.ownFunctions

    /** The argument names [name] takes, or null for a function this build has not. */
    fun arguments(name: String): Set<String>? = functions[name]?.allowed ?: BaseProfile.ownFunctions[name]?.shape?.arguments?.keys

    /**
     * The functions [value] calls anywhere inside that are none of the base's (native-reach): the app's
     * own, which this build may lack or hold at another digest than the release names.
     */
    fun ownCalls(value: JsonElement): Set<String> = buildSet {
        fun walk(x: JsonElement) {
            when (x) {
                is JsonArray -> x.forEach(::walk)
                is JsonObject -> {
                    literal(x[A2ui.CALL])?.takeIf { it !in functions && it !in LocalActions.names }?.let(::add)
                    x.values.forEach(::walk)
                }
                else -> Unit
            }
        }
        walk(value)
    }

    /** The list functions whose [itemArguments] read the current item through relative paths. */
    val itemReaders: Set<String> = setOf("filter", "sort", "some", "sum", "min", "max")
    val itemArguments: Set<String> = setOf("where", "by")

    /** The list functions whose result holds items of their `list`, unchanged (the manifest's `listMirrors`). */
    val listMirrors: Set<String> = setOf("filter", "sort", "take")

    private val compareOps = setOf("lt", "le", "gt", "ge")
    private val orders = setOf("asc", "desc")
    private val dateOps = compareOps + "eq"
    private val numberStyles = setOf("decimal", "percent")

    /** Whether [value] is a call object. */
    fun isCall(value: JsonElement?): Boolean = A2ui.isCall(value)

    /** Whether [value] is a call anywhere inside, at any depth. */
    fun containsCall(value: JsonElement?): Boolean = when (value) {
        is JsonObject -> A2ui.CALL in value || value.values.any(::containsCall)
        is JsonArray -> value.any(::containsCall)
        else -> false
    }

    /** What a call can be asked to answer where it stands (a2ui-1-0's v0.9 adapter). */
    val answerTypes: List<String> = listOf("string", "boolean", "number")

    /** The types [name] may stand for without being declared to answer them: every one but its own. */
    fun otherTypes(name: String): List<String> = answerTypes - setOfNotNull(returnType(name))

    /**
     * The engine-only name of [name] answering [type] (`if` answering a string is `if_string`). The
     * v0.9 engine takes a call where a string, a boolean or a number stands only from a function
     * registered with that return type, and a function has one, so each is registered once more per
     * other type (native-reach: a function that answers a number may be a `Text`'s words). The name is
     * never on the wire and never in a catalog, and no function's own name can be one: those have no `_`.
     */
    fun typedName(name: String, type: String): String = "${name}_$type"

    /** [answer] where a [type] is asked for: a number or a boolean as the text it is written in, and null for one that cannot stand there. */
    fun asked(answer: JsonElement, type: String): JsonElement {
        val value = (answer as? JsonPrimitive)?.takeIf { it !is JsonNull } ?: return JsonNull
        val boolean = !value.isString && value.booleanOrNull != null
        return when (type) {
            "string" -> if (value.isString) value else JsonPrimitive(Decimal.parse(value.content)?.toString() ?: value.content)
            "boolean" -> value.takeIf { boolean }
            else -> value.takeIf { !value.isString && !boolean }
        } ?: JsonNull
    }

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
            isFunction(literal(value[A2ui.CALL])) ->
                JsonObject(value + ("args" to JsonObject(mapOf(SEALED_ARGS to JsonPrimitive(value["args"].toString())))))
            else -> JsonObject(value.mapValues { (key, inner) -> if (key == "functionCall") inner else seal(inner) })
        }
        else -> value
    }

    /**
     * The static check: null to accept, or the refusal code. Nothing is evaluated. The bounds are
     * counted over the whole expression first, so one over them is `EXPRESSION_BOUND` whatever else
     * is wrong in it. A call of a function in [lacking] (native-reach: the app's own the release names
     * and this build lacks) is judged by its form and its inner expressions alone; it answers null.
     */
    fun check(expression: JsonElement, lacking: Set<String> = emptySet()): String? {
        if (overBounds(expression)) return EXPRESSION_BOUND
        fun walk(x: JsonElement, depth: Int): String? {
            when (x) {
                is JsonArray -> return x.firstNotNullOfOrNull { walk(it, depth) }
                is JsonObject -> {
                    if (A2ui.CALL in x) {
                        // A 1.0 call carries no returnType: its type is the catalog's.
                        if (x.keys.any { it !in setOf(A2ui.CALL, "args") }) return FUNCTION_ARGS
                        val name = (x[A2ui.CALL] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return FUNCTION_ARGS
                        val shape = functions[name]
                        val own = BaseProfile.ownFunctions[name]?.shape.takeIf { name !in lacking }
                        if (shape == null && own == null && name !in lacking) return FUNCTION_UNKNOWN
                        val args = x["args"] ?: return FUNCTION_ARGS
                        if (args !is JsonObject) return FUNCTION_ARGS
                        if (shape != null) {
                            if (args.keys.any { it !in shape.allowed } || shape.required.any { it !in args }) return FUNCTION_ARGS
                            argumentRule(name, args)?.let { return it }
                        }
                        own?.let { OwnFunctions.check(it, args) }?.let { return it }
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
        A2ui.callName(call)?.takeIf(::isFunction)?.let(::returnType) in setOf("boolean", "any")

    private fun argumentRule(name: String, args: JsonObject): String? = when (name) {
        "compare" -> FUNCTION_ARGS.takeUnless { literal(args["op"]) in compareOps }
        "sort" -> FUNCTION_ARGS.takeIf { "order" in args && literal(args["order"]) !in orders }
        "dateAdd", "dateDiff" -> FUNCTION_ARGS.takeIf { PhoneDates.Unit.of(literal(args["unit"])) == null }
        "dateCompare" -> FUNCTION_ARGS.takeUnless { literal(args["op"]) in dateOps }
        "formatNumber" -> FUNCTION_ARGS.takeIf { "style" in args && literal(args["style"]) !in numberStyles }
        "formatDate" -> FUNCTION_ARGS.takeIf { dateStyle(args) == null }
        "and", "or", "add", "multiply" -> FUNCTION_ARGS.takeUnless { (args["values"] as? JsonArray)?.size in 2..8 }
        "concat" -> FUNCTION_ARGS.takeUnless { (args["parts"] as? JsonArray)?.size in 1..16 }
        else -> null
    }

    private fun dateStyle(args: JsonObject): DateStyle? = literal(args["style"]).let { style -> DateStyle.entries.firstOrNull { it.wire == style } }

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
     * item inside a list function and [world] the phone's clock, zone and language. A checked
     * expression never throws. One that takes more than [MAX_STEPS] steps over this data (list
     * functions inside list functions multiply) answers null, as one that cannot be worked out does.
     */
    fun evaluate(expression: JsonElement, data: JsonElement, item: JsonElement? = null, world: PhoneWorld = PhoneWorld.DEVICE): JsonElement =
        try {
            eval(expression, data, item, Run(world))
        } catch (_: Spent) {
            JsonNull
        }

    /** One evaluation: the phone's [world], and how much work is left before it is given up. */
    private class Run(val world: PhoneWorld) {
        private var left = MAX_STEPS

        /** One step, and one more for each [CHARS_PER_STEP] of [text] characters (or list items) read. */
        fun step(text: Int = 0) {
            left -= 1 + text / CHARS_PER_STEP
            if (left < 0) throw Spent()
        }
    }

    private class Spent : RuntimeException()

    private fun eval(e: JsonElement, data: JsonElement, item: JsonElement?, run: Run): JsonElement {
        run.step()
        return evalStep(e, data, item, run)
    }

    private fun evalStep(e: JsonElement, data: JsonElement, item: JsonElement?, run: Run): JsonElement = when (e) {
        is JsonArray -> JsonArray(e.map { eval(it, data, item, run) })
        is JsonObject -> when {
            A2ui.CALL in e -> call(literal(e[A2ui.CALL]), e["args"] as? JsonObject ?: JsonObject(emptyMap()), data, item, run)
            A2ui.PATH in e -> {
                val p = literal(e[A2ui.PATH]) ?: ""
                run.step(p.length)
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

    private fun call(name: String?, a: JsonObject, data: JsonElement, item: JsonElement?, run: Run): JsonElement {
        fun arg(k: String): JsonElement = a[k]?.let { eval(it, data, item, run) } ?: JsonNull
        return when (name) {
            "and", "or" -> {
                // One decisive value (false for and, true for or) settles it, beside anything else,
                // so the rest need not be evaluated: nothing an expression does has an effect.
                val values = a["values"] as? JsonArray ?: return JsonNull
                val decisive = name == "or"
                var unknown = false
                for (value in values) {
                    when (bool(eval(value, data, item, run))) {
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
            "equals" -> JsonPrimitive(same(arg("a"), arg("b"), run))
            "compare" -> compare(arg("a"), arg("b"), literal(a["op"]), run)
            "contains" -> contains(arg("text"), arg("part"), run)
            "concat" -> concat((a["parts"] as? JsonArray)?.map { eval(it, data, item, run) }, run)
            "count" -> (arg("list") as? JsonArray)?.let { JsonPrimitive(it.size) } ?: JsonNull
            "filter", "some" -> {
                val list = boundedList(arg("list")) ?: return JsonNull
                val where = a["where"] ?: return JsonNull
                val kept = list.filter { bool(eval(where, data, it, run)) == true }
                if (name == "filter") JsonArray(kept) else JsonPrimitive(kept.isNotEmpty())
            }
            "sort" -> sort(boundedList(arg("list")), a["by"], literal(a["order"]) ?: "asc", data, run)
            "take" -> {
                val list = arg("list") as? JsonArray ?: return JsonNull
                run.step(list.size)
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
            "add" -> fold(a["values"] as? JsonArray, data, item, run) { x, y -> x + y }.json()
            "multiply" -> fold(a["values"] as? JsonArray, data, item, run) { x, y -> x * y }.json()
            "subtract" -> decimal(arg("b"))?.let { b -> decimal(arg("a"))?.plus(-b) }.json()
            "divide" -> places(arg("places"))?.let { n -> decimal(arg("b"))?.let { b -> decimal(arg("a"))?.over(b, n) } }.json()
            "round" -> places(arg("places"))?.let { decimal(arg("value"))?.rounded(it) }.json()
            "sum", "min", "max" -> {
                val list = boundedList(arg("list")) ?: return JsonNull
                val by = a["by"]
                val numbers = list.map { decimal(if (by == null) it else eval(by, data, it, run)) ?: return JsonNull }
                when (name) {
                    "sum" -> numbers.fold(Decimal.ZERO as Decimal?) { x, y -> x?.plus(y) }.json()
                    // Doubles order numbers of 15 digits as their digits do.
                    "min" -> numbers.minByOrNull { it.toString().toDouble() }.json()
                    else -> numbers.maxByOrNull { it.toString().toDouble() }.json()
                }
            }
            "number" -> arg("text").let { v -> decimal(v) ?: string(v)?.let { run.step(it.length); PhoneNumbers.read(it, run.world.language) } }.json()
            "today" -> JsonPrimitive(PhoneDates.today(run.world))
            "now" -> JsonPrimitive(PhoneDates.now(run.world))
            "dateAdd" -> {
                val unit = PhoneDates.Unit.of(literal(a["unit"])) ?: return JsonNull
                val amount = decimal(arg("amount"))?.toInt(-10_000_000..10_000_000) ?: return JsonNull
                string(arg("date"))?.let { PhoneDates.add(it, amount, unit, run.world.zone) }.json()
            }
            "dateDiff" -> {
                val unit = PhoneDates.Unit.of(literal(a["unit"])) ?: return JsonNull
                val from = string(arg("from")) ?: return JsonNull
                val to = string(arg("to")) ?: return JsonNull
                PhoneDates.between(from, to, unit, run.world.zone)?.let { JsonPrimitive(it) } ?: JsonNull
            }
            "dateCompare" -> {
                val order = PhoneDates.order(string(arg("a")) ?: return JsonNull, string(arg("b")) ?: return JsonNull, run.world.zone) ?: return JsonNull
                if (literal(a["op"]) == "eq") JsonPrimitive(order == 0) else ordered(order, literal(a["op"]))
            }
            "formatNumber" -> {
                val value = decimal(arg("value")) ?: return JsonNull
                val n = if ("places" in a) places(arg("places")) ?: return JsonNull else null
                PhoneNumbers.format(value, n, literal(a["style"]) == "percent", run.world.language).json()
            }
            "formatCurrency" -> {
                val value = decimal(arg("value")) ?: return JsonNull
                string(arg("currency"))?.let { PhoneNumbers.currency(value, it, run.world.language) }.json()
            }
            "formatDate" -> {
                val style = dateStyle(a) ?: return JsonNull
                string(arg("date"))?.let { PhoneDates.format(it, style, run.world) }.json()
            }
            // native-reach: the app's own, through its handler.
            else -> BaseProfile.ownFunctions[name]?.let { own -> OwnFunctions.answer(own, own.shape.arguments.keys.associateWith(::arg)) } ?: JsonNull
        }
    }

    private fun boundedList(value: JsonElement): JsonArray? = (value as? JsonArray)?.takeIf { it.size <= MAX_LIST_ITEMS }

    private fun bool(v: JsonElement): Boolean? = (v as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull

    private fun number(v: JsonElement): Double? = (v as? JsonPrimitive)?.takeIf { !it.isString && it.booleanOrNull == null }?.doubleOrNull

    /** [v] as exact digits (base-reach), or null for no number, or one no 15 digits write. */
    private fun decimal(v: JsonElement): Decimal? {
        val value = number(v) ?: return null
        return Decimal.parse((v as JsonPrimitive).content)?.takeIf { it.toString().toDouble() == value } ?: Decimal.parse(value.toString())
    }

    private fun places(v: JsonElement): Int? = decimal(v)?.toInt(0..Decimal.MAX_PLACES)

    private inline fun fold(values: JsonArray?, data: JsonElement, item: JsonElement?, run: Run, step: (Decimal, Decimal) -> Decimal?): Decimal? {
        var total: Decimal? = null
        for (value in values ?: return null) {
            val next = decimal(eval(value, data, item, run)) ?: return null
            total = if (total == null) next else step(total, next) ?: return null
        }
        return total
    }

    private fun Decimal?.json(): JsonElement = this?.toJson() ?: JsonNull

    private fun String?.json(): JsonElement = this?.let { JsonPrimitive(it) } ?: JsonNull

    private fun string(v: JsonElement): String? = (v as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun same(x: JsonElement, y: JsonElement, run: Run): Boolean {
        run.step(((x as? JsonPrimitive)?.content?.length ?: 0))
        val nx = number(x)
        val ny = number(y)
        if (nx != null || ny != null) return nx != null && ny != null && nx == ny
        return when {
            x is JsonArray && y is JsonArray -> x.size == y.size && x.indices.all { same(x[it], y[it], run) }
            x is JsonObject && y is JsonObject -> x.keys == y.keys && x.keys.all { same(x.getValue(it), y.getValue(it), run) }
            x is JsonNull || y is JsonNull -> x is JsonNull && y is JsonNull
            x is JsonPrimitive && y is JsonPrimitive -> x.isString == y.isString && x.content == y.content
            else -> false
        }
    }

    private fun compare(x: JsonElement, y: JsonElement, op: String?, run: Run): JsonElement {
        return ordered(order(x, y, run) ?: return JsonNull, op)
    }

    private fun ordered(order: Int, op: String?): JsonElement =
        when (op) {
            "lt" -> JsonPrimitive(order < 0)
            "le" -> JsonPrimitive(order <= 0)
            "gt" -> JsonPrimitive(order > 0)
            "ge" -> JsonPrimitive(order >= 0)
            else -> JsonNull
        }

    /** Numbers by value, strings by code point; null for any other pair. */
    private fun order(x: JsonElement, y: JsonElement, run: Run): Int? {
        val nx = number(x)
        val ny = number(y)
        if (nx != null && ny != null) return nx.compareTo(ny)
        val sx = string(x)
        val sy = string(y)
        if (sx != null && sy != null) {
            run.step(sx.length + sy.length)
            return codePointOrder(sx, sy)
        }
        return null
    }

    private fun codePointOrder(a: String, b: String): Int {
        val ca = codePoints(a)
        val cb = codePoints(b)
        for (i in 0 until minOf(ca.size, cb.size)) if (ca[i] != cb[i]) return ca[i].compareTo(cb[i])
        return ca.size.compareTo(cb.size)
    }

    private fun contains(text: JsonElement, part: JsonElement, run: Run): JsonElement {
        run.step((string(text)?.length ?: 0) + (string(part)?.length ?: 0))
        if (part !is JsonNull && string(part) == null) return JsonNull
        val needle = string(part)?.trim().orEmpty()
        if (text !is JsonNull && string(text) == null) return JsonNull
        if (needle.isEmpty()) return JsonPrimitive(true)
        val hay = string(text) ?: return JsonPrimitive(false)
        return JsonPrimitive(hay.lowercase().contains(needle.lowercase()))
    }

    private fun concat(parts: List<JsonElement>?, run: Run): JsonElement {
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
        run.step(out.length)
        return JsonPrimitive(out.toString())
    }

    private fun sort(list: JsonArray?, by: JsonElement?, order: String, data: JsonElement, run: Run): JsonElement {
        list ?: return JsonNull
        by ?: return JsonNull
        if (order !in orders) return JsonNull
        val keys = list.map { eval(by, data, it, run) }
        val present = keys.filter { it !is JsonNull }
        val numbers = present.all { number(it) != null }
        val strings = present.all { string(it) != null }
        if (!numbers && !strings) return JsonNull
        val withKey = list.indices.filter { keys[it] !is JsonNull }
        val without = list.indices.filter { keys[it] is JsonNull }
        val comparator = Comparator<Int> { i, j -> order(keys[i], keys[j], run) ?: 0 }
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
