package com.orchel.shell

import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull

/** One nearby device a scan found: its [id], its advertised [name] (null for none) and its signal strength. */
data class PickerChoice(val id: String, val name: String?, val rssi: Int)

/**
 * The SDK-drawn list a person picks a nearby device from (device-capabilities, `device.bluetooth-scan`):
 * native chrome in the shell's style, never a catalog component and never in a surface. A plugin asks
 * [pick] with what its scan finds; the shell's screen draws the sheet while one is asked. One pick at a
 * time: a second while one is open answers null at once.
 */
class DevicePicker {
    /** A pick on screen: what was found so far, in the order found, as the plugin lists it. */
    class Picking internal constructor(val found: StateFlow<List<PickerChoice>>, internal val answer: CompletableDeferred<PickerChoice?>)

    private val _open = MutableStateFlow<Picking?>(null)

    /** The pick the sheet shows, or null for none. */
    val open: StateFlow<Picking?> = _open.asStateFlow()

    /**
     * Shows [found] as it changes until the person picks one (that choice), cancels, or [seconds] pass
     * (null for both). The sheet closes either way.
     */
    suspend fun pick(found: StateFlow<List<PickerChoice>>, seconds: Int): PickerChoice? {
        val picking = Picking(found, CompletableDeferred())
        if (!_open.compareAndSet(null, picking)) return null
        return try {
            withTimeoutOrNull(seconds.seconds) { picking.answer.await() }
        } finally {
            _open.compareAndSet(picking, null)
        }
    }

    /** The person picked [choice] in the sheet. */
    fun choose(choice: PickerChoice) {
        _open.value?.answer?.complete(choice)
    }

    /** The person closed the sheet: Cancel, the scrim or back. */
    fun cancel() {
        _open.value?.answer?.complete(null)
    }

    companion object {
        /** The process's picker: the one the shell's screen draws, and the one a plugin is given by default. */
        val shared: DevicePicker = DevicePicker()
    }
}
