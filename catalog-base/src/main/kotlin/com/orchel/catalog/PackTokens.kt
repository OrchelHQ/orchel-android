package com.orchel.catalog

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orchel.core.pack.PackElevation
import com.orchel.core.pack.PackMotionPreset
import com.orchel.core.pack.PackShadowLayer
import com.orchel.core.pack.PackTextStyle
import com.orchel.core.pack.PackTypeStep
import com.orchel.core.pack.ResolvedPack
import com.orchel.core.pack.SystemTokens
import com.orchel.core.pack.typeOf
import com.orchel.core.profile.BaseProfile
import kotlin.math.PI
import kotlin.math.pow

/*
 * A resolved pack's values as Compose types, read once per pack at activation (style-packs). Each
 * value is validated by core before it gets here.
 */

/** [text], `#RRGGBBAA`, as a colour. */
internal fun colorOf(text: String): Color {
    val rgba = text.substring(1).toLong(16)
    return Color(((rgba and 0xFF) shl 24) or (rgba ushr 8))
}

private fun Map<String, String>.role(name: String): Color = colorOf(getValue(name))

private fun Map<String, String>.status(family: String) = OrchelStatusFamily(
    fill = role("status.$family.fill"),
    onFill = role("status.$family.onFill"),
    container = role("status.$family.container"),
    containerStrong = role("status.$family.containerStrong"),
    onContainer = role("status.$family.onContainer"),
)

/** One appearance's roles (dotted paths, as [com.orchel.core.pack.PackColors.roles] reads them) in their groups. */
private fun colorsOf(roles: Map<String, String>) = OrchelColors(
    surface = OrchelColorsSurface(
        page = roles.role("surface.page"),
        base = roles.role("surface.base"),
        weak = roles.role("surface.weak"),
        strong = roles.role("surface.strong"),
        raised = roles.role("surface.raised"),
        groupedCanvas = roles.role("surface.groupedCanvas"),
        groupedCell = roles.role("surface.groupedCell"),
        inverse = roles.role("surface.inverse"),
        inversePressed = roles.role("surface.inversePressed"),
        scrim = roles.role("surface.scrim"),
        media = roles.role("surface.media"),
    ),
    text = OrchelColorsText(
        strong = roles.role("text.strong"),
        sub = roles.role("text.sub"),
        muted = roles.role("text.muted"),
        disabled = roles.role("text.disabled"),
        onInverse = roles.role("text.onInverse"),
        onMedia = roles.role("text.onMedia"),
    ),
    border = OrchelColorsBorder(
        divider = roles.role("border.divider"),
        soft = roles.role("border.soft"),
        control = roles.role("border.control"),
        strong = roles.role("border.strong"),
    ),
    brand = OrchelColorsBrand(
        fill = roles.role("brand.fill"),
        onFill = roles.role("brand.onFill"),
        pressed = roles.role("brand.pressed"),
        text = roles.role("brand.text"),
        container = roles.role("brand.container"),
        containerStrong = roles.role("brand.containerStrong"),
        onContainer = roles.role("brand.onContainer"),
        tint = roles.role("brand.tint"),
        tintPressed = roles.role("brand.tintPressed"),
    ),
    status = OrchelColorsStatus(
        neutral = roles.status("neutral"),
        info = roles.status("info"),
        error = OrchelErrorFamily(
            fill = roles.role("status.error.fill"),
            onFill = roles.role("status.error.onFill"),
            container = roles.role("status.error.container"),
            containerStrong = roles.role("status.error.containerStrong"),
            onContainer = roles.role("status.error.onContainer"),
            pressed = roles.role("status.error.pressed"),
            text = roles.role("status.error.text"),
        ),
        warning = roles.status("warning"),
        away = roles.status("away"),
        success = roles.status("success"),
        feature = roles.status("feature"),
        verified = roles.status("verified"),
        highlighted = roles.status("highlighted"),
        stable = roles.status("stable"),
    ),
    chart = OrchelColorsChart(
        series1 = roles.role("chart.series1"),
        series2 = roles.role("chart.series2"),
        series3 = roles.role("chart.series3"),
        series4 = roles.role("chart.series4"),
        muted = roles.role("chart.muted"),
        soft = roles.role("chart.soft"),
    ),
    rating = roles.role("rating"),
    avatar = OrchelColorsAvatar(
        color1 = roles.avatar(1), color2 = roles.avatar(2), color3 = roles.avatar(3), color4 = roles.avatar(4),
        color5 = roles.avatar(5), color6 = roles.avatar(6), color7 = roles.avatar(7), color8 = roles.avatar(8),
        color9 = roles.avatar(9), color10 = roles.avatar(10), color11 = roles.avatar(11), color12 = roles.avatar(12),
    ),
)

