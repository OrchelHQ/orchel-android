package com.orchel.shell

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.orchel.core.plugin.DeviceFiles
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * What the `capabilities-<name>` modules share on Android (device-capabilities): a system screen or
 * permission prompt run from the activity on screen at any moment, and a picture kept in the app's
 * [DeviceFiles]. Nothing here logs or keeps a value.
 */
object PluginSupport {
    /** The app's files on this phone, in its private storage. Give the same one to [FlowShell] and the camera, photo and files plugins. */
    fun files(context: Context): ShellFiles = ShellFiles.of(context.applicationContext)

    /**
     * Runs [contract] with [input] from [activity] and answers its result. Registered on the activity's
     * own registry for this one call, so it works whenever the activity is on screen. When the system
     * replaces the activity meanwhile, its result, which goes to the new one, is still the answer. Throws
     * when the activity is gone for good, so a caller never waits for an answer nobody will give.
     */
    suspend fun <I, O> launch(activity: ComponentActivity, contract: ActivityResultContract<I, O>, input: I): O = launch(activity, contract, input) {}

    /** [launch], telling [onReplaced] each activity that takes over while it waits. */
    internal suspend fun <I, O> launch(
        activity: ComponentActivity,
        contract: ActivityResultContract<I, O>,
        input: I,
        onReplaced: (ComponentActivity) -> Unit,
    ): O = withContext(Dispatchers.Main) {
        check(!activity.isDestroyed) { GONE }
        val key = "orchel.plugin.${UUID.randomUUID()}"
        var launcher: ActivityResultLauncher<I>? = null
        var follower: ActivityFollower? = null
        try {
            suspendCancellableCoroutine { waiting ->
                // The same key on each: a replaced activity's registry restores the request it was launched with.
                fun listen(on: ComponentActivity): ActivityResultLauncher<I> =
                    on.activityResultRegistry.register(key, contract) { if (waiting.isActive) waiting.resume(it) }.also { launcher = it }
                follower = ActivityFollower(
                    activity,
                    key,
                    onReplaced = { listen(it); onReplaced(it) },
                    onGone = { if (waiting.isActive) waiting.resumeWithException(IllegalStateException(GONE)) },
                )
                listen(activity).launch(input)
            }
        } finally {
            follower?.stop()
            launcher?.unregister()
        }
    }

    /** Whether every one of [permissions] is granted now. */
    fun granted(context: Context, permissions: Collection<String>): Boolean =
        permissions.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    /** Asks the OS for whichever of [permissions] are not granted yet, and answers which are granted after; nothing is asked when all are. */
    suspend fun ask(activity: ComponentActivity, permissions: Collection<String>): Set<String> = ask(activity, permissions) {}

    /** [ask], telling [onReplaced] each activity that takes over while it waits. */
    internal suspend fun ask(activity: ComponentActivity, permissions: Collection<String>, onReplaced: (ComponentActivity) -> Unit): Set<String> {
        val missing = permissions.filterNot { granted(activity, listOf(it)) }
        if (missing.isEmpty()) return permissions.toSet()
        val answer = launch(activity, ActivityResultContracts.RequestMultiplePermissions(), missing.toTypedArray(), onReplaced)
        return permissions.filterTo(linkedSetOf()) { it !in missing || answer[it] == true }
    }

    /**
     * The picture at [uri] kept in [files] as a JPEG whose longest side is at most
     * [DeviceFiles.MAX_SIDE], decoded off the main thread; its id, or null when it cannot be read.
     */
    suspend fun keepPhoto(context: Context, uri: Uri, files: DeviceFiles): String? = withContext(Dispatchers.IO) {
        try {
            val bitmap = decode(context, uri) ?: return@withContext null
            val bytes = ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                out.toByteArray()
            }
            bitmap.recycle()
            files.put(bytes)
        } catch (_: Exception) {
            null
        }
    }

    private fun decode(context: Context, uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // ImageDecoder turns the picture upright by its EXIF orientation and scales while it decodes.
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                val (w, h) = info.size.width to info.size.height
                val scale = DeviceFiles.MAX_SIDE.toDouble() / max(w, h)
                if (scale < 1) decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= DeviceFiles.MAX_SIDE) sample *= 2
        val decoded = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
        val scale = DeviceFiles.MAX_SIDE.toDouble() / max(decoded.width, decoded.height)
        if (scale >= 1) return decoded
        return Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt().coerceAtLeast(1), (decoded.height * scale).toInt().coerceAtLeast(1), true)
            .also { if (it !== decoded) decoded.recycle() }
    }

    private const val JPEG_QUALITY = 85
    private const val GONE = "the activity is gone"
}
