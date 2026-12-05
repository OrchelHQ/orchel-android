package com.orchel.core.hydration

import com.orchel.core.diagnostics.ApprovedCodes
import com.orchel.core.profile.BaseProfile
import com.orchel.core.protocol.BindingDescriptor
import com.orchel.core.protocol.BindingResolveResponse
import com.orchel.core.protocol.BindingType
import com.orchel.core.protocol.CompositionEnvelope
import com.orchel.core.state.ScopeSet
import com.orchel.core.state.StatePaths
import com.orchel.core.state.Writer
import com.orchel.core.state.leafValid
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/** Atomic hydration (design D5): the whole required result is validated before anything is committed. */
sealed interface HydrationOutcome {
    data class Hydrated(
        /**
         * Every resolved binding with the value its data path takes in the surface's data model, in
         * the definition's order (generic-shell): what [com.orchel.core.load.SurfaceWrites] commits.
         */
        val resolved: List<Pair<BindingDescriptor, JsonElement>> = emptyList(),
    ) : HydrationOutcome

    /** Approved code only: a contract denial code from the resolver, or a local shape/budget failure. */
    data class Denied(val code: String) : HydrationOutcome
}

object Hydrator {
    const val LOAD_MISMATCH = "LOAD_MISMATCH"
    const val BINDING_MISSING = "BINDING_MISSING"
    const val VALUE_SHAPE = "VALUE_SHAPE"
    const val BUDGET_RECORDS = "BUDGET_RECORDS"

    /**
     * The resolved values, each checked against the surface's scope (generic-actions): the wrapper its
     * binding type declares, then every member declared, written by the server and within its type
     * and bounds. Anything else denies the load, whichever app it is; no list exceeds the records
     * budget or its scope's bound.
     */
    fun hydrate(envelope: CompositionEnvelope, response: BindingResolveResponse, scopes: ScopeSet): HydrationOutcome {
        if (response.loadId != envelope.loadId) return HydrationOutcome.Denied(LOAD_MISMATCH)
        val schema = scopes.surface(envelope.surfaceId)?.schema
        val byRef = response.results.associateBy { it.ref }
        val resolved = mutableListOf<Pair<BindingDescriptor, JsonElement>>()
        for (binding in envelope.bindings) {
            val result = byRef[binding.ref]
            if (result == null || !result.isResolved) {
                if (binding.required) {
                    // The resolver's code is shown and logged, so only a contract denial code passes.
                    return HydrationOutcome.Denied(if (result == null) BINDING_MISSING else ApprovedCodes.denial(result.code))
                }
                continue
            }
            val node = StatePaths.nodeAt(schema, binding.dataPath) ?: return HydrationOutcome.Denied(VALUE_SHAPE)
            val value = result.value!!
            val taken: JsonElement = when (binding.type) {
                BindingType.TEXT -> {
                    if (value.keys != setOf("type", "text") || !value.typed("text")) return HydrationOutcome.Denied(VALUE_SHAPE)
                    value["text"]?.takeIf { conforms(node, it) }
                }
                BindingType.RECORD -> {
                    if (value.keys != setOf("type", "record") || !value.typed("record")) return HydrationOutcome.Denied(VALUE_SHAPE)
                    value["record"]?.takeIf { conforms(node, it) }
                }
                BindingType.RECORD_LIST -> {
                    if (value.keys != setOf("type", "items") || !value.typed("recordList")) return HydrationOutcome.Denied(VALUE_SHAPE)
                    val items = value["items"] as? JsonArray ?: return HydrationOutcome.Denied(VALUE_SHAPE)
                    val bound = (node["maxItems"] as? JsonPrimitive)?.longOrNull ?: Long.MAX_VALUE
                    if (items.size > BaseProfile.Budgets.PRIVATE_RECORDS || items.size > bound) return HydrationOutcome.Denied(BUDGET_RECORDS)
                    items.takeIf { conforms(node, it) }
                }
            } ?: return HydrationOutcome.Denied(VALUE_SHAPE)
            resolved += binding to taken
        }
        return HydrationOutcome.Hydrated(resolved)
    }

    private fun JsonObject.typed(wire: String): Boolean = (this["type"] as? JsonPrimitive)?.takeIf { it.isString }?.content == wire

    /** Whether [value] holds only what [node] declares the server writes, within its types and bounds. */
    private fun conforms(node: JsonObject, value: JsonElement): Boolean = when ((node["type"] as? JsonPrimitive)?.content) {
        "object" -> {
            val properties = node["properties"] as? JsonObject
            value is JsonObject && properties != null && value.all { (key, member) ->
                (properties[key] as? JsonObject)?.let { conforms(it, member) } == true
            }
        }
        "array" -> {
            val items = node["items"] as? JsonObject
            value is JsonArray && items != null && value.all { conforms(items, it) }
        }
        else -> StatePaths.writerOf(node) == Writer.SERVER && leafValid(node, value)
    }
}
