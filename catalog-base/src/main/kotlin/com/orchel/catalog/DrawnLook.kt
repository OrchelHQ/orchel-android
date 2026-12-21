package com.orchel.catalog

import android.content.Context
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.GenericFontFamily
import androidx.compose.ui.text.font.ResourceFont
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import com.orchel.core.profile.BaseProfile

/**
 * What one part of a component painted, and the token behind each value (native preview, the map's
 * Appendix A, `render-map.schema.json`'s `Look`): reported by the drawer that has just resolved the
 * values from the pack, so a ruler reads what was drawn instead of guessing it from pixels. A part is
 * named by the component contract's anatomy (`container`, `label`, `icon`, `track`, `thumb`, …), never
 * by a variant or a state.
 *
 * [source] names, per reported field (`fill`, `ink`, `border.width`, `border.colour`, `radius`,
 * `shadow`, `font`, `glyph`, `padding`, `gap`), where the value came from: a token reference as the
 * recipe or the pack wrote it (`sys.color.surface.base`, `tones.brand.fill`), or one of the fixed
 * spellings for what is not a token: `inherited` (from the part around it), `control.label` (a text set
 * in the label style of the control around it), `property` (the screen's own value), `platform` or
 * `platform.material.<role>` (drawn by Material from its own defaults), `none`.
 *
 * Built only while [LookReports.enabled] ([reportLooks]); an app never builds one.
 */
class PartLook(
    val part: String,
    val fill: Color? = null,
    val ink: Color? = null,
    val borderWidth: Dp? = null,
    val borderColor: Color? = null,
    /** The corner as the token declares it (9999 for `sys.radius.full`), never as a platform clamps it. */
    val radius: Dp? = null,
    /** Shadow layers (a `shadow` pack) or a level (a `tonal` pack); null when the part casts none. */
    val shadow: OrchelElevationToken? = null,
    /** Material's own elevation, whose layers are not public; null when it is not one. */
    val elevation: Dp? = null,
    val opacity: Float? = null,
    val font: TextStyle? = null,
    /** The icon's name in the pack's icon set. */
    val glyph: String? = null,
    /** Top, end, bottom, start. */
    val padding: List<Dp>? = null,
    val gap: Dp? = null,
    /** True when the part draws a picture. */
    val image: Boolean = false,
    val source: Map<String, String> = emptyMap(),
    /** census-batch-1: four corners as declared (top-left first, clockwise), where a designed part's differ; [radius] otherwise. */
    val corners: List<Dp>? = null,
    /** census-batch-1: a dashed edge's `[dash, gap]`. */
    val borderDash: List<Dp>? = null,
    /** census-batch-1: a designed part's shadow layers, drop and inner, as the design states them (a style's or look's `shadow`). */
    val layers: List<PartShadowLayer>? = null,
    /** census-batch-1: a per-side edge's widths as declared (top, right, bottom, left); [borderWidth] is then the widest. */
    val borderWidths: List<Dp>? = null,
    /** census-batch-3: a gradient fill's stops and points; [fill] is then its first stop's colour. */
    val gradient: PartGradient? = null,
    /** census-batch-3: a Shape's paths as drawn, in order. */
    val paths: List<PartPath>? = null,
)

/** A gradient fill as the render map reports it: linear or [radial], its [stops], [from] and [to] as fractions of the part's box. */
class PartGradient(val radial: Boolean, val stops: List<PartGradientStop>, val from: Pair<Float, Float>, val to: Pair<Float, Float>)

/** One stop of a [PartGradient]: its colour (its opacity in its alpha), its position 0–1 and the colour's [source]. */
class PartGradientStop(val color: Color, val at: Float, val source: String)

/**
 * One path of a Shape as the render map reports it: its fill (a colour or a [gradient], with the
 * colour's source), its fill rule, its stroke (colour, width in the drawing's own units, cap, join,
 * dash) and its opacity.
 */
class PartPath(
    val fill: Color?,
    val fillSource: String?,
    val gradient: PartGradient?,
    val evenOdd: Boolean,
    val stroke: Color?,
    val strokeSource: String?,
    val strokeWidth: Float?,
    val cap: String?,
    val join: String?,
    val dash: List<Float>?,
    val opacity: Float,
)

