package com.orchel.core.shell

import com.orchel.core.expr.PhoneLanguage
import com.orchel.core.expr.numberSpaces
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The shell's words while files are sent and when a press was not (app-files): the host's copy where it gives its own. */
object SendingWords {
    const val SENDING = "Sending"
    const val CANCEL = "Cancel"
    const val NOT_SENT = "Not sent."
    const val NOT_SENT_CONNECTION = "Not sent. Check your connection and try again."

    /** "3.2 of 12 MB", of a [SendingBar]'s two amounts. */
    fun amount(sent: String, total: String): String = "$sent of $total"
}

/**
 * What the shell draws while files are sent (app-files): one bar over every press on its way, and how
 * far they have got, those that arrived since the bar began among them. [total] is 0 until the files
 * were found on the phone.
 */
data class SendingBar(val sent: Long, val total: Long) {
    val fraction: Float get() = if (total <= 0) 0f else (sent.toDouble() / total).toFloat().coerceIn(0f, 1f)

    /** [sent] in the unit of [total], in the phone's own number format: "3.2". */
    val sentAmount: String get() = amountOf(sent, total, null)

    /** [total] with its unit: "12 MB". */
    val totalAmount: String get() = totalOf(total, null)

    internal companion object {
        private const val KB = 1_000L
        private const val MB = 1_000_000L
        private const val GB = 1_000_000_000L

        private fun unitOf(total: Long) = if (total >= GB) GB else if (total >= MB) MB else KB

        /** [bytes] in the unit of [total]: one decimal under ten, which goes when it says nothing, and none in KB. */
        fun amountOf(bytes: Long, total: Long, language: String?): String {
            val unit = unitOf(total)
            val tenths = (bytes * 10 + unit / 2) / unit
            val places = if (unit == KB || tenths >= 100 || tenths % 10 == 0L) 0 else 1
            val value = if (places == 1) "${tenths / 10}.${tenths % 10}" else "${(bytes + unit / 2) / unit}"
            return numberSpaces(PhoneLanguage.number(value, places, percent = false, language))
        }

        fun totalOf(total: Long, language: String?): String =
            amountOf(total, total, language) + "\u00A0" + when (unitOf(total)) { GB -> "GB"; MB -> "MB"; else -> "KB" }
    }
}

/**
 * When the [bar] is there: once a press has been on its way for [AFTER], so a small photo shows nothing
 * but its busy button, then for [AT_LEAST] and until the last one ends. Called on the controller's thread.
 */
internal class SendingBarRule(private val scope: CoroutineScope) {
    private val _bar = MutableStateFlow<SendingBar?>(null)
    val bar: StateFlow<SendingBar?> = _bar.asStateFlow()

    private var sends = emptyMap<Long, ActionSending>()
    private val due = mutableMapOf<Long, Job>()

    /** The bytes of each press whose files arrived while others were on their way, so the bar never goes back for it. */
    private val arrived = mutableMapOf<Long, Long>()
    private var hold: Job? = null

    /** The presses on their way now; [arrivedId] is one that is not among them because its files are there. */
    fun update(all: List<ActionSending>, arrivedId: Long? = null) {
        arrivedId?.let { id -> sends[id]?.let { arrived[id] = it.total } }
        sends = all.associateBy { it.id }
        (due.keys - sends.keys).forEach { due.remove(it)?.cancel() }
        if (sends.isEmpty()) {
            arrived.clear()
            if (hold?.isActive != true) _bar.value = null
            return
        }
        for (id in sends.keys - due.keys) {
            due[id] = scope.launch {
                delay(AFTER)
                if (_bar.value == null) {
                    hold = scope.launch {
                        delay(AT_LEAST)
                        hold = null
                        if (sends.isEmpty()) _bar.value = null
                    }
                }
                _bar.value = sum()
            }
        }
        if (_bar.value != null) _bar.value = sum()
    }

    /** Whoever sent is not here any more. */
    fun clear() {
        hold?.cancel()
        hold = null
        update(emptyList())
    }

    private fun sum(): SendingBar {
        val before = arrived.filterKeys { it !in sends }.values.sum()
        return SendingBar(sends.values.sumOf { it.sent } + before, sends.values.sumOf { it.total } + before)
    }

    companion object {
        val AFTER = 1.seconds
        val AT_LEAST = 500.milliseconds
    }
}
