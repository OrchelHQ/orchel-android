package com.orchel.catalog

import androidx.compose.animation.core.snap
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.isUnspecified
import com.orchel.catalog.g1.ownSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.takeOrElse
import com.orchel.catalog.unstyled.ColoredIndication
import com.orchel.core.pack.AvatarTones
import com.orchel.core.pack.RecipeResolver
import com.orchel.core.pack.ResolvedPack
import com.orchel.core.pack.ResolvedRecipe
import com.orchel.core.pack.SurfaceTones
import com.orchel.core.pack.TokenRef
import com.orchel.core.pack.color
import com.orchel.core.pack.dimension
import com.orchel.core.pack.elevationOf
import com.orchel.core.pack.motionOf
import com.orchel.core.pack.opacityOf
import com.orchel.core.pack.typeOf
import java.util.concurrent.ConcurrentHashMap

/**
 * The recipes of the current pack in the appearance in effect, provided by [CatalogPack.Theme].
 * Static: a change of pack or appearance recomposes what a static local's change already does, and a
 * read costs nothing else.
 */
val LocalRecipes = staticCompositionLocalOf { Material3Pack.recipes(dark = false) }

/**
 * What a drawer reads (style-packs, decision 3): the pack's recipe for [component] with its
 * [variant] (the wire's value; null for a component with none) and active [states]. Write the
 * states as `setOfNotNull("selected".takeIf { selected }, "disabled".takeUnless { enabled })`; leave
 * out what an interaction source tracks (`pressed`, `focused`), which [Recipe.with] and
 * [Recipe.indication] read. Memoised per recipe, variant and state set, so this is a few map reads.
 */
@Composable
@ReadOnlyComposable
fun recipe(component: String, variant: String? = null, states: Set<String> = emptySet()): Recipe =
    LocalRecipes.current.recipe(component, variant, states)

