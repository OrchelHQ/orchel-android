package com.orchel.shell

import android.content.Context
import android.content.pm.ApplicationInfo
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
 * the device's own locale, which it sends nowhere. The host passes its transport and diagnostics, never
 * a path. [trust] is by default [bundleTrust]: the project's pins, which the host plugin carries. An app
 * that is not debuggable never trusts the development key: given a [trust] that holds it, this throws
 * [IllegalStateException], as [bundleTrust] does for a release build with no pins. [profile] is the
 * project's release profile; left out, it is the baseline's.
 */
fun bundleManager(
    context: Context,
    client: BundleClient,
    diagnostics: DiagnosticsSink,
    trust: BundleTrust = bundleTrust(context),
    profile: String? = null,
): BundleManager {
    check(debuggable(context) || !trust.trusts(BundleTrust.DEVELOPMENT_KEY_ID)) { DEVELOPMENT_KEY_REFUSED }
    return BundleManager(
        client, bundleStore(context), diagnostics, trust = trust, baseline = bundleBaseline(context), profile = profile, locale = { deviceLocale() },
    )
}

/**
 * The keys this app trusts to sign its releases (registry-signing-keys): the project's pins, the asset
 * `signing/keys.json` the host plugin copies from the project as of the commit the app is built from
 * ([BundleTrust.fromPins]). The app then trusts those keys and what they endorse, for its baseline and
 * every release after.
 *
 * Without pins a debuggable app trusts the development key, which is what a Registry on a developer's
 * computer signs with. That key's private half is published with Orchel, so an app that is not
 * debuggable never trusts it: with no pins, or with pins that list it, this throws
 * [IllegalStateException] and the app does not start. The host plugin fails such a release build
 * before this is ever reached. Pins that are not a pins document throw [IllegalArgumentException].
 */
fun bundleTrust(context: Context): BundleTrust {
    val pins = try {
        context.applicationContext.assets.open(PINS_ASSET).bufferedReader().use { it.readText() }
    } catch (_: IOException) {
        null
    }
    return bundleTrust(pins, debuggable(context))
}

/** [bundleTrust] of the pins' text, null when the app carries none, in an app that is [debuggable] or not. */
internal fun bundleTrust(pins: String?, debuggable: Boolean): BundleTrust {
    if (pins == null) {
        check(debuggable) { PINS_MISSING }
        return BundleTrust.development()
    }
    return BundleTrust.fromPins(pins).also { check(debuggable || !it.trusts(BundleTrust.DEVELOPMENT_KEY_ID)) { DEVELOPMENT_KEY_REFUSED } }
}

private fun debuggable(context: Context): Boolean =
    context.applicationContext.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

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
private const val PINS_ASSET = "signing/keys.json"
private const val PINS_MISSING =
    "This release build carries no signing/keys.json, so it has no key of its project's to trust, and a build that ships " +
        "never trusts the development key. Build it with the project's signing/keys.json (the host plugin ai.orchel.host copies it)."
private const val DEVELOPMENT_KEY_REFUSED =
    "This release build would trust the development key, which anyone can sign with. A build that ships trusts only " +
        "its project's own keys: take that key out of signing/keys.json, or pass BundleTrust.fromPins of the project's pins."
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
