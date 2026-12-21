@file:OptIn(ExperimentalForeignApi::class)

package com.orchel.core.platform

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSBundle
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

    /**
     * The SDK's store of releases (bundle-parts-device): `Application Support/Orchel/bundles/`, created
     * when first asked for, each folder excluded from backup, so an old update is never restored onto a
     * new phone ahead of a newer baseline. The SDK chooses it; a host passes no path.
     */
    fun bundles(): PlatformFile {
        val manager = NSFileManager.defaultManager
        val base: NSURL = manager.URLForDirectory(NSApplicationSupportDirectory, NSUserDomainMask, null, true, null)
            ?: error("no Application Support folder")
        val orchel = base.URLByAppendingPathComponent("Orchel", isDirectory = true) ?: error("no folder Orchel")
        val folder = orchel.URLByAppendingPathComponent("bundles", isDirectory = true) ?: error("no folder bundles")
        manager.createDirectoryAtURL(folder, withIntermediateDirectories = true, attributes = null, error = null)
        for (url in listOf(orchel, folder)) url.setResourceValue(NSNumber(bool = true), forKey = NSURLIsExcludedFromBackupKey, error = null)
        return PlatformFile(folder.path ?: error("no folder bundles"))
    }

    /** The release the app carries, `orchel/baseline/` in the app bundle's resources, read in place. */
    fun baseline(): String = (NSBundle.mainBundle.resourcePath ?: "") + "/orchel/baseline"
}