/** One pack's recipes in one appearance, remembered forever: their number is bounded by the pack's own size. */
class RecipeBook internal constructor(
    pack: ResolvedPack,
    private val opacity: OrchelOpacity,
    private val dark: Boolean,
    private val textBase: TextStyle,
) {
    internal val sys = pack.sys
    private val pack = pack
    private val resolver = RecipeResolver(pack)
    private val recipes = ConcurrentHashMap<String, ConcurrentHashMap<String, ConcurrentHashMap<Set<String>, Recipe>>>()
    private val types = ConcurrentHashMap<String, TextStyle>()

    fun recipe(component: String, variant: String? = null, states: Set<String> = emptySet()): Recipe =
        recipes.getOrPut(component) { ConcurrentHashMap() }
            .getOrPut(variant ?: NO_VARIANT) { ConcurrentHashMap() }
            .getOrPut(states) { Recipe(this, component, variant, states, resolver.resolve(component, variant, states)) }

    private val tones: Map<String, ToneColors> by lazy {
        pack.tones.mapValues { (tone, colours) ->
            ToneColors(
                colorOfToken(colours.fill), colorOfToken(colours.content), colorOfToken(colours.contentSub), tone,
                control = colours.control?.let(::colorOfToken), controlContent = colours.controlContent?.let(::colorOfToken),
                fillEnd = colours.fillEnd?.let(::colorOfToken),
            )
        }
    }

    /**
     * reach-fit: the colours an Avatar with `tone: auto` and [initials] draws in this appearance, the
     * pack's `avatar` palette entry the core's [AvatarTones.index] picks; null when the pack names no
     * palette (the avatar keeps its recipe's colours).
     */
    fun avatarColors(initials: String?): AvatarColors? = AvatarTones.entry(pack, initials)?.let {
        AvatarColors(colorOfToken(it.fill), colorOfToken(it.content), it.fill, it.content)
    }

    /** catalog-reach: the angle a tone's gradient is drawn at, degrees clockwise from left to right. */
    val gradientAngle: Int get() = pack.gradientAngle

    /**
     * The surface tone [name] (catalog-range: `Box`, `Row`, `Column` and `Card`'s `tone`) from the pack's
     * `tones` in this appearance; null for `default`, an absent tone or a name the pack lacks, which
     * draws no fill and leaves the content colours as they were ([com.orchel.core.pack.SurfaceTones.of]).
     */
    fun tone(name: String?): ToneColors? = name?.takeIf { it != SurfaceTones.DEFAULT }?.let(tones::get)

    internal fun colorOfToken(ref: String?): Color = when (ref) {
        null -> Color.Unspecified
        "none" -> Color.Transparent
        else -> sys.color(ref, dark)?.let(::colorOf) ?: Color.Unspecified
    }

    internal fun dpOf(ref: String?): Dp = ref?.let(pack::dimension)?.toFloat()?.dp ?: Dp.Unspecified

    internal fun textOf(ref: String?): TextStyle =
        if (ref == null) TextStyle.Default else types.getOrPut(ref) { sys.typeOf(ref)?.toTextStyle(textBase) ?: TextStyle.Default }

    internal fun elevationOf(ref: String?): OrchelElevationToken = ref?.let(sys::elevationOf)?.let(::elevationTokenOf) ?: NO_ELEVATION

    internal fun motionOfToken(ref: String?): OrchelMotionPreset? = ref?.let(sys::motionOf)?.let {
        OrchelMotionPreset(it.duration.toFloat(), it.easing.map(Double::toFloat), it.spring?.let { s -> OrchelSpring(s.response.toFloat(), s.damping.toFloat()) })
    }

    /**
     * The `disabled` state's opacity for [part] read on [details]: a detail's own, where the disabled
     * state names one for `<part><detail>` (a compact stepper button's, `incrementCompact`), as the
     * Studio reads it; else the part's, so a detail's resting opacity (`itemsDisabled`) is not taken
     * for the state's.
     */
    internal fun disabledAlpha(component: String, variant: String?, part: String, details: List<String> = emptyList()): Float {
        val disabled = resolver.resolve(component, variant, DISABLED)
        val plain = disabled.part(part)["opacity"]
        val detailed = if (details.isEmpty()) null else disabled.part(part, details)["opacity"]
        val own = detailed?.takeIf { it != resolver.resolve(component, variant).part(part, details)["opacity"] }
        return (own ?: plain)?.let(sys::opacityOf)?.toFloat() ?: 1f
    }

    internal fun overlay(color: Color, pressed: Float?, focused: Float?, dragged: Float?): IndicationNodeFactory = ColoredIndication(
        hoveredColor = color.copy(alpha = HOVERED_ALPHA),
        pressedColor = color.copy(alpha = pressed ?: opacity.pressed),
        focusedColor = color.copy(alpha = focused ?: opacity.focused),
        draggedColor = color.copy(alpha = dragged ?: opacity.dragged),
        animationSpecEnter = snap(),
        animationSpecExit = snap(),
    )

    private companion object {
        const val NO_VARIANT = ""
        val DISABLED = setOf("disabled")

        /** The schema has no hover opacity, and a phone has no hover. */
        const val HOVERED_ALPHA = 0.08f
    }
}

/**
 * A surface tone's colours (catalog-range): the [fill] a toned container draws, the [content] colour
 * its text and icons take, and the quieter [contentSub] its `sub` and `muted` text take.
 */
@Immutable
class ToneColors(
    val fill: Color,
    val content: Color,
    val contentSub: Color,
    val name: String? = null,
    /**
     * catalog-reach: a control's fill on this tone (a Button of style tonal, weak, outline or elevated,
     * a Chip, a soft Badge), drawn over [fill] whatever its alpha; null when the pack names none (a pack
     * resolved before base@11, or a scrim), and the control keeps its own colours.
     */
    val control: Color? = null,
    /** catalog-reach: a control's label and icon on this tone, with [control]. */
    val controlContent: Color? = null,
    /** catalog-reach: where a `fill: gradient` surface of this tone ends; null draws flat. */
    val fillEnd: Color? = null,
) {
    /** The colour a text or icon of text tone [textTone] (`Text.tone`'s wire value; null for none) takes on this tone. */
    fun forText(textTone: String?): Color = if (textTone in SurfaceTones.QUIET_TEXT_TONES) contentSub else content

    /**
     * Whether controls on this tone take its own colours (catalog-reach, fix 1): a named tone other
     * than `weak` (on `default` and `weak` they keep their light-page look) that names a control.
     */
    val givesControls: Boolean get() = name != null && name != "weak" && control != null && controlContent != null
}

