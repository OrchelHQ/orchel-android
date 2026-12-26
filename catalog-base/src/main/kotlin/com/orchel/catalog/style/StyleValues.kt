package com.orchel.catalog.style

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.toLowerCase
import androidx.compose.ui.text.toUpperCase
import com.orchel.catalog.LocalCatalogPack
import com.orchel.catalog.LocalOrchelDark
import com.orchel.catalog.OrchelElevationToken
import androidx.compose.ui.unit.dp
import com.orchel.catalog.colorOf
import com.orchel.catalog.elevationTokenOf
import com.orchel.core.pack.PackTextStyle
import com.orchel.core.pack.ResolvedPack
import com.orchel.core.pack.StyleNames

/*
 * sdk-style (style-vocabulary, `com.orchel/base@14`): a part's `style` and a control's `look` as
 * typed values. The core has already judged each value against the catalog's own definition and
 * every name against the bundle's pack (`STYLE_NAME`), so what is read here is well formed; what is
 * absent stays absent, and nothing is filled in from the pack's recipe.
 */

/** A length on one axis: dp, or `fill` (the parent's inner length). Absent, the part hugs its content. */
sealed interface StyleLength {
    @Immutable data class Fixed(val dp: Float) : StyleLength
    data object Fill : StyleLength
}

/** Four sides in dp: `[top, right, bottom, left]` on the wire. */
@Immutable
data class Edges(val top: Float, val right: Float, val bottom: Float, val left: Float) {
    companion object {
        val ZERO = Edges(0f, 0f, 0f, 0f)
    }
}

/** Where the children sit along the main axis. */
enum class Justify { START, CENTER, END, BETWEEN }

/** Where the children sit across the main axis; [BASELINE] on a Row only. */
enum class CrossAlign { START, CENTER, END, BASELINE }

/**
 * An edge drawn inside the box, over the fill, clipped to the shape ([Edges] of widths); with [dash]
 * (census-batch-1) `[dash, gap]` in dp, drawn from the top-left corner clockwise. [colorSource] is the
 * colour's name where the style named one, else `property`.
 */
@Immutable
data class BorderSpec(val color: Color, val widths: Edges, val dash: Pair<Float, Float>? = null, val colorSource: String = PROPERTY)

/**
 * A box's corners in dp (census-batch-1): one radius for all four, or `[topLeft, topRight,
 * bottomRight, bottomLeft]` on the wire. Its fill, edge, clip and shadow follow the one shape
 * ([shape]); left and right are the start and end, mirrored in a right-to-left layout as the
 * padding's are.
 */
@Immutable
data class Corners(val topLeft: Float, val topRight: Float, val bottomRight: Float, val bottomLeft: Float) {
    /** Whether every corner is the same: the render map reports one number. */
    val uniform: Boolean get() = topLeft == topRight && topRight == bottomRight && bottomRight == bottomLeft

    /** Whether no corner is rounded. */
    val square: Boolean get() = topLeft <= 0f && topRight <= 0f && bottomRight <= 0f && bottomLeft <= 0f

    /** The four as declared, top-left first and clockwise. */
    val list: List<Float> get() = listOf(topLeft, topRight, bottomRight, bottomLeft)

    /** The shape every part of the box follows. */
    fun shape(): androidx.compose.ui.graphics.Shape =
        if (uniform) androidx.compose.foundation.shape.RoundedCornerShape(topLeft.coerceAtLeast(0f).dp)
        else androidx.compose.foundation.shape.RoundedCornerShape(
            topStart = topLeft.coerceAtLeast(0f).dp,
            topEnd = topRight.coerceAtLeast(0f).dp,
            bottomEnd = bottomRight.coerceAtLeast(0f).dp,
            bottomStart = bottomLeft.coerceAtLeast(0f).dp,
        )

    companion object {
        val ZERO = Corners(0f, 0f, 0f, 0f)

        fun of(radius: Float) = Corners(radius, radius, radius, radius)
    }
}

/**
 * One layer of a shadow (census-batch-1), in dp: a drop shadow outside the shape or, [inner], one
 * inside it; its offset, its blur (as the canvas states it, Figma's and CSS's blur) and spread, and
 * its colour with its alpha.
 */
@Immutable
data class ShadowLayerSpec(val inner: Boolean, val x: Float, val y: Float, val blur: Float, val spread: Float, val color: Color)

