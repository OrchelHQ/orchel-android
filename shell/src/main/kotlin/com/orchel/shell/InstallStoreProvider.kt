package com.orchel.shell

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import com.orchel.core.install.InstallStores

/**
 * Registers this install's store in `noBackupFilesDir` when the app process starts, before the
 * application's own code and so before any session (device-counts). The manifest merger brings it
 * into every app built on the shell, so a host has nothing to set or call for it. It
 * answers no query: a content provider is only Android's earliest point with a Context.
 */
class InstallStoreProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        val context = checkNotNull(context)
        InstallStores.register(context.noBackupFilesDir)
        return true
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
