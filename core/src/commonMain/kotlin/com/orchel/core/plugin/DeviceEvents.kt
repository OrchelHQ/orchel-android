package com.orchel.core.plugin

import com.orchel.core.platform.codePointCount
import com.orchel.core.profile.BaseProfile
import com.orchel.core.profile.Finding
import com.orchel.core.state.DataClass
import com.orchel.core.state.StatePaths
import com.orchel.core.state.Writer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * The six built-in device events of `com.orchel/base@10` (device-capabilities), the base profile's
 * `deviceEvents` table as the core holds it: which plugin each needs, which context keys it takes and
 * by what rule, and what it writes under its target. Every validator reads the same table
 * (`BaseProfileTest` holds this one to the manifest's), and the device's own [contextFinding] mirrors
 * the reference validator rule for rule: a literal that breaks its rule is `EVENT_CONTEXT`, a typed
 * path or a URL `DEVICE_CONTEXT`, a target `DEVICE_TARGET`.
 *
 * Context carries literals the signed bundle holds and paths the person typed into; never a value the
 * trust zone wrote, so nothing it sent leaves the app through a share sheet or a notification.
 */
object DeviceEvents {
    const val PHOTO = "device.photo"
    const val LOCATION = "device.location"
    const val BLUETOOTH_SCAN = "device.bluetooth-scan"
    const val NOTIFY = "device.notify"
    const val NOTIFY_CANCEL = "device.notify-cancel"
    const val SHARE = "device.share"

    /** Where a scope object node names the plugin that writes its children. */
    const val DEVICE_KEY = "x-orchel-device"

    /** A context key's rule. */
    sealed interface Rule {
        /** A string from [values]. */
        data class OneOf(val values: List<String>) : Rule
        /** A JSON integer in [min]..[max]. */
        data class Integer(val min: Long, val max: Long) : Rule
        /** A string of 1..[max] characters. */
        data class Text(val max: Int) : Rule
        /** A string [regex] matches whole. */
        data class Pattern(val regex: String) : Rule
        /** An array of 1..[max] BLE service UUID strings. */
        data class Uuids(val max: Int) : Rule
        /** An absolute `https://` URL of at most [MAX_URL] characters. */
        data object HttpsUrl : Rule
        /** account-events' kind: a literal absolute path to a string leaf of the surface's own scope, written by the person, never secret or device-only. */
        data object UserPath : Rule
        /** A literal absolute path to an object node of the surface's own scope that this event's plugin writes. */
        data object DeviceTarget : Rule

        /** Whether a failure of this rule is the context's own shape (`EVENT_CONTEXT`). */
        val literal: Boolean get() = this !is HttpsUrl && this !is UserPath && this !is DeviceTarget
    }

    /** The plugin an event needs: one, or chosen by a context key's value (a photo's `source`). */
    sealed interface Needs {
        data class One(val plugin: PluginName) : Needs
        data class By(val key: String, val plugins: Map<String, PluginName>) : Needs
    }

    /** One row of the table. [writes] is child name to scalar type (`string`, `number`, `integer`). */
    data class Event(
        val name: String,
        val needs: Needs,
        val required: List<String> = emptyList(),
        val oneOf: List<String> = emptyList(),
        val context: Map<String, Rule>,
        val writes: Map<String, String> = emptyMap(),
        val deviceOnly: Set<String> = emptySet(),
    ) {
        /** Every plugin this event may need, whatever its context. */
        val plugins: Set<PluginName>
            get() = when (needs) {
                is Needs.One -> setOf(needs.plugin)
                is Needs.By -> needs.plugins.values.toSet()
            }
    }

    private const val ID_PATTERN = "^[a-z0-9-]{1,40}$"
    private const val UUID_PATTERN = "^[0-9A-Fa-f]{4}$|^[0-9A-Fa-f-]{36}$"
    const val MAX_URL = 2048

    val table: Map<String, Event> = listOf(
        Event(
            PHOTO,
            Needs.By("source", mapOf("camera" to PluginName.CAMERA, "library" to PluginName.PHOTOS)),
            required = listOf("source", "into"),
            context = mapOf("source" to Rule.OneOf(listOf("camera", "library")), "into" to Rule.DeviceTarget),
            writes = mapOf("status" to "string", "file" to "string"),
            deviceOnly = setOf("file"),
        ),
        Event(
            LOCATION,
            Needs.One(PluginName.LOCATION),
            required = listOf("accuracy", "into"),
            context = mapOf("accuracy" to Rule.OneOf(listOf("approximate", "precise")), "into" to Rule.DeviceTarget),
            writes = mapOf("status" to "string", "latitude" to "number", "longitude" to "number", "accuracyMeters" to "number"),
        ),
        Event(
            BLUETOOTH_SCAN,
            Needs.One(PluginName.BLUETOOTH),
            required = listOf("seconds", "into"),
            context = mapOf("seconds" to Rule.Integer(1, 30), "services" to Rule.Uuids(8), "into" to Rule.DeviceTarget),
            writes = mapOf("status" to "string", "id" to "string", "name" to "string", "rssi" to "integer"),
        ),
        Event(
            NOTIFY,
            Needs.One(PluginName.NOTIFICATIONS),
            required = listOf("id", "title", "body", "afterSeconds"),
            context = mapOf("id" to Rule.Pattern(ID_PATTERN), "title" to Rule.Text(80), "body" to Rule.Text(240), "afterSeconds" to Rule.Integer(1, 2_592_000)),
        ),
        Event(
            NOTIFY_CANCEL,
            Needs.One(PluginName.NOTIFICATIONS),
            required = listOf("id"),
            context = mapOf("id" to Rule.Pattern(ID_PATTERN)),
        ),
        Event(
            SHARE,
            Needs.One(PluginName.SHARE),
            oneOf = listOf("text", "textPath", "url"),
            context = mapOf("text" to Rule.Text(1000), "textPath" to Rule.UserPath, "url" to Rule.HttpsUrl),
        ),
    ).associateBy { it.name }

    val names: Set<String> = table.keys

    /** The event kinds the Studio's editor reads (`eventContexts`): `literal`, `userPath` or `deviceTarget` per key. */
    fun kinds(name: String): Map<String, String> = table[name]?.context?.mapValues { (_, rule) ->
        when (rule) {
            Rule.UserPath -> "userPath"
            Rule.DeviceTarget -> "deviceTarget"
            else -> "literal"
        }
    }.orEmpty()

    /** The plugin [name] with [context] needs, or null for another event or a context that does not choose one. */
    fun pluginFor(name: String, context: JsonObject?): PluginName? = when (val needs = table[name]?.needs) {
        null -> null
        is Needs.One -> needs.plugin
        is Needs.By -> (context?.get(needs.key) as? JsonPrimitive)?.takeIf { it.isString }?.content?.let(needs.plugins::get)
    }

    /**
     * The device events a build with [installed] plugins runs: an event whose plugin is missing is not
     * advertised (a photo is when either the camera or the photo library is installed).
     */
    fun runnable(installed: Set<PluginName>): Set<String> = table.values.filter { event -> event.plugins.any { it in installed } }.mapTo(linkedSetOf()) { it.name }

    /**
     * Why [context] is not what [name] takes on the surface whose own scope is [surface], or null when
     * it is: keys and literals first (`EVENT_CONTEXT`), then typed paths and URLs (`DEVICE_CONTEXT`),
     * then the target (`DEVICE_TARGET`). Null for an event that is not a device event.
     */
    fun contextFinding(name: String, context: JsonObject?, surface: JsonObject?): Finding? {
        val event = table[name] ?: return null
        val given = context.orEmpty()
        if (!event.context.keys.containsAll(given.keys)) return Finding.EVENT_CONTEXT
        if (!given.keys.containsAll(event.required)) return Finding.EVENT_CONTEXT
        if (event.oneOf.isNotEmpty() && event.oneOf.none { it in given }) return Finding.EVENT_CONTEXT
        for ((key, value) in given) {
            val rule = event.context.getValue(key)
            if (rule.literal && !literalHolds(rule, value)) return Finding.EVENT_CONTEXT
        }
        for ((key, value) in given) {
            val ok = when (event.context.getValue(key)) {
                Rule.HttpsUrl -> isHttpsUrl(value)
                Rule.UserPath -> userPathHolds(value, surface)
                else -> true
            }
            if (!ok) return Finding.DEVICE_CONTEXT
        }
        for ((key, value) in given) {
            if (event.context.getValue(key) != Rule.DeviceTarget) continue
            val plugin = pluginFor(name, context) ?: return Finding.DEVICE_TARGET
            if (!targetHolds(event, plugin, value, surface)) return Finding.DEVICE_TARGET
        }
        return null
    }

    private fun literalHolds(rule: Rule, value: JsonElement): Boolean {
        val text = (value as? JsonPrimitive)?.takeIf { it.isString }?.content
        return when (rule) {
            is Rule.OneOf -> text != null && text in rule.values
            is Rule.Integer -> (value as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull?.let { it in rule.min..rule.max } == true
            is Rule.Text -> text != null && codePointCount(text) in 1..rule.max
            is Rule.Pattern -> text != null && patterns.getValue(rule.regex).matches(text)
            is Rule.Uuids -> (value as? JsonArray)?.let { list ->
                list.size in 1..rule.max && list.all { item -> (item as? JsonPrimitive)?.takeIf { it.isString }?.content?.let(UUID::matches) == true }
            } == true
            else -> true
        }
    }

    private val UUID = Regex(UUID_PATTERN)
    private val patterns: Map<String, Regex> = mapOf(ID_PATTERN to Regex(ID_PATTERN))
    private val HTTPS = Regex("^https://[^\\s/?#@]+(/[^\\s]*)?$")

    private fun isHttpsUrl(value: JsonElement): Boolean {
        val text = (value as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return false
        return text.length <= MAX_URL && HTTPS.matches(text)
    }

    private fun literalPath(value: JsonElement): String? =
        (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf(BaseProfile.absolutePathPattern::matches)

    private val NEVER = setOf(DataClass.SECRET, DataClass.DEVICE_ONLY)

    private fun userPathHolds(value: JsonElement, surface: JsonObject?): Boolean {
        val path = literalPath(value) ?: return false
        val node = StatePaths.nodeAt(surface, path) ?: return false
        return (node["type"] as? JsonPrimitive)?.content == "string" && StatePaths.writerOf(node) == Writer.USER && StatePaths.classOf(node) !in NEVER
    }

    private fun targetHolds(event: Event, plugin: PluginName, value: JsonElement, surface: JsonObject?): Boolean {
        val path = literalPath(value) ?: return false
        val node = StatePaths.nodeAt(surface, path) ?: return false
        if ((node["type"] as? JsonPrimitive)?.content != "object" || deviceOf(node) != plugin) return false
        val children = node["properties"] as? JsonObject ?: return false
        return event.writes.all { (child, type) ->
            val leaf = children[child] as? JsonObject ?: return false
            (leaf["type"] as? JsonPrimitive)?.content == type && StatePaths.writerOf(leaf) == Writer.SDK &&
                (child !in event.deviceOnly || StatePaths.classOf(leaf) == DataClass.DEVICE_ONLY)
        }
    }

    /** The plugin an object node of a scope names (`x-orchel-device`), or null. */
    fun deviceOf(node: JsonObject?): PluginName? = PluginName.of((node?.get(DEVICE_KEY) as? JsonPrimitive)?.takeIf { it.isString }?.content)

    /**
     * The plugin that writes the leaf at [path] of [schema]: its parent's `x-orchel-device` when the
     * leaf is written by `sdk`; null for any other leaf.
     */
    fun writerPlugin(schema: JsonObject?, path: String): PluginName? {
        if (!path.startsWith("/") || path.count { it == '/' } < 2) return null
        val leaf = StatePaths.nodeAt(schema, path) ?: return null
        if (StatePaths.writerOf(leaf) != Writer.SDK) return null
        return deviceOf(StatePaths.nodeAt(schema, path.substringBeforeLast('/')))
    }

    /** The leaves under every device target of [schema] (outside lists), by pointer: what the SDK wrote there, shown again on a restore. */
    fun targetLeaves(schema: JsonObject): List<String> = buildList {
        fun walk(node: JsonObject, pointer: String) {
            if ((node["type"] as? JsonPrimitive)?.content != "object") return
            val children = node["properties"] as? JsonObject ?: return
            val device = deviceOf(node) != null
            for ((key, child) in children) {
                val own = child as? JsonObject ?: continue
                if (device && StatePaths.writerOf(own) == Writer.SDK) add("$pointer/$key") else walk(own, "$pointer/$key")
            }
        }
        walk(schema, "")
    }
}