/**
 * A part's shadow (census-batch-1): its [layers] in the order drawn, each as the canvas draws it
 * ([shadowLayers]), or a Material elevation [level] in dp where the pack's model is a level (the
 * platform draws it; its layers are not public). [source] is the name the style gave
 * (`sys.shadow.card`, `sys.elevation.level2`). [NONE] draws nothing: a state that is flat.
 */
@Immutable
data class ShadowSpec(val layers: List<ShadowLayerSpec>, val level: Float? = null, val source: String? = null) {
    /** Whether it draws nothing. */
    val none: Boolean get() = layers.isEmpty() && (level ?: 0f) <= 0f

    companion object {
        val NONE = ShadowSpec(emptyList(), null, "none")
    }
}

/** The source the render map gives a value the style wrote as a literal. */
const val PROPERTY = "property"

/** A style value's source for the render map: the name it gave (`sys.…`), else [PROPERTY] (a gradient's stops name their own). */
fun sourceOf(value: Any?): String = (value as? String)?.takeIf { it.startsWith("sys.") } ?: PROPERTY

/**
 * The box model of auto layout, shared by Row, Column, Box, List and a looked control's box: its
 * size, the space inside it, how its children are placed, and what it draws. [shadow] is the app's
 * own shadow or the pack's elevation level by name (census-batch-1: drawn as the canvas draws it).
 * census-batch-1 adds [maxWidth] and [maxHeight] (the box never passes them, hugging, fixed or
 * filling), per-corner [radius], and a wrapping row ([wrap], its lines [lineGap] apart; absent, the
 * `gap`). [fillSource] is the fill's name where the style named one, else `property`.
 */
@Immutable
data class BoxSpec(
    val width: StyleLength? = null,
    val height: StyleLength? = null,
    val minWidth: Float = 0f,
    val minHeight: Float = 0f,
    val maxWidth: Float? = null,
    val maxHeight: Float? = null,
    val grow: Float? = null,
    val padding: Edges = Edges.ZERO,
    val gap: Float = 0f,
    val justify: Justify = Justify.START,
    val align: CrossAlign = CrossAlign.START,
    val fill: Color? = null,
    val radius: Corners = Corners.ZERO,
    val border: BorderSpec? = null,
    val clip: Boolean = false,
    val shadow: ShadowSpec? = null,
    val wrap: Boolean = false,
    val lineGap: Float? = null,
    val fillSource: FillPaint? = null,
    /**
     * census-batch-2: width ÷ height, where one axis is fixed, filled or grown and the other hugs: the
     * hugging axis follows the ratio (the check refuses it with both axes set).
     */
    val aspect: Float? = null,
    /** census-batch-2: a row that scrolls sideways (`scroll: "horizontal"`), its children at their own sizes past its width. */
    val scrollsHorizontally: Boolean = false,
    /** census-batch-8: a background blur behind the fill ([backdrop]). */
    val backdrop: BackdropSpec? = null,
)

/**
 * A text style's letter `case` (t3-gaps): the glyphs drawn upper- or lower-cased by the device's
 * locale. Only the drawing changes: what the screen reader reads, the render map's `text` and a bound
 * value stay as written ([readAsWritten]).
 */
enum class LetterCase {
    UPPER,
    LOWER;

    /** [text] as drawn in this case, by the device's locale (a Turkish dotted i stays dotted). */
    fun on(text: String): String = when (this) {
        UPPER -> text.toUpperCase(LocaleList.current)
        LOWER -> text.toLowerCase(LocaleList.current)
    }

    companion object {
        fun of(wire: Any?): LetterCase? = when (wire) {
            "upper" -> UPPER
            "lower" -> LOWER
            else -> null
        }
    }
}

/** [text] as drawn in [case]; as written when there is none. */
fun cased(text: String, case: LetterCase?): String = case?.on(text) ?: text

/**
 * A text style: `type` (one of the pack's type styles) with any of `font`, `size`, `weight`,
 * `lineHeight` and `tracking` written over it, a colour and (t3-gaps) a letter [case]. [families] is
 * the font's family list, the written `font` first; null fields fall to the defaults of the part
 * drawing it.
 */
@Immutable
data class TypeSpec(
    val families: List<String> = emptyList(),
    val size: Float? = null,
    val weight: Int? = null,
    val lineHeight: Float? = null,
    val tracking: Float? = null,
    val color: Color? = null,
    val case: LetterCase? = null,
    /** census-batch-1: `numerals: tabular`, every digit at one advance (OpenType `tnum`). */
    val tabular: Boolean = false,
    /** census-batch-2: drawn from the family's italic face, never slanted; absent, upright. */
    val italic: Boolean = false,
    /** census-batch-8: a line under or through the words ([TextLine]), in [decorationColor] or the words'. */
    val decoration: TextLine? = null,
    val decorationColor: Color? = null,
)

