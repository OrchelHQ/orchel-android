package com.orchel.catalog.extension

import com.orchel.core.expr.OwnFunctionHandler
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * One pure function of the app's own (native-reach), called from a screen as a base function is. The
 * catalog compiler generates it from the function's contract as `<Name>FunctionBinding`, which reads the
 * arguments by their declared types and calls the calculation a person or Orchel Agent wrote. The same
 * arguments always give the same answer, on both platforms; it may run on any thread and often, so it
 * reads nothing else and keeps nothing. Null, a throw or an answer of another type shows nothing.
 */
interface OwnFunction {
    val name: String

    fun answer(args: FunctionArguments): Any?
}

/** The arguments a call gave an own function, each of its declared type; null for an optional one left out. */
class FunctionArguments(private val values: Map<String, JsonPrimitive>) {
    fun string(key: String): String? = values[key]?.takeIf { it.isString }?.content

    fun number(key: String): Double? = values[key]?.takeIf { !it.isString }?.doubleOrNull

    fun integer(key: String): Long? = values[key]?.takeIf { !it.isString }?.let { whole(it) }

    fun boolean(key: String): Boolean? = values[key]?.takeIf { !it.isString }?.booleanOrNull
}

internal fun OwnFunction.handler() = OwnFunctionHandler { arguments -> answer(FunctionArguments(arguments))?.let(::scalarOf) }
