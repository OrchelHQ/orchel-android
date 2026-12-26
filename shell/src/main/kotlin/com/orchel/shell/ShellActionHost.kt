package com.orchel.shell

import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContract
import com.orchel.catalog.extension.ActionHost
import kotlin.reflect.KClass

/**
 * What an app's own action is given of the app (native-reach): the activity the shell's screen is in, and
 * [PluginSupport]'s two ways to ask the system. The system may replace the activity while the action runs:
 * the one that took over a system screen's wait is the activity after it, and one replaced at any other
 * time is found by [onScreen], the shell's own.
 */
internal class ShellActionHost(private var latest: ComponentActivity, private val onScreen: () -> ComponentActivity?) : ActionHost {
    override val activity: ComponentActivity
        get() {
            if (latest.isDestroyed) onScreen()?.let { latest = it }
            return latest
        }

    override fun <T : Any> service(type: KClass<T>): T? = activity.getSystemService(type.java)

    override suspend fun allow(vararg permissions: String): Boolean =
        PluginSupport.ask(activity, permissions.toList()) { latest = it }.containsAll(permissions.toList())

    override suspend fun <I, O> launch(contract: ActivityResultContract<I, O>, input: I): O =
        PluginSupport.launch(activity, contract, input) { latest = it }
}
