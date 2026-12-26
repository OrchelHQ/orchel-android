package com.orchel.capabilities.scanner

import android.app.Activity
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.orchel.core.plugin.DeviceEvents
import com.orchel.core.plugin.DevicePlugin
import com.orchel.core.plugin.PluginRequest
import com.orchel.core.plugin.PluginResult
import com.orchel.core.plugin.PluginStatus
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive

/**
 * One QR code or barcode (base-reach, plugin `scanner`, `device.scan`): Google's code scanner, a screen
 * of Google Play services with a camera of its own, so the app asks for no camera permission. It ends
 * at the first code, whose text and format are answered. A phone without Play services, or whose
 * scanner has not arrived yet, is `unavailable`. [activity] is the one on screen.
 */
class ScannerPlugin internal constructor(private val system: Current<CodeScanner>) : DevicePlugin {
    constructor(activity: () -> Activity?) : this(system = { activity()?.let(::SystemCodeScanner) })

    override suspend fun run(request: PluginRequest): PluginResult {
        if (request.event != DeviceEvents.SCAN) return PluginResult(PluginStatus.UNAVAILABLE)
        val scanner = system.get() ?: return PluginResult(PluginStatus.UNAVAILABLE)
        return when (val scanned = scanner.scan()) {
            // A code whose bytes are no text has no value to write.
            is Scanned.Code -> if (scanned.value == null) PluginResult(PluginStatus.FAILED) else PluginResult(
                PluginStatus.OK,
                mapOf("value" to JsonPrimitive(scanned.value), "format" to JsonPrimitive(formatOf(scanned.format))),
            )
            Scanned.Left -> PluginResult(PluginStatus.CANCELLED)
            is Scanned.Error -> PluginResult(outcome(scanned.code))
        }
    }

    internal companion object {
        /** The base profile's name for ML Kit's [format]. */
        fun formatOf(format: Int): String = when (format) {
            Barcode.FORMAT_QR_CODE -> "qr"
            Barcode.FORMAT_AZTEC -> "aztec"
            Barcode.FORMAT_DATA_MATRIX -> "data-matrix"
            Barcode.FORMAT_PDF417 -> "pdf417"
            Barcode.FORMAT_EAN_13 -> "ean-13"
            Barcode.FORMAT_EAN_8 -> "ean-8"
            Barcode.FORMAT_UPC_A -> "upc-a"
            Barcode.FORMAT_UPC_E -> "upc-e"
            Barcode.FORMAT_CODE_39 -> "code-39"
            Barcode.FORMAT_CODE_93 -> "code-93"
            Barcode.FORMAT_CODE_128 -> "code-128"
            Barcode.FORMAT_ITF -> "itf"
            Barcode.FORMAT_CODABAR -> "codabar"
            else -> "other"
        }

        /** How a scan that gave no code ended; null is an error that is not the scanner's own, as Play services missing is. */
        fun outcome(code: Int?): PluginStatus = when (code) {
            MlKitException.CODE_SCANNER_CANCELLED -> PluginStatus.CANCELLED
            // The person refused Play services the camera.
            MlKitException.CODE_SCANNER_CAMERA_PERMISSION_NOT_GRANTED -> PluginStatus.DENIED
            null, MlKitException.CODE_SCANNER_UNAVAILABLE, MlKitException.CODE_SCANNER_GOOGLE_PLAY_SERVICES_VERSION_TOO_OLD,
            MlKitException.UNAVAILABLE -> PluginStatus.UNAVAILABLE
            else -> PluginStatus.FAILED
        }
    }
}

/** How a scan ended. Never written out: a code's value is the person's. */
internal sealed interface Scanned {
    class Code(val value: String?, val format: Int) : Scanned
    data object Left : Scanned
    class Error(val code: Int?) : Scanned
}

/** The OS boundary: one scan. */
internal fun interface CodeScanner {
    suspend fun scan(): Scanned
}

private class SystemCodeScanner(private val activity: Activity) : CodeScanner {
    override suspend fun scan(): Scanned = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { waiting ->
            fun answer(scanned: Scanned) {
                if (waiting.isActive) waiting.resume(scanned)
            }
            GmsBarcodeScanning.getClient(activity).startScan()
                .addOnSuccessListener { answer(Scanned.Code(it.rawValue, it.format)) }
                .addOnCanceledListener { answer(Scanned.Left) }
                .addOnFailureListener { answer(Scanned.Error((it as? MlKitException)?.errorCode)) }
        }
    }
}

/** The OS boundary as it is now (the activity on screen changes); a test gives a fake. */
internal fun interface Current<T> {
    fun get(): T?
}
