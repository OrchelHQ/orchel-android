package com.orchel.catalog.testing

import com.orchel.catalog.extension.CatalogExtension
import com.orchel.catalog.extension.OrchelCatalog
import com.orchel.core.expr.Expressions
import com.orchel.core.protocol.A2ui
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail

/** One example of an own function's contract: its arguments and what it answers, both as JSON text (`null` for nothing). */
class FunctionExample(val name: String, val args: String, val returns: String)

/** What the generated test holds an own function to (native-reach): its contract's examples. */
class FunctionContract(val extension: CatalogExtension, val function: String, val examples: List<FunctionExample>)

/**
 * The contract test of one of the app's own functions (native-reach), called as a screen calls it, through
 * the core's evaluator. A function that reads a clock or keeps something between calls fails here.
 */
class FunctionCheck(private val contract: FunctionContract) {
    private val name = contract.function

    init {
        OrchelCatalog.install(contract.extension)
        assertTrue("$name: it has no examples", contract.examples.isNotEmpty())
    }

    /** Every example answers what the contract says, and the same when it is asked again after the others. */
    fun examples() {
        for (round in listOf("", " the second time")) {
            for (example in contract.examples) {
                val call = call(arguments(example))
                Expressions.check(call)?.let { fail("$name: ${example.name}: its arguments are not what the contract takes ($it)") }
                val expected = Json.parseToJsonElement(example.returns)
                val answer = Expressions.evaluate(call, JsonNull)
                if (!sameValue(expected, answer)) fail("$name: ${example.name}: it answered $answer$round, and the contract says $expected")
            }
        }
    }

    /** Each required argument left out, null, or of another type answers nothing, whatever the calculation does. */
    fun badInput() {
        val declared = Json.parseToJsonElement(contract.extension.rules.functions.getValue(name)).jsonObject
        val types = declared.getValue("args").jsonObject
        val good = arguments(contract.examples.first())
        for (key in (declared["required"] as? JsonArray).orEmpty().map { (it as JsonPrimitive).content }) {
            val other = if ((types.getValue(key).jsonObject["type"] as? JsonPrimitive)?.content == "string") JsonPrimitive(1) else JsonPrimitive("?")
            val read = JsonObject(mapOf(A2ui.PATH to JsonPrimitive("/value")))
            for ((what, args, value) in listOf(
                Triple("is missing", good - key, JsonNull),
                Triple("is null", good + (key to read), JsonNull),
                Triple("is of another type", good + (key to read), other),
            )) {
                assertEquals("$name: $key $what, and it answered", JsonNull, Expressions.evaluate(call(JsonObject(args)), JsonObject(mapOf("value" to value))))
            }
        }
    }

    private fun arguments(example: FunctionExample): JsonObject = Json.parseToJsonElement(example.args).jsonObject

    private fun call(args: JsonObject) = JsonObject(mapOf(A2ui.CALL to JsonPrimitive(name), "args" to args))
}

/** Whether [written] in a contract is what the device has: a number at the 15 digits it keeps. */
internal fun sameValue(written: JsonElement, had: JsonElement): Boolean {
    val (a, b) = numeral(written) to numeral(had)
    if (a == null || b == null) return written == had
    return a == b || String.format(Locale.ROOT, "%.14e", a) == String.format(Locale.ROOT, "%.14e", b)
}

private fun numeral(value: JsonElement): Double? = (value as? JsonPrimitive)?.takeIf { it !is JsonNull && !it.isString && it.booleanOrNull == null }?.doubleOrNull
