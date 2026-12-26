package com.orchel.capabilities.files

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.orchel.core.plugin.OpenedFile
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID

/**
 * Gives the app that shows a file (`device.open`) that one file, to read and nothing else. A file is
 * offered under a random name, so the address, which the system may log, says nothing of it; the last
 * [MAX] are remembered, in memory alone. It reads the phone's private copy, so once the person signed out
 * there is nothing to give, and an app that asks again after this process ended is given nothing either.
 */
class OpenedFileProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String? = offered(uri)?.contentType

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        val file = offered(uri) ?: return null
        val columns = (projection?.toList() ?: listOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).filter { it == OpenableColumns.DISPLAY_NAME || it == OpenableColumns.SIZE }
        return MatrixCursor(columns.toTypedArray(), 1).apply {
            addRow(columns.map { if (it == OpenableColumns.SIZE) File(file.path).length() else file.name })
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("to be read only")
        val file = offered(uri) ?: throw FileNotFoundException("no such file")
        return ParcelFileDescriptor.open(File(file.path), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    internal companion object {
        const val AUTHORITY = ".orchel.files"
        const val MAX = 8
        private val offers = object : LinkedHashMap<String, OpenedFile>() {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, OpenedFile>?): Boolean = size > MAX
        }

        /** The address [file] is read at from now on, by whoever it is granted to. */
        fun offer(context: Context, file: OpenedFile): Uri {
            val name = UUID.randomUUID().toString()
            synchronized(offers) { offers[name] = file }
            return Uri.Builder().scheme("content").authority(context.packageName + AUTHORITY).appendPath(name).build()
        }

        private fun offered(uri: Uri): OpenedFile? = uri.pathSegments.singleOrNull()?.let { synchronized(offers) { offers[it] } }?.takeIf { File(it.path).isFile }
    }
}