/** reach-fit: the avatar palette's role `avatar.<n>`, when the pack names it. */
private fun Map<String, String>.avatar(n: Int): OrchelAvatarColors? {
    val fill = get("avatar.$n.fill") ?: return null
    val content = get("avatar.$n.content") ?: return null
    return OrchelAvatarColors(colorOf(fill), colorOf(content))
}

private val genericFamilies = mapOf(
    "sans-serif" to FontFamily.SansSerif,
    "serif" to FontFamily.Serif,
    "monospace" to FontFamily.Monospace,
    "cursive" to FontFamily.Cursive,
)

/**
 * The pack's [names], by preference (font-set, project-fonts). Each name is a family this binary
 * carries, else the project's own ([ProjectFonts], from the store build's assets), else one the host
 * registered ([OrchelFonts]), else an optional device font; one that is missing falls back to the
 * next, then to the system's, and nothing fails. A generic name ends the list. A font file never
 * ships in a bundle. Read once per pack, with its tokens and recipes, so each style's family is built
 * once; which project file draws is decided when the text draws, so this reads no file.
 *
 * [italic] (census-batch-2) adds each family's italic faces where it has them: the project's italic
 * entries of the family's name (a carried family's too, the compiled set being upright; a project
 * italic of a family with none draws its upright project file, claiming italic, so nothing slants
 * it), a registered or device font's italic. Each italic list ends in the family's own upright files
 * claiming italic: Compose's matcher keeps to the style asked for, and a list of italic faces that all
 * fail to load would draw the platform's default italic. A family with no italic face so draws
 * upright: the text style asks for no synthesised slant
 * ([com.orchel.catalog.style.styledTextStyle]), and the design check refuses italic in such a family.
 *
 * [size] (text-conformance) is the text's size: a family with an optical size axis (Inter, Fraunces, a
 * project's own) draws at it, its letters cut for the size they are read at, as the canvas and iOS draw
 * it. The size as written, not scaled by the person's text size, so words keep their proportions as they
 * grow. Null, or a family held at one optical size ("Inter Display"), changes nothing.
 */
internal fun fontFamilyOf(names: List<String>, weight: FontWeight, italic: Boolean = false, size: Float? = null): FontFamily {
    val named = names.takeWhile { it !in genericFamilies }
    if (named.isEmpty()) return genericFamilies[names.firstOrNull()] ?: FontFamily.Default
    return FontFamily(named.flatMap { fontsOf(it, weight, italic, size) })
}

private fun fontsOf(name: String, weight: FontWeight, italic: Boolean = false, size: Float? = null): List<Font> {
    carriedFontResources[name]?.let { resource ->
        val carried = BaseProfile.fonts.getValue(name)
        val axes = if (size != null && name in opticalFamilies) mapOf(OPTICAL_SIZE to size) + carried.axes else carried.axes
        val upright = compiledFonts(resource, weight, carried.minWeight..carried.maxWeight, axes)
        // Its italic is a project entry of the carried family's name (census-batch-2: the compiled set is upright),
        // then its upright files claiming italic, so a family with no italic draws upright and never the platform's italic.
        val slanted = if (italic) {
            weightsFor(weight).map { ProjectFont(name, FontWeight(it), FontStyle.Italic, size) } +
                compiledFonts(resource, weight, carried.minWeight..carried.maxWeight, axes, FontStyle.Italic)
        } else {
            emptyList()
        }
        return slanted + upright
    }
    // The project's file first, so a host registering the same name never draws over it (project-fonts, decision 5).
    val project = weightsFor(weight).map { ProjectFont(name, FontWeight(it), size = size) }
    val projectItalic = if (italic) weightsFor(weight).map { ProjectFont(name, FontWeight(it), FontStyle.Italic, size) } else emptyList()
    OrchelFonts.resourceOf(name)?.let {
        // A file with no such axis ignores it.
        val axes = if (size != null) mapOf(OPTICAL_SIZE to size) else emptyMap()
        val claimed = if (italic) compiledFonts(it, weight, FULL_WEIGHT_AXIS, axes, FontStyle.Italic) else emptyList()
        return projectItalic + claimed + project + compiledFonts(it, weight, FULL_WEIGHT_AXIS, axes)
    }
    val device = if (italic) listOf(Font(DeviceFontFamilyName(name), weight, FontStyle.Italic)) else emptyList()
    return projectItalic + project + device + Font(DeviceFontFamilyName(name), weight)
}


