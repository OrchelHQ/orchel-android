package com.orchel.capabilities.haptics

import android.app.Activity
import android.os.Build
import android.view.HapticFeedbackConstants
import com.orchel.core.plugin.DeviceEvents
import com.orchel.core.plugin.DevicePlugin
import com.orchel.core.plugin.PluginRequest
import com.orchel.core.plugin.PluginResult
import com.orchel.core.plugin.PluginStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive

/**
 * A touch the person feels (base-reach, plugin `haptics`, `device.haptic`): the system's own feedback
 * for the `kind`, through the window's view, so it needs no permission and a person who turned touch
 * feedback off feels none. [activity] is the one on screen.
 */
class HapticsPlugin internal constructor(private val system: Current<HapticsSystem>) : DevicePlugin {
    constructor(activity: () -> Activity?) : this(system = { activity()?.let(::SystemHaptics) })

    override suspend fun run(request: PluginRequest): PluginResult {
        if (request.event != DeviceEvents.HAPTIC) return PluginResult(PluginStatus.UNAVAILABLE)
        val kind = (request.context["kind"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val haptics = system.get() ?: return PluginResult(PluginStatus.UNAVAILABLE)
        val constant = constantFor(kind, haptics.api) ?: return PluginResult(PluginStatus.FAILED)
        return PluginResult(if (haptics.perform(constant)) PluginStatus.OK else PluginStatus.UNAVAILABLE)
    }

    internal companion object {
        /** The feedback for [kind] on Android [api]: its own constant where there is one, the nearest before. Android has none for a warning. */
        fun constantFor(kind: String?, api: Int): Int? = when (kind) {
            "success" -> if (api >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK
            "warning" -> HapticFeedbackConstants.LONG_PRESS
            "error" -> if (api >= Build.VERSION_CODES.R) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
            "selection" -> if (api >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK
            else -> null
        }
    }
}

/** The OS boundary: the phone's Android [api], and one feedback; false when the phone gave none. */
internal interface HapticsSystem {
    val api: Int
    suspend fun perform(constant: Int): Boolean
}

private class SystemHaptics(private val activity: Activity) : HapticsSystem {
    override val api: Int get() = Build.VERSION.SDK_INT
    override suspend fun perform(constant: Int): Boolean = withContext(Dispatchers.Main) { activity.window.decorView.performHapticFeedback(constant) }
}

/** The OS boundary as it is now (the activity on screen changes); a test gives a fake. */
internal fun interface Current<T> {
    fun get(): T?
}