/**
 * An Avatar's circle [fill] and initials [content] (catalog-reach `tone`, reach-fit's palette), with
 * the token each came from ([fillSource], [contentSource]) for the render map.
 */
@Immutable
class AvatarColors(val fill: Color, val content: Color, val fillSource: String, val contentSource: String)

/** A component's recipe with its variant and states applied. Read [part]; never holds a value that would need remembering by the caller. */
@Immutable
class Recipe internal constructor(
    private val book: RecipeBook,
    private val component: String,
    private val variant: String?,
    private val states: Set<String>,
    private val resolved: ResolvedRecipe,
) {
    private val parts = ConcurrentHashMap<String, PartStyle>()
    private val extended = ConcurrentHashMap<String, Recipe>()
    private val indications = ConcurrentHashMap<String, IndicationNodeFactory>()

    /**
     * The part [name] as the contract or the recipe names it (`container`, `containerOff`), with
     * every value in Compose types for the current appearance. `<part><Detail>` applies over its
     * part, and a detail this variant lacks is just its part.
     */
    fun part(name: String): PartStyle = parts.getOrPut(name) {
        val alpha = if ("disabled" in states) book.disabledAlpha(component, variant, name) else 1f
        PartStyle.of(book, resolved.part(name), alpha, arrayOf("$component.$name"), arrayOf(resolved.own(name)))
    }

    /**
     * [name] read on axes (core-components): the part, then `<name><detail>` for each of [details],
     * later wins. A Button's container is `part("container", "Small", "BrandFilled")`; a detail the
     * recipe lacks adds nothing, so a pack without the axes draws the part as before.
     */
    fun part(name: String, vararg details: String): PartStyle {
        if (details.all(String::isEmpty)) return part(name)
        val key = name + details.joinToString("") { "|$it" }
        return parts.getOrPut(key) {
            val alpha = if ("disabled" in states) book.disabledAlpha(component, variant, name, details.toList()) else 1f
            val shown = details.filter(String::isNotEmpty)
            PartStyle.of(book, resolved.part(name, details.toList()), alpha, arrayOf("$component.$name") + shown.map { "$component.$name$it" }, arrayOf(resolved.own(name)) + shown.map { resolved.own(name + it) })
        }
    }

    /** Whether this recipe holds the part or detail [name] itself, such as `labelSmBold` (type-step-styles). */
    fun holds(name: String): Boolean = resolved.holds(name)

    /** Whether this recipe writes [property] on the part or detail [name] itself, not only through the part it details. */
    fun writes(name: String, property: String): Boolean = property in resolved.own(name)

    /** This recipe with [state] active as well, such as `focused` for a focus ring's colour and width. */
    fun with(state: String): Recipe = extended.getOrPut(state) { book.recipe(component, variant, states + state) }

    /**
     * The overlay a part draws when pressed, focused or dragged: its `overlay` colour at each state's
     * `opacity`, or the system's step for a state its recipe doesn't name. Nothing shows for a part
     * with no `overlay`, nor in a state whose recipe names the part's own colour for it (a pressed fill
     * that is `brand.pressed`; design-foundations): that state is drawn in its colour by [live], with no
     * layer over it. A drawer that isn't Material's passes it as `indication`.
     */
    internal fun indication(name: String, vararg details: String): IndicationNodeFactory {
        // Memoised; a listening [PartReads] gets it built afresh, so it hears every read (the overlay and each
        // state's opacity, fill and edge) on every call, not only on the first call this recipe ever saw.
        if (PartReads.recorder != null) return indication(name, part(name, *details).overlay, *details)
        return indications.getOrPut(name + details.joinToString("") { "|$it" }) { indication(name, part(name, *details).overlay, *details) }
    }

    /** [indication] in [color], for a part whose overlay is the colour content takes where it's drawn, which no token names. Not memoised: `remember` it. */
    internal fun indication(name: String, color: Color, vararg details: String): IndicationNodeFactory {
        if (!color.isSpecified) return book.overlay(Color.Transparent, 0f, 0f, 0f)
        fun strength(state: String): Float? = if (namesColor(name, state, *details)) 0f else with(state).part(name, *details).opacity
        return book.overlay(color, strength("pressed"), strength("focused"), strength("dragged"))
    }

    /** Whether [state] names a colour of its own for [name]'s fill or edge (read on [details]), which [live] draws in place of a layer. */
    fun namesColor(name: String, state: String, vararg details: String): Boolean {
        val rest = part(name, *details)
        val active = with(state).part(name, *details)
        return active.opacity == null && (active.background != rest.background || active.border != rest.border)
    }

    /**
     * This recipe as [interactions] has it now: with `pressed` while it is pressed, so a part whose
     * pressed state names a colour (`brand.pressed`, `surface.strong`) draws that colour
     * (design-foundations, "A pressed fill is a named colour").
     */
    @Composable
    fun live(interactions: InteractionSource): Recipe {
        val pressed by interactions.collectIsPressedAsState()
        return if (pressed) with("pressed") else this
    }
}