/** [weight] and each hundred: a drawer's change of weight then finds a font of the same name at it. */
private fun weightsFor(weight: FontWeight): List<Int> = (listOf(weight.weight) + WEIGHT_STOPS).distinct()

private val FULL_WEIGHT_AXIS = 1..1000

/** The optical size axis's tag. */
internal const val OPTICAL_SIZE = "opsz"

/** The carried families whose file has the axis (held to the files by FontSetTest). */
internal val opticalFamilies = setOf("Inter", "Inter Display", "Fraunces")

/** What a drawer can ask of a style it was given: `copy(fontWeight = ...)`, for a heading cell or a current step. */
private val WEIGHT_STOPS = (100..1000 step 100).toList()

/**
 * One compiled file at [weight] and at each hundred, so a drawer's change of weight draws the real
 * instance and not a synthesised bold. A [Font] says the weight it was asked for, which keeps
 * Compose from synthesising when the axis, clamped to [axis], stops short of it. Only the instance
 * drawn is loaded. [fixed] holds the file's other axes at the value the family is named for: "Inter
 * Display" is the Inter file at an optical size of 32 (design-foundations). OptionalLocal because a resource that fails to load moves on to the next name
 * where Blocking would throw into the draw.
 */
private fun compiledFonts(resource: Int, weight: FontWeight, axis: IntRange, fixed: Map<String, Float> = emptyMap(), style: FontStyle = FontStyle.Normal): List<Font> =
    weightsFor(weight).map { requested ->
        Font(
            resId = resource,
            weight = FontWeight(requested),
            style = style,
            loadingStrategy = FontLoadingStrategy.OptionalLocal,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(requested.coerceIn(axis)),
                *fixed.map { (name, value) -> FontVariation.Setting(name, value) }.toTypedArray(),
            ),
        )
    }

/**
 * [this] over [base], which keeps what a pack does not set (Material's line-height style, for its drawers),
 * its line-height style made to hold the line height where the font is taller ([lineHeightStyleOf]).
 */
internal fun PackTextStyle.toTextStyle(base: TextStyle): TextStyle {
    val weight = FontWeight(fontWeight)
    return base.copy(
        fontFamily = fontFamilyOf(fontFamily, weight, size = fontSize.toFloat()),
        fontSize = fontSize.sp,
        lineHeight = lineHeight.sp,
        fontWeight = weight,
        letterSpacing = letterSpacing.sp,
        lineHeightStyle = lineHeightStyleOf(base.lineHeightStyle, fontFamily, fontSize, lineHeight),
    )
}

private fun Map<String, Double>.dp(name: String) = getValue(name).toFloat().dp

private fun motionOf(preset: PackMotionPreset) = OrchelMotionPreset(
    duration = preset.duration.toFloat(),
    easing = preset.easing.map { it.toFloat() },
    spring = preset.spring?.let { OrchelSpring(it.response.toFloat(), it.damping.toFloat()) },
)

/** The stiffness a spring's response means: the response is the undamped period, 2π/√stiffness. */
internal fun OrchelSpring.stiffness(): Float = ((2 * PI) / (response / 1000.0)).pow(2).toFloat()

/** The preset's easing as a Compose curve. */
val OrchelMotionPreset.curve: Easing get() = CubicBezierEasing(easing[0], easing[1], easing[2], easing[3])

/**
 * The preset as an animation (brief 4.9): its spring where it has one, so travel settles physically,
 * else its duration on its easing. A duration of 0 is immediate.
 */
