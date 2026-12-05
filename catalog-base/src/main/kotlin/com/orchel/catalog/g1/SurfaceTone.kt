package com.orchel.catalog.g1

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
class ContainerLook(val tone: ToneColors?, val padding: StackPadding?, val shape: BoxShape?) {
    val plain: Boolean get() = tone == null && padding == null && shape == null

    /** [component]'s container part on the look's details: its padding and radius. */
    @Composable
    fun modifier(component: String): Modifier {
        if (plain) return Modifier
        val part = recipe(component).part("container", padding?.detail.orEmpty(), shape?.detail.orEmpty())
        val clipped = if (shape != null) Modifier.clip(part.shape) else Modifier
        val filled = if (tone != null) clipped.background(tone.fill, part.shape) else clipped
        return if (padding != null) filled.padding(horizontal = part.paddingX, vertical = part.paddingY) else filled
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
        /** The look [properties] write: `tone`, `padding` and, for a Box, `shape`. */
        @Composable
        fun of(properties: A2uiComponentProperties, shape: StaticA2uiProperty<String>? = null): ContainerLook = ContainerLook(
            tone = surfaceTone(properties.get(ToneProperty)),
            padding = properties.get(StackPaddingProperty)?.let { wire -> StackPadding.entries.firstOrNull { it.wire == wire } },
            shape = (if (shape != null) properties.get(shape) else null)?.let { wire -> BoxShape.entries.firstOrNull { it.wire == wire } },
        )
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
