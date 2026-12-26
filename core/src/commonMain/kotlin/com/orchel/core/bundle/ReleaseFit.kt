package com.orchel.core.bundle

import com.orchel.core.expr.Expressions
import com.orchel.core.plugin.DeviceEvents
import com.orchel.core.profile.BaseProfile
import com.orchel.core.profile.CatalogRefs
import com.orchel.core.protocol.BundleRequires
import com.orchel.core.protocol.ClientAdvertisement
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Whether a release fits this build, and which of its screens the build can draw (native-components,
 * D5): the device's half of one rule whose server half is `orchel_contracts.rollout` (`missing`,
 * `undrawable`) and `screen_components` (`hard_components`). `ReleaseFitConformanceTest` runs both
 * over the platform's shared cases (`conformance/release-fit/cases.json`), so they cannot drift.
 *
 * A release fits by its release-level requirements alone ([missing]); the catalog id is never a fit
 * rule. Each screen of a fitting release is drawable when every component it needs ([hardComponents])
 * is advertised at the digest the release's `requires.components` names ([lackingComponents]); one
 * that is not is shown as "Update the app to use this", never dropped and never a crash. The app's own
 * actions and functions (native-reach) are needed, named and held the same way, in the same map.
 */
object ReleaseFit {
    /** The A2UI component-metadata key a fallback is annotated under, and the annotation's name. */
    const val METADATA = "@metadata"
    const val FALLBACK = "orchel_fallback"

    /** What a device reports for a screen it cannot draw, with the release, the screen and the names lacking. */
    const val SCREEN_UPDATE_REQUIRED = "SCREEN_UPDATE_REQUIRED"

    /** The availability state's reason for such a screen (FR-K-31): "Update the app to use this". */
    const val UPDATE_REQUIRED = "update-required"

    /**
     * What a build that [advertised] its support lacks to activate a release that [requires] it and
     * carries packs for [packPlatforms], each by its identifier, in `rollout.missing`'s order:
     * envelope, protocol, the theme (a release with no pack) or `packs.<platform>` (packs, none for
     * this platform), actions, effects, features, then `plugins.<name>`. Components are not here.
     */
    fun missing(requires: Requirements, packPlatforms: List<String>, advertised: ClientAdvertisement): List<String> = buildList {
        if (requires.envelope !in advertised.envelopes) add(requires.envelope)
        if (requires.protocol !in advertised.protocols) add(requires.protocol)
        val platform = advertised.sdk.platform
        if (packPlatforms.isEmpty() && requires.theme !in advertised.themes) add(requires.theme.toString())
        else if (packPlatforms.isNotEmpty() && platform !in packPlatforms) add("packs.$platform")
        addAll((requires.actions.toSet() - advertised.actions.toSet()).sorted())
        addAll((requires.effects.toSet() - advertised.effects.toSet()).sorted())
        addAll((requires.features.toSet() - advertised.features.orEmpty().toSet()).sorted())
        addAll((requires.plugins.toSet() - advertised.plugins.orEmpty().toSet()).sorted().map { "plugins.$it" })
    }

    /** Whether the release-level requirements fit: [missing] is empty. */
    fun fits(requires: Requirements, packPlatforms: List<String>, advertised: ClientAdvertisement): Boolean =
        missing(requires, packPlatforms, advertised).isEmpty()

    /**
     * Of the components a screen [needed], those a build that [advertised] its components (name to
     * digest) cannot draw, sorted: not advertised, or advertised at another digest than [required]
     * (the release's `requires.components`) names.
     */
    fun lackingComponents(needed: Collection<String>, required: Map<String, String>, advertised: Map<String, String>): List<String> =
        needed.filter { advertised[it] == null || advertised[it] != required[it] }.distinct().sorted()

    /**
     * The screens of a release a build cannot draw, each with what it lacks, by screen id; empty when
     * it draws them all. [screens] is each screen's needed components ([hardComponents]).
     */
    fun undrawable(required: Map<String, String>, screens: Map<String, Collection<String>>, advertised: Map<String, String>): Map<String, List<String>> =
        screens.keys.sorted().mapNotNull { screen ->
            lackingComponents(screens.getValue(screen), required, advertised).takeIf { it.isNotEmpty() }?.let { screen to it }
        }.toMap()

    /**
     * Whether a build that [advertised] its components can draw [component] as the release [required]
     * it: the one-name case of [lackingComponents], so the two never disagree. A component the release
     * does not name is not drawable, as `rollout.lacking_components` holds: a release names every
     * component its templates use (`bundle.py`), so one it leaves out has no digest to be held at.
     */
    fun drawable(component: String, required: Map<String, String>, advertised: Map<String, String>): Boolean =
        lackingComponents(listOf(component), required, advertised).isEmpty()

    /** The id a node's `@metadata.extensions.orchel_fallback` names, if it carries one. */
    fun fallbackOf(node: JsonObject): String? {
        val extensions = ((node[METADATA] as? JsonObject)?.get("extensions") as? JsonObject) ?: return null
        return (extensions[FALLBACK] as? JsonPrimitive)?.takeIf { it.isString }?.content
    }

    /**
     * What [node] needs of the build: its component, and, anywhere inside it, each of the app's own
     * actions it raises (`app.<name>`) and own functions it calls (native-reach). All three are held by
     * digest under one map, and their names cannot meet.
     */
    private fun needsOf(node: JsonObject): Set<String> = buildSet {
        (node["component"] as? JsonPrimitive)?.content?.let(::add)
        ownEvents(node)
        addAll(Expressions.ownCalls(node))
    }

