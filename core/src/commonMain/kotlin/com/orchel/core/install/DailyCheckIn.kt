package com.orchel.core.install

import com.orchel.core.platform.IOException
import com.orchel.core.platform.fillSecureRandom
import kotlin.time.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearMonth
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The once-a-day check-in's bookkeeping (device-counts). [run] gives the sender this month's code
 * when no check-in under the environment was answered `2xx` on the device's current UTC day, and
 * records the day only when the sender says it was. A stored code of another month is replaced by a
 * new one before anything is sent, and the old one is gone. One check-in runs at a time, so sessions
 * opened together send one between them, and a failed one leaves the day open for the next session.
 */
internal class DailyCheckIn(
    private val store: () -> InstallStore?,
    private val clock: Clock = Clock.System,
    private val random: (ByteArray) -> Unit = ::fillSecureRandom,
) {
    private val mutex = Mutex()

    /** Runs [send] with the month's code when it is due for [environment]; [send] answers whether it got a `2xx`. */
    suspend fun run(environment: String, send: suspend (InstallCode) -> Boolean) = mutex.withLock {
        val store = store() ?: return@withLock
        val day: LocalDate = clock.now().toLocalDateTime(TimeZone.UTC).date
        val month = day.yearMonth
        // A code that cannot be kept is not sent: the next session would count as a new install.
        val record = try {
            store.read()?.takeIf { it.month == month }
                ?: InstallRecord(month, InstallCode.random(random), emptyMap()).also(store::write)
        } catch (_: IOException) {
            return@withLock
        }
        if (record.checkedIn[environment] == day) return@withLock
        if (!send(record.code)) return@withLock
        try {
            store.write(InstallRecord(month, record.code, record.checkedIn + (environment to day)))
        } catch (_: IOException) {
            // The day stays open: a second check-in today is counted once by the Registry anyway.
        }
    }
}
