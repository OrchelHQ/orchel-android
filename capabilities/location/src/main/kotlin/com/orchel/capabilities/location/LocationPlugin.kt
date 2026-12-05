package com.orchel.capabilities.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import com.orchel.core.plugin.DeviceEvents
import com.orchel.core.plugin.DevicePlugin
import com.orchel.core.plugin.PluginRequest
import com.orchel.core.plugin.PluginResult
import com.orchel.core.plugin.PluginStatus
import com.orchel.shell.PluginSupport
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive

/**
 * One location fix (device-capabilities, plugin `location`, `device.location`): the platform's
 * `LocationManager` through `LocationManagerCompat.getCurrentLocation`, no Play Services. `approximate`
 * asks the OS for coarse location only; `precise` asks for fine as well, and a person who grants only
 * approximate gets an approximate fix. A refusal, now or before, is `denied`; location turned off or no
 * provider is `unavailable`; no fix within [TIMEOUT_SECONDS] seconds is `failed`. The fix is written
 * under the target and nowhere else. [activity] is the one on screen.
 */
class LocationPlugin internal constructor(private val system: Current<LocationSystem>) : DevicePlugin {
    constructor(activity: () -> ComponentActivity?) : this(system = { activity()?.let(::SystemLocation) })

    override suspend fun run(request: PluginRequest): PluginResult {
        if (request.event != DeviceEvents.LOCATION) return PluginResult(PluginStatus.UNAVAILABLE)
        val precise = (request.context["accuracy"] as? JsonPrimitive)?.content == "precise"
        val location = system.get() ?: return PluginResult(PluginStatus.UNAVAILABLE)
        if (!location.present()) return PluginResult(PluginStatus.UNAVAILABLE)
        val grant = location.ask(precise)
        if (grant == Grant.NONE) return PluginResult(PluginStatus.DENIED)
        if (!location.enabled()) return PluginResult(PluginStatus.UNAVAILABLE)
        return result(withTimeoutOrNull(TIMEOUT_SECONDS.seconds) { location.fix(precise && grant == Grant.FINE) })
    }

    internal companion object {
        const val TIMEOUT_SECONDS = 30

        fun result(fix: Fix?): PluginResult = if (fix == null) {
            PluginResult(PluginStatus.FAILED)
        } else {
            PluginResult(
                PluginStatus.OK,
                mapOf("latitude" to JsonPrimitive(fix.latitude), "longitude" to JsonPrimitive(fix.longitude), "accuracyMeters" to JsonPrimitive(fix.accuracyMeters)),
            )
        }
    }
}

/** What the person allowed: nothing, approximate, or precise. */
internal enum class Grant { NONE, COARSE, FINE }

/** One location, in degrees and metres. */
internal data class Fix(val latitude: Double, val longitude: Double, val accuracyMeters: Double) {
    override fun toString(): String = "Fix(redacted)"
}

/** The OS boundary. */
internal interface LocationSystem {
    /** Whether the device has a location service at all. */
    fun present(): Boolean
    /** Asks for coarse location, and fine too when [precise], unless granted already; what is granted after. */
    suspend fun ask(precise: Boolean): Grant
    /** Whether location is turned on. */
    fun enabled(): Boolean
    /** One current fix, [precise] or approximate; null when none comes. */
    suspend fun fix(precise: Boolean): Fix?
}

private class SystemLocation(private val activity: ComponentActivity) : LocationSystem {
    private val manager = activity.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    override fun present(): Boolean = manager != null && activity.packageManager.hasSystemFeature(PackageManager.FEATURE_LOCATION)

    override suspend fun ask(precise: Boolean): Grant {
        val wanted = if (precise) listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION) else listOf(Manifest.permission.ACCESS_COARSE_LOCATION)
        val granted = PluginSupport.ask(activity, wanted)
        return when {
            Manifest.permission.ACCESS_FINE_LOCATION in granted || ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED -> Grant.FINE
            Manifest.permission.ACCESS_COARSE_LOCATION in granted -> Grant.COARSE
            else -> Grant.NONE
        }
    }

    override fun enabled(): Boolean = manager?.let(LocationManagerCompat::isLocationEnabled) == true

    @SuppressLint("MissingPermission")
    override suspend fun fix(precise: Boolean): Fix? {
        val manager = manager ?: return null
        val provider = provider(manager, precise) ?: return null
        val location: Location = try {
            suspendCancellableCoroutine<Location?> { waiting ->
                val signal = CancellationSignal()
                waiting.invokeOnCancellation { signal.cancel() }
                LocationManagerCompat.getCurrentLocation(manager, provider, signal, ContextCompat.getMainExecutor(activity)) { found ->
                    if (waiting.isActive) waiting.resume(found)
                }
            }
        } catch (_: SecurityException) {
            // A provider the grant does not cover on this version.
            null
        } ?: return null
        return Fix(location.latitude, location.longitude, location.accuracy.toDouble())
    }

    private fun provider(manager: LocationManager, precise: Boolean): String? {
        val enabled = manager.getProviders(true)
        return when {
            precise && LocationManager.GPS_PROVIDER in enabled -> LocationManager.GPS_PROVIDER
            LocationManager.NETWORK_PROVIDER in enabled -> LocationManager.NETWORK_PROVIDER
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && LocationManager.FUSED_PROVIDER in enabled -> LocationManager.FUSED_PROVIDER
            LocationManager.GPS_PROVIDER in enabled -> LocationManager.GPS_PROVIDER
            else -> null
        }
    }
}

/** The OS boundary as it is now (the activity on screen changes); a test gives a fake. */
internal fun interface Current<T> {
    fun get(): T?
}