/**
 * census-batch-8: `decoration`, a line under (`underline`) or through (`strikethrough`) the words, at
 * the thickness and offset the face's own metrics give.
 */
enum class TextLine(val wire: String) {
    UNDERLINE("underline"),
    STRIKETHROUGH("strikethrough");

    companion object {
        fun of(wire: Any?): TextLine? = entries.firstOrNull { it.wire == wire }
    }
}

/**
 * A range of a literal `text` in its own colour, size or weight (UTF-16 offsets); census-batch-2 adds
 * its own [font] (a family the app carries) and [italic] (null: the text's).
 */
@Immutable
data class RunSpec(
    val start: Int,
    val length: Int,
    val color: Color?,
    val size: Float?,
    val weight: Int?,
    val font: String? = null,
    val italic: Boolean? = null,
    /** census-batch-8: the run's own line and its colour (null: the text's). */
    val decoration: TextLine? = null,
    val decorationColor: Color? = null,
)

/** A Text's look: its type, the lines' alignment inside its box, its box (`width`, `minWidth`, `grow`) and its runs. */
@Immutable
data class TextSpec(
    val type: TypeSpec,
    val align: Justify = Justify.START,
    val width: StyleLength? = null,
    val minWidth: Float = 0f,
    val grow: Float? = null,
    val runs: List<RunSpec> = emptyList(),
    /** census-batch-1: the box never wider than this, in dp. */
    val maxWidth: Float? = null,
)

/** An Icon's look: the glyph in a `size` square, in `color`. */
@Immutable
data class IconSpec(val size: Float?, val color: Color?)

/**
 * An Image's box: its size, its corners (the picture clipped to them) and its ground colour;
 * census-batch-1 adds its maximum sizes and its shadow, on the clipped shape.
 */
@Immutable
data class ImageSpec(
    val width: StyleLength? = null,
    val height: StyleLength? = null,
    val minWidth: Float = 0f,
    val minHeight: Float = 0f,
    val maxWidth: Float? = null,
    val maxHeight: Float? = null,
    val grow: Float? = null,
    val radius: Corners = Corners.ZERO,
    val ground: Color? = null,
    val shadow: ShadowSpec? = null,
    val groundSource: String? = null,
    /** census-batch-2: width ÷ height; the hugging axis follows it. */
    val aspect: Float? = null,
    /**
     * census-batch-3: the picture drawn this many dp past the box on every side, unclipped by the box
     * and taking no room in the layout (a drawn effect that paints outside its layer); the radius,
     * shadow and ground are not read beside it.
     */
    val outset: Float = 0f,
)

/** A circular Meter: a `size` ring of `thickness` drawn inside the diameter, its value at the centre in [label]. */
@Immutable
data class RingSpec(val size: Float?, val thickness: Float?, val color: Color?, val track: Color?, val round: Boolean, val label: TypeSpec?)

/** A linear Meter: a bar of `height` with `radius`, the track from min to max and the value's bar over it. */
@Immutable
data class BarSpec(val width: StyleLength?, val height: Float?, val grow: Float?, val radius: Float, val color: Color?, val track: Color?)

/** A rule between a List's rows: its colour, thickness and start inset in dp. */
@Immutable
data class DividerSpec(val color: Color, val width: Float, val inset: Float)

/**
 * A looked control's fill, opacity and (census-batch-1) shadow in one state (`pressed`, `disabled`):
 * a null [shadow] keeps the base look's, [ShadowSpec.NONE] is flat.
 */
@Immutable
data class StateSpec(val fill: Color?, val opacity: Float?, val shadow: ShadowSpec? = null, val fillSource: FillPaint? = null)

/**
 * The pack's names, for one pack and appearance: `sys.color.*` in that appearance, `sys.type.*` and
 * `sys.elevation.*`, resolved as [StyleNames] resolves them for every renderer. A name the pack lacks
 * (only possible when the host draws a pack other than the bundle's, which the bundle check cannot
 * see) resolves to nothing: the value is absent, never a fallback colour.
 */
class StyleNamesInEffect(private val pack: ResolvedPack, private val dark: Boolean) {
    private val colours = HashMap<String, Color?>()

