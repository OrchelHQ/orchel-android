package com.orchel.capabilities.handoff

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import com.orchel.core.plugin.DeviceEvents
import com.orchel.core.plugin.DevicePlugin
import com.orchel.core.plugin.DeviceValues
import com.orchel.core.plugin.PluginRequest
import com.orchel.core.plugin.PluginResult
import com.orchel.core.plugin.PluginStatus
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive

/**
 * The phone's own apps (base-reach, plugin `handoff`): `device.call` opens the dialler with the number,
 * `device.compose` an email or a text message with its words, `device.directions` a maps app at an
 * address or a coordinate. The person calls, sends or sets off there; the SDK does none of it, so this
 * needs no permission. `ok` says the other app was opened, not what the person did in it. The core
 * checked each value for its kind; the link is built and encoded here. [activity] is the one on screen.
 */
class HandoffPlugin internal constructor(private val system: Current<HandoffSystem>) : DevicePlugin {
    constructor(activity: () -> Activity?) : this(system = { activity()?.let(::SystemHandoff) })

    override suspend fun run(request: PluginRequest): PluginResult {
        if (request.event !in EVENTS) return PluginResult(PluginStatus.UNAVAILABLE)
        val link = linkOf(request) ?: return PluginResult(PluginStatus.FAILED)
        val apps = system.get() ?: return PluginResult(PluginStatus.UNAVAILABLE)
        return PluginResult(if (apps.open(link)) PluginStatus.OK else PluginStatus.UNAVAILABLE)
    }

    internal companion object {
        private val EVENTS = setOf(DeviceEvents.CALL, DeviceEvents.COMPOSE, DeviceEvents.DIRECTIONS)

        /** What [request] opens; null when what it needs is not there. */
        fun linkOf(request: PluginRequest): Link? {
            fun value(key: String): JsonPrimitive? = request.context[key] as? JsonPrimitive
            fun text(key: String): String? = value(key)?.takeIf { it.isString }?.content?.takeIf(String::isNotBlank)
            fun degrees(key: String): String? = value(key)?.takeIf { !it.isString }?.content?.toBigDecimalOrNull()?.stripTrailingZeros()?.toPlainString()
            return when (request.event) {
                DeviceEvents.CALL -> DeviceValues.phone(text("number"))?.let { Link(Intent.ACTION_DIAL, "tel:$it") }
                DeviceEvents.COMPOSE -> when (text("channel")) {
                    "email" -> text("to")?.let { to ->
                        // The words go in the link (RFC 6068), which every mail app reads, its line breaks as CRLF.
                        val words = listOf("subject" to text("subject"), "body" to text("body")?.replace(LINE_BREAK, "\r\n"))
                            .mapNotNull { (key, words) -> words?.let { "$key=${encoded(it)}" } }
                        Link(Intent.ACTION_SENDTO, "mailto:" + encoded(to).replace("%40", "@") + if (words.isEmpty()) "" else words.joinToString("&", "?"))
                    }
                    "message" -> DeviceValues.phone(text("to"))?.let { Link(Intent.ACTION_SENDTO, "smsto:$it", text("body")) }
                    else -> null
                }
                DeviceEvents.DIRECTIONS -> {
                    val address = text("address")
                    val latitude = degrees("latitude")
                    val longitude = degrees("longitude")
                    when {
                        address != null -> Link(Intent.ACTION_VIEW, "geo:0,0?q=${encoded(address)}")
                        // The point again as `q`, so the map marks it and does not only centre on it.
                        latitude != null && longitude != null -> Link(Intent.ACTION_VIEW, "geo:$latitude,$longitude?q=$latitude,$longitude")
                        else -> null
                    }
                }
                else -> null
            }
        }

        private val LINE_BREAK = Regex("\r\n|\r|\n")

        /** [text] percent-encoded as UTF-8, a space as `%20` (`URLEncoder` writes `+`, which a mail app shows). */
        private fun encoded(text: String): String = URLEncoder.encode(text, "UTF-8").replace("+", "%20")
    }
}

/** What to open: the intent's [action] and [uri], and a text message's [words]. Never written out: it holds the person's values. */
internal class Link(val action: String, val uri: String, val words: String? = null)

/** The OS boundary: opens [Link] in the app that takes it; false when none does. */
internal fun interface HandoffSystem {
    suspend fun open(link: Link): Boolean
}

private class SystemHandoff(private val activity: Activity) : HandoffSystem {
    override suspend fun open(link: Link): Boolean = withContext(Dispatchers.Main) {
        val intent = Intent(link.action, Uri.parse(link.uri))
        link.words?.let { intent.putExtra("sms_body", it) }
        try {
            activity.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}

/** The OS boundary as it is now (the activity on screen changes); a test gives a fake. */
internal fun interface Current<T> {
    fun get(): T?
}
