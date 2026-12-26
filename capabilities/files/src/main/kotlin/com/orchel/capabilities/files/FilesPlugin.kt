package com.orchel.capabilities.files

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.orchel.core.files.FileNames
import com.orchel.core.files.JpegLocation
import com.orchel.core.plugin.DeviceEvents
import com.orchel.core.plugin.DeviceFiles
import com.orchel.core.plugin.DevicePlugin
import com.orchel.core.plugin.OpenedFile
import com.orchel.core.plugin.PluginRequest
import com.orchel.core.plugin.PluginResult
import com.orchel.core.plugin.PluginStatus
import com.orchel.shell.PluginSupport
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

/**
 * The person's files (app-files, plugin `files`), with no permission. `device.file` opens the system's
 * document picker on the kinds asked for and keeps the one file picked in the app's [DeviceFiles], whole
 * and unchanged but for a JPEG's location, its handle and name written under the target. `device.open`
 * shows a file the backend sent, already read by the shell, in the app the person has for it. [activity]
 * is the one on screen.
 */
class FilesPlugin internal constructor(private val system: Current<Documents>) : DevicePlugin {
    constructor(activity: () -> ComponentActivity?, files: DeviceFiles) : this(system = { activity()?.let { SystemDocuments(it, files) } })

    override suspend fun run(request: PluginRequest): PluginResult {
        val documents = system.get() ?: return PluginResult(PluginStatus.UNAVAILABLE)
        return when (request.event) {
            DeviceEvents.FILE -> result(documents.pick(kindsOf(request).flatMapTo(linkedSetOf()) { KINDS[it].orEmpty() }))
            DeviceEvents.OPEN -> PluginResult(request.file?.let { documents.show(it) } ?: PluginStatus.FAILED)
            else -> PluginResult(PluginStatus.UNAVAILABLE)
        }
    }

    private fun kindsOf(request: PluginRequest): List<String> = (request.context["kinds"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }

    internal companion object {
        fun result(picked: Picked): PluginResult = when (picked) {
            is Picked.Kept -> PluginResult(PluginStatus.OK, mapOf("file" to JsonPrimitive(DeviceFiles.handle(picked.id)), "name" to JsonPrimitive(picked.name)))
            Picked.Cancelled -> PluginResult(PluginStatus.CANCELLED)
            Picked.Failed -> PluginResult(PluginStatus.FAILED)
            Picked.NoPicker -> PluginResult(PluginStatus.UNAVAILABLE)
        }

        private const val OOXML = "application/vnd.openxmlformats-officedocument"

        /** The types each kind of `device.file` takes. */
        val KINDS = mapOf(
            "image" to listOf("image/jpeg", "image/png", "image/webp"),
            "pdf" to listOf("application/pdf"),
            "office" to listOf("$OOXML.wordprocessingml.document", "$OOXML.spreadsheetml.sheet", "$OOXML.presentationml.presentation"),
            "text" to listOf("text/plain", "text/csv"),
        )
    }
}

/** How a pick ended. */
internal sealed interface Picked {
    class Kept(val id: String, val name: String) : Picked
    data object Cancelled : Picked
    data object Failed : Picked
    data object NoPicker : Picked
}

/** The OS boundary: the document picker with the store a file is kept in, and the app that shows one. */
internal interface Documents {
    /** Asks for one file of [types]. */
    suspend fun pick(types: Set<String>): Picked

    suspend fun show(file: OpenedFile): PluginStatus
}

private class SystemDocuments(private val activity: ComponentActivity, private val files: DeviceFiles) : Documents {
    override suspend fun pick(types: Set<String>): Picked {
        val asked = types + if ("text/csv" in types) CSV else emptySet()
        val uri = try {
            PluginSupport.launch(activity, OpenOne, asked.toTypedArray()) ?: return Picked.Cancelled
        } catch (_: ActivityNotFoundException) {
            return Picked.NoPicker
        }
        return keep(activity, uri, types, files)
    }

    override suspend fun show(file: OpenedFile): PluginStatus = withContext(Dispatchers.Main) {
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(OpenedFileProvider.offer(activity, file), file.contentType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            activity.startActivity(view)
            PluginStatus.OK
        } catch (_: ActivityNotFoundException) {
            PluginStatus.UNAVAILABLE
        }
    }

    /** One document whose bytes can be read: not a link, a folder or a virtual file. */
    private object OpenOne : ActivityResultContracts.OpenDocument() {
        override fun createIntent(context: Context, input: Array<String>): Intent = super.createIntent(context, input).addCategory(Intent.CATEGORY_OPENABLE)
    }
}

/** What some phones call a CSV file. */
private val CSV = setOf("text/comma-separated-values", "application/csv", "application/vnd.ms-excel")

/**
 * The document at [uri] kept in [files], copied as it is read and off the main thread; `failed` when it is
 * none of [types], which a picker that lists everything may give, or cannot be copied whole.
 */
internal suspend fun keep(context: Context, uri: Uri, types: Set<String>, files: DeviceFiles): Picked = runInterruptible(Dispatchers.IO) {
    try {
        val resolver = context.contentResolver
        val given = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty()
        // What the phone says it is, or by its name when it says nothing the app knows.
        val type = resolver.getType(uri)?.lowercase()?.takeIf { it in types } ?: FileNames.typeOf(given)?.takeIf { it in types } ?: return@runInterruptible Picked.Failed
        val name = FileNames.of(given, type)
        val id = files.put(name, checkNotNull(FileNames.extensionOf(type))) { path ->
            val kept = File(path)
            (resolver.openInputStream(uri) ?: throw IOException("no document")).use { from -> kept.outputStream().use { from.copyTo(it) } }
            // Whatever it is called: a JPEG says where it was taken, and that stays on the phone.
            if (!JpegLocation.remove(kept)) throw IOException("the location could not be removed")
        }
        Picked.Kept(id, name)
    } catch (_: IOException) {
        Picked.Failed
    } catch (_: RuntimeException) {
        // Another app's provider answers this: it may throw anything, a revoked grant among them.
        Picked.Failed
    }
}

/** The OS boundary as it is now (the activity on screen changes); a test gives a fake. */
internal fun interface Current<T> {
    fun get(): T?
}
