package com.orchel.capabilities.photos

import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.orchel.core.plugin.DeviceEvents
import com.orchel.core.plugin.DeviceFiles
import com.orchel.core.plugin.DevicePlugin
import com.orchel.core.plugin.PluginRequest
import com.orchel.core.plugin.PluginResult
import com.orchel.core.plugin.PluginStatus
import com.orchel.shell.PluginSupport
import kotlinx.serialization.json.JsonPrimitive

/**
 * A photo from the person's library (device-capabilities, plugin `photos`, `device.photo` with `source`
 * `library`): the system Photo Picker, which needs no permission and shows the app only the one photo
 * picked (`PickVisualMedia`, falling back to the document picker where the Photo Picker is missing). The
 * photo is kept as a JPEG in the app's [DeviceFiles]. [activity] is the one on screen.
 */
class PhotosPlugin internal constructor(private val system: Current<PhotoLibrary>) : DevicePlugin {
    constructor(activity: () -> ComponentActivity?, files: DeviceFiles) : this(system = { activity()?.let { SystemLibrary(it, files) } })

    override suspend fun run(request: PluginRequest): PluginResult {
        if (request.event != DeviceEvents.PHOTO) return PluginResult(PluginStatus.UNAVAILABLE)
        val library = system.get() ?: return PluginResult(PluginStatus.UNAVAILABLE)
        return result(library.pick())
    }

    internal companion object {
        fun result(picked: Picked): PluginResult = when (picked) {
            is Picked.Kept -> PluginResult(PluginStatus.OK, mapOf("file" to JsonPrimitive(DeviceFiles.handle(picked.id))))
            Picked.Cancelled -> PluginResult(PluginStatus.CANCELLED)
            Picked.Failed -> PluginResult(PluginStatus.FAILED)
        }
    }
}

/** How a pick ended. */
internal sealed interface Picked {
    data class Kept(val id: String) : Picked
    data object Cancelled : Picked
    data object Failed : Picked
}

/** The OS boundary: the picker, and the store the photo is kept in. */
internal fun interface PhotoLibrary {
    suspend fun pick(): Picked
}

private class SystemLibrary(private val activity: ComponentActivity, private val files: DeviceFiles) : PhotoLibrary {
    override suspend fun pick(): Picked {
        val request = PickVisualMediaRequest.Builder().setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly).build()
        val uri = PluginSupport.launch(activity, ActivityResultContracts.PickVisualMedia(), request) ?: return Picked.Cancelled
        return PluginSupport.keepPhoto(activity, uri, files)?.let(Picked::Kept) ?: Picked.Failed
    }
}

/** The OS boundary as it is now (the activity on screen changes); a test gives a fake. */
internal fun interface Current<T> {
    fun get(): T?
}
