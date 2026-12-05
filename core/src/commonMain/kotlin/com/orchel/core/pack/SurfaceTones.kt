package com.orchel.core.pack

import kotlinx.serialization.Serializable

/**
 * One surface tone of a resolved pack (catalog-range; seam note 1): the [fill] a `Box`, `Row`,
 * `Column` or `Card` with that `tone` draws, the [content] colour its text and icons take, and the
 * quieter [contentSub] its `sub` and `muted` text take. Each names a `sys.color.*` role; the resolver
 * held both content colours to 4.5:1 on the fill in light and dark.
 */
@Serializable
data class PackTone(val fill: String, val content: String, val contentSub: String)

/**
 * The catalog's `SurfaceTone`s (catalog-range), the pack's `tones` table beside `sys`: a small decoder of
 * its own, since the generated token classes cover `sys` only. Plain data, read the same way by the
 * Android drawers and, through the core, the iOS SDK.
 */
object SurfaceTones {
    /** `default`: no fill, the content colours of the surface around it. A pack never lists it. */
    const val DEFAULT = "default"

    /** Every tone a pack names, in the catalog's order (`$defs.SurfaceTone` without `default`). */
    val NAMES: List<String> = listOf(
        "weak", "brand", "brandContainer", "inverse",
        "neutral", "info", "error", "warning", "away", "success", "feature", "verified", "highlighted", "stable",
    )

    /** Text tones that take [PackTone.contentSub] on a tone's fill; every other text tone takes [PackTone.content]. */
    val QUIET_TEXT_TONES: Set<String> = setOf("sub", "muted")

    /**
     * What a surface of [tone] draws in [pack], as colour roles: null for [DEFAULT], absent or a name
     * the pack lacks, which draws no fill and leaves the content colours as they were.
     */
    fun of(pack: ResolvedPack, tone: String?): PackTone? = tone?.takeIf { it != DEFAULT }?.let(pack.tones::get)

    /** The content colour role a text of [textTone] takes on [tone]: [PackTone.contentSub] for `sub` and `muted`, else [PackTone.content]. */
    fun contentFor(tone: PackTone, textTone: String?): String = if (textTone in QUIET_TEXT_TONES) tone.contentSub else tone.content

    /** [tone]'s three roles resolved against [pack] in light or dark, `#RRGGBBAA`; null when a role names no colour. */
    fun colors(pack: ResolvedPack, tone: PackTone, dark: Boolean): ResolvedTone? {
        fun role(ref: String) = pack.sys.color(ref, dark)
        return ResolvedTone(role(tone.fill) ?: return null, role(tone.content) ?: return null, role(tone.contentSub) ?: return null)
    }

    /** The first fault of [pack]'s table: a missing or extra tone, or a role naming no colour; null when whole. */
    internal fun problem(pack: ResolvedPack): PackRefusal? {
        val missing = NAMES - pack.tones.keys
        val extra = pack.tones.keys - NAMES.toSet()
        if (missing.isNotEmpty() || extra.isNotEmpty()) return PackRefusal(PackFinding.PACK_NOT_WHOLE, "tones: missing $missing, extra $extra")
        for ((name, tone) in pack.tones) {
            for ((field, ref) in listOf("fill" to tone.fill, "content" to tone.content, "contentSub" to tone.contentSub)) {
                if (pack.sys.color(ref, dark = false) == null || pack.sys.color(ref, dark = true) == null) {
                    return PackRefusal(PackFinding.PACK_TOKEN_UNKNOWN, "tones.$name.$field")
                }
            }
        }
        return null
    }
}

/** A tone's colours in one appearance, `#RRGGBBAA`. */
data class ResolvedTone(val fill: String, val content: String, val contentSub: String)
