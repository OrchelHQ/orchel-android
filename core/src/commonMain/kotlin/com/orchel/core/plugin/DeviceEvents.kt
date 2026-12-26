package com.orchel.core.plugin

import com.orchel.core.platform.codePointCount
import com.orchel.core.profile.BaseProfile
import com.orchel.core.protocol.A2ui
import com.orchel.core.profile.Finding
import com.orchel.core.state.DataClass
import com.orchel.core.state.StatePaths
import com.orchel.core.state.Writer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/**
 * The built-in device events (device-capabilities, base-reach), the base profile's
 * `deviceEvents` table as the core holds it: which plugin each needs, which context keys it takes and
 * by what rule, and what it writes under its target. Every validator reads the same table
 * (`BaseProfileTest` holds this one to the manifest's), and the device's own [contextFinding] mirrors
 * the reference validator rule for rule: a literal that breaks its rule is `EVENT_CONTEXT`, a typed
 * path or a URL `DEVICE_CONTEXT`, a target `DEVICE_TARGET`.
 *
 * Context carries literals the signed bundle holds and paths the person typed into. Only whom to call or
 * write to and where to go may be a value the trust zone sent ([Rule.BoundPath]): the person sees it in
 * the phone's own app before anything happens. What is shared, notified or written in a message never is.
 *
 * An app's own device actions (native-reach) are rows of the same [table], installed with its catalog
 * ([OwnActions]) under the names `app.<name>`: judged, run and written by the same rules.
 */
object DeviceEvents {
    const val PHOTO = "device.photo"
    const val LOCATION = "device.location"
    const val BLUETOOTH_SCAN = "device.bluetooth-scan"
    const val NOTIFY = "device.notify"
    const val NOTIFY_CANCEL = "device.notify-cancel"
    const val SHARE = "device.share"
    const val CALL = "device.call"
    const val COMPOSE = "device.compose"
    const val DIRECTIONS = "device.directions"
    const val SCAN = "device.scan"
    const val HAPTIC = "device.haptic"
    const val AUTHENTICATE = "device.authenticate"
    const val REVIEW = "device.review"
    const val FILE = "device.file"
    const val OPEN = "device.open"

    /** What an app's own action is named after (native-reach): `app.<name>`, as an event, as its target's plugin and by its digest. */
    const val OWN_PREFIX = "app."
    private val OWN = Regex("^app\\.[a-z][a-z0-9]*(-[a-z0-9]+)*$")

    /** Whether [name] is an app's own action's, installed in this build or not. */
    fun isOwn(name: String): Boolean = OWN.matches(name)

    /** The key a tapped row's position comes in, beside a path that holds `*` ([Rule.Position]). */
    const val POSITION = "position"

    /** Where a scope object node names the plugin that writes its children. */
    const val DEVICE_KEY = "x-orchel-device"

    /** A context key's rule. */
    sealed interface Rule {
        /** A string from [values]. */
        data class OneOf(val values: List<String>) : Rule
        /** app-files: an array of 1 or more of [values], none twice. */
        data class Some(val values: List<String>) : Rule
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
        /**
         * base-reach: a literal absolute path to a string leaf, or a [number], of the surface's own scope
         * whoever writes it, never secret or device-only; `/list/` + `*` + `/field` is the tapped row's.
         */
        data class BoundPath(val number: Boolean = false) : Rule
        /** base-reach: the tapped row's position, as a navigate's handle; there exactly when a path holds `*`. */
        data object Position : Rule
        /** A literal absolute path to an object node of the surface's own scope that this event's plugin writes. */
        data object DeviceTarget : Rule

        /** Whether a failure of this rule is the context's own shape (`EVENT_CONTEXT`). */
        val literal: Boolean get() = this !is HttpsUrl && this !is UserPath && this !is BoundPath && this !is DeviceTarget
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
        /** Of each group exactly one key, at most one, or all or none (base-reach). */
        val exactlyOne: List<List<String>> = emptyList(),
        val atMostOne: List<List<String>> = emptyList(),
        val together: List<List<String>> = emptyList(),
        /** What it wrote is not kept with the screen: a restored one starts without it. */
        val transient: Boolean = false,
        /**
         * native-reach: whether an app's own action may be given a personal or sensitive value, which a
         * person approved in its contract. The base's events are held to [NEVER] alone.
         */
        val private: Boolean = false,
    ) {
        /** The classes of a value this event is never given. */
        internal val never: Set<DataClass> get() = if (isOwn(name) && !private) NEVER + setOf(DataClass.PERSONAL, DataClass.SENSITIVE) else NEVER


        /** Every plugin this event may need, whatever its context. */
        val plugins: Set<PluginName>
            get() = when (needs) {
                is Needs.One -> setOf(needs.plugin)
                is Needs.By -> needs.plugins.values.toSet()
            }
    }