/**
 * One part of a recipe in Compose types. Colours are `Color.Unspecified` when the recipe doesn't set
 * them (`takeOrElse` gives a default) and `Color.Transparent` for `none`. Sizes that bound a part are
 * `Dp.Unspecified` when unset, which `Modifier.size` and `sizeIn` ignore; spacing and widths are
 * 0 dp, so they go straight into `PaddingValues`, `spacedBy` and `border`.
 */
@Immutable
class PartStyle private constructor(
    private val _background: Color,
    private val _content: Color,
    private val _border: Color,
    private val _focusRing: Color,
    private val _overlay: Color,
    private val _radius: Dp,
    private val _shape: Shape,
    private val _corner: CornerSize,
    private val _borderWidth: Dp,
    private val _focusRingWidth: Dp,
    private val _width: Dp,
    private val _height: Dp,
    private val _minWidth: Dp,
    private val _minHeight: Dp,
    private val _paddingX: Dp,
    private val _paddingY: Dp,
    private val _paddingTop: Dp,
    private val _paddingBottom: Dp,
    private val _gap: Dp,
    private val _iconSize: Dp,
    private val _type: TextStyle,
    private val _text: TextStyle,
    private val _opacity: Float?,
    private val _alpha: Float,
    private val _elevation: OrchelElevationToken,
    private val _motion: OrchelMotionPreset?,
    /** Where the part was read from, for [PartReads]: `Component.part`, and `Component.partDetail` per detail. */
    private val origin: Array<String>,
    /** Per [origin], the properties the recipe writes on that part or detail itself, for [PartReads]. */
    private val written: Array<Set<String>>,
    /**
     * The recipe's own values for this part as the pack writes them (token references such as
     * `sys.color.surface.base`, or `none`), for a drawer's [PartLook] report (native preview). Read only
     * while [LookReports.enabled].
     */
    internal val refs: Map<String, String> = emptyMap(),
) {
    val background: Color get() { read("background"); return _background }
    val content: Color get() { read("content"); return _content }
    val border: Color get() { read("border"); return _border }
    val focusRing: Color get() { read("focusRing"); return _focusRing }
    val overlay: Color get() { read("overlay"); return _overlay }
    /** `Dp.Unspecified` when unset. Prefer [shape] and [corner], which handle `sys.radius.full`. */
    val radius: Dp get() { read("radius"); return _radius }
    /** The part's shape: its radius, a circle for `sys.radius.full`, a rectangle with none. */
    val shape: Shape get() { read("radius"); return _shape }
    /** One corner of [shape], for a part whose corners differ. */
    val corner: CornerSize get() { read("radius"); return _corner }
    val borderWidth: Dp get() { read("borderWidth"); return _borderWidth }
    val focusRingWidth: Dp get() { read("focusRingWidth"); return _focusRingWidth }
    val width: Dp get() { read("width"); return _width }
    val height: Dp get() { read("height"); return _height }
    val minWidth: Dp get() { read("minWidth"); return _minWidth }
    val minHeight: Dp get() { read("minHeight"); return _minHeight }
    val paddingX: Dp get() { read("paddingX"); return _paddingX }
    val paddingY: Dp get() { read("paddingY"); return _paddingY }
    /** The top padding: `paddingTop` where the recipe gives it, else [paddingY] (core-components). */
    val paddingTop: Dp get() { read("paddingTop"); read("paddingY"); return _paddingTop }
    /** The bottom padding: `paddingBottom` where the recipe gives it, else [paddingY]. */
    val paddingBottom: Dp get() { read("paddingBottom"); read("paddingY"); return _paddingBottom }
    val gap: Dp get() { read("gap"); return _gap }
    val iconSize: Dp get() { read("iconSize"); return _iconSize }
    val type: TextStyle get() { read("type"); return _type }
    /** [type] in the part's [content] colour, for `BasicText`. */
    val text: TextStyle get() { read("type"); read("content"); return _text }
    /** The token as the recipe holds it: a state's overlay strength, except `disabled`. Null when unset. */
    val opacity: Float? get() { read("opacity"); return _opacity }
    /** The whole part's alpha: `disabled`'s opacity while disabled, otherwise 1. */
    val alpha: Float get() { read("opacity"); return _alpha }
    /** The part's elevation role: shadow layers in a `shadow` pack, a level in a `tonal` one; none when unset. */
    val elevation: OrchelElevationToken get() { read("elevation"); return _elevation }
    /** Null when unset. `.spec()` gives its animation. */
    val motion: OrchelMotionPreset? get() { read("motion"); return _motion }

    /** Records a read of [property] while a test listens ([PartReads]); nothing otherwise. */
    private fun read(property: String) {
        val recorder = PartReads.recorder ?: return
        for (i in origin.indices) recorder(origin[i], property, written[i])
    }

    /** The [elevation]'s level, for Material's components; 0 in a pack that draws shadows. */
    val elevationLevel: Dp get() = elevation.level ?: 0.dp

    /**
     * This part with its colours replaced where given (catalog-reach: a control on a toned surface
     * takes the tone's `control` and `controlContent`); [text] follows [content]. The part's reads
     * stay recorded as the recipe's, and [refs] name the tone, for the native preview's report.
     */
    fun recoloured(background: Color? = null, content: Color? = null, border: Color? = null, tone: String? = null, sources: Map<String, String> = emptyMap()): PartStyle {
        val ink = content ?: _content
        return PartStyle(
            background ?: _background, ink, border ?: _border, _focusRing, _overlay, _radius, _shape, _corner, _borderWidth,
            _focusRingWidth, _width, _height, _minWidth, _minHeight, _paddingX, _paddingY, _paddingTop, _paddingBottom, _gap,
            _iconSize, _type, if (content != null) _text.copy(color = ink) else _text, _opacity, _alpha, _elevation, _motion, origin, written,
            (if (tone == null) refs else refs + buildMap {
                if (background != null) put("background", "tones.$tone.control")
                if (content != null) put("content", "tones.$tone.controlContent")
                if (border != null) put("border", "tones.$tone.controlContent")
            }) + sources,
        )
    }

    /** Whether a [border] will show. */
    val hasBorder: Boolean get() {
        val width = borderWidth
        val color = border
        return width > 0.dp && color.isSpecified && color != Color.Transparent
    }

    internal companion object {
        private val FULL_RADIUS = TokenRef.of("sys.radius.full")

        /** A radius at least this is a pill (`sys.radius.full` is 9999). */
        private const val FULL_THRESHOLD = 999f

        private fun orZero(size: Dp): Dp = if (size == Dp.Unspecified) 0.dp else size

        fun of(book: RecipeBook, style: Map<String, String>, alpha: Float, origin: Array<String>, written: Array<Set<String>>): PartStyle {
            val radius = book.dpOf(style["radius"])
            // `full` is a pill, whichever tier says it: `sys.radius.full` or a shape role that holds the full radius.
            val full = style["radius"]?.let(TokenRef::of) == FULL_RADIUS || radius.value >= FULL_THRESHOLD
            val content = book.colorOfToken(style["content"])
            val type = book.textOf(style["type"])
            val paddingY = orZero(book.dpOf(style["paddingY"]))
            return PartStyle(
                _background = book.colorOfToken(style["background"]),
                _content = content,
                _border = book.colorOfToken(style["border"]),
                _focusRing = book.colorOfToken(style["focusRing"]),
                _overlay = book.colorOfToken(style["overlay"]),
                _radius = radius,
                _shape = when {
                    radius == Dp.Unspecified -> RectangleShape
                    full -> CircleShape
                    else -> RoundedCornerShape(radius)
                },
                _corner = if (full) CornerSize(50) else CornerSize(orZero(radius)),
                _borderWidth = orZero(book.dpOf(style["borderWidth"])),
                _focusRingWidth = orZero(book.dpOf(style["focusRingWidth"])),
                _width = book.dpOf(style["width"]),
                _height = book.dpOf(style["height"]),
                _minWidth = book.dpOf(style["minWidth"]),
                _minHeight = book.dpOf(style["minHeight"]),
                _paddingX = orZero(book.dpOf(style["paddingX"])),
                _paddingY = paddingY,
                _paddingTop = book.dpOf(style["paddingTop"]).takeOrElse { paddingY },
                _paddingBottom = book.dpOf(style["paddingBottom"]).takeOrElse { paddingY },
                _gap = orZero(book.dpOf(style["gap"])),
                _iconSize = book.dpOf(style["iconSize"]),
                _type = type,
                _text = if (content.isSpecified) type.copy(color = content) else type,
                _opacity = style["opacity"]?.let(book.sys::opacityOf)?.toFloat(),
                _alpha = alpha,
                _elevation = book.elevationOf(style["elevation"]),
                _motion = book.motionOfToken(style["motion"]),
                origin = origin,
                written = written,
                refs = style,
            )
        }
    }
}

