package com.orchel.core.protocol

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The reserved keys of the A2UI 1.0 wire the device validates (a2ui-1-0; `vendor/a2ui/v1_0/`): a
 * binding is `{"@path": p}`, a function call `{"@call": name, "args": {…}}` with no `returnType` (its
 * type is the catalog's), and a component's envelope keys start with `@`. A plain object may not
 * carry an `@` key, so a key alone tells a binding or a call from data.
 */
object A2ui {
    const val PATH = "@path"
    const val CALL = "@call"
    const val ACCESSIBILITY = "@accessibility"
    const val CHECKS = "@checks"
    const val CATALOG_ID = "@catalogId"
    const val METADATA = "@metadata"
    const val INDEX = "@index"

    /** The path of a binding: [value] is exactly `{"@path": "<string>"}`, else null. */
    fun path(value: JsonElement?): String? =
        (value as? JsonObject)?.takeIf { it.size == 1 }?.get(PATH)?.let { it as? JsonPrimitive }?.takeIf { it.isString }?.content

    /** Whether [value] is a function call object (it carries `@call`). */
    fun isCall(value: JsonElement?): Boolean = value is JsonObject && CALL in value

    /** The function a call names, or null when [value] is no call or names none. */
    fun callName(value: JsonElement?): String? =
        ((value as? JsonObject)?.get(CALL) as? JsonPrimitive)?.takeIf { it.isString }?.content
}