    /** A colour value: a literal `#RRGGBB` or `#RRGGBBAA`, or a `sys.color.*` name. */
    fun colour(value: Any?): Color? {
        // census-batch-3: a gradient fill's plain colour is its first stop's; its paint carries the gradient ([gradient]).
        if (value is Map<*, *>) return ((value["stops"] as? List<*>)?.firstOrNull() as? Map<*, *>)?.let { colour(it["color"]) }
        val text = value as? String ?: return null
        if (text.startsWith(StyleNames.COLOR)) return colours.getOrPut(text) { StyleNames.colour(pack, text, dark)?.let(::colorOf) }
        return literalColour(text)
    }

    /** The type style [name] names; a `bold` the step lacks reads as its `emphasized` (as Text's `bold` does). */
    fun type(name: Any?): PackTextStyle? {
        val text = name as? String ?: return null
        StyleNames.type(pack, text)?.let { return it }
        return if (text.endsWith(".bold")) StyleNames.type(pack, text.removeSuffix(".bold") + ".emphasized") else null
    }

    /** The elevation [name] names, as the shadow layers or level the pack's drawers use. */
    fun elevation(name: Any?): OrchelElevationToken? = (name as? String)?.let { StyleNames.elevation(pack, it) }?.let(::elevationTokenOf)

    private val shadows = HashMap<String, ShadowSpec?>()

    /**
     * The shadow [name] names (census-batch-1), in this appearance: one of the app's own
     * (`sys.shadow.*`, its light or dark layers) or an elevation level (`sys.elevation.*`: a shadow
     * pack's layers, or a level pack's elevation, which the platform draws). `none` is [ShadowSpec.NONE].
     */
    fun shadow(name: Any?): ShadowSpec? {
        val text = name as? String ?: return null
        if (text == "none") return ShadowSpec.NONE
        return shadows.getOrPut(text) {
            when {
                text.startsWith(StyleNames.SHADOW) -> StyleNames.shadow(pack, text, dark)?.let { layers ->
                    ShadowSpec(layers.map { ShadowLayerSpec(it.isInner, it.x.toFloat(), it.y.toFloat(), it.blur.toFloat(), it.spread.toFloat(), colorOf(it.color)) }, null, text)
                }
                text.startsWith(StyleNames.ELEVATION) -> StyleNames.elevation(pack, text)?.let { e ->
                    val level = e.level
                    if (level != null) ShadowSpec(emptyList(), level.toFloat(), text)
                    else ShadowSpec(e.layers.map { ShadowLayerSpec(it.isInner, it.x.toFloat(), it.y.toFloat(), it.blur.toFloat(), it.spread.toFloat(), colorOf(it.color)) }, null, text)
                }
                else -> null
            }
        }
    }

    companion object {
        /** `#RRGGBB` or `#RRGGBBAA` as a colour; null for anything else. */
        fun literalColour(text: String): Color? {
            if (!text.startsWith("#")) return null
            val hex = text.substring(1)
            val rgba = when (hex.length) {
                6 -> (hex + "FF").toLongOrNull(16)
                8 -> hex.toLongOrNull(16)
                else -> null
            } ?: return null
            return Color(((rgba and 0xFF) shl 24) or (rgba ushr 8))
        }
    }
}

/**
 * The [StyleNamesInEffect] of the pack drawing here (the bundle's pack for this platform, or the
 * host's when the bundle carries none) in the window's appearance; a new appearance redraws.
 */
@Composable
fun currentStyleNames(): StyleNamesInEffect {
    val pack = LocalCatalogPack.current.resolved
    val dark = LocalOrchelDark.current ?: isSystemInDarkTheme()
    return remember(pack, dark) { StyleNamesInEffect(pack, dark) }
}

/** Reads raw `style` and `look` objects (maps, lists, numbers, strings, booleans) into the typed values, names resolved by [names]. */
class StyleReader(val names: StyleNamesInEffect) {
    fun box(raw: Map<*, *>, justify: Justify = Justify.START, align: CrossAlign = CrossAlign.START): BoxSpec = BoxSpec(
        width = length(raw["width"]),
        height = tall(raw["height"]),
        minWidth = wide(raw["minWidth"]) ?: 0f,
        minHeight = number(raw["minHeight"]) ?: 0f,
        maxWidth = wide(raw["maxWidth"]),
        maxHeight = number(raw["maxHeight"]),
        grow = number(raw["grow"]),
        padding = edges(raw["padding"]) ?: Edges.ZERO,
        gap = number(raw["gap"]) ?: 0f,
        justify = justify(raw["justify"]) ?: justify,
        align = crossAlign(raw["align"]) ?: align,
        fill = names.colour(raw["fill"]),
        radius = corners(raw["radius"]),
        border = border(raw["border"]),
        clip = raw["clip"] == true,
        shadow = names.shadow(raw["shadow"]),
        wrap = raw["wrap"] == true,
        lineGap = number(raw["lineGap"]),
        fillSource = raw["fill"]?.let(::fillPaint),
        aspect = aspect(raw["aspect"]),
        scrollsHorizontally = raw["scroll"] == "horizontal",
        backdrop = backdrop(raw["backdrop"]),
    )