    private const val ID_PATTERN = "^[a-z0-9-]{1,40}$"
    private const val UUID_PATTERN = "^[0-9A-Fa-f]{4}$|^[0-9A-Fa-f-]{36}$"
    private const val PHONE_PATTERN = "^\\+?[0-9][0-9 ().-]{1,30}$"
    const val MAX_URL = 2048

    private const val STATUS = "status"
    private val STATUS_ONLY = mapOf(STATUS to "string")

    /** The base profile's own rows. */
    val base: Map<String, Event> = listOf(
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
        Event(
            CALL,
            Needs.One(PluginName.HANDOFF),
            exactlyOne = listOf(listOf("number", "numberPath")),
            context = mapOf("number" to Rule.Pattern(PHONE_PATTERN), "numberPath" to Rule.BoundPath(), POSITION to Rule.Position, "into" to Rule.DeviceTarget),
            writes = STATUS_ONLY,
        ),
        Event(
            COMPOSE,
            Needs.One(PluginName.HANDOFF),
            required = listOf("channel"),
            exactlyOne = listOf(listOf("to", "toPath")),
            atMostOne = listOf(listOf("subject", "subjectPath"), listOf("body", "bodyPath")),
            context = mapOf(
                "channel" to Rule.OneOf(listOf("email", "message")), "to" to Rule.Text(254), "toPath" to Rule.BoundPath(), POSITION to Rule.Position,
                "subject" to Rule.Text(200), "subjectPath" to Rule.UserPath, "body" to Rule.Text(2000), "bodyPath" to Rule.UserPath, "into" to Rule.DeviceTarget,
            ),
            writes = STATUS_ONLY,
        ),
        Event(
            DIRECTIONS,
            Needs.One(PluginName.HANDOFF),
            exactlyOne = listOf(listOf("address", "addressPath", "latitudePath")),
            together = listOf(listOf("latitudePath", "longitudePath")),
            context = mapOf(
                "address" to Rule.Text(300), "addressPath" to Rule.BoundPath(), "latitudePath" to Rule.BoundPath(number = true),
                "longitudePath" to Rule.BoundPath(number = true), POSITION to Rule.Position, "into" to Rule.DeviceTarget,
            ),
            writes = STATUS_ONLY,
        ),
        Event(
            SCAN,
            Needs.One(PluginName.SCANNER),
            required = listOf("into"),
            context = mapOf("into" to Rule.DeviceTarget),
            writes = mapOf("status" to "string", "value" to "string", "format" to "string"),
        ),
        Event(
            HAPTIC,
            Needs.One(PluginName.HAPTICS),
            required = listOf("kind"),
            context = mapOf("kind" to Rule.OneOf(listOf("success", "warning", "error", "selection"))),
        ),
        Event(
            AUTHENTICATE,
            Needs.One(PluginName.BIOMETRICS),
            required = listOf("reason", "into"),
            context = mapOf("reason" to Rule.Text(80), "into" to Rule.DeviceTarget),
            writes = STATUS_ONLY,
            transient = true,
        ),
        Event(REVIEW, Needs.One(PluginName.REVIEW), context = emptyMap()),
        // app-files: a document the person picks, and a file of a record's shown in the phone's own viewer.
        Event(
            FILE,
            Needs.One(PluginName.FILES),
            required = listOf("kinds", "into"),
            context = mapOf("kinds" to Rule.Some(listOf("image", "pdf", "office", "text")), "into" to Rule.DeviceTarget),
            writes = mapOf("status" to "string", "file" to "string", "name" to "string"),
            deviceOnly = setOf("file"),
        ),
        Event(
            OPEN,
            Needs.One(PluginName.FILES),
            required = listOf("filePath"),
            context = mapOf("filePath" to Rule.BoundPath(), POSITION to Rule.Position, "into" to Rule.DeviceTarget),
            writes = STATUS_ONLY,
        ),
    ).associateBy { it.name }

