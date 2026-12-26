package com.orchel.core.expr

import com.orchel.core.platform.codePointCount
import com.orchel.core.profile.BaseCatalogRules
import com.orchel.core.protocol.A2ui
import kotlin.math.abs
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * What answers one of the app's own functions (native-reach): the handler compiled into the app, given
 * the arguments present, each of its declared type, by name. It is pure: the same arguments always give
 * the same answer. It may throw; the core counts that, and an answer of another type, as null.
 */
fun interface OwnFunctionHandler {
    fun answer(arguments: Map<String, JsonPrimitive>): JsonElement?
}

/**
 * An app's own functions (native-reach) as rows of the device's one function table: what each takes and
 * answers, read by this one parser from the project manifest's entry on both platforms, and the call
 * itself. Whatever a handler does, a call answers a value of the declared type or null.
 */
object OwnFunctions {
    private val NAME = Regex("^[a-z][A-Za-z0-9]{0,63}$")
    /** The largest whole number every platform's double holds exactly. */
    private const val MAX_WHOLE = 9_007_199_254_740_991.0
    private val SCALARS = setOf("string", "number", "integer", "boolean")

    /** One argument: a scalar [type], or a string of [values]. */
    internal class Argument(val type: String, val values: Set<String>?, val required: Boolean) {
        /** [value] when it is of this argument's type, else null. */
        fun hold(value: JsonElement): JsonPrimitive? = scalar(type, value)?.takeIf { values == null || it.content in values }

        /** Whether an expression whose type is known to be [answers] (a function's declared one) can be this argument. */
        fun mayBe(answers: String?): Boolean = answers == "any" || answers == type || setOf(answers, type) == setOf("number", "integer")
    }

    /** What a function takes and the type it answers. */
    internal class Shape(val arguments: Map<String, Argument>, val returns: String)

    internal class Installed(val shape: Shape, val handler: OwnFunctionHandler)

    /** The function [name]'s declaration [declared] (JSON text); throws [IllegalArgumentException] naming what does not fit, a name of the base's included. */
    internal fun parse(name: String, declared: String): Shape {
        require(NAME.matches(name)) { "$name is not a function's name" }
        require(name !in BaseCatalogRules.functionReturnTypes && name !in LocalActions.names) { "$name is a base function" }
        val doc = try {
            Json.parseToJsonElement(declared)
        } catch (_: SerializationException) {
            null
        } as? JsonObject
        requireNotNull(doc) { "$name is not a JSON object" }
        require(doc.keys.all { it in setOf("args", "required", "returns") }) { "$name has unknown members ${doc.keys}" }
        val returns = text(doc["returns"])
        require(returns in SCALARS) { "$name returns $returns, none of $SCALARS" }
        val required = (doc["required"] ?: JsonArray(emptyList())).let { list -> requireNotNull(list as? JsonArray) { "$name.required is not a list" }.map { requireNotNull(text(it)) { "$name.required is not text" } } }
        val arguments = requireNotNull(doc["args"] as? JsonObject) { "$name.args is not an object" }.mapValues { (key, value) -> argument("$name.$key", value, key in required) }
        require(arguments.keys.containsAll(required)) { "$name requires ${required - arguments.keys}, which it does not take" }
        return Shape(arguments, checkNotNull(returns))
    }

    private fun argument(at: String, value: JsonElement, required: Boolean): Argument {
        val (kind, given) = requireNotNull((value as? JsonObject)?.entries?.singleOrNull()) { "$at has no single type" }
        return when (kind) {
            "type" -> Argument(requireNotNull(text(given)?.takeIf { it in SCALARS }) { "$at is none of $SCALARS" }, null, required)
            "enum" -> {
                val values = (given as? JsonArray)?.map { requireNotNull(text(it)) { "$at has a value that is not text" } }
                require(!values.isNullOrEmpty()) { "$at has no values" }
                Argument("string", values.toSet(), required)
            }
            else -> throw IllegalArgumentException("$at has an unknown type $kind")
        }
    }

    /**
     * The static check of a call's [args], or null when they fit: every required argument there, none it
     * does not take, a literal of the declared type, and a call that can answer it. A path's value is
     * judged when it is read.
     */
    internal fun check(shape: Shape, args: JsonObject): String? {
        if (args.keys.any { it !in shape.arguments } || shape.arguments.any { (key, argument) -> argument.required && key !in args }) return Expressions.FUNCTION_ARGS
        val fit = args.all { (key, value) ->
            val argument = shape.arguments.getValue(key)
            when {
                // As the base's: an argument with a list of values is written out, never read or worked out.
                argument.values != null -> argument.hold(value) != null
                A2ui.isCall(value) -> A2ui.callName(value)?.let(Expressions::returnType).let { it == null || argument.mayBe(it) }
                value is JsonPrimitive -> argument.hold(value) != null
                else -> A2ui.path(value) != null
            }
        }
        return if (fit) null else Expressions.FUNCTION_ARGS
    }

    /** [function]'s answer over its evaluated [values]: null for a required value missing, one of another type, a throw, or an answer that is not of the declared type. */
    internal fun answer(function: Installed, values: Map<String, JsonElement>): JsonElement {
        val given = LinkedHashMap<String, JsonPrimitive>()
        for ((key, argument) in function.shape.arguments) {
            val value = values[key] ?: JsonNull
            if (value is JsonNull) {
                if (argument.required) return JsonNull else continue
            }
            given[key] = argument.hold(value) ?: return JsonNull
        }
        val answer = try {
            function.handler.answer(given)
        } catch (_: Throwable) {
            null
        }
        return answer?.let { scalar(function.shape.returns, it) }?.let(::written) ?: JsonNull
    }

    /** [value] when it is a finite scalar of [type], text within the bound; else null. */
    private fun scalar(type: String, value: JsonElement): JsonPrimitive? {
        val scalar = (value as? JsonPrimitive)?.takeIf { it !is JsonNull } ?: return null
        val number = scalar.takeIf { !it.isString && it.booleanOrNull == null }?.doubleOrNull?.takeIf { it.isFinite() }
        val holds = when (type) {
            "string" -> scalar.isString && codePointCount(scalar.content) <= Expressions.MAX_STRING_LENGTH
            "boolean" -> !scalar.isString && scalar.booleanOrNull != null
            "integer" -> number != null && number % 1.0 == 0.0 && abs(number) <= MAX_WHOLE
            else -> number != null
        }
        return scalar.takeIf { holds }
    }

    /** An answer as it is kept: a number at no more than 15 significant digits, as the core's decimals are, a whole one without a fraction. */
    private fun written(value: JsonPrimitive): JsonPrimitive? {
        val number = value.takeIf { !it.isString && it.booleanOrNull == null }?.doubleOrNull ?: return value
        val rounded = Decimal.significant(number)
        return if (rounded % 1.0 == 0.0 && abs(rounded) < 1e15) JsonPrimitive(rounded.toLong()) else JsonPrimitive(rounded)
    }

    private fun text(value: JsonElement?): String? = (value as? JsonPrimitive)?.takeIf { it.isString }?.content
}
