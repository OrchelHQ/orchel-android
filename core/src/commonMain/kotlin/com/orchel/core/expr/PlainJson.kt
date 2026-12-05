package com.orchel.core.expr

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Between kotlinx JSON trees and the plain Map/List/primitive values the A2UI data model and its
 * function calls carry: the renderer hydrates with [toPlain], and the catalog's function adapters
 * hand what the engine passes them to [Expressions] through [plainToJson].
 */
fun JsonElement.toPlain(): Any? = when (this) {
    JsonNull -> null
    is JsonPrimitive -> when {
        isString -> content
        else -> booleanOrNull ?: longOrNull ?: doubleOrNull ?: content
    }
    is JsonArray -> map { it.toPlain() }
    is JsonObject -> entries.associate { (k, v) -> k to v.toPlain() }
}

/** A plain value as JSON; anything that is not JSON data (a function, an object of another kind) is null. */
fun plainToJson(value: Any?): JsonElement = when (value) {
    null -> JsonNull
    is JsonElement -> value
    is String -> JsonPrimitive(value)
    is Boolean -> JsonPrimitive(value)
    is Int, is Long, is Short, is Byte -> JsonPrimitive((value as Number).toLong())
    is Number -> JsonPrimitive(value.toDouble())
    is Map<*, *> -> JsonObject(value.entries.mapNotNull { (k, v) -> (k as? String)?.let { it to plainToJson(v) } }.toMap())
    is Iterable<*> -> JsonArray(value.map(::plainToJson))
    is Array<*> -> JsonArray(value.map(::plainToJson))
    else -> JsonNull
}