    /** Every event this build runs: the base's and the installed catalog's own actions ([BaseProfile.install]). */
    val table: Map<String, Event> get() = BaseProfile.deviceEvents

    val names: Set<String> get() = table.keys

    /** The event kinds the Studio's editor reads (`eventContexts`): `literal`, `userPath`, `boundPath`, `handle` or `deviceTarget` per key. */
    fun kinds(name: String): Map<String, String> = table[name]?.context?.mapValues { (_, rule) ->
        when (rule) {
            Rule.UserPath -> "userPath"
            is Rule.BoundPath -> "boundPath"
            Rule.Position -> "handle"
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
     * advertised (a photo is when either the camera or the photo library is installed). An own action is
     * never here: a release's screens name it by its contract's digest instead (native-reach).
     */
    fun runnable(installed: Set<PluginName>): Set<String> = base.values.filter { event -> event.plugins.any { it in installed } }.mapTo(linkedSetOf()) { it.name }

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
        if (event.exactlyOne.any { group -> group.count { it in given } != 1 }) return Finding.EVENT_CONTEXT
        if (event.atMostOne.any { group -> group.count { it in given } > 1 }) return Finding.EVENT_CONTEXT
        if (event.together.any { group -> group.count { it in given } !in setOf(0, group.size) }) return Finding.EVENT_CONTEXT
        if ((POSITION in given) != (rowPaths(event, given).isNotEmpty())) return Finding.EVENT_CONTEXT
        for ((key, value) in given) {
            val rule = event.context.getValue(key)
            if (rule.literal && !literalHolds(rule, value)) return Finding.EVENT_CONTEXT
        }
        for ((key, value) in given) {
            val ok = when (val rule = event.context.getValue(key)) {
                Rule.HttpsUrl -> isHttpsUrl(value)
                Rule.UserPath -> userPathHolds(value, surface, event.never)
                is Rule.BoundPath -> boundPathHolds(value, rule.number, surface, event.never)
                else -> true
            }
            if (!ok) return Finding.DEVICE_CONTEXT
        }
        if (rowPaths(event, given).distinctBy { it.substringBefore(ROW) }.size > 1) return Finding.DEVICE_CONTEXT
        for ((key, value) in given) {
            if (event.context.getValue(key) != Rule.DeviceTarget) continue
            val plugin = pluginFor(name, context) ?: return Finding.DEVICE_TARGET
            if (!targetHolds(event, plugin, value, surface)) return Finding.DEVICE_TARGET
        }
        return null
    }

    /**
     * Whether an own action may answer [result] to the event [name] (native-reach): only children its
     * contract writes, each of its type and never the status, and on `ok` every one.
     */
    fun mayAnswer(name: String, result: PluginResult): Boolean {
        val writes = table[name]?.writes.orEmpty() - STATUS
        if (result.status == PluginStatus.OK && result.values.keys != writes.keys) return false
        return result.values.all { (child, value) ->
            when (writes[child]) {
                "string" -> value.isString
                "integer" -> !value.isString && value.longOrNull != null
                "number" -> !value.isString && value.booleanOrNull == null && value.doubleOrNull?.isFinite() == true
                else -> false
            }
        }
    }

    /** The paths of [given] into the tapped row (`/list/` + `*` + `/field`). */
    private fun rowPaths(event: Event, given: Map<String, JsonElement>): List<String> = given.mapNotNull { (key, value) ->
        (value as? JsonPrimitive)?.takeIf { event.context[key] is Rule.BoundPath && it.isString }?.content?.takeIf { ROW in it }
    }

    /**
     * The list whose tapped row [context] reads, or null when it reads none: the component raising
     * [name] stands inside that list's template (`DEVICE_CONTEXT` otherwise).
     */
    fun rowList(name: String, context: JsonObject?): String? =
        table[name]?.let { rowPaths(it, context.orEmpty()).firstOrNull()?.substringBefore(ROW) }

    private fun literalHolds(rule: Rule, value: JsonElement): Boolean {
        val text = (value as? JsonPrimitive)?.takeIf { it.isString }?.content
        return when (rule) {
            is Rule.OneOf -> text != null && text in rule.values
            is Rule.Some -> (value as? JsonArray)?.let { list ->
                val given = list.map { item -> (item as? JsonPrimitive)?.takeIf { it.isString }?.content }
                given.isNotEmpty() && given.all { it in rule.values } && given.toSet().size == given.size
            } == true
            is Rule.Integer -> (value as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull?.let { it in rule.min..rule.max } == true
            is Rule.Text -> text != null && codePointCount(text) in 1..rule.max
            is Rule.Pattern -> text != null && patterns.getValue(rule.regex).matches(text)
            is Rule.Uuids -> (value as? JsonArray)?.let { list ->
                list.size in 1..rule.max && list.all { item -> (item as? JsonPrimitive)?.takeIf { it.isString }?.content?.let(UUID::matches) == true }
            } == true
            // As written, or as the renderer resolved it in the tapped row.
            is Rule.Position -> A2ui.path(value) == POSITION || (value as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull?.let { it >= 0 } == true
            else -> true
        }
    }

    private val UUID = Regex(UUID_PATTERN)
    private val patterns: Map<String, Regex> = listOf(ID_PATTERN, PHONE_PATTERN).associateWith(::Regex)
    private val HTTPS = Regex("^https://[^\\s/?#@]+(/[^\\s]*)?$")

    private fun isHttpsUrl(value: JsonElement): Boolean {
        val text = (value as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return false
        return text.length <= MAX_URL && HTTPS.matches(text)
    }

    private fun literalPath(value: JsonElement): String? =
        (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf(BaseProfile.absolutePathPattern::matches)

    private val NEVER = setOf(DataClass.SECRET, DataClass.DEVICE_ONLY)

    private fun userPathHolds(value: JsonElement, surface: JsonObject?, never: Set<DataClass>): Boolean {
        val path = literalPath(value) ?: return false
        val node = StatePaths.nodeAt(surface, path) ?: return false
        return (node["type"] as? JsonPrimitive)?.content == "string" && StatePaths.writerOf(node) == Writer.USER && StatePaths.classOf(node) !in never
    }

    private const val ROW = "/*/"
    private val BOUND_PATH = Regex("^(/[A-Za-z0-9_-]+)+(/\\*(/[A-Za-z0-9_-]+)+)?$")

    private fun boundPathHolds(value: JsonElement, number: Boolean, surface: JsonObject?, never: Set<DataClass>): Boolean {
        val path = (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf(BOUND_PATH::matches) ?: return false
        if (ROW in path) {
            // A row is found by the position the SDK wrote in it, so its list declares one.
            val row = StatePaths.nodeAt(surface, path.substringBefore(ROW) + "/*") ?: return false
            if ((StatePaths.nodeAt(row, "/$POSITION")?.get("type") as? JsonPrimitive)?.content != "integer") return false
        }
        val node = StatePaths.nodeAt(surface, path) ?: return false
        val type = (node["type"] as? JsonPrimitive)?.content
        return (if (number) type == "number" || type == "integer" else type == "string") && StatePaths.classOf(node) !in never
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

    private val PHOTO_PLUGINS = setOf(PluginName.CAMERA, PluginName.PHOTOS)

    /** Whether [path] of [schema] is the `file` child of a camera's or a photo library's target: the one device-only path an `Image.url` binds. */
    fun isPhotoFile(schema: JsonObject?, path: String): Boolean = fileOf(schema, path) in PHOTO_PLUGINS

    /** Whether [path] of [schema] holds a picked file's handle, a photo's or a document's (app-files): the one device-only path a plugin writes that an action's file argument names. */
    fun isPickedFile(schema: JsonObject?, path: String): Boolean = fileOf(schema, path) in PHOTO_PLUGINS + PluginName.FILES

    private fun fileOf(schema: JsonObject?, path: String): PluginName? =
        if (path.substringAfterLast('/') == "file" && (StatePaths.nodeAt(schema, path)?.get("type") as? JsonPrimitive)?.content == "string") writerPlugin(schema, path) else null

    /** The leaves of [schema] a [Event.transient] event writes: never kept across process death. */
    fun transientLeaves(schema: JsonObject): Set<String> {
        val plugins = table.values.filter { it.transient }.flatMapTo(mutableSetOf()) { it.plugins }
        return targetLeaves(schema).filterTo(mutableSetOf()) { writerPlugin(schema, it) in plugins }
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
