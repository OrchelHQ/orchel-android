package com.orchel.catalog.g1

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape

import com.orchel.catalog.PartLook
import com.orchel.catalog.ref
import com.orchel.catalog.paddingSources
import com.orchel.catalog.reportLooks
import androidx.compose.ui.unit.isSpecified

import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiProperty
import androidx.a2ui.compose.runtime.StaticA2uiProperty
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import com.orchel.catalog.LocalOrchelContentColor
import com.orchel.catalog.LocalRecipes
import com.orchel.catalog.ToneColors
import com.orchel.catalog.recipe

/*
 * A container's look (catalog-range), shared by every pack: `tone` on Box, Row, Column and Card (a
 * fill from the pack's `tones`, text and icons inside taking its content colours), `padding` on the
 * stacks (a step of the stack scale), and `shape` on Box (corners from the pack's radii, the content
 * clipped to them). Every value is the recipe's or the pack's `tones`; nothing here is a literal.
 */

/**
 * The surface tone a text or icon is drawn on: set by a toned Box, Row, Column or Card around its
 * children, cleared by a Card without one (it draws its own surface). Text and Icon take
 * [ToneColors.forText] of their own text tone from it in place of the recipe's colour; a control's
 * label (a Button's) keeps the control's.
 */
val LocalSurfaceTone = compositionLocalOf<ToneColors?> { null }

/** The catalog's `$defs.SurfaceTone`, `default` (no fill) first. */
val SurfaceToneNames: List<String> = listOf(
    "default", "weak", "brand", "brandContainer", "inverse", "neutral", "info", "error", "warning", "away", "success", "feature", "verified", "highlighted", "stable",
)

/** `tone` on Box, Row, Column and Card. */
val ToneProperty = A2uiProperty.stringEnum("tone", SurfaceToneNames, false, "A fill from the pack's tones; text and icons inside take its content colours.")

/** `padding` on Box, Row and Column: a step of the stack scale; [detail] names its part detail (`containerPaddingSmall`). */
enum class StackPadding(override val wire: String, val detail: String) : Wire {
    None("none", "PaddingNone"), XSmall("xsmall", "PaddingXsmall"), Small("small", "PaddingSmall"), Medium("medium", "PaddingMedium"), Large("large", "PaddingLarge"),
}

/** `Box.shape`: corners from the pack's radii; [detail] names its part detail (`containerShapeFull`). */
enum class BoxShape(override val wire: String, val detail: String) : Wire {
    None("none", "ShapeNone"), Small("small", "ShapeSmall"), Medium("medium", "ShapeMedium"), Large("large", "ShapeLarge"), Full("full", "ShapeFull"),
}

/** `fill` on Box and Card (catalog-reach): the tone's flat fill, or its gradient to `fillEnd`. */
enum class SurfaceFill(override val wire: String) : Wire { Flat("flat"), Gradient("gradient") }

/** `bleed` on Box and Card (catalog-reach): inside the page margin, or out to the window's edges. */
enum class SurfaceBleed(override val wire: String) : Wire { None("none"), Edges("edges") }

/** `corners` on Box and Card (catalog-reach): which corners take the surface's radius. */
enum class SurfaceCorners(override val wire: String) : Wire { All("all"), Top("top"), Bottom("bottom") }

/** `fill` on Box and Card. */
val FillProperty = A2uiProperty.stringEnum("fill", SurfaceFill.entries.map { it.wire }, false, "gradient draws the tone's fill to its fillEnd at the pack's angle; flat by default.")

/** `bleed` on Box and Card. */
val BleedProperty = A2uiProperty.stringEnum("bleed", SurfaceBleed.entries.map { it.wire }, false, "edges reaches the window's edges; only a direct child of the body's top Column.")

/** `corners` on Box and Card. */
val CornersProperty = A2uiProperty.stringEnum("corners", SurfaceCorners.entries.map { it.wire }, false, "Which corners take the radius: all, top or bottom.")

/**
 * What a Box or Card reaches beyond its tone (catalog-reach): its [gradient] (null draws the tone flat),
 * the [corners] its radius rounds, and the [edges] it bleeds to (null: inside the page margin).
 */
