package com.orchel.host

import groovy.json.JsonException
import groovy.json.JsonSlurper
import java.io.File
import java.math.BigInteger
import java.security.MessageDigest
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import org.gradle.api.GradleException

/**
 * A project's own fonts (project-fonts; `orchel.project-fonts/1`, the platform's
 * `project-fonts.schema.json`): `fonts/fonts.json` in the app's repository, beside the files it lists.
 * [parse] holds every entry to the contract, refuses a property the contract does not have, a family
 * the SDK carries or a generic name, a file listed twice and two entries of one family covering the
 * same weight, naming the field. [verify] then checks each listed file is there with its hash.
 */
data class ProjectFonts(val fonts: List<Entry>) {
    /** One font file: a variable family's one file, or one weight of a static family. */
    data class Entry(val family: String, val file: String, val license: String, val sha256: String, val minWeight: Int, val maxWeight: Int, val variable: Boolean, val italic: Boolean = false)

    /** Every file the build copies: each font file and each licence text once, in the manifest's order. */
    val files: List<String> get() = (fonts.map { it.file } + fonts.map { it.license }).distinct()

    /**
     * Checks that each listed file is in [folder] and each font file has its `sha256`, failing the build
     * with the file's name only (never a hash, nor its contents).
     */
    fun verify(folder: File, source: String) {
        for (name in files) {
            if (!folder.resolve(name).isFile) throw GradleException("Orchel project fonts $source: ${folder.name}/$name is missing")
        }
        for (entry in fonts) {
            if (sha256(folder.resolve(entry.file)) != entry.sha256) {
                throw GradleException("Orchel project fonts $source: ${folder.name}/${entry.file} does not match its sha256")
            }
        }
    }

    companion object {
        const val SCHEMA = "orchel.project-fonts/1"

        private const val MAX_FONTS = 64
        private val FAMILY = Regex("""^[A-Za-z0-9][A-Za-z0-9 ._-]*$""")
        private val FILE = Regex("""^[a-z0-9][a-z0-9-]{0,62}\.(ttf|otf)$""")
        private val LICENSE = Regex("""^[a-z0-9][a-z0-9.-]{0,62}\.txt$""")
        private val SHA256 = Regex("""^[0-9a-f]{64}$""")

        /** The generic names a pack may end its list with, which a project family can never take. */
        private val GENERIC = setOf("sans-serif", "serif", "monospace", "cursive", "system-ui")

        /** Parses [text]; [source] names the file in messages. */
        fun parse(text: String, source: String = "fonts/fonts.json"): ProjectFonts {
            fun fail(message: String): Nothing = throw GradleException("Orchel project fonts $source: $message")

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
                if (extra.isNotEmpty()) fail("${extra.joinToString { if (field == null) it else "$field.$it" }} is not a project-fonts field")
            }
            fun string(map: Map<*, *>, key: String, field: String, pattern: Regex? = null, max: Int): String {
                val value = map[key] ?: fail("$field is missing")
                if (value !is String) fail("$field must be a string")
                if (value.isEmpty() || value.length > max) fail("$field must be 1 to $max characters")
                if (pattern != null && !pattern.matches(value)) fail("$field is \"$value\", which does not match $pattern")
                return value
            }
            fun weight(map: Map<*, *>, key: String, field: String): Int {
                val raw = map[key] ?: fail("$field is missing")
                val value = when (raw) {
                    is Int -> raw.toLong()
                    is Long -> raw
                    is BigInteger -> Long.MAX_VALUE
                    else -> fail("$field must be an integer")
                }
                if (value !in 1..1000) fail("$field is $value, and must be 1 to 1000")
                return value.toInt()
            }

            val top = obj(root, "the file")
            only(top, null, "schema", "fonts")
            val schema = top["schema"]
            if (schema != SCHEMA) fail("schema is ${schema?.let { "\"$it\"" } ?: "missing"}, and this plugin reads \"$SCHEMA\"")
            val list = top["fonts"] as? List<*> ?: fail("fonts must be an array")
            if (list.size > MAX_FONTS) fail("fonts has ${list.size} entries, and may have $MAX_FONTS")

            val entries = list.mapIndexed { index, raw ->
                val at = "fonts[$index]"
                val font = obj(raw, at)
                only(font, at, "family", "file", "license", "sha256", "source", "confirmed", "weights", "variable", "italic")
                val family = string(font, "family", "$at.family", FAMILY, max = 63)
                // census-batch-2: a carried family's italic face is the project's (the compiled set is upright); its upright file never is.
                if (family in CARRIED_FAMILIES && font["italic"] != true) fail("$at.family is \"$family\", a family the SDK carries")
                if (family.lowercase() in GENERIC) fail("$at.family is \"$family\", a generic name")
                val file = string(font, "file", "$at.file", FILE, max = 66)
                val license = string(font, "license", "$at.license", LICENSE, max = 67)
                val sha256 = string(font, "sha256", "$at.sha256", SHA256, max = 64)
                val origin = string(font, "source", "$at.source", max = 300)
                font["confirmed"]?.let { confirmed ->
                    val record = obj(confirmed, "$at.confirmed")
                    only(record, "$at.confirmed", "by", "at")
                    string(record, "by", "$at.confirmed.by", max = 200)
                    val time = string(record, "at", "$at.confirmed.at", max = 64)
                    try {
                        OffsetDateTime.parse(time)
                    } catch (e: DateTimeParseException) {
                        fail("$at.confirmed.at is not a date-time")
                    }
                } ?: run { if (origin == "upload") fail("$at.confirmed is missing, and an uploaded font needs it") }
                val weights = obj(font["weights"] ?: fail("$at.weights is missing"), "$at.weights")
                only(weights, "$at.weights", "min", "max")
                val min = weight(weights, "min", "$at.weights.min")
                val max = weight(weights, "max", "$at.weights.max")
                if (min > max) fail("$at.weights.min is over $at.weights.max")
                val variable = font["variable"] as? Boolean ?: fail(if ("variable" in font) "$at.variable must be true or false" else "$at.variable is missing")
                if (!variable && min != max) fail("$at.weights.min and max differ, and a static file has one weight")
                // census-batch-2: an italic face (absent, upright).
                val italic = when (val raw = font["italic"]) {
                    null -> false
                    is Boolean -> raw
                    else -> fail("$at.italic must be true or false")
                }
                Entry(family, file, license, sha256, min, max, variable, italic)
            }

            entries.groupBy { it.file }.values.firstOrNull { it.size > 1 }?.let { fail("fonts/${it.first().file} is listed twice") }
            // A weight is covered once per family and style: an upright and an italic file may share it (census-batch-2).
            for ((key, files) in entries.groupBy { it.family to it.italic }) {
                val sorted = files.sortedBy { it.minWeight }
                sorted.zipWithNext().firstOrNull { (a, b) -> b.minWeight <= a.maxWeight }?.let { (a, b) ->
                    fail("${key.first}${if (key.second) " italic" else ""} covers a weight twice, in fonts/${a.file} and fonts/${b.file}")
                }
            }
            entries.firstOrNull { entry -> entries.any { it.license == entry.file } }?.let { fail("fonts/${it.file} is listed as a licence text") }
            return ProjectFonts(entries)
        }

        internal fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { stream ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = stream.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
