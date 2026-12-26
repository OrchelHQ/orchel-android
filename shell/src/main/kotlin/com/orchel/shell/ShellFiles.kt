package com.orchel.shell

import android.content.Context
import com.orchel.catalog.media.StoredPictures
import com.orchel.core.files.AppFiles
import com.orchel.core.files.PickedFiles
import com.orchel.core.files.StoredFile
import com.orchel.core.files.picksInUse
import com.orchel.core.plugin.DeviceFiles
import com.orchel.core.plugin.DirectoryDeviceFiles
import com.orchel.core.shell.FlowController
import com.orchel.core.transport.FileClient
import java.io.File
import kotlinx.coroutines.CoroutineScope

/**
 * Where an app keeps its files on this phone: what the person took or picked ([DeviceFiles], in [picked];
 * device-capabilities), and under [directory] the uploads under way and the backend's own files
 * (app-files). A picked file an upload still reads is never the one removed to make room. Both are the
 * app's private storage, and in no backup.
 */
class ShellFiles(picked: File, private val directory: File) :
    DeviceFiles by DirectoryDeviceFiles(picked, inUse = { AppFiles.uploadStore(directory).picksInUse() }) {

    internal fun appFiles(client: FileClient, scope: CoroutineScope): AppFiles = AppFiles(client, PickedFiles.of(this), directory, scope)

    internal companion object {
        fun of(context: Context): ShellFiles =
            ShellFiles(File(context.noBackupFilesDir, DirectoryDeviceFiles.FOLDER), File(context.noBackupFilesDir, "orchel/files"))
    }
}

/** A record's pictures as the media loader reads them: each from the phone's copy, or the app's backend once. */
internal class ShellPictures(private val controller: FlowController) : StoredPictures {
    override suspend fun open(value: String): File? = (controller.openStored(value) as? StoredFile.Ready)?.file
}