class SurfaceReach(val gradient: Brush?, val corners: SurfaceCorners, val edges: EdgeBleed?) {
    companion object {
        val NONE = SurfaceReach(null, SurfaceCorners.All, null)

        /**
         * The reach [properties] write on a surface of [tone], drawn with [modifier] (the one its parent
         * handed it, which carries the body's top Column's mark when it may bleed): absent, the renderer
         * contract's defaults.
         */
        @Composable
        fun of(properties: A2uiComponentProperties, tone: ToneColors?, modifier: Modifier, defaultFill: SurfaceFill, defaultBleed: SurfaceBleed, defaultCorners: SurfaceCorners): SurfaceReach {
            val fill = SurfaceFill.entries.firstOrNull { it.wire == properties.get(FillProperty) } ?: defaultFill
            val bleed = SurfaceBleed.entries.firstOrNull { it.wire == properties.get(BleedProperty) } ?: defaultBleed
            val corners = SurfaceCorners.entries.firstOrNull { it.wire == properties.get(CornersProperty) } ?: defaultCorners
            return SurfaceReach(
                gradient = toneGradient(tone, fill),
                corners = corners,
                edges = if (bleed == SurfaceBleed.Edges) modifier.edgeBleed() else null,
            )
        }
    }
}

/** The tone's gradient for `fill: gradient` (catalog-reach): its fill to its `fillEnd` at the pack's angle; null when flat or the tone has no end. */
@Composable
@ReadOnlyComposable
fun toneGradient(tone: ToneColors?, fill: SurfaceFill): Brush? {
    if (fill != SurfaceFill.Gradient) return null
    val end = tone?.fillEnd ?: return null
    return AngledGradient(tone.fill, end, LocalRecipes.current.gradientAngle)
}

/**
 * A two-stop linear gradient from [from] to [to] across the shape it fills, at [degrees] clockwise from
 * left to right (the pack's `gradientAngle`: 0 runs left to right, 90 top to bottom), its line through
 * the centre and long enough that both corners on it take the end colours.
 */
class AngledGradient(val from: Color, val to: Color, val degrees: Int) : ShaderBrush() {
    override fun createShader(size: Size): Shader {
        val radians = Math.toRadians(degrees.toDouble())
        val dx = kotlin.math.cos(radians).toFloat()
        val dy = kotlin.math.sin(radians).toFloat()
        val half = (kotlin.math.abs(size.width * dx) + kotlin.math.abs(size.height * dy)) / 2
        val centre = Offset(size.width / 2, size.height / 2)
        return LinearGradientShader(centre - Offset(dx * half, dy * half), centre + Offset(dx * half, dy * half), listOf(from, to))
    }

    override fun equals(other: Any?): Boolean = other is AngledGradient && other.from == from && other.to == to && other.degrees == degrees
    override fun hashCode(): Int = (from.hashCode() * 31 + to.hashCode()) * 31 + degrees
}

/** [this] shape with only [corners] rounded (catalog-reach): a rounded shape loses the other side's radius; any other shape stays. */
fun Shape.withCorners(corners: SurfaceCorners): Shape {
    if (corners == SurfaceCorners.All || this !is CornerBasedShape) return this
    val square = CornerSize(0)
    return if (corners == SurfaceCorners.Top) copy(bottomStart = square, bottomEnd = square) else copy(topStart = square, topEnd = square)
}

/** `padding` on Box, Row and Column. */
val StackPaddingProperty = A2uiProperty.stringEnum("padding", StackPadding.entries.map { it.wire }, false, "Inner space from the pack's stack scale.")

/** The pack's surface tone [name] in the appearance in effect; null for `default`, none or a name the pack lacks. */
@Composable
@ReadOnlyComposable
fun surfaceTone(name: String?): ToneColors? = LocalRecipes.current.tone(name)

/**
 * The look a Box, Row or Column draws round its children: [tone]'s fill, in the shape [shape] gives
 * (clipping the content to it), and [padding] inside. [Content] provides the tone's colours to what
 * is inside; a toned or padded container's children draw on no gutter, as a Card's do.
 */
