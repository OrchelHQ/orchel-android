package com.orchel.shell

import android.content.pm.ApplicationInfo
import android.os.FileObserver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

/** The debug variant accepts only a local run-as request in this app's private data directory. */
@Composable
internal fun DevelopmentInspection(shell: FlowShell) {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(shell, context) {
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return@LaunchedEffect
        val dir = context.filesDir
        val requestName = "orchel-inspection-request.json"
        val wake = Channel<Unit>(Channel.CONFLATED)
        @Suppress("DEPRECATION")
        val observer = object : FileObserver(dir.absolutePath, FileObserver.CLOSE_WRITE or FileObserver.MOVED_TO) {
            override fun onEvent(event: Int, path: String?) { if (path == requestName) wake.trySend(Unit) }
        }
        var last = ""
        observer.startWatching()
        wake.trySend(Unit)
        try {
            for (signal in wake) {
                val request = withContext(Dispatchers.IO) {
                    runCatching {
                        val file = File(dir, requestName)
                        if (file.length() !in 1..8192) return@runCatching null
                        val buffer = ByteArray(8193)
                        val size = file.inputStream().use { input ->
                            var used = 0
                            while (used < buffer.size) {
                                val count = input.read(buffer, used, buffer.size - used)
                                if (count < 0) break
                                used += count
                            }
                            used
                        }
                        if (size !in 1..8192) return@runCatching null
                        Json.parseToJsonElement(String(buffer, 0, size, Charsets.UTF_8)).jsonObject
                    }.getOrNull()
                } ?: continue
                val nonce = (request["nonce"] as? JsonPrimitive)?.content ?: continue
                val surface = (request["surface"] as? JsonPrimitive)?.content ?: continue
                if (nonce == last || !nonce.matches(Regex("[0-9a-f]{24}")) || !surface.matches(Regex("[A-Za-z0-9_-]{1,64}"))) continue
                val result = if ((request["kind"] as? JsonPrimitive)?.content == "feature-checkpoint") {
                    val subject = (request["subject"] as? JsonPrimitive)?.content ?: continue
                    if (subject.length !in 1..128 || subject.any { it.code < 32 }) continue
                    shell.checkpointDevelopment(nonce,surface,subject)
                } else {
                    val component = (request["component"] as? JsonPrimitive)?.content ?: continue
                    val digest = (request["digest"] as? JsonPrimitive)?.content ?: continue
                    val paths = (request["paths"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content } ?: continue
                    if (!digest.matches(Regex("[0-9a-f]{64}")) || !com.orchel.core.profile.BaseProfile.componentIdPattern.matches(component) ||
                        paths.size > 16 || paths.any { it.length > 256 || !it.startsWith("/") }) continue
                    shell.inspectDevelopment(nonce,surface,component,digest,paths)
                }
                last = nonce
                withContext(Dispatchers.IO) {
                    runCatching {
                        val pending = File(dir, "orchel-inspection-$nonce.tmp")
                        pending.writeText(result.toString())
                        if (!pending.renameTo(File(dir, "orchel-inspection-$nonce.json"))) pending.delete()
                    }
                }
            }
        } finally { observer.stopWatching(); wake.close() }
    }
}