    /** census-batch-8: a `backdrop` (its `blur` in dp and the `tint` over it). */
    fun backdrop(raw: Any?): BackdropSpec? {
        val map = raw as? Map<*, *> ?: return null
        val blur = number(map["blur"])?.takeIf { it > 0f } ?: return null
        return BackdropSpec(blur, names.colour(map["tint"]), map["tint"]?.let(::sourceOf))
    }

    /** A text style. */
    fun type(raw: Map<*, *>?): TypeSpec {
        if (raw == null) return TypeSpec()
        val named = names.type(raw["type"])
        val font = raw["font"] as? String
        val namedFamilies = named?.fontFamily.orEmpty()
        val families = when {
            font != null -> listOf(font) + namedFamilies.filter { it != font }
            else -> namedFamilies
        }
        return TypeSpec(
            families = families,
            size = number(raw["size"]) ?: named?.fontSize?.toFloat(),
            weight = number(raw["weight"])?.toInt() ?: named?.fontWeight,
            lineHeight = number(raw["lineHeight"]) ?: named?.lineHeight?.toFloat(),
            tracking = number(raw["tracking"]) ?: named?.letterSpacing?.toFloat(),
            color = names.colour(raw["color"]),
            case = LetterCase.of(raw["case"]),
            tabular = raw["numerals"] == "tabular",
            italic = raw["italic"] == true,
            decoration = TextLine.of(raw["decoration"]),
            decorationColor = names.colour(raw["decorationColor"]),
        )
    }

    /**
     * A state's text ([state], a partial such as a selected label's) over its part's ([base]): the
     * part's own fields with the state's laid over them, so a state that names another type step keeps
     * what the part set beside its step (a line height, a tracking) unless it sets them too, as the
     * Canvas's selected text keeps its overrides.
     */
    fun type(state: Map<*, *>?, base: Map<*, *>?): TypeSpec =
        type(if (state == null) base else base.orEmpty().filterKeys { it != "selected" } + state)

    fun text(raw: Map<*, *>): TextSpec = TextSpec(
        type = type(raw),
        align = justify(raw["align"]) ?: Justify.START,
        width = length(raw["width"]),
        minWidth = wide(raw["minWidth"]) ?: 0f,
        grow = number(raw["grow"]),
        maxWidth = wide(raw["maxWidth"]),
        runs = (raw["runs"] as? List<*>).orEmpty().mapNotNull { r ->
            val run = r as? Map<*, *> ?: return@mapNotNull null
            val start = number(run["start"])?.toInt() ?: return@mapNotNull null
            val length = number(run["length"])?.toInt() ?: return@mapNotNull null
            RunSpec(start, length, names.colour(run["color"]), number(run["size"]), number(run["weight"])?.toInt(), run["font"] as? String, run["italic"] as? Boolean, TextLine.of(run["decoration"]), names.colour(run["decorationColor"]))
        },
    )

    fun icon(raw: Map<*, *>?): IconSpec = IconSpec(number(raw?.get("size")), names.colour(raw?.get("color")))

    fun image(raw: Map<*, *>): ImageSpec = ImageSpec(
        width = length(raw["width"]),
        height = tall(raw["height"]),
        minWidth = wide(raw["minWidth"]) ?: 0f,
        minHeight = number(raw["minHeight"]) ?: 0f,
        maxWidth = wide(raw["maxWidth"]),
        maxHeight = number(raw["maxHeight"]),
        grow = number(raw["grow"]),
        radius = corners(raw["radius"]),
        ground = names.colour(raw["ground"]),
        shadow = names.shadow(raw["shadow"]),
        groundSource = raw["ground"]?.let(::sourceOf),
        aspect = aspect(raw["aspect"]),
        outset = number(raw["outset"])?.takeIf { it > 0f } ?: 0f,
    )

