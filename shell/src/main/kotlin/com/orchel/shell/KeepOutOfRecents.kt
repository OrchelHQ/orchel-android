package com.orchel.shell

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.os.Build
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import java.util.WeakHashMap

/**
 * While this is drawn and [private] is true, the system keeps no picture of the app for its app switcher:
 * Android 13 leaves the activity out of it and nothing else changes; before that the one way is a secure
 * window, which takes no screenshot either. A debuggable build is left alone, so a developer's
 * screenshots, screen recordings and previews show every screen. Screens may overlap as one follows
 * another and two may stand side by side: the activity is held until the last private one leaves.
 */
@Composable
internal fun KeepOutOfRecents(private: Boolean) {
    val context = LocalContext.current
    if (!private || context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) return
    val activity = context.activity() ?: return
    DisposableEffect(activity) {
        PrivateScreens.enter(activity)
        onDispose { PrivateScreens.leave(activity) }
    }
}

/** How many private screens each activity draws now. On the main thread only. */
internal object PrivateScreens {
    /** The activities held, and whether the shell set the secure flag itself: a host that sets it for the whole app keeps it. */
    private val held = WeakHashMap<Activity, Held>()

    private class Held(var screens: Int, val secured: Boolean)

    fun enter(activity: Activity) {
        held[activity]?.let { it.screens++; return }
        val window = activity.window
        val secured = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) activity.setRecentsScreenshotEnabled(false)
        if (secured) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        held[activity] = Held(1, secured)
    }

    fun leave(activity: Activity) {
        val now = held[activity] ?: return
        if (--now.screens > 0) return
        held -= activity
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) activity.setRecentsScreenshotEnabled(true)
        if (now.secured) activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}