/** One layer of a designed part's shadow as the render map reports it: drop or [inner], offset, blur and spread in dp, colour. */
class PartShadowLayer(val inner: Boolean, val x: Dp, val y: Dp, val blur: Dp, val spread: Dp, val color: Color)

/**
 * The looks a node reports ([PartLook]): a semantics property of Orchel's own, which adds no layout and
 * nothing a screen reader hears, so a picture is the same with reporting on or off. Looks of one node
 * from two modifiers are kept together.
 */
object DrawnLooks {
    val Key = SemanticsPropertyKey<List<PartLook>>("OrchelLooks", mergePolicy = { parent, child -> (parent ?: emptyList()) + child })

    /**
     * Material 3's own values a Material drawer reports where Material draws from its defaults
     * (`ElevationTokens.Level1`, `ShapeKeyTokens.CornerFull` as declared, never clamped): Material
     * does not make them public.
     */
    val MATERIAL_LEVEL1: Dp = 1.dp
    val MATERIAL_CORNER_FULL: Dp = 9999.dp

    /** The system's sans-serif on Android (API 35), what a generic or a missing family draws. */
    const val SYSTEM_SANS = "Roboto"

    private val generic = mapOf("sans-serif" to SYSTEM_SANS, "serif" to "Noto Serif", "monospace" to "Droid Sans Mono", "cursive" to "Dancing Script")

    /**
     * The family [family] draws in, as a person would write it (`Inter`, `Roboto`): the first of its fonts
     * this binary can draw (a carried family, the project's, a host's), else the system's. Never a
     * resource name.
     */
    fun familyName(family: FontFamily?, context: Context): String = when (family) {
        null, FontFamily.Default -> SYSTEM_SANS
        is GenericFontFamily -> generic[family.name] ?: SYSTEM_SANS
        is FontListFontFamily -> family.fonts.firstNotNullOfOrNull { font ->
            when (font) {
                is ProjectFont -> font.family.takeIf { ProjectFonts.of(context).containsKey(it) }
                is ResourceFont -> carriedName(font) ?: OrchelFonts.familyOf(font.resId)
                else -> null
            }
        } ?: SYSTEM_SANS
        else -> SYSTEM_SANS
    }

    /** The carried family a compiled [font] is, told apart from another named on the same file by its fixed axes (`Inter Display`). */
    private fun carriedName(font: ResourceFont): String? {
        val names = carriedFontResources.filterValues { it == font.resId }.keys
        if (names.size <= 1) return names.firstOrNull()
        val settings = font.variationSettings.settings.associate { it.axisName to it }
        return names.maxByOrNull { name ->
            val axes = BaseProfile.fonts[name]?.axes.orEmpty()
            if (axes.isNotEmpty() && axes.keys.all { it in settings }) axes.size else 0
        }
    }
}

/** This look with [other]'s values where [other] reports one (the same part painted by two recipe parts: a Badge's pill and its text). */
fun PartLook.with(other: PartLook): PartLook = PartLook(
    part = part,
    fill = other.fill ?: fill,
    ink = other.ink ?: ink,
    borderWidth = other.borderWidth ?: borderWidth,
    borderColor = other.borderColor ?: borderColor,
    radius = other.radius ?: radius,
    shadow = other.shadow ?: shadow,
    elevation = other.elevation ?: elevation,
    opacity = other.opacity ?: opacity,
    font = other.font ?: font,
    glyph = other.glyph ?: glyph,
    padding = other.padding ?: padding,
    gap = other.gap ?: gap,
    image = image || other.image,
    source = source + other.source,
    corners = other.corners ?: corners,
    borderDash = other.borderDash ?: borderDash,
    layers = other.layers ?: layers,
    borderWidths = if (other.borderWidth != null) other.borderWidths else borderWidths,
)

/** Whether drawers report their [PartLook]s; false in an app, set by a ruler or the render worker before anything draws. */
object LookReports {
    @Volatile
    @JvmField
    var enabled: Boolean = false
}

/** [build]'s looks on this node while [LookReports.enabled]; this modifier unchanged, and [build] not run, otherwise. */
inline fun Modifier.reportLooks(build: () -> List<PartLook>): Modifier {
    if (!LookReports.enabled) return this
    val looks = build()
    return if (looks.isEmpty()) this else this.semantics { this[DrawnLooks.Key] = looks }
}

