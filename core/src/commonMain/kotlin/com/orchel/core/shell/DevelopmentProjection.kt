package com.orchel.core.shell

import com.orchel.core.expr.Expressions
import com.orchel.core.expr.Visibility
import com.orchel.core.profile.CatalogRefs
import com.orchel.core.platform.sha256
import kotlinx.serialization.json.*

/**
 * A fixed projection over a committed definition, for the Studio's development inspection. No branch
 * returns data-model values.
 */
object DevelopmentProjection {
    fun checkpoint(nonce:String,bundle:String?,surface:String?,subject:String?,expectedSurface:String,expectedSubject:String):JsonObject {
        fun match(actual:String?,expected:String) = when(actual) { null -> "unavailable";expected -> "matched";else -> "different" }
        return buildJsonObject {
            put("kind","feature-checkpoint");put("nonce",nonce)
            put("surfaceMatch",match(surface,expectedSurface));put("subjectMatch",match(subject,expectedSubject))
            put("bundle",bundle?.let(::JsonPrimitive) ?: JsonNull)
        }
    }

    fun digest(components: List<JsonObject>): String {
        fun canonical(value: JsonElement): JsonElement = when (value) {
            is JsonObject -> JsonObject(value.entries.sortedBy { it.key }.associate { it.key to canonical(it.value) })
            is JsonArray -> JsonArray(value.map { canonical(it) })
            else -> value
        }
        val bytes = canonical(JsonArray(components)).toString().encodeToByteArray()
        return sha256(bytes).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    }

    fun result(nonce: String, bundle: String?, reason: String, action: String = "unavailable", present: List<String> = emptyList()): JsonObject = buildJsonObject {
        put("nonce", nonce)
        put("bundle", bundle?.let(::JsonPrimitive) ?: JsonNull)
        put("reason", reason)
        put("visibility", when (reason) {
            "VISIBLE" -> "visible"
            "CONDITION_FALSE", "ANCESTOR_HIDDEN", "EMPTY_LIST", "UNREACHABLE" -> "hidden"
            else -> "unavailable"
        })
        put("actionState", action)
        put("present", JsonArray(present.map(::JsonPrimitive)))
    }

    fun visibility(components: List<JsonObject>, model: JsonObject, selected: String): String {
        val byId = components.associateBy { it["id"]?.jsonPrimitive?.content }
        var visited = 0
        fun visit(id: String, inherited: String?, depth: Int): String? {
            if (depth > 64 || ++visited > 4096) return "PROJECTION_UNAVAILABLE"
            val node = byId[id] ?: return null
            val reason = inherited ?: if (Visibility.shows(node["visible"], model)) "VISIBLE" else "CONDITION_FALSE"
            if (id == selected) return reason
            for (ref in CatalogRefs.refs(node)) {
                val child = when {
                    reason == "CONDITION_FALSE" -> "ANCESTOR_HIDDEN"
                    reason != "VISIBLE" -> reason
                    ref.listPath == null -> null
                    (Expressions.pointer(model, ref.listPath!!) as? JsonArray).isNullOrEmpty() -> "EMPTY_LIST"
                    else -> "REPEATED_INSTANCE"
                }
                visit(ref.id, child, depth + 1)?.let { return it }
            }
            return null
        }
        return visit("root", null, 1) ?: "UNREACHABLE"
    }
}
