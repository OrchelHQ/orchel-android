package com.orchel.catalog

import androidx.compose.animation.core.snap
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.takeOrElse
import com.orchel.catalog.unstyled.ColoredIndication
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
        pack.tones.mapValues { (_, tone) -> ToneColors(colorOfToken(tone.fill), colorOfToken(tone.content), colorOfToken(tone.contentSub)) }
    }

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
class ToneColors(val fill: Color, val content: Color, val contentSub: Color) {
    /** The colour a text or icon of text tone [textTone] (`Text.tone`'s wire value; null for none) takes on this tone. */
    fun forText(textTone: String?): Color = if (textTone in SurfaceTones.QUIET_TEXT_TONES) contentSub else content
}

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
        PartStyle.of(book, resolved.part(name), alpha)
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
            PartStyle.of(book, resolved.part(name, details.toList()), alpha)
        }
    }

    /** Whether this recipe holds the part or detail [name] itself, such as `labelSmBold` (type-step-styles). */
    fun holds(name: String): Boolean = resolved.holds(name)

    /** This recipe with [state] active as well, such as `focused` for a focus ring's colour and width. */
    fun with(state: String): Recipe = extended.getOrPut(state) { book.recipe(component, variant, states + state) }

    /**
     * The overlay a part draws when pressed, focused or dragged: its `overlay` colour at each state's
     * `opacity`, or the system's step for a state its recipe doesn't name. Nothing shows for a part
     * with no `overlay`, nor in a state whose recipe names the part's own colour for it (a pressed fill
     * that is `brand.pressed`; design-foundations): that state is drawn in its colour by [live], with no
     * layer over it. A drawer that isn't Material's passes it as `indication`.
     */
    internal fun indication(name: String, vararg details: String): IndicationNodeFactory =
        indications.getOrPut(name + details.joinToString("") { "|$it" }) { indication(name, part(name, *details).overlay, *details) }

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
    val background: Color,
    val content: Color,
    val border: Color,
    val focusRing: Color,
    val overlay: Color,
    /** `Dp.Unspecified` when unset. Prefer [shape] and [corner], which handle `sys.radius.full`. */
    val radius: Dp,
    /** The part's shape: its radius, a circle for `sys.radius.full`, a rectangle with none. */
    val shape: Shape,
    /** One corner of [shape], for a part whose corners differ. */
    val corner: CornerSize,
    val borderWidth: Dp,
    val focusRingWidth: Dp,
    val width: Dp,
    val height: Dp,
    val minWidth: Dp,
    val minHeight: Dp,
    val paddingX: Dp,
    val paddingY: Dp,
    /** The top padding: `paddingTop` where the recipe gives it, else [paddingY] (core-components). */
    val paddingTop: Dp,
    /** The bottom padding: `paddingBottom` where the recipe gives it, else [paddingY]. */
    val paddingBottom: Dp,
    val gap: Dp,
    val iconSize: Dp,
    val type: TextStyle,
    /** [type] in the part's [content] colour, for `BasicText`. */
    val text: TextStyle,
    /** The token as the recipe holds it: a state's overlay strength, except `disabled`. Null when unset. */
    val opacity: Float?,
    /** The whole part's alpha: `disabled`'s opacity while disabled, otherwise 1. */
    val alpha: Float,
    /** The part's elevation role: shadow layers in a `shadow` pack, a level in a `tonal` one; none when unset. */
    val elevation: OrchelElevationToken,
    /** Null when unset. `.spec()` gives its animation. */
    val motion: OrchelMotionPreset?,
) {
    /** The [elevation]'s level, for Material's components; 0 in a pack that draws shadows. */
    val elevationLevel: Dp get() = elevation.level ?: 0.dp

    /** Whether a [border] will show. */
    val hasBorder: Boolean get() = borderWidth > 0.dp && border.isSpecified && border != Color.Transparent

    internal companion object {
        private val FULL_RADIUS = TokenRef.of("sys.radius.full")

        /** A radius at least this is a pill (`sys.radius.full` is 9999). */
        private const val FULL_THRESHOLD = 999f

        private fun orZero(size: Dp): Dp = if (size == Dp.Unspecified) 0.dp else size

        fun of(book: RecipeBook, style: Map<String, String>, alpha: Float): PartStyle {
            val radius = book.dpOf(style["radius"])
            // `full` is a pill, whichever tier says it: `sys.radius.full` or a shape role that holds the full radius.
            val full = style["radius"]?.let(TokenRef::of) == FULL_RADIUS || radius.value >= FULL_THRESHOLD
            val content = book.colorOfToken(style["content"])
            val type = book.textOf(style["type"])
            val paddingY = orZero(book.dpOf(style["paddingY"]))
            return PartStyle(
                background = book.colorOfToken(style["background"]),
                content = content,
                border = book.colorOfToken(style["border"]),
                focusRing = book.colorOfToken(style["focusRing"]),
                overlay = book.colorOfToken(style["overlay"]),
                radius = radius,
                shape = when {
                    radius == Dp.Unspecified -> RectangleShape
                    full -> CircleShape
                    else -> RoundedCornerShape(radius)
                },
                corner = if (full) CornerSize(50) else CornerSize(orZero(radius)),
                borderWidth = orZero(book.dpOf(style["borderWidth"])),
                focusRingWidth = orZero(book.dpOf(style["focusRingWidth"])),
                width = book.dpOf(style["width"]),
                height = book.dpOf(style["height"]),
                minWidth = book.dpOf(style["minWidth"]),
                minHeight = book.dpOf(style["minHeight"]),
                paddingX = orZero(book.dpOf(style["paddingX"])),
                paddingY = paddingY,
                paddingTop = book.dpOf(style["paddingTop"]).takeOrElse { paddingY },
                paddingBottom = book.dpOf(style["paddingBottom"]).takeOrElse { paddingY },
                gap = orZero(book.dpOf(style["gap"])),
                iconSize = book.dpOf(style["iconSize"]),
                type = type,
                text = if (content.isSpecified) type.copy(color = content) else type,
                opacity = style["opacity"]?.let(book.sys::opacityOf)?.toFloat(),
                alpha = alpha,
                elevation = book.elevationOf(style["elevation"]),
                motion = book.motionOfToken(style["motion"]),
            )
        }
    }
}

/** The part's fill and border in [shape], clipped to it: what a drawer that isn't Material's paints a container with. */
fun Modifier.partSurface(style: PartStyle, shape: Shape = style.shape, fill: Color = style.background): Modifier {
    val clipped = clip(shape).background(fill.takeUnlessUnspecified(), shape)
    return if (style.hasBorder) clipped.border(style.borderWidth, style.border, shape) else clipped
}

private fun Color.takeUnlessUnspecified(): Color = if (isSpecified) this else Color.Transparent
