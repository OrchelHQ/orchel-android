package com.orchel.core.pack

import kotlinx.serialization.Serializable

/**
 * One entry of a pack's `avatar` palette (reach-fit): the circle's [fill] and the initials' [content]
 * colour, each a `sys.color` role. The resolver held every two fills at least 6 apart (OKLab × 100)
 * and [content] at 4.5:1 on [fill], in light and dark.
 */
@Serializable
data class PackAvatar(val fill: String, val content: String)

/** An avatar palette entry's colours in one appearance, `#RRGGBBAA`. */
data class ResolvedAvatar(val fill: String, val content: String)

/**
 * An `Avatar`'s `tone` (catalog-reach, reach-fit): `neutral` as before, one of the [EXPLICIT] surface
 * tones, or [AUTO], which draws an entry of the pack's own `avatar` palette picked from the initials,
 * so the same person is the same colour on every screen and every device. Shared by both SDKs through
 * the core; the cases are the contracts' `conformance/avatar-tone/cases.json`.
 */
object AvatarTones {
    const val NEUTRAL = "neutral"
    const val AUTO = "auto"

    /** The surface tones a screen may name for an Avatar, in the catalog's order; each draws that tone. */
    val EXPLICIT: List<String> = listOf("brandContainer", "info", "success", "feature", "warning", "highlighted", "stable", "verified")

    /** The palette lengths a pack may name (`resolved-pack.schema.json`'s `avatar`). */
    const val MIN_LENGTH = 6
    const val MAX_LENGTH = 12

    /**
     * The palette index `auto` draws for [initials] in a palette of [length] entries: uppercased by
     * Unicode's full, locale-independent mapping with no normalisation, the sum of its UTF-16 code
     * units (a character outside the Basic Multilingual Plane counts as its two surrogates), modulo
     * [length]. No initials (null or empty) give 0, as does a [length] under 1.
     */
    fun index(initials: String?, length: Int): Int {
        if (length < 1 || initials.isNullOrEmpty()) return 0
        return initials.uppercase().sumOf { it.code } % length
    }

    /** The palette entry an Avatar with `tone: auto` and [initials] draws in [pack]; null when the pack names no palette. */
    fun entry(pack: ResolvedPack, initials: String?): PackAvatar? =
        pack.avatar.takeIf { it.isNotEmpty() }?.let { it[index(initials, it.size)] }

    /** [entry]'s roles resolved against [pack] in light or dark; null when a role names no colour. */
    fun colors(pack: ResolvedPack, entry: PackAvatar, dark: Boolean): ResolvedAvatar? = ResolvedAvatar(
        pack.sys.color(entry.fill, dark) ?: return null,
        pack.sys.color(entry.content, dark) ?: return null,
    )

    /**
     * The surface tone an avatar of [tone] draws in: one of [EXPLICIT], else null (`neutral`, absent,
     * [AUTO], which reads the palette through [entry], or a name outside the catalog).
     */
    fun surfaceTone(tone: String?): String? = tone?.takeIf { it in EXPLICIT }

    /** The first fault of [pack]'s palette: none, a length outside 6 to 12, or a role naming no colour; null when whole. */
    internal fun problem(pack: ResolvedPack): PackRefusal? {
        if (pack.avatar.isEmpty()) return PackRefusal(PackFinding.PACK_NOT_WHOLE, "no avatar palette")
        if (pack.avatar.size !in MIN_LENGTH..MAX_LENGTH) {
            return PackRefusal(PackFinding.PACK_NOT_WHOLE, "the avatar palette has ${pack.avatar.size} entries, not $MIN_LENGTH to $MAX_LENGTH")
        }
        pack.avatar.forEachIndexed { i, entry ->
            for ((field, ref) in listOf("fill" to entry.fill, "content" to entry.content)) {
                if (pack.sys.color(ref, dark = false) == null || pack.sys.color(ref, dark = true) == null) {
                    return PackRefusal(PackFinding.PACK_TOKEN_UNKNOWN, "avatar[$i].$field")
                }
            }
        }
        return null
    }
}
