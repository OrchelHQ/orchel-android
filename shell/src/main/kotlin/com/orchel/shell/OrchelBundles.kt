package com.orchel.shell

import android.content.Context
import android.content.res.AssetManager
import com.orchel.core.bundle.BundleBaseline
import com.orchel.core.bundle.BundleManager
import com.orchel.core.bundle.BundleStore
import com.orchel.core.bundle.BundleTrust
import com.orchel.core.diagnostics.DiagnosticsSink
import com.orchel.core.transport.BundleClient
import com.orchel.core.transport.deviceLocale
import java.io.File
import java.io.IOException

/**
 * The app's releases on this device (bundle-parts-device): a [BundleManager] over the SDK's own store
 * ([bundleStore]) and the release the app carries ([bundleBaseline]), choosing each screen's layout by
 * the device's own locale, which it sends nowhere. The host passes its transport, diagnostics and, for a
 * hosted project, `BundleTrust.fromPins(<its signing/keys.json>)`; never a path. [profile] is the
 * project's release profile; left out, it is the baseline's.
 */
fun bundleManager(
    context: Context,
    client: BundleClient,
    diagnostics: DiagnosticsSink,
    trust: BundleTrust = BundleTrust.development(),
    profile: String? = null,
): BundleManager = BundleManager(
    client, bundleStore(context), diagnostics, trust = trust, baseline = bundleBaseline(context), profile = profile, locale = { deviceLocale() },
)

/**
 * The SDK's store, `noBackupFilesDir/orchel/bundles/`: app-private, not a cache the system may purge,
 * and in no backup or device transfer, so an old update is never restored onto a new phone ahead of a
 * newer baseline. The folder a format-1 host chose (`filesDir/bundles`) is removed: that state is
 * discarded and the app starts from its baseline.
 */
fun bundleStore(context: Context): BundleStore {
    val app = context.applicationContext
    File(app.filesDir, LEGACY_FOLDER).takeIf { it.isDirectory }?.deleteRecursively()
    return BundleStore(File(app.noBackupFilesDir, STORE_FOLDER))
}

/** The release the app carries, the assets `orchel/baseline/`, read in place; it reads as none when the app carries none. */
fun bundleBaseline(context: Context): BundleBaseline = AssetBaseline(context.applicationContext.assets)

private const val STORE_FOLDER = "orchel/bundles"
private const val LEGACY_FOLDER = "bundles"

/** `orchel/baseline/<name>` from the APK's assets, read to at most the bound plus one byte. */
private class AssetBaseline(private val assets: AssetManager) : BundleBaseline {
    override fun read(name: String, most: Int): ByteArray? = try {
        assets.open("$FOLDER/$name").use { input ->
            val limit = most.toLong() + 1
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(16_384)
            while (out.size() < limit) {
                val read = input.read(buffer, 0, minOf(buffer.size.toLong(), limit - out.size()).toInt())
                if (read < 0) break
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }
    } catch (_: IOException) {
        null
    }

    private companion object {
        const val FOLDER = "orchel/baseline"
    }
}
