package com.orchel.core.load

import com.orchel.core.hydration.HydrationOutcome
import com.orchel.core.profile.BaseProfile
import com.orchel.core.protocol.BindingType
import com.orchel.core.protocol.CompositionEnvelope
import com.orchel.core.state.ScopeSchema
import com.orchel.core.state.StatePaths
import com.orchel.core.state.Write
import com.orchel.core.state.Writer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * A committed load as writes into its surface scope (generic-shell, decision 4): decided by the
 * definition's binding types, never by the route. Each resolved binding is written at its data path
 * as the server; every item of a list binding whose scope declares a position also gets the one the
 * SDK gives it, which a navigate's or an item action's handle names.
 */
object SurfaceWrites {
    fun of(hydrated: HydrationOutcome.Hydrated, schema: ScopeSchema?): List<Write> = buildList {
        for ((binding, value) in hydrated.resolved) {
            add(Write(Writer.SERVER, binding.dataPath, value))
            if (binding.type != BindingType.RECORD_LIST) continue
            val position = BaseProfile.Handle.ITEM_PROPERTY
            if (StatePaths.nodeAt(schema?.schema, "${binding.dataPath}/*/$position") == null) continue
            (value as JsonArray).indices.forEach { add(Write(Writer.SDK, "${binding.dataPath}/$it/$position", JsonPrimitive(it))) }
        }
    }

    /** What each binding's place holds in a layout whose data has not arrived: an empty list, record or text, so nothing of it is mistaken for data. */
    fun empty(envelope: CompositionEnvelope): List<Pair<String, JsonElement>> = envelope.bindings.map { binding ->
        binding.dataPath to when (binding.type) {
            BindingType.RECORD_LIST -> JsonArray(emptyList())
            BindingType.RECORD -> JsonObject(emptyMap())
            BindingType.TEXT -> JsonPrimitive("")
        }
    }

    /** The places of [envelope] the load had nothing for ([hydrated] lacks them): what a layout put there goes. */
    fun missing(envelope: CompositionEnvelope, hydrated: HydrationOutcome.Hydrated): List<String> =
        envelope.bindings.map { it.dataPath } - paths(hydrated).toSet()

    /** The data paths [hydrated] writes, in order: what the renderer is hydrated with from the scope. */
    fun paths(hydrated: HydrationOutcome.Hydrated): List<String> = hydrated.resolved.map { it.first.dataPath }
}
