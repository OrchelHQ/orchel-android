@file:OptIn(ExperimentalForeignApi::class)

package com.orchel.core.platform

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDomainMask

/**
 * Where the SDK keeps its files on iOS: a folder under the app's Application Support, created when
 * first asked for and excluded from backup, so a restored phone neither carries an install code nor a
 * bundle the device did not verify itself (the iOS twin of Android's `noBackupFilesDir`).
 */
object OrchelStorage {
    /** The folder [name] (one path component) under Application Support. */
    fun directory(name: String): PlatformFile {
        require(name.isNotEmpty() && '/' !in name && name != "." && name != "..") { "one folder name" }
        val manager = NSFileManager.defaultManager
        val base: NSURL = manager.URLForDirectory(NSApplicationSupportDirectory, NSUserDomainMask, null, true, null)
            ?: error("no Application Support folder")
        val folder = base.URLByAppendingPathComponent(name, isDirectory = true) ?: error("no folder $name")
        manager.createDirectoryAtURL(folder, withIntermediateDirectories = true, attributes = null, error = null)
        folder.setResourceValue(NSNumber(bool = true), forKey = NSURLIsExcludedFromBackupKey, error = null)
        return PlatformFile(folder.path ?: error("no folder $name"))
    }
}
