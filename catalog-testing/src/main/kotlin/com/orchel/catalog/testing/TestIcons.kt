package com.orchel.catalog.testing

import androidx.test.platform.app.InstrumentationRegistry
import com.orchel.core.icons.BundleIcons
import com.orchel.core.icons.ReleaseIcons
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The icons a test draws with (sdk-icons-from-data): nothing is compiled in, so a test's components
 * take their icons from a release, as an app's do. [fixture] is the platform fixture project's
 * published release (`scripts/sync-contracts.sh` syncs it into core's test resources): its icons
 * parts, assembled as the device assembles them, the first carrying the set's head.
 */
object TestIcons {
    private val json = Json { ignoreUnknownKeys = false }

    /** The release's icons, from its index's text [index] and each part's text by hash through [part]. */
    fun of(index: String, part: (String) -> String): ReleaseIcons {
        val root = json.parseToJsonElement(index).jsonObject
        val entries = (root["parts"] as? JsonArray) ?: error("the fixture index lists child indexes; read them first")
        var head: Map<String, JsonElement>? = null
        val drawings = linkedMapOf<String, JsonElement>()
        for (entry in entries) {
            val e = entry.jsonObject
            if (e.getValue("kind").jsonPrimitive.content != "icons") continue
            val body = json.parseToJsonElement(part(e.getValue("sha256").jsonPrimitive.content)).jsonObject
            if (head == null) head = body.filterKeys { it !in setOf("part", "kind", "icons") }
            drawings.putAll(body.getValue("icons").jsonObject)
        }
        val member = JsonObject(checkNotNull(head) { "the release carries no icons part" } + ("icons" to JsonObject(drawings)))
        return ReleaseIcons(json.decodeFromJsonElement(BundleIcons.serializer(), member))
    }

    /**
     * The fixture release's icons, read from the classpath (a JVM test: core's test resources, under
     * `contracts/` or at the root) or an instrumented test's assets; null when neither has it.
     */
    val fixture: ReleaseIcons? by lazy {
        ROOTS.firstNotNullOfOrNull { root ->
            text("$root/bundle@1.json")?.let { index -> of(index) { sha -> checkNotNull(text("$root/parts/$sha")) { "missing part $sha; run scripts/sync-contracts.sh" } } }
        }
    }

    private val ROOTS = listOf("contracts/bundles/base-v1", "bundles/base-v1", "base-v1")

    private fun text(path: String): String? {
        TestIcons::class.java.classLoader?.getResourceAsStream(path)?.use { return it.readBytes().decodeToString() }
        return try {
            InstrumentationRegistry.getInstrumentation().context.assets.open(path).use { it.readBytes().decodeToString() }
        } catch (_: Exception) {
            null
        }
    }
}
