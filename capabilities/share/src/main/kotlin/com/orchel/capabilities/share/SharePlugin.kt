package com.orchel.capabilities.share

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import com.orchel.core.plugin.DeviceEvents
import com.orchel.core.plugin.DevicePlugin
import com.orchel.core.plugin.PluginRequest
import com.orchel.core.plugin.PluginResult
import com.orchel.core.plugin.PluginStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive

/**
 * The system share sheet (device-capabilities, plugin `share`, `device.share`): `ACTION_SEND` of plain
 * text through `Intent.createChooser`, the text the person typed (or the bundle's literal) and the URL
 * on lines of their own. The person chooses where it goes; the SDK sends nothing itself. No permission.
 * [activity] is the one on screen.
 */
class SharePlugin internal constructor(private val system: Current<ShareSystem>) : DevicePlugin {
    constructor(activity: () -> Activity?) : this(system = { activity()?.let(::SystemShare) })

    override suspend fun run(request: PluginRequest): PluginResult {
        if (request.event != DeviceEvents.SHARE) return PluginResult(PluginStatus.UNAVAILABLE)
        val text = message(request) ?: return PluginResult(PluginStatus.FAILED)
        val share = system.get() ?: return PluginResult(PluginStatus.UNAVAILABLE)
        return PluginResult(if (share.open(text)) PluginStatus.OK else PluginStatus.UNAVAILABLE)
    }

    internal companion object {
        /** What is shared: the text and the URL, each on its own line; null when there is neither. */
        fun message(request: PluginRequest): String? =
            listOf("text", "url").mapNotNull { (request.context[it] as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.takeIf(String::isNotBlank) }
                .takeIf { it.isNotEmpty() }?.joinToString("\n")
    }
}

/** The OS boundary: opens the sheet with [text]; false when nothing can share it. */
internal fun interface ShareSystem {
    suspend fun open(text: String): Boolean
}

private class SystemShare(private val activity: Activity) : ShareSystem {
    override suspend fun open(text: String): Boolean = withContext(Dispatchers.Main) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        try {
            activity.startActivity(Intent.createChooser(send, null))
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
