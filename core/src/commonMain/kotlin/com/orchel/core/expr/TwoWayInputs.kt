package com.orchel.core.expr

import com.orchel.core.profile.ValueType
import com.orchel.core.protocol.A2ui
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.abs
import kotlin.math.floor

/** A value a two-way input writes (catalog-base-components; FR-K-21), one per [ValueType]. */
sealed interface InputValue {
    val valueType: ValueType

    data class Text(val value: String) : InputValue {
        override val valueType get() = ValueType.STRING
    }

    data class Flag(val value: Boolean) : InputValue {
        override val valueType get() = ValueType.BOOLEAN
    }

    /** A number; a whole one is written as an integer, so an `integer` leaf takes it. */
    data class Number(val value: Double) : InputValue {
        override val valueType get() = ValueType.NUMBER
    }

    data class TextList(val value: List<String>) : InputValue {
        override val valueType get() = ValueType.STRING_LIST
    }
}

/**
 * What every two-way input does when the person changes it (catalog-base-components): the local
 * action `set` on the absolute path its `input` property binds, which the renderer hands to the
 * shell and the shell writes as `user` through the state engine, checked by the scope (declared,
 * written by the user, of the leaf's type and bounds). Nothing is requested, and the value never
 * leaves the device. A component never writes its data model itself.
 */
object TwoWayInputs {
    /** [value] as JSON: a whole number as an integer, any other as a double. */
    fun json(value: InputValue): JsonElement = when (value) {
        is InputValue.Text -> JsonPrimitive(value.value)
        is InputValue.Flag -> JsonPrimitive(value.value)
        is InputValue.Number -> number(value.value)
        is InputValue.TextList -> JsonArray(value.value.map(::JsonPrimitive))
    }

    /** The `functionCall` an input dispatches, in the 1.0 form the host writes: `set` [path] to [value]. */
    fun setCall(path: String, value: InputValue): JsonObject = JsonObject(
        mapOf(A2ui.CALL to JsonPrimitive("set"), "args" to JsonObject(mapOf("path" to JsonPrimitive(path), "value" to json(value)))),
    )

    /**
     * [setCall] as the plain action map a component dispatches to the AndroidX engine, which reads the
     * v0.9 wire (`call`), so it is written in v0.9 form: the device's v0.9 adapter (a2ui-1-0), and gone
     * with it when AndroidX ships a 1.0 renderer. The renderer hands the action to the host as 1.0.
     */
    fun plainAction(path: String, value: InputValue): Map<String, Any?> =
        mapOf("functionCall" to mapOf("call" to "set", "args" to mapOf("path" to path, "value" to json(value).toPlain())))

    private fun number(value: Double): JsonPrimitive {
        val whole = value.takeIf { !it.isInfinite() && !it.isNaN() && it == floor(it) && abs(it) < 9.0e15 }
        return if (whole != null) JsonPrimitive(whole.toLong()) else JsonPrimitive(value)
    }
}
