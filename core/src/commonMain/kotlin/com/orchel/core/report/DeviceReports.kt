package com.orchel.core.report

import com.orchel.core.bundle.BundleStore
import com.orchel.core.platform.IOException
import com.orchel.core.protocol.BundleRef
import com.orchel.core.transport.BundleClient
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable

/** The reports sent on one UTC [day], each `environment/version/code/screen`, kept beside the releases. */
@Serializable
internal data class SentReports(val day: String, val sent: Set<String> = emptySet())

/**
 * Tells the Registry what went wrong with a release or a screen (device-reports), as it happens and off
 * the caller's thread; nothing waits for it. The same thing is told at most once a UTC day: it is written
 * down before it is sent, so neither a restart nor a failure tells it again, and what cannot be written
 * down is not sent.
 */
internal class DeviceReports(
    private val client: BundleClient,
    private val store: BundleStore,
    dispatcher: CoroutineDispatcher,
    private val clock: Clock,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val mutex = Mutex()

    /** [code] of [release]; of its [screen], with the [components] the build lacks, for the codes that carry them. */
    fun send(release: BundleRef, code: ReportCode, screen: String? = null, components: Collection<String>? = null) {
        val lacking = components?.filter(COMPONENT::matches)?.distinct()?.sorted()?.take(MOST_COMPONENTS)
        if (release.version !in VERSIONS || !NAME.matches(release.profile)) return
        if (screen != null && !NAME.matches(screen) || lacking?.isEmpty() == true) return
        val report = DeviceReport(profile = release.profile, version = release.version, code = code, screen = screen, components = lacking)
        scope.launch { if (first(report)) client.report(report) }
    }

    /** Writes [report] down as today's; false when it was already, or cannot be. */
    private suspend fun first(report: DeviceReport): Boolean = mutex.withLock {
        val today = clock.now().toLocalDateTime(TimeZone.UTC).date.toString()
        val kept = store.reports()?.takeIf { it.day == today } ?: SentReports(today)
        val key = listOf(client.environment, report.version, report.code, report.screen.orEmpty()).joinToString("/")
        if (key in kept.sent) return@withLock false
        try {
            store.keepReports(kept.copy(sent = kept.sent + key))
            true
        } catch (_: IOException) {
            false
        }
    }

    private companion object {
        const val MOST_COMPONENTS = 32
        val VERSIONS = 1..1_000_000
        val NAME = Regex("^[a-z][a-z0-9-]{0,47}$")
        val COMPONENT = Regex("^[A-Z][A-Za-z0-9]{0,63}$")
    }
}