fun <T> OrchelMotionPreset.spec(): FiniteAnimationSpec<T> {
    val spring = spring
    return when {
        duration <= 0f -> snap()
        spring != null -> spring(dampingRatio = spring.damping.coerceAtLeast(0.01f), stiffness = spring.stiffness())
        else -> tween(durationMillis = duration.toInt(), easing = curve)
    }
}

/** The preset as a tween on its duration and easing, for what animates a value rather than travel (a fade, a pulse). */
fun <T> OrchelMotionPreset.tweenSpec(): FiniteAnimationSpec<T> =
    if (duration <= 0f) snap() else tween(durationMillis = duration.toInt(), easing = curve)

private fun shadowLayerOf(layer: PackShadowLayer) =
    OrchelShadowLayer(layer.x.toFloat().dp, layer.y.toFloat().dp, layer.blur.toFloat().dp, layer.spread.toFloat().dp, colorOf(layer.color))

/** An elevation role as a token: its level in dp, or its layers. */
internal fun elevationTokenOf(elevation: PackElevation?): OrchelElevationToken {
    if (elevation == null) return NO_ELEVATION
    val level = elevation.level
    return if (level != null) OrchelElevationToken(level.toFloat().dp, emptyList()) else OrchelElevationToken(null, elevation.layers.map(::shadowLayerOf))
}

/** No elevation: level 0, no layers. */
val NO_ELEVATION = OrchelElevationToken(0.dp, emptyList())

/** The step [name] of the scale: its weights over [base], `bold` where the pack holds it (type-step-styles). */
private fun stepOf(step: PackTypeStep, base: TextStyle) =
    OrchelTypeStep(step.regular.toTextStyle(base), step.emphasized.toTextStyle(base), step.bold?.toTextStyle(base))

