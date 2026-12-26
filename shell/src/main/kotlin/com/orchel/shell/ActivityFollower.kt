package com.orchel.shell

import android.app.Activity
import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity

/**
 * Follows [current] while something waits on it. When the system replaces the activity (a rotation, a
 * theme change, memory pressure) the one made from its saved state takes its place and [onReplaced] is
 * told, before that one is given any result; when it is finished for good, [onGone] is. The new activity
 * is known by the mark [key], left in the old one's saved state, so another activity of the app is never
 * taken for it. On the main thread; [stop] ends it.
 */
internal class ActivityFollower(
    private var current: ComponentActivity,
    private val key: String,
    private val onReplaced: (ComponentActivity) -> Unit,
    private val onGone: () -> Unit,
) : Application.ActivityLifecycleCallbacks {
    private val application = current.application.also { it.registerActivityLifecycleCallbacks(this) }

    fun stop() = application.unregisterActivityLifecycleCallbacks(this)

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {
        if (activity === current) outState.putBoolean(key, true)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        if (activity !is ComponentActivity || savedInstanceState?.getBoolean(key) != true) return
        current = activity
        onReplaced(activity)
    }

    override fun onActivityDestroyed(activity: Activity) {
        if (activity === current && activity.isFinishing) onGone()
    }

    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
}
