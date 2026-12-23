package com.orchel.host

import groovy.json.JsonException
import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import java.io.File
import java.math.BigInteger
import org.gradle.api.GradleException

/**
 * A build-inputs file (`orchel.build-inputs/1`, the platform's `build-inputs.schema.json`), as far as an
 * Android build uses it. [parse] checks every field it reads against the contract and refuses a property
 * the contract does not have (so a `password` never slips in), naming the field; the iOS section is the
 * iOS script's and is only allowed here.
 */
data class BuildInputs(
    val name: String,
    val versionName: String,
    val versionCode: Int,
    val environment: String,
    /** The app's own backend; null for an app that has none. */
    val appOrigin: String?,
    val registryOrigin: String,
    val applicationId: String,
    val signing: Signing?,
) {
    /** The upload key: the keystore (a path relative to the inputs file's folder, or absolute), its alias and the names of the variables holding its passwords. */
    data class Signing(val keystore: File, val alias: String, val storePasswordEnv: String, val keyPasswordEnv: String)

    /** `orchel/build.json` (`orchel.build-info/1`), what the SDK's `OrchelBuild` reads. */
    fun buildInfoJson(): String = JsonOutput.toJson(
        linkedMapOf(
            "schema" to BUILD_INFO_SCHEMA,
            "environment" to environment,
            "origins" to listOfNotNull(appOrigin?.let { "app" to it }, "registry" to registryOrigin).toMap(),
        ),
    )

    /** The origins a release build refuses: plain `http`, named by their field. */
    fun insecureOrigins(): List<String> =
        listOf("origins.app" to appOrigin, "origins.registry" to registryOrigin)
            .filter { (_, origin) -> origin?.startsWith("http://") == true }
            .map { (field, origin) -> "$field is $origin, and a release build takes only https" }

    companion object {
        const val SCHEMA = "orchel.build-inputs/1"
        const val BUILD_INFO_SCHEMA = "orchel.build-info/1"

        private val VERSION_NAME = Regex("""^(0|[1-9][0-9]{0,3})(\.(0|[1-9][0-9]{0,3})){1,2}$""")
        private val ENVIRONMENT = Regex("""^[a-z][a-z0-9-]{0,31}$""")
        private val ORIGIN = Regex("""^https?://[a-z0-9.-]+(:[0-9]{1,5})?$""")
        private val APPLICATION_ID = Regex("""^[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z][a-zA-Z0-9_]*)+$""")
        private val ENV_NAME = Regex("""^[A-Z_][A-Z0-9_]{0,63}$""")
        private const val MAX_VERSION_CODE = 2_100_000_000L

        /** Reads [file], failing the build with the file and the field at fault. */
        fun read(file: File): BuildInputs {
            if (!file.isFile) throw GradleException("Orchel build inputs: no file at $file")
            return parse(file.readText(), file.absoluteFile.parentFile, file.toString())
        }

        /** Parses [text]; [base] is the folder a relative keystore path resolves against, [source] names the file in messages. */
        fun parse(text: String, base: File, source: String = "build inputs"): BuildInputs {
            fun fail(message: String): Nothing = throw GradleException("Orchel build inputs $source: $message")

            val root = try {
                JsonSlurper().parseText(text)
            } catch (e: JsonException) {
                fail("not JSON (${e.message?.lineSequence()?.firstOrNull()})")
            } catch (e: IllegalArgumentException) {
                fail("not JSON (${e.message})")
            }
            fun obj(value: Any?, field: String): Map<*, *> = value as? Map<*, *> ?: fail("$field must be an object")
            fun only(map: Map<*, *>, field: String?, vararg allowed: String) {
                val extra = map.keys.map { it.toString() }.filter { it !in allowed }
                if (extra.isNotEmpty()) fail("${extra.joinToString { if (field == null) it else "$field.$it" }} is not a build-inputs field")
            }
            fun string(map: Map<*, *>, key: String, field: String, pattern: Regex? = null, max: Int = Int.MAX_VALUE): String {
                val value = map[key] ?: fail("$field is missing")
                if (value !is String) fail("$field must be a string")
                if (value.isEmpty() || value.length > max) fail("$field must be 1 to $max characters")
                if (pattern != null && !pattern.matches(value)) fail("$field is \"$value\", which does not match $pattern")
                return value
            }

            val top = obj(root, "the file")
            only(top, null, "schema", "name", "version", "environment", "origins", "android", "ios")
            val schema = top["schema"]
            if (schema != SCHEMA) fail("schema is ${schema?.let { "\"$it\"" } ?: "missing"}, and this plugin reads \"$SCHEMA\"")
            val name = string(top, "name", "name", max = 30)

            val version = obj(top["version"] ?: fail("version is missing"), "version")
            only(version, "version", "name", "code")
            val versionName = string(version, "name", "version.name", VERSION_NAME)
            val code = when (val raw = version["code"]) {
                null -> fail("version.code is missing")
                is Int -> raw.toLong()
                is Long -> raw
                is BigInteger -> raw.toLong().takeIf { raw.bitLength() < 63 } ?: Long.MAX_VALUE
                else -> fail("version.code must be an integer")
            }
            if (code < 1 || code > MAX_VERSION_CODE) fail("version.code is $code, and must be 1 to $MAX_VERSION_CODE")

            val environment = string(top, "environment", "environment", ENVIRONMENT)
            val origins = obj(top["origins"] ?: fail("origins is missing"), "origins")
            only(origins, "origins", "app", "registry")
            val app = if ("app" in origins.keys) string(origins, "app", "origins.app", ORIGIN) else null
            val registry = string(origins, "registry", "origins.registry", ORIGIN)

            val android = obj(top["android"] ?: fail("there is no android section, which an Android build needs"), "android")
            only(android, "android", "applicationId", "signing")
            val applicationId = string(android, "applicationId", "android.applicationId", APPLICATION_ID, max = 150)
            val signing = android["signing"]?.let { raw ->
                val s = obj(raw, "android.signing")
                only(s, "android.signing", "keystore", "alias", "storePasswordEnv", "keyPasswordEnv")
                val keystore = File(string(s, "keystore", "android.signing.keystore", max = 1024))
                Signing(
                    keystore = if (keystore.isAbsolute) keystore else base.resolve(keystore.path),
                    alias = string(s, "alias", "android.signing.alias", max = 100),
                    storePasswordEnv = string(s, "storePasswordEnv", "android.signing.storePasswordEnv", ENV_NAME),
                    keyPasswordEnv = string(s, "keyPasswordEnv", "android.signing.keyPasswordEnv", ENV_NAME),
                )
            }
            return BuildInputs(name, versionName, code.toInt(), environment, app, registry, applicationId, signing)
        }
    }
}
