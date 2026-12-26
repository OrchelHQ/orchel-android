package com.orchel.core.files

import com.orchel.core.platform.PlatformFile
import com.orchel.core.platform.child
import com.orchel.core.transport.FileClient
import kotlinx.coroutines.CoroutineScope

/**
 * An app's files on this phone (app-files): those an action sends ([uploads]) and those its records hold
 * ([stored]). [directory] is app-private and in no backup: Android's `noBackupFilesDir/orchel/files`,
 * iOS's `OrchelStorage.directory("orchel-app-files")`. The shell gives [scope], calls
 * [FileUploads.sendFirst] before an action, and [signedOut] when whoever it is open for is gone.
 */
class AppFiles(val uploads: FileUploads, val stored: StoredFiles) {
    constructor(client: FileClient, picked: PickedFiles, directory: PlatformFile, scope: CoroutineScope) : this(
        FileUploads(client, picked, uploadStore(directory), scope),
        StoredFiles(client, directory.child("stored"), scope),
    )

    /** Everything of the person who was here is removed, and nothing of theirs is sent any more. */
    fun signedOut() {
        uploads.signedOut()
        stored.signedOut()
    }

    companion object {
        /** The record of uploads under way in [directory]; the phone's store of picked files asks it which are in use ([picksInUse]). */
        fun uploadStore(directory: PlatformFile): UploadStore = FileUploadStore(directory)
    }
}
