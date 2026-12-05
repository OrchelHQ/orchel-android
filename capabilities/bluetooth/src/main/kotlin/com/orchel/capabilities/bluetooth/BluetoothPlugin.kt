package com.orchel.capabilities.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import androidx.activity.ComponentActivity
import com.orchel.core.plugin.DeviceEvents
import com.orchel.core.plugin.DevicePlugin
import com.orchel.core.plugin.PluginRequest
import com.orchel.core.plugin.PluginResult
import com.orchel.core.plugin.PluginStatus
import com.orchel.shell.DevicePicker
import com.orchel.shell.PickerChoice
import com.orchel.shell.PluginSupport
import java.util.UUID
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * A nearby BLE device, picked (device-capabilities, plugin `bluetooth`, `device.bluetooth-scan`): a
 * low-energy scan, filtered to `services` when given, shown in the shell's [DevicePicker] sheet,
 * in the order found, for at most `seconds`; the one the person picks is written as `id`, `name`
 * (empty for an unnamed device) and `rssi`. Scanning only: nothing is connected, read or written. From
 * Android 12 it asks `BLUETOOTH_SCAN` (declared never for location) and `BLUETOOTH_CONNECT` (for names);
 * before, fine location, which those versions need for a scan. [activity] is the one on screen.
 */
class BluetoothPlugin internal constructor(private val system: Current<BluetoothSystem>) : DevicePlugin {
    constructor(activity: () -> ComponentActivity?, picker: DevicePicker = DevicePicker.shared) : this(system = { activity()?.let { SystemBluetooth(it, picker) } })

    override suspend fun run(request: PluginRequest): PluginResult {
        if (request.event != DeviceEvents.BLUETOOTH_SCAN) return PluginResult(PluginStatus.UNAVAILABLE)
        val seconds = (request.context["seconds"] as? JsonPrimitive)?.intOrNull ?: return PluginResult(PluginStatus.FAILED)
        val services = (request.context["services"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }.orEmpty()
        val bluetooth = system.get() ?: return PluginResult(PluginStatus.UNAVAILABLE)
        if (!bluetooth.present()) return PluginResult(PluginStatus.UNAVAILABLE)
        if (!bluetooth.ask()) return PluginResult(PluginStatus.DENIED)
        if (!bluetooth.enabled()) return PluginResult(PluginStatus.UNAVAILABLE)
        val found = MutableStateFlow<List<PickerChoice>>(emptyList())
        val choice = coroutineScope {
            val scan = launch { bluetooth.scan(services).collect { seen -> found.update { list -> merged(list, seen) } } }
            try {
                bluetooth.pick(found, seconds)
            } finally {
                scan.cancel()
            }
        }
        return result(choice)
    }

    internal companion object {
        /** The list in the order devices were found: a new one is added at the end, and a repeated sighting
         *  updates its row in place (keeping a name heard before), so no row moves under the person's finger. */
        fun merged(list: List<PickerChoice>, seen: PickerChoice): List<PickerChoice> =
            if (list.none { it.id == seen.id }) {
                list + seen
            } else {
                list.map { if (it.id == seen.id) seen.copy(name = seen.name ?: it.name) else it }
            }

        fun result(choice: PickerChoice?): PluginResult = if (choice == null) {
            PluginResult(PluginStatus.CANCELLED)
        } else {
            PluginResult(PluginStatus.OK, mapOf("id" to JsonPrimitive(choice.id), "name" to JsonPrimitive(choice.name.orEmpty()), "rssi" to JsonPrimitive(choice.rssi)))
        }

        /** A service UUID as the table admits it (16-bit short form or full), as a full UUID. */
        fun uuid(text: String): UUID? = try {
            UUID.fromString(if (text.length == 4) "0000$text-0000-1000-8000-00805F9B34FB" else text)
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}

/** The OS boundary. */
internal interface BluetoothSystem {
    /** Whether the device has Bluetooth Low Energy. */
    fun present(): Boolean
    /** Asks for what a scan needs on this version, unless granted already; whether it is granted after. */
    suspend fun ask(): Boolean
    /** Whether Bluetooth is turned on. */
    fun enabled(): Boolean
    /** The devices a scan sees while collected. */
    fun scan(services: List<String>): Flow<PickerChoice>
    /** The sheet over [found] for at most [seconds]: the one picked, or null. */
    suspend fun pick(found: StateFlow<List<PickerChoice>>, seconds: Int): PickerChoice?
}

private class SystemBluetooth(private val activity: ComponentActivity, private val picker: DevicePicker) : BluetoothSystem {
    private val manager = activity.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager

    private val wanted: List<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else listOf(Manifest.permission.ACCESS_FINE_LOCATION)

    override fun present(): Boolean = manager?.adapter != null && activity.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)

    override suspend fun ask(): Boolean {
        val granted = PluginSupport.ask(activity, wanted)
        // A name needs CONNECT; the scan itself needs SCAN (or, before Android 12, fine location).
        return wanted.first() in granted
    }

    override fun enabled(): Boolean = manager?.adapter?.isEnabled == true

    @SuppressLint("MissingPermission")
    override fun scan(services: List<String>): Flow<PickerChoice> = callbackFlow {
        val scanner = manager?.adapter?.bluetoothLeScanner ?: run { close(); return@callbackFlow }
        val names = PluginSupport.granted(activity, if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) listOf(Manifest.permission.BLUETOOTH_CONNECT) else emptyList())
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = result.scanRecord?.deviceName ?: if (names) result.device.name else null
                trySend(PickerChoice(result.device.address, name, result.rssi))
            }

            override fun onScanFailed(errorCode: Int) {
                close(IllegalStateException("scan failed"))
            }
        }
        val filters = services.mapNotNull(BluetoothPlugin::uuid).map { ScanFilter.Builder().setServiceUuid(ParcelUuid(it)).build() }
        scanner.startScan(filters, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback)
        awaitClose { runCatching { scanner.stopScan(callback) } }
    }

    override suspend fun pick(found: StateFlow<List<PickerChoice>>, seconds: Int): PickerChoice? = picker.pick(found, seconds)
}

/** The OS boundary as it is now (the activity on screen changes); a test gives a fake. */
internal fun interface Current<T> {
    fun get(): T?
}
