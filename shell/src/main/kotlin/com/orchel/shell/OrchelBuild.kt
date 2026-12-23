package com.orchel.shell

import android.content.Context
import java.io.FileNotFoundException
import java.io.InputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * What a store build was made for (release-hosts): the Registry environment the app reads and the two
 * origins, from the asset `orchel/build.json` (`orchel.build-info/1`) that the host plugin `ai.orchel.host`
 * writes from a build-inputs file. A build without inputs (a development build) has no such asset, and
 * [read] returns null, so a host falls back to its own development origins.
 *
 * @property environment the Registry environment, such as `production`
 * @property appOrigin the app's own backend, such as `https://acme.orchel.app`; null for an app that has none
 * @property registryOrigin where the app reads its channel and signed releases, such as `https://p1.registry.orchel.app`
 */
data class OrchelBuild(val environment: String, val appOrigin: String?, val registryOrigin: String) {
    companion object {
        const val ASSET = "orchel/build.json"
        const val SCHEMA = "orchel.build-info/1"

        private val ENVIRONMENT = Regex("""^[a-z][a-z0-9-]{0,31}$""")
        private val ORIGIN = Regex("""^https?://[a-z0-9.-]+(:[0-9]{1,5})?$""")
        private const val MAX_BYTES = 4096

        /**
         * The build's environment and origins, or null in a build without inputs.
         *
         * @throws IllegalStateException when `orchel/build.json` is there but malformed: the plugin wrote
         * it, so a bad one is a broken build, and quietly falling back to development origins would send
         * a store build's users to the wrong servers.
         */
        fun read(context: Context): OrchelBuild? = read {
            try {
                context.assets.open(ASSET)
            } catch (e: FileNotFoundException) {
                null
            }
        }

        internal fun read(open: () -> InputStream?): OrchelBuild? {
            val bytes = open()?.use { stream ->
                val buffer = ByteArray(MAX_BYTES + 1)
                var size = 0
                while (size < buffer.size) {
                    val n = stream.read(buffer, size, buffer.size - size)
                    if (n < 0) break
                    size += n
                }
                buffer.copyOf(size)
            } ?: return null
            check(bytes.size <= MAX_BYTES) { "$ASSET is over $MAX_BYTES bytes" }
            return parse(bytes.decodeToString())
        }

        internal fun parse(text: String): OrchelBuild {
            val root = try {
                Json.parseToJsonElement(text) as? JsonObject
            } catch (e: IllegalArgumentException) {
                null
            } ?: error("$ASSET is not a JSON object")
            fun string(obj: JsonObject?, key: String, field: String): String =
                (obj?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content ?: error("$ASSET has no $field")
            check(string(root, "schema", "schema") == SCHEMA) { "$ASSET is not $SCHEMA" }
            val origins = root["origins"] as? JsonObject
            val build = OrchelBuild(
                environment = string(root, "environment", "environment"),
                appOrigin = if (origins != null && "app" in origins) string(origins, "app", "origins.app") else null,
                registryOrigin = string(origins, "registry", "origins.registry"),
            )
            check(ENVIRONMENT.matches(build.environment)) { "$ASSET has a malformed environment" }
            check(build.appOrigin == null || ORIGIN.matches(build.appOrigin)) { "$ASSET has a malformed origins.app" }
            check(ORIGIN.matches(build.registryOrigin)) { "$ASSET has a malformed origins.registry" }
            return build
        }
    }
}