/**
 * The sources of this part's padding (`render-map.schema.json`, parity-by-map): `padding` when one token
 * gives every side; otherwise `padding.x` (start and end) and `padding.y` (top and bottom), or
 * `padding.top` and `padding.bottom` where the two differ, each only where a token gives it.
 */
fun PartStyle.paddingSources(): Map<String, String> {
    val x = ref("paddingX")
    val top = ref("paddingTop") ?: ref("paddingY")
    val bottom = ref("paddingBottom") ?: ref("paddingY")
    if (x != null && x == top && x == bottom) return mapOf("padding" to x)
    return buildMap {
        x?.let { put("padding.x", it) }
        if (top == bottom) top?.let { put("padding.y", it) } else {
            top?.let { put("padding.top", it) }
            bottom?.let { put("padding.bottom", it) }
        }
    }
}

/** The look of a part whose source map is built from this part's recipe [refs][PartStyle.refs]. */
fun PartStyle.ref(property: String): String? = refs[property]

/**
 * This recipe part as a surface: its [fill] (the recipe's `background` unless the drawer drew another,
 * with [fillSource]), its border when it shows (never with [edged] false), its radius, its shadow and,
 * with [inset], its padding and gap.
 */
fun PartStyle.surfaceLook(
    part: String,
    fill: Color? = background,
    fillSource: String? = ref("background"),
    ink: Color? = null,
    inkSource: String? = null,
    inset: Boolean = false,
    shadowed: Boolean = true,
    edged: Boolean = true,
): PartLook {
    val shown = if (shadowed) elevation.takeIf { it.layers.isNotEmpty() || (it.level?.value ?: 0f) > 0f } else null
    val border = edged && hasBorder
    val corner = radius.takeIf { it.isSpecified }
    return PartLook(
        part = part,
        fill = fill?.takeIf { it.isSpecified },
        ink = ink?.takeIf { it.isSpecified },
        borderWidth = if (border) borderWidth else null,
        borderColor = if (border) this.border else null,
        radius = corner,
        shadow = shown,
        opacity = alpha.takeIf { it < 1f },
        padding = if (inset) listOf(paddingTop, paddingX, paddingBottom, paddingX) else null,
        gap = if (inset && gap.value > 0f) gap else null,
        source = buildMap {
            if (fill != null && fill.isSpecified) fillSource?.let { put("fill", it) }
            if (ink != null && ink.isSpecified) inkSource?.let { put("ink", it) }
            if (border) {
                ref("borderWidth")?.let { put("border.width", it) }
                ref("border")?.let { put("border.colour", it) }
            }
            if (corner != null) ref("radius")?.let { put("radius", it) }
            if (shown != null) ref("elevation")?.let { put("shadow", it) }
            if (inset) {
                putAll(paddingSources())
                if (gap.value > 0f) ref("gap")?.let { put("gap", it) }
            }
        },
    )
}

/**
 * This recipe part as text: its [ink] (the recipe's `content` unless the drawer drew another, with
 * [inkSource]) in [font] (the part's type unless another, with [fontSource]).
 */
fun PartStyle.textLook(
    part: String,
    ink: Color? = content,
    inkSource: String? = ref("content"),
    font: TextStyle? = type,
    fontSource: String? = ref("type"),
): PartLook = PartLook(
    part = part,
    ink = ink?.takeIf { it.isSpecified },
    font = font?.takeIf { it.fontSize.isSpecified },
    source = buildMap {
        if (ink != null && ink.isSpecified) put("ink", inkSource ?: "inherited")
        if (font != null && font.fontSize.isSpecified) fontSource?.let { put("font", it) }
    },
)

/** This recipe part as a glyph: [glyph] in [ink] (the recipe's `content` unless another, with [inkSource]). */
fun PartStyle.glyphLook(
    part: String,
    glyph: String?,
    ink: Color? = content,
    inkSource: String? = ref("content"),
): PartLook = PartLook(
    part = part,
    ink = ink?.takeIf { it.isSpecified },
    // A role's key (com.orchel.catalog.icons.iconRole) is reported by its role's name.
    glyph = glyph?.let { com.orchel.catalog.icons.iconKeyName(it) },
    source = buildMap {
        if (ink != null && ink.isSpecified) put("ink", inkSource ?: "inherited")
        if (glyph != null) put("glyph", "property")
    },
)

