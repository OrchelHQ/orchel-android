package com.orchel.catalog.testing

import com.orchel.catalog.extension.ActionContext
import com.orchel.catalog.extension.CatalogExtension
import com.orchel.catalog.extension.OrchelCatalog
import com.orchel.catalog.extension.OwnAction
import com.orchel.catalog.extension.OwnActionPlugin
import com.orchel.core.plugin.DeviceEvents
import com.orchel.core.plugin.PluginRequest
import com.orchel.core.plugin.PluginStatus
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail

/**
 * One example of an own action's contract: the [context] a screen gives it (JSON, a path's value under
 * its key without `Path`), the handler's typed [input] and [answer], and what the screen is then
 * [writes] (JSON, `status` with it).
 */
class ActionExample<out Input, out Answer>(val name: String, val context: String, val input: Input, val answer: Answer, val writes: String)

/** What the generated test holds an own action to (native-reach): its contract's examples. */
class ActionContract<Input, Answer>(val extension: CatalogExtension, val action: OwnAction<Input, Answer>, val examples: List<ActionExample<Input, Answer>>)

/**
 * The contract test of one of the app's own device actions (native-reach): what surrounds the handler,
 * with no phone. What the handler itself does on a phone is a person's check.
 */
class ActionCheck<Input, Answer>(private val contract: ActionContract<Input, Answer>) {
    private val event = contract.action.event

    init {
        OrchelCatalog.install(contract.extension)
        assertTrue("$event: it has no examples", contract.examples.isNotEmpty())
    }

    /** Every example's context is read into its input, and its answer written as the contract declares. */
    fun examples() {
        for (example in contract.examples) {
            val at = "$event: ${example.name}"
            assertEquals("$at: the input read", example.input, contract.action.read(ActionContext(context(example))))
            val result = OwnActionPlugin.resultOf(contract.action.write(example.answer))
            assertTrue("$at: the answer is not one the contract declares", DeviceEvents.mayAnswer(event, result))
            val written = JsonObject(result.values + ("status" to JsonPrimitive(result.status.wire)))
            val expected = Json.parseToJsonElement(example.writes).jsonObject
            if (written.keys != expected.keys || written.any { (key, value) -> !sameValue(expected.getValue(key), value) }) fail("$at: it writes $written, and the contract says $expected")
        }
    }

    /** With no screen to run over, it answers `unavailable` and writes nothing else. */
    fun unavailable() = runBlocking {
        val result = OwnActionPlugin(contract.action) { null }.run(PluginRequest(event, context(contract.examples.first())))
        assertEquals("$event: with no screen", PluginStatus.UNAVAILABLE, result.status)
        assertTrue("$event: with no screen it writes a value", result.values.isEmpty())
    }

    private fun context(example: ActionExample<*, *>): JsonObject = Json.parseToJsonElement(example.context).jsonObject
}