    private fun MutableSet<String>.ownEvents(value: JsonElement) {
        when (value) {
            is JsonArray -> value.forEach { ownEvents(it) }
            is JsonObject -> {
                val name = ((value["event"] as? JsonObject)?.get("name") as? JsonPrimitive)?.takeIf { it.isString }?.content
                if (name != null && DeviceEvents.isOwn(name)) add(name)
                value.values.forEach { ownEvents(it) }
            }
            else -> Unit
        }
    }

    /** What a screen needs to be drawn, components with the own actions and functions, sorted and once: every node's but a node's that carries a fallback. */
    fun hardComponents(components: List<JsonObject>): List<String> =
        components.filter { fallbackOf(it) == null }.flatMapTo(mutableSetOf(), ::needsOf).sorted()

    /** Everything a screen names, hard or soft, sorted and once. */
    fun allComponents(components: List<JsonObject>): List<String> = components.flatMapTo(mutableSetOf(), ::needsOf).sorted()

    /**
     * [components] as this build draws them (native-components, D5): each node carrying a fallback
     * keeps its own component where [drawable] says the build holds it, and the own actions and
     * functions it names (native-reach), as required, its annotation
     * removed (the v0.9 wire the device draws through has no `@metadata`); otherwise its place takes
     * the fallback node's body under its own id, and the fallback node itself goes. The nodes reached
     * only through what was replaced or set aside (a drawn node's fallback subtree, a replaced node's
     * own children) go too; any other orphan stays, for the validator to refuse. Unchanged, the same
     * list, when no node carries a fallback; a fallback naming no node leaves its node as it is.
     */
    fun resolve(components: List<JsonObject>, drawable: (String) -> Boolean): List<JsonObject> {
        if (components.none { fallbackOf(it) != null }) return components
        val byId = components.associateBy { it.id() }
        val replaced = HashMap<String, JsonObject>()
        val dropped = HashSet<String>()
        for (node in components) {
            val fallback = fallbackOf(node) ?: continue
            val id = node.id() ?: continue
            if ("component" in node && needsOf(node).all(drawable)) {
                replaced[id] = JsonObject(node - METADATA)
            } else {
                val body = byId[fallback]?.takeIf { fallback != id } ?: continue
                replaced[id] = JsonObject(body - METADATA + ("id" to JsonPrimitive(id)))
                dropped += fallback
            }
        }
        val resolved = components.mapNotNull { node ->
            val id = node.id()
            if (id != null && id in dropped) null else id?.let(replaced::get) ?: node
        }
        // What hung from root before (through fallbacks too) and no longer does was replaced or set aside.
        val before = reach(byId, followFallbacks = true)
        val after = reach(resolved.associateBy { it.id() }, followFallbacks = false)
        return resolved.filter { val id = it.id(); id !in before || id in after }
    }

    /**
     * [messages] (a definition's A2UI messages) with every `updateComponents` list [resolve]d: what a
     * device validates and draws of a definition the server composed (native-components, D5). The same
     * list when nothing in it carries a fallback.
     */
    fun resolveMessages(messages: List<JsonObject>, drawable: (String) -> Boolean): List<JsonObject> {
        var changed = false
        val out = messages.map { message ->
            val body = message["updateComponents"] as? JsonObject ?: return@map message
            val list = (body["components"] as? JsonArray)?.map { it as? JsonObject ?: return@map message } ?: return@map message
            val resolved = resolve(list, drawable)
            if (resolved === list) message else {
                changed = true
                JsonObject(message + ("updateComponents" to JsonObject(body + ("components" to JsonArray(resolved)))))
            }
        }
        return if (changed) out else messages
    }

    /** Every id reached from root, by the component's references; an unknown component's by any value naming a node. */
    private fun reach(byId: Map<String?, JsonObject>, followFallbacks: Boolean): Set<String> {
        val seen = HashSet<String>()
        val stack = ArrayDeque(listOf(BaseProfile.ROOT_COMPONENT_ID))
        while (stack.isNotEmpty()) {
            val id = stack.removeLast()
            val node = byId[id] ?: continue
            if (!seen.add(id)) continue
            val known = BaseProfile.components.containsKey((node["component"] as? JsonPrimitive)?.content)
            val refs = if (known) CatalogRefs.children(node) else node.entries.filter { it.key != "id" && it.key != "component" && it.key != METADATA }.flatMap { named(it.value) }
            refs.filter { it in byId }.forEach(stack::addLast)
            if (followFallbacks) fallbackOf(node)?.let(stack::addLast)
        }
        return seen
    }

    private fun named(value: JsonElement): List<String> = when (value) {
        is JsonPrimitive -> listOfNotNull(value.takeIf { it.isString }?.content)
        is JsonArray -> value.flatMap(::named)
        is JsonObject -> listOfNotNull((value["componentId"] as? JsonPrimitive)?.takeIf { it.isString }?.content)
    }

    private fun JsonObject.id(): String? = (this["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content

    /** A release's level requirements as the fit reads them: a [BundleRequires] or a shared case's `requires`. */
    data class Requirements(
        val envelope: String,
        val protocol: String,
        val theme: String?,
        val actions: List<String>,
        val effects: List<String>,
        val features: List<String>,
        val plugins: List<String>,
    ) {
        companion object {
            fun of(requires: BundleRequires) = Requirements(
                requires.envelope, requires.protocol, requires.theme, requires.actions, requires.effects,
                requires.features.orEmpty(), requires.plugins.orEmpty(),
            )
        }
    }
}
