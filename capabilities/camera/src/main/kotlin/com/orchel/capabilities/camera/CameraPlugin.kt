package com.orchel.capabilities.camera

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import com.orchel.core.plugin.DeviceFiles
import com.orchel.core.plugin.DevicePlugin
import com.orchel.core.plugin.DeviceEvents
import com.orchel.core.plugin.PluginRequest
import com.orchel.core.plugin.PluginResult
import com.orchel.core.plugin.PluginStatus
import com.orchel.shell.PluginSupport
import java.io.File
import java.util.UUID
import kotlinx.serialization.json.JsonPrimitive

/**
 * A photo from the system camera (device-capabilities, plugin `camera`, `device.photo` with `source`
 * `camera`): the camera app takes it into a file only this app and that one call can write
 * (`ActivityResultContracts.TakePicture`), and it is kept as a JPEG in the app's [DeviceFiles], whose
 * handle is written under the target. No permission is declared: the camera app holds its own. A host
 * that declares `CAMERA` for another reason must have it granted, or the OS refuses the camera intent
 * (`failed`). [activity] is the one on screen.
 */
class CameraPlugin internal constructor(private val system: Current<CameraSystem>) : DevicePlugin {
    constructor(activity: () -> ComponentActivity?, files: DeviceFiles) : this(system = { activity()?.let { SystemCamera(it, files) } })

    override suspend fun run(request: PluginRequest): PluginResult {
        if (request.event != DeviceEvents.PHOTO) return PluginResult(PluginStatus.UNAVAILABLE)
        val camera = system.get() ?: return PluginResult(PluginStatus.UNAVAILABLE)
        return result(camera.capture())
    }

    internal companion object {
        fun result(capture: Capture): PluginResult = when (capture) {
            is Capture.Kept -> PluginResult(PluginStatus.OK, mapOf("file" to JsonPrimitive(DeviceFiles.handle(capture.id))))
            Capture.Cancelled -> PluginResult(PluginStatus.CANCELLED)
            Capture.NoCamera -> PluginResult(PluginStatus.UNAVAILABLE)
            Capture.Failed -> PluginResult(PluginStatus.FAILED)
        }
    }
}

/** How a capture ended. */
internal sealed interface Capture {
    data class Kept(val id: String) : Capture
    data object Cancelled : Capture
    data object NoCamera : Capture
    data object Failed : Capture
}

/** The OS boundary: the camera app, and the store the photo is kept in. */
internal fun interface CameraSystem {
    suspend fun capture(): Capture
}

private class SystemCamera(private val activity: ComponentActivity, private val files: DeviceFiles) : CameraSystem {
    override suspend fun capture(): Capture {
        val manager = activity.packageManager
        if (!manager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) return Capture.NoCamera
        if (Intent(MediaStore.ACTION_IMAGE_CAPTURE).resolveActivity(manager) == null) return Capture.NoCamera
        val folder = File(activity.cacheDir, FOLDER).apply { mkdirs() }
        val shot = File(folder, "${UUID.randomUUID()}.jpg")
        return try {
            val uri = FileProvider.getUriForFile(activity, "${activity.packageName}$AUTHORITY", shot)
            val taken = PluginSupport.launch(activity, ActivityResultContracts.TakePicture(), uri)
            if (!taken || shot.length() == 0L) return Capture.Cancelled
            PluginSupport.keepPhoto(activity, uri, files)?.let(Capture::Kept) ?: Capture.Failed
        } catch (_: ActivityNotFoundException) {
            Capture.NoCamera
        } catch (_: SecurityException) {
            Capture.Failed
        } finally {
            shot.delete()
        }
    }

    companion object {
        /** The cache folder the camera app writes into, shared through this module's provider (res/xml/orchel_camera_paths.xml). */
        const val FOLDER = "orchel-camera"
        const val AUTHORITY = ".orchel.camera"
    }
}

/** This module's own provider class, so it never clashes with a `FileProvider` the host declares. */
class CameraFileProvider : FileProvider()

/** The OS boundary as it is now (the activity on screen changes); a test gives a fake. */
internal fun interface Current<T> {
    fun get(): T?
}
