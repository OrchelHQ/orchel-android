package com.orchel.core.pack

import com.orchel.core.profile.BaseProfile
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Values by name in a `style` or a `look` (style-vocabulary, base@14): a colour names one of the pack's
 * system colours, the path of one leaf under `sys.color` (`sys.color.surface.raised`), which has a light
 * and a dark value; a text style's `type` names a type style, `sys.type.<step>.<regular | emphasized |
 * bold>`; a `shadow` names an elevation level, `sys.elevation.<level>`, or (census-batch-1) one of the
 * app's own shadows, `sys.shadow.<name>`, which has a light and a dark value like a colour. A name is looked up in the
 * resolved pack the bundle carries for this platform, never in a default: the bundle check refuses a
 * name the pack lacks ([unknown], the bundle refusal's `STYLE_NAME`), and both renderers resolve one
 * here, so they read the same table the same way.
 */
object StyleNames {
    const val COLOR = "sys.color."
    const val TYPE = "sys.type."
    const val ELEVATION = "sys.elevation."
    const val SHADOW = "sys.shadow."

    /** Whether [value] is written as a name (rather than a literal `#RRGGBB` or a number). */
    fun isName(value: String): Boolean = value.startsWith(COLOR) || value.startsWith(TYPE) || value.startsWith(ELEVATION) || value.startsWith(SHADOW)

    /** Whether [pack] holds the name [name]: a colour both appearances hold, a type step's weight it defines, or an elevation level. */
    fun holds(pack: ResolvedPack, name: String): Boolean = when {
        name.startsWith(COLOR) -> name.removePrefix(COLOR).let { it in pack.sys.color.lightRoles && it in pack.sys.color.darkRoles }
        name.startsWith(TYPE) -> type(pack, name) != null
        name.startsWith(ELEVATION) -> elevation(pack, name) != null
        name.startsWith(SHADOW) -> shadow(pack, name, dark = false) != null
        else -> false
    }

    /**
     * The app's own shadow [name] names in [pack] (`sys.shadow.card`, census-batch-1): its layers in the
     * dark appearance when [dark] (its light value where the design gave no dark one); null when the pack
     * names no such shadow.
     */
    fun shadow(pack: ResolvedPack, name: String, dark: Boolean): List<PackShadowLayer>? =
        if (name.startsWith(SHADOW)) pack.sys.shadow?.layers(name.removePrefix(SHADOW), dark) else null

    /** The colour [name] names in [pack], `#RRGGBBAA` as the pack writes it, in the dark appearance when [dark]; null when it lacks it. */
    fun colour(pack: ResolvedPack, name: String, dark: Boolean): String? {
        if (!name.startsWith(COLOR)) return null
        val key = name.removePrefix(COLOR)
        if (key !in pack.sys.color.lightRoles || key !in pack.sys.color.darkRoles) return null
        return pack.sys.color.roles(dark)[key]
    }

    /** The type style [name] names in [pack] (`sys.type.base.emphasized`); null when it lacks it (`bold` only where the step defines it). */
    fun type(pack: ResolvedPack, name: String): PackTextStyle? {
        if (!name.startsWith(TYPE)) return null
        val parts = name.removePrefix(TYPE).split('.')
        if (parts.size != 2) return null
        val step = pack.sys.type[parts[0]] ?: return null
        return when (parts[1]) {
            "regular" -> step.regular
            "emphasized" -> step.emphasized
            "bold" -> step.bold
            else -> null
        }
    }

    /** The elevation [name] names in [pack] (`sys.elevation.level2`): its level or its shadow layers; null when it lacks it. */
    fun elevation(pack: ResolvedPack, name: String): PackElevation? =
        if (name.startsWith(ELEVATION)) pack.sys.elevations[name.removePrefix(ELEVATION)] else null

    /**
     * The pointer segments, from a template's root (`components`, its index, the property, then the
     * keys inside), to the first name in [components]' styles and looks that [pack] lacks; null when it
     * holds every one. A style property is one whose rule is [BaseProfile.PropertyRule.Style]; only the
     * values inside one are names. A font family is not judged here: a bundle carries no font list, the
     * build's fonts being the app's.
     */
    fun unknown(components: List<JsonObject>, pack: ResolvedPack): List<String>? {
        components.forEachIndexed { index, component ->
            val type = (component["component"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return@forEachIndexed
            val rules = BaseProfile.components[type]?.properties ?: return@forEachIndexed
            for ((key, value) in component) {
                if (rules[key] !is BaseProfile.PropertyRule.Style) continue
                walk(value, listOf("components", index.toString(), key), pack)?.let { return it }
            }
        }
        return null
    }

    private fun walk(value: JsonElement, at: List<String>, pack: ResolvedPack): List<String>? = when (value) {
        is JsonObject -> value.entries.firstNotNullOfOrNull { (k, v) -> walk(v, at + k, pack) }
        is JsonArray -> value.withIndex().firstNotNullOfOrNull { (i, v) -> walk(v, at + i.toString(), pack) }
        is JsonPrimitive -> if (value.isString && isName(value.content) && !holds(pack, value.content)) at else null
    }
}
