package com.orchel.core.shell

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * When the app reads its channel and wakes its backend (device-composes): both when it starts and when
 * the person comes back to it after [AWAY] or more, and the channel again every [EVERY] while it is in
 * use. Nothing runs while it is in the background. Neither call is waited for by anything on screen.
 */
internal class AppWatch(
    private val scope: CoroutineScope,
    /** A clock that keeps counting in deep sleep, as the shell's is. */
    private val now: () -> Duration,
    private val wait: suspend (Duration) -> Unit,
    /** Told whether the app is opening, at its start or on the person's return, or in use. */
    private val readChannel: suspend (opening: Boolean) -> Unit,
    private val wake: suspend () -> Unit,
) {
    private var ticking: Job? = null
    private var reading: Job? = null
    private var readAt: Duration? = null
    private var leftAt: Duration? = null

    /** The app starts, in the foreground. */
    fun start() {
        scope.launch { wake() }
        read(opening = true)
        tick()
    }

    /** The person left the app. */
    fun left() {
        if (leftAt != null || readAt == null) return
        leftAt = now()
        ticking?.cancel()
    }

    /** The person is back. */
    fun returned() {
        val away = now() - (leftAt ?: return)
        leftAt = null
        if (away >= AWAY) {
            scope.launch { wake() }
            read(opening = true)
        }
        tick()
    }

    /** Reads the channel now, or joins the read already running; for a shell with no release to draw from. */
    suspend fun heard() {
        if (reading?.isActive != true) read(opening = true)
        reading?.join()
    }

    private fun read(opening: Boolean) {
        readAt = now()
        reading?.cancel()
        reading = scope.launch { readChannel(opening) }
    }

    private fun tick() {
        ticking?.cancel()
        ticking = scope.launch {
            while (true) {
                val due = (readAt ?: now()) + EVERY - now()
                if (due > Duration.ZERO) wait(due)
                if (now() - (readAt ?: now()) >= EVERY) read(opening = false)
            }
        }
    }

    companion object {
        val AWAY = 4.minutes
        val EVERY = 5.minutes
    }
}
