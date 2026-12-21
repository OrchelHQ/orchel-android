package com.orchel.core.pack

import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/** A recipe's parts: part name to its properties, each naming a system token or `none`. */
typealias PackParts = Map<String, Map<String, String>>

/**
 * A style pack as a device receives it (`resolved-pack.schema.json`, style-packs): every alias
 * followed, the tiers flattened into the system tier's shape, every recipe value a token's name. It
 * holds no code. Decoded strictly, so a field the schema lacks refuses it; [PackValidator] checks
 * the rest. Plain data with no Compose or Android type: `catalog-base` turns the names into colours,
 * sizes and text styles.
 */
@Serializable
data class ResolvedPack(
    val pack: String,
    val id: String,
    val name: String,
    /** The compiled drawer set the pack runs on; a binary without it refuses the bundle. */
    val drawers: String,
    val elevationModel: String,
    val sys: SystemTokens,
    /**
     * Component tokens that hold a dimension of their own (design-foundations), by name without
     * `comp.`: a size only one component needs, named for its purpose (`tooltip.maxWidth`). A recipe
     * names one as `comp.<name>`.
     */
    val comp: Map<String, Double> = emptyMap(),
    val recipes: Map<String, PackRecipe>,
    val skinOrDraw: Map<String, String>,
    val slotRules: Map<String, PackSlotRule>? = null,
    /** Per component, the `part.property` paths this pack's drawers cannot change. */
    val fixed: Map<String, List<String>>? = null,
    /**
     * The icon set the pack was resolved with (core-components): [ICONS_LUCIDE] or
     * [ICONS_MATERIAL_SYMBOLS], still in the resolved format. Nothing draws from it: since
     * sdk-icons-from-data every icon is the release's own `icons` part, in the project's set, and no
     * icon set is compiled in.
     */
    val icons: String = ICONS_MATERIAL_SYMBOLS,
    /**
     * The surface tones (catalog-range), each a fill and its content colours by `sys.color` role, read
     * through [SurfaceTones]. Required of a pack resolved for `base@10`; a pack from before has none,
     * and the validator refuses it as not whole.
     */
    val tones: Map<String, PackTone> = emptyMap(),
    /**
     * catalog-reach: the angle a tone's gradient (`fill` to `fillEnd`) is drawn at, in degrees: 0 is
     * left to right, turning clockwise (90 top to bottom). Always written from `base@11`; 90 when a
     * pack from before names none.
     */
    val gradientAngle: Int = 90,
    /**
     * reach-fit: the palette an Avatar with `tone: auto` draws from, 6 to 12 entries in the order
     * [AvatarTones.index] reads them. Required; a pack without one is refused as not whole.
     */
    val avatar: List<PackAvatar> = emptyList(),
) {
    companion object {
        const val ICONS_LUCIDE = "lucide"
        const val ICONS_MATERIAL_SYMBOLS = "material-symbols"

        /** The icon sets a resolved pack may name. */
        val ICON_SETS: Set<String> = setOf(ICONS_LUCIDE, ICONS_MATERIAL_SYMBOLS)

        /**
         * The resolved format this binary reads (design-foundations, 15 November 2026): grouped colour
         * roles, type steps of two weights, layered elevation and motion presets. A pack of another
         * format is refused as unreadable, and the device keeps its last good bundle.
         */
        const val FORMAT = "orchel.pack/2"
    }
}

/**
 * The system tier (design-foundations; `docs/orchel-design-system.md` section 4). Colours differ by
 * appearance; nothing else does. `space`, `radius`, `shape` and `opacity` are flat scales; `size`
 * and `layout` are trees of named roles (`size.control.large`, `layout.stack.medium`), read through
 * [sizes] and [layouts] as dotted paths, so a token's name after its group is its lookup. `type` is
 * ten steps of a `regular` and an `emphasized` style; `elevation` is a level in dp or a list of
 * shadow layers, by the pack's `elevationModel`; `motion` is presets named for their purpose.
 */
