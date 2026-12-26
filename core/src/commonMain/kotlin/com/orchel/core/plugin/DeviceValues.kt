package com.orchel.core.plugin

import com.orchel.core.platform.codePointCount
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/**
 * Whether a value that leaves for another app is of its kind (base-reach): a number to call, an email
 * address, a place. The value may be one the person typed or the server sent, so it is checked when the
 * person taps, on every platform alike; what fails is `failed` and no app opens. A plugin builds the
 * link from checked values only, and encodes them.
 */
object DeviceValues {
    private const val MAX_EMAIL = 254
    private const val MAX_ADDRESS = 300
    private const val MAX_PHONE_TEXT = 40
    // No `*` or `#`: a code a phone company would act on is never dialled.
    private val PHONE = Regex("^\\+?[0-9]{3,15}$")
    private val EMAIL = Regex("^[^\\s,;?&<>()\"@%:/\\\\]+@[A-Za-z0-9](?:[A-Za-z0-9.-]*[A-Za-z0-9])?$")

    /** Whether everything [request] would hand to another app is there and of its kind. */
    fun hold(request: PluginRequest): Boolean {
        fun text(key: String): String? = (request.context[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
        fun degrees(key: String, most: Double): Boolean =
            (request.context[key] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.let { it in -most..most } == true
        return when (request.event) {
            DeviceEvents.CALL -> phone(text("number")) != null
            DeviceEvents.COMPOSE -> if (text("channel") == "email") email(text("to")) else phone(text("to")) != null
            DeviceEvents.DIRECTIONS -> if ("address" in request.context) address(text("address")) else degrees("latitude", 90.0) && degrees("longitude", 180.0)
            else -> true
        }
    }

    /** [text] as digits with an optional `+`, its spaces, dots, dashes and brackets gone; null when it is no phone number. */
    fun phone(text: String?): String? = text?.takeIf { it.length <= MAX_PHONE_TEXT }
        ?.filterNot { it in " .-()/\u00A0\u2011\u2013" }?.takeIf(PHONE::matches)

    private fun email(text: String?): Boolean = text != null && text.length <= MAX_EMAIL && EMAIL.matches(text)

    private fun address(text: String?): Boolean =
        text != null && text.isNotBlank() && codePointCount(text) <= MAX_ADDRESS && text.none { it.isISOControl() && it != '\n' }
}