/**
 * The part's fill and border in [shape], clipped to it: what a drawer that isn't Material's paints a
 * container with. [edged] false draws the fill alone, no border (a toned Card's: the tone replaces the
 * variant's fill and its edge).
 */
fun Modifier.partSurface(style: PartStyle, shape: Shape = style.shape, fill: Color = style.background, edged: Boolean = true): Modifier {
    val clipped = clip(shape).background(fill.takeUnlessUnspecified(), shape)
    return if (edged && style.hasBorder) clipped.border(style.borderWidth, style.border, shape) else clipped
}

private fun Color.takeUnlessUnspecified(): Color = if (isSpecified) this else Color.Transparent

/**
 * The part's own size (renderer-parity, the contract's honoured `width`, `height`, `minWidth` and
 * `minHeight`): a fixed width or height where the recipe holds one, and its least size otherwise. An
 * unset value leaves that axis to the content and the parent. A part with a fixed size also says so
 * to a stretching parent ([com.orchel.catalog.g1.ownSize]).
 */
fun Modifier.partSize(style: PartStyle): Modifier {
    val w = style.width
    val h = style.height
    val sized = when {
        w.isSpecified && h.isSpecified -> size(w, h)
        w.isSpecified -> width(w)
        h.isSpecified -> height(h)
        else -> this
    }
    val least = sized.defaultMinSize(minWidth = style.minWidth, minHeight = style.minHeight)
    return least.ownSize(width = w.isSpecified, height = h.isSpecified)
}

/**
 * A part's height with its floor (renderer-parity): its `height` where the recipe holds one, and never
 * under its `minHeight`, the touch floor; either alone where the other is unset.
 */
val PartStyle.heightWithFloor: Dp get() {
    val h = height
    val floor = minHeight
    return when {
        h.isUnspecified -> floor
        floor.isSpecified && floor > h -> floor
        else -> h
    }
}

/**
 * Which recipe `part.property` pairs the drawers read (renderer-parity, the contract's honoured pairs):
 * while [recorder] is set, every read of a [PartStyle] value calls it with `Component.part`, the
 * property and the properties the recipe writes on that part, and for a part read on details
 * (`part("value", "Compact")`) with `Component.valueCompact` too. Null, as it always is outside a
 * test, a read costs one field check. `HonouredPartsJvmTest`
 * draws the galleries with a recorder and fails on a listed pair a drawer leaves unread.
 */
object PartReads {
    @Volatile
    var recorder: ((part: String, property: String, written: Set<String>) -> Unit)? = null
}