@Serializable
data class SystemTokens(
    val color: PackColors,
    val type: Map<String, PackTypeStep>,
    /** The space scale, named so `100` is 8 dp. */
    val space: Map<String, Double>,
    val radius: Map<String, Double>,
    /** Shape roles: `control`, `chip`, `selection`, `tile`, `inner`, `container`, `menu`, `overlay`, `overlayLarge`. */
    val shape: Map<String, Double>,
    val size: JsonObject,
    val layout: JsonObject,
    val opacity: Map<String, Double>,
    /** Each role a number (`tonal`, `none`) or an array of shadow layers (`shadow`); read through [elevations]. */
    val elevation: Map<String, JsonElement>,
    val motion: Map<String, PackMotionPreset>,
    /**
     * census-batch-1: the app's own shadows by name (`sys.shadow.<name>`), as many as its design system
     * names (`card` and `bar` every system has), each up to four drop or inner layers, with a value of
     * its own in dark where the design gave one. Drawn the same under every elevation model. Absent in
     * a pack resolved before them.
     */
    val shadow: PackShadows? = null,
) {
    /** `size` as dotted paths to values; a leaf that isn't a number is left out, which the validator refuses. */
    val sizes: Map<String, Double> by lazy { flatten(size) }

    /** `layout` as dotted paths to values (`gutter`, `stack.medium`, `row.minHeight`). */
    val layouts: Map<String, Double> by lazy { flatten(layout) }

    /** Each elevation role read: a level or its layers. A role that is neither is left out, which the validator refuses. */
    val elevations: Map<String, PackElevation> by lazy {
        elevation.mapNotNull { (role, value) -> elevationOf(value)?.let { role to it } }.toMap()
    }

    /** Every non-number leaf of `size` and `layout`, as dotted paths, for the validator. */
    internal val malformed: List<String> by lazy { badLeaves(size, "size") + badLeaves(layout, "layout") }

    companion object {
        private val strict = Json { ignoreUnknownKeys = false }

        internal fun flatten(tree: JsonObject, prefix: String = ""): Map<String, Double> = buildMap {
            for ((key, value) in tree) {
                val path = prefix + key
                when (value) {
                    is JsonObject -> putAll(flatten(value, "$path."))
                    is JsonPrimitive -> value.takeUnless { it.isString }?.doubleOrNull?.let { put(path, it) }
                    else -> Unit
                }
            }
        }

        private fun badLeaves(tree: JsonObject, prefix: String): List<String> = tree.flatMap { (key, value) ->
            when (value) {
                is JsonObject -> badLeaves(value, "$prefix.$key")
                is JsonPrimitive -> if (value.isString || value.doubleOrNull == null) listOf("$prefix.$key") else emptyList()
                else -> listOf("$prefix.$key")
            }
        }

        private fun elevationOf(value: JsonElement): PackElevation? = when (value) {
            is JsonPrimitive -> value.takeUnless { it.isString }?.doubleOrNull?.let { PackElevation(it, emptyList()) }
            is JsonArray -> try {
                PackElevation(null, value.map { strict.decodeFromJsonElement(PackShadowLayer.serializer(), it) })
            } catch (_: SerializationException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
            else -> null
        }
    }
}

/**
 * The colour roles of each appearance, `#RRGGBBAA`, nested by group as the schema has them
 * (`surface.page`, `status.error.onFill`); [roles] reads them as dotted paths.
 */
@Serializable
data class PackColors(val light: JsonObject, val dark: JsonObject) {
    /** [light] as dotted paths to values; a leaf that isn't a string is left out, which the validator refuses. */
    val lightRoles: Map<String, String> by lazy { flat(light) }
    val darkRoles: Map<String, String> by lazy { flat(dark) }

    fun roles(dark: Boolean): Map<String, String> = if (dark) darkRoles else lightRoles

    /** Every leaf that isn't a string, as `light.<path>` or `dark.<path>`, for the validator. */
    internal val malformed: List<String> by lazy { badLeaves(light, "light") + badLeaves(dark, "dark") }

    private companion object {
        fun flat(tree: JsonObject, prefix: String = ""): Map<String, String> = buildMap {
            for ((key, value) in tree) {
                when (value) {
                    is JsonObject -> putAll(flat(value, "$prefix$key."))
                    is JsonPrimitive -> if (value.isString) put(prefix + key, value.content)
                    else -> Unit
                }
            }
        }

        fun badLeaves(tree: JsonObject, prefix: String): List<String> = tree.flatMap { (key, value) ->
            when (value) {
                is JsonObject -> badLeaves(value, "$prefix.$key")
                is JsonPrimitive -> if (value.isString) emptyList() else listOf("$prefix.$key")
                else -> listOf("$prefix.$key")
            }
        }
    }
}

/**
 * One step of the type scale: two weights that share size, line height and family, each with its own
 * tracking, and optionally a third, [bold], heavier than [emphasized] (type-step-styles).
 */
@Serializable
data class PackTypeStep(val regular: PackTextStyle, val emphasized: PackTextStyle, val bold: PackTextStyle? = null)

@Serializable
data class PackTextStyle(
    /** By preference; a family the app does not carry falls back to the next, then to the system's. */
    val fontFamily: List<String>,
    val fontSize: Double,
    val lineHeight: Double,
    val fontWeight: Int,
    val letterSpacing: Double,
)

/**
 * One layer of a shadow, in the order drawn: offsets, blur and spread in dp, and its colour with its
 * alpha. census-batch-1: a layer of the app's own shadows (`AppShadowLayer`) may be [inner], drawn
 * inside the shape; an elevation level's layers are drop shadows (the validator refuses an inner one).
 */
@Serializable
data class PackShadowLayer(
    val x: Double,
    val y: Double,
    val blur: Double,
    val spread: Double,
    val color: String,
    val inner: Boolean? = null,
) {
    /** Whether this layer is drawn inside its shape rather than outside it. */
    val isInner: Boolean get() = inner == true
}

/**
 * The app's own shadows (census-batch-1): each name's layers in light, and in dark where the design
 * system gives a dark value of its own; a name [dark] lacks takes its light value.
 */
@Serializable
data class PackShadows(val light: Map<String, List<PackShadowLayer>>, val dark: Map<String, List<PackShadowLayer>> = emptyMap()) {
    /** [name]'s layers in that appearance; null when the pack names no such shadow. */
    fun layers(name: String, dark: Boolean): List<PackShadowLayer>? {
        val base = light[name] ?: return null
        return if (dark) this.dark[name] ?: base else base
    }
}

/** An elevation role: a [level] in dp (the `tonal` and `none` models) or its shadow [layers] (`shadow`). */
data class PackElevation(val level: Double?, val layers: List<PackShadowLayer>)

/** A spring: its [response] (undamped period) in milliseconds and its damping ratio. */
@Serializable
data class PackSpring(val response: Double, val damping: Double)

/** A motion preset: [duration] in milliseconds, a cubic-Bézier [easing] (x1, y1, x2, y2) and, where given, a [spring]. */
@Serializable
data class PackMotionPreset(val duration: Double, val easing: List<Double>, val spring: PackSpring? = null)

@Serializable
data class PackRecipe(
    val base: PackParts,
    val states: Map<String, PackParts>,
    /** The order several active states apply in, later wins; the contract's when absent. */
    val stateOrder: List<String>? = null,
    val variants: Map<String, PackVariant>? = null,
)

@Serializable
data class PackVariant(val parts: PackParts? = null, val states: Map<String, PackParts>? = null)

@Serializable
data class PackSlotRule(val hidden: List<String>? = null, val placement: Map<String, String>? = null)

/**
 * The token a recipe value names, by its group: `sys.color.brand.fill`, `sys.size.control.large`,
 * `sys.type.sm.emphasized`, `sys.motion.toggle`; for a component token (`comp.tooltip.maxWidth`), group `comp` and the
 * name after `comp.` as one path segment.
 */
data class TokenRef(val group: String, val path: List<String>) {
    /** The path after the group as one dotted name: `control.large`. */
    val name: String get() = path.joinToString(".")

    companion object {
        /** The ref [value] names; null for `none` and for anything not shaped like a token's name. */
        fun of(value: String): TokenRef? {
            val segments = value.split('.')
            if (segments.any { it.isEmpty() }) return null
            if (segments.size >= 3 && segments[0] == "comp") return TokenRef("comp", listOf(segments.drop(1).joinToString(".")))
            if (segments.size < 3 || segments[0] != "sys") return null
            return TokenRef(segments[1], segments.drop(2))
        }
    }
}

/** The colour [ref] names in light or dark, `#RRGGBBAA`: `sys.color.surface.raised`; null when it names none. */
fun SystemTokens.color(ref: String, dark: Boolean): String? {
    val token = TokenRef.of(ref)?.takeIf { it.group == "color" } ?: return null
    return color.roles(dark)[token.name]
}

/**
 * The system dimension [ref] names, from the space, radius, shape, size, layout tier, or an elevation
 * role's level; null when it names none (a shadow-model elevation has no level: [elevationOf]). A
 * component token is [ResolvedPack.dimension]'s.
 */
fun SystemTokens.dimension(ref: String): Double? {
    val token = TokenRef.of(ref) ?: return null
    return when (token.group) {
        "space" -> space
        "radius" -> radius
        "shape" -> shape
        "size" -> sizes
        "elevation" -> return elevations[token.name]?.level
        "layout" -> layouts
        else -> return null
    }[token.name]
}

/** The dimension [ref] names: a system token's ([SystemTokens.dimension]) or a component token's own. */
fun ResolvedPack.dimension(ref: String): Double? {
    val token = TokenRef.of(ref) ?: return null
    return if (token.group == "comp") comp[token.name] else sys.dimension(ref)
}

fun SystemTokens.opacityOf(ref: String): Double? =
    TokenRef.of(ref)?.takeIf { it.group == "opacity" && it.path.size == 1 }?.let { opacity[it.path[0]] }

/** The style a type role names: a step and a weight, `sys.type.sm.emphasized`; `bold` only where the step holds it. */
fun SystemTokens.typeOf(ref: String): PackTextStyle? {
    val token = TokenRef.of(ref)?.takeIf { it.group == "type" && it.path.size == 2 } ?: return null
    val step = type[token.path[0]] ?: return null
    return when (token.path[1]) {
        "regular" -> step.regular
        "emphasized" -> step.emphasized
        "bold" -> step.bold
        else -> null
    }
}

/** The elevation role [ref] names (`sys.elevation.level2`): its level or its layers. */
fun SystemTokens.elevationOf(ref: String): PackElevation? =
    TokenRef.of(ref)?.takeIf { it.group == "elevation" && it.path.size == 1 }?.let { elevations[it.path[0]] }

/** The motion preset [ref] names: `sys.motion.toggle`. */
fun SystemTokens.motionOf(ref: String): PackMotionPreset? =
    TokenRef.of(ref)?.takeIf { it.group == "motion" && it.path.size == 1 }?.let { motion[it.path[0]] }