class ContainerLook(val tone: ToneColors?, val padding: StackPadding?, val shape: BoxShape?, val reach: SurfaceReach = SurfaceReach.NONE) {
    val plain: Boolean get() = tone == null && padding == null && shape == null && reach.edges == null

    /**
     * [component]'s container part on the look's details: its padding and radius; for a Box (catalog-reach)
     * its gradient, its rounded [SurfaceReach.corners] and its reach to the window's edges, its content
     * back on the page margin and out of the status bar.
     */
    @Composable
    fun modifier(component: String): Modifier {
        if (plain) return Modifier
        val part = recipe(component).part("container", padding?.detail.orEmpty(), shape?.detail.orEmpty())
        val edges = reach.edges
        // Read only when drawn (a padded, untoned Row or Column reads no radius).
        val surfaceShape by lazy { if (shape != null) part.shape.withCorners(reach.corners) else part.shape }
        val reached = if (edges != null) Modifier.reachEdges(edges) else Modifier
        val clipped = if (shape != null) reached.clip(surfaceShape) else reached
        val gradient = reach.gradient
        val filled = when {
            tone != null && gradient != null -> clipped.background(gradient, surfaceShape)
            tone != null -> clipped.background(tone.fill, surfaceShape)
            else -> clipped
        }.then(if (edges != null) Modifier.edgeBleedPadding(edges) else Modifier)
        val reported = filled.reportLooks {
            listOf(
                PartLook(
                    part = "container",
                    fill = tone?.fill,
                    ink = tone?.content,
                    radius = if (shape != null) part.radius.takeIf { it.isSpecified } else null,
                    padding = if (padding != null) listOf(part.paddingY, part.paddingX, part.paddingY, part.paddingX) else null,
                    source = buildMap {
                        if (tone != null) { put("fill", if (gradient != null) "tones.${tone.name}.fill+fillEnd" else "tones.${tone.name}.fill"); put("ink", "tones.${tone.name}.content") }
                        if (shape != null && part.radius.isSpecified) part.ref("radius")?.let { put("radius", it) }
                        if (padding != null) putAll(part.paddingSources())
                    },
                ),
            )
        }
        return if (padding != null) reported.padding(horizontal = part.paddingX, vertical = part.paddingY) else reported
    }

    /** [content] with the tone's colours provided, and no gutter when the container draws a surface or an inset of its own. */
    @Composable
    fun Content(content: @Composable () -> Unit) {
        if (plain) return content()
        val inner: @Composable () -> Unit = { if (tone != null || padding != null) NoGutter(content) else content() }
        if (tone == null) return inner()
        CompositionLocalProvider(LocalSurfaceTone provides tone, LocalOrchelContentColor provides tone.content, content = inner)
    }

    companion object {
        /**
         * The look [properties] write: `tone`, `padding` and, for a Box, `shape`; absent, the renderer
         * contract's [defaultPadding] and [defaultShape] ([Defaults], none in the contract).
         */
        @Composable
        fun of(
            properties: A2uiComponentProperties,
            defaultPadding: StackPadding?,
            shape: StaticA2uiProperty<String>? = null,
            defaultShape: BoxShape? = null,
            reach: @Composable (ToneColors?) -> SurfaceReach = { SurfaceReach.NONE },
        ): ContainerLook {
            val tone = surfaceTone(properties.get(ToneProperty))
            return ContainerLook(
                tone = tone,
                padding = properties.get(StackPaddingProperty)?.let { wire -> StackPadding.entries.firstOrNull { it.wire == wire } } ?: defaultPadding,
                shape = (if (shape != null) properties.get(shape) else null)?.let { wire -> BoxShape.entries.firstOrNull { it.wire == wire } } ?: defaultShape,
                reach = reach(tone),
            )
        }
    }
}

/**
 * The colour a text or glyph of [textTone] takes where it is drawn: on a toned surface the tone's
 * ([ToneColors.forText]), else [own] (its recipe's), else [fallback]. A control's label is never toned.
 */
@Composable
@ReadOnlyComposable
fun tonedContent(textTone: String?, own: Color, fallback: Color): Color =
    LocalSurfaceTone.current?.forText(textTone) ?: if (own.isSpecified) own else fallback