    fun ring(raw: Map<*, *>): RingSpec = RingSpec(
        size = number(raw["size"]),
        thickness = number(raw["thickness"]),
        color = names.colour(raw["color"]),
        track = names.colour(raw["track"]),
        round = raw["cap"] == "round",
        label = (raw["label"] as? Map<*, *>)?.let { type(it) },
    )

    fun bar(raw: Map<*, *>): BarSpec = BarSpec(
        width = length(raw["width"]),
        height = number(raw["height"]),
        grow = number(raw["grow"]),
        radius = number(raw["radius"]) ?: 0f,
        color = names.colour(raw["color"]),
        track = names.colour(raw["track"]),
    )

    fun divider(raw: Any?): DividerSpec? {
        val map = raw as? Map<*, *> ?: return null
        val color = names.colour(map["color"]) ?: return null
        return DividerSpec(color, number(map["width"]) ?: 1f, number(map["inset"]) ?: 0f)
    }

    fun state(raw: Any?): StateSpec? = (raw as? Map<*, *>)?.let {
        StateSpec(names.colour(it["fill"]), number(it["opacity"]), if (it.containsKey("shadow")) names.shadow(it["shadow"] ?: "none") ?: ShadowSpec.NONE else null, it["fill"]?.let(::fillPaint))
    }

    fun border(raw: Any?): BorderSpec? {
        val map = raw as? Map<*, *> ?: return null
        val color = names.colour(map["color"]) ?: return null
        val widths = edges(map["width"]) ?: Edges.ZERO
        val dash = (map["dash"] as? List<*>)?.mapNotNull(::number)?.takeIf { it.size == 2 && it.all { d -> d > 0f } }?.let { it[0] to it[1] }
        return BorderSpec(color, widths, dash, sourceOf(map["color"]))
    }

    companion object {
        /**
         * The longest width and height one part is given, in dp, some seven and fourteen screens. A layout holds a
         * part's two sides in one number, and one that does not fit in it ends the app, so a longer side draws at
         * this length; content longer than it scrolls as ever, since a part that hugs its content has no such length.
         */
        const val MOST_WIDTH = 6_000f
        const val MOST_HEIGHT = 12_000f

        fun number(value: Any?): Float? = (value as? Number)?.toFloat()?.takeIf { it.isFinite() }?.coerceIn(-MOST_HEIGHT, MOST_HEIGHT)

        /** [number] as a width. */
        fun wide(value: Any?): Float? = number(value)?.coerceIn(-MOST_WIDTH, MOST_WIDTH)

        /** census-batch-2: a positive width ÷ height, else none. */
        fun aspect(value: Any?): Float? = number(value)?.takeIf { it > 0f && it.isFinite() }

        /** One radius for every corner, or `[topLeft, topRight, bottomRight, bottomLeft]` (census-batch-1). */
        fun corners(value: Any?): Corners = when (value) {
            is Number -> Corners.of(number(value) ?: 0f)
            is List<*> -> value.map { number(it) ?: 0f }.takeIf { it.size == 4 }?.let { Corners(it[0], it[1], it[2], it[3]) } ?: Corners.ZERO
            else -> Corners.ZERO
        }

        fun length(value: Any?): StyleLength? = when {
            value == "fill" -> StyleLength.Fill
            value is Number -> wide(value)?.let(StyleLength::Fixed)
            else -> null
        }

        /** [length] as a height. */
        fun tall(value: Any?): StyleLength? = if (value is Number) number(value)?.let(StyleLength::Fixed) else length(value)

        /** One number for every side, or `[top, right, bottom, left]`. */
        fun edges(value: Any?): Edges? = when (value) {
            is Number -> number(value)?.let { Edges(it, it, it, it) }
            is List<*> -> value.map { number(it) ?: 0f }.takeIf { it.size == 4 }?.let { Edges(it[0], it[1], it[2], it[3]) }
            else -> null
        }

        fun justify(value: Any?): Justify? = when (value) {
            "start" -> Justify.START
            "center" -> Justify.CENTER
            "end" -> Justify.END
            "between" -> Justify.BETWEEN
            else -> null
        }

        fun crossAlign(value: Any?): CrossAlign? = when (value) {
            "start" -> CrossAlign.START
            "center" -> CrossAlign.CENTER
            "end" -> CrossAlign.END
            "baseline" -> CrossAlign.BASELINE
            else -> null
        }
    }
}