/** The tokens [pack] holds, its text styles laid over [textBase]. */
internal fun tokensOf(pack: ResolvedPack, textBase: TextStyle): OrchelTokens {
    val sys: SystemTokens = pack.sys
    fun type(name: String) = stepOf(sys.type.getValue(name), textBase)
    fun elevation(role: String) = elevationTokenOf(sys.elevations[role])
    fun motion(preset: String) = motionOf(sys.motion.getValue(preset))
    return OrchelTokens(
        light = colorsOf(sys.color.lightRoles),
        dark = colorsOf(sys.color.darkRoles),
        type = OrchelTypeScale(
            type2xs = type("2xs"), xs = type("xs"), sm = type("sm"), base = type("base"), lg = type("lg"), xl = type("xl"),
            type2xl = type("2xl"), type3xl = type("3xl"), type4xl = type("4xl"), type5xl = type("5xl"), type6xl = type("6xl"),
        ),
        space = sys.space.let {
            OrchelSpace(
                it.dp("0"), it.dp("012"), it.dp("025"), it.dp("050"), it.dp("075"), it.dp("100"), it.dp("125"), it.dp("150"),
                it.dp("200"), it.dp("250"), it.dp("300"), it.dp("350"), it.dp("400"), it.dp("450"), it.dp("500"), it.dp("550"),
                it.dp("600"), it.dp("700"), it.dp("800"), it.dp("1000"), it.dp("1200"), it.dp("1500"), it.dp("1600"), it.dp("2000"),
            )
        },
        radius = sys.radius.let {
            OrchelRadii(
                it.dp("0"), it.dp("025"), it.dp("050"), it.dp("100"), it.dp("150"), it.dp("200"),
                it.dp("300"), it.dp("400"), it.dp("500"), it.dp("600"), it.dp("full"),
            )
        },
        shape = sys.shape.let {
            OrchelShapes(
                control = it.dp("control"), chip = it.dp("chip"), selection = it.dp("selection"), tile = it.dp("tile"), inner = it.dp("inner"),
                container = it.dp("container"), menu = it.dp("menu"), overlay = it.dp("overlay"), overlayLarge = it.dp("overlayLarge"),
            )
        },
        size = sys.sizes.let {
            OrchelSizes(
                control = OrchelSizesControl(it.dp("control.small"), it.dp("control.medium"), it.dp("control.large")),
                target = it.dp("target"),
                icon = OrchelSizesIcon(it.dp("icon.small"), it.dp("icon.medium"), it.dp("icon.large"), it.dp("icon.xlarge")),
                avatar = OrchelSizesAvatar(it.dp("avatar.small"), it.dp("avatar.medium"), it.dp("avatar.large"), it.dp("avatar.xlarge")),
                stroke = OrchelSizesStroke(it.dp("stroke.hairline"), it.dp("stroke.strong"), it.dp("stroke.focus")),
                indicator = OrchelSizesIndicator(it.dp("indicator.dot"), it.dp("indicator.badge"), it.dp("indicator.pill")),
            )
        },
        opacity = sys.opacity.let {
            OrchelOpacity(
                disabled = it.getValue("disabled").toFloat(),
                pressed = it.getValue("pressed").toFloat(),
                focused = it.getValue("focused").toFloat(),
                dragged = it.getValue("dragged").toFloat(),
                selection = it.getValue("selection").toFloat(),
                area = it.getValue("area").toFloat(),
            )
        },
        elevation = OrchelElevation(
            elevation("level0"), elevation("level1"), elevation("level2"), elevation("level3"),
            elevation("level4"), elevation("level5"), elevation("level6"), elevation("edge"),
        ),
        motion = OrchelMotion(
            sheetEnter = motion("sheetEnter"), sheetExit = motion("sheetExit"), dialogEnter = motion("dialogEnter"),
            toastEnter = motion("toastEnter"), toggle = motion("toggle"), pagePush = motion("pagePush"), skeletonPulse = motion("skeletonPulse"),
        ),
        layout = sys.layouts.let {
            OrchelLayout(
                gutter = it.dp("gutter"),
                gutterWide = it.dp("gutterWide"),
                stack = OrchelLayoutStack(it.dp("stack.xsmall"), it.dp("stack.small"), it.dp("stack.medium"), it.dp("stack.large"), it.dp("stack.xlarge")),
                inset = OrchelLayoutInset(it.dp("inset.container"), it.dp("inset.media"), it.dp("inset.overlay"), it.dp("inset.menu")),
                row = OrchelLayoutRow(it.dp("row.minHeight"), it.dp("row.paddingY"), it.dp("row.gap")),
                bar = OrchelLayoutBar(it.dp("bar.top"), it.dp("bar.bottom")),
                floatClearance = it.dp("floatClearance"),
                contentWidth = it.dp("contentWidth"),
                minItemWidth = it.dp("minItemWidth"),
                listPane = it.dp("listPane"),
                supportingPane = it.dp("supportingPane"),
            )
        },
        comp = OrchelComponentDimensions(pack.comp.mapValues { it.value.toFloat().dp }),
        wire = wireTypeOf(pack, textBase),
    )
}

/** The brief's style for each wire name (4.5), where a pack's Text recipe names none. */
private val WIRE_DEFAULTS = mapOf(
    "h1" to "sys.type.3xl.emphasized", "h2" to "sys.type.2xl.emphasized", "h3" to "sys.type.xl.emphasized",
    "h4" to "sys.type.lg.emphasized", "h5" to "sys.type.base.emphasized", "body" to "sys.type.base.regular",
    "bodySmall" to "sys.type.sm.regular", "caption" to "sys.type.xs.regular", "labelLarge" to "sys.type.base.emphasized",
    "label" to "sys.type.sm.emphasized", "labelSmall" to "sys.type.xs.emphasized",
)

private fun wireTypeOf(pack: ResolvedPack, textBase: TextStyle): OrchelWireType {
    val variants = pack.recipes["Text"]?.variants.orEmpty()
    fun style(name: String): TextStyle {
        val ref = variants[name]?.parts?.get("label")?.get("type") ?: WIRE_DEFAULTS.getValue(name)
        return (pack.sys.typeOf(ref) ?: pack.sys.typeOf(WIRE_DEFAULTS.getValue(name)))?.toTextStyle(textBase) ?: textBase
    }
    return OrchelWireType(
        h1 = style("h1"), h2 = style("h2"), h3 = style("h3"), h4 = style("h4"), h5 = style("h5"),
        body = style("body"), bodySmall = style("bodySmall"), caption = style("caption"),
        labelLarge = style("labelLarge"), label = style("label"), labelSmall = style("labelSmall"),
    )
}
