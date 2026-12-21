package com.orchel.catalog.g1

import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.runtime.A2uiProperty
import androidx.a2ui.compose.ui.catalog.A2uiBasicCatalogV1
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import com.orchel.catalog.LocalOrchelDark
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import com.orchel.catalog.PartStyle
import com.orchel.catalog.Recipe
import com.orchel.catalog.style.StyledImage
import com.orchel.catalog.style.styleObject

/**
 * An `Image` whose `url` may be a path (catalog-gaps), for every pack: AndroidX's own `Image` waits
 * (not ready) while its url resolves to nothing and throws if drawn then, so the packs draw through
 * this instead. A url the path does not yet hold is the empty string, which the media loader refuses
 * like any source off its rule: the placeholder in its failed state, and no request. The loader's
 * rule (an `orchel-asset` name, or https on an exact origin of `media.origins`, no cookie, no referrer,
 * no redirect off the list) stays the only way a request leaves. The catalog-range properties
 * ([ImageLook]) are read here and provided around the typed content.
 */
@Composable
internal fun A2uiComponentScope.boundImage(image: A2uiBasicCatalogV1.Image, properties: A2uiComponentProperties, modifier: Modifier) {
    val companion = A2uiBasicCatalogV1.Image
    // census-batch-3: in the dark appearance the picture is `urlDark` where the Image names one (a drawn effect's dark drawing).
    val dark = LocalOrchelDark.current ?: isSystemInDarkTheme()
    val darkUrl = if (dark && properties.contains(ImageLook.UrlDark)) properties.get(ImageLook.UrlDark)?.takeIf { it.isNotEmpty() } else null
    val url = darkUrl ?: properties.bind(companion.UrlProperty).orEmpty()
    // sdk-style: a styled Image is its box, the picture clipped to its radius over its ground; no variant, aspect or scrim.
    properties.styleObject()?.let { style ->
        val muted = properties.contains(ImageLook.Muted) && properties.bind(ImageLook.Muted) == true
        val fit = contentScaleOf(properties.get(companion.FitProperty) ?: Defaults.imageFit)
        return StyledImage(url, properties.bind(companion.DescriptionProperty), fit, muted, style, modifier)
    }
    val look = ImageLook(
        aspect = properties.get(ImageLook.Aspect)?.let(ImageLook::ratioOf),
        muted = properties.contains(ImageLook.Muted) && properties.bind(ImageLook.Muted) == true,
        scrim = ImageScrim.entries.firstOrNull { it.wire == properties.get(ImageLook.Scrim) } ?: ImageScrim.None,
        variantWritten = properties.get(companion.VariantProperty) != null,
    )
    CompositionLocalProvider(ImageLook.Local provides look) {
        with(image) {
            TypedContent(
                url = url,
                description = properties.bind(companion.DescriptionProperty),
                fit = properties.get(companion.FitProperty) ?: Defaults.imageFit,
                variant = properties.get(companion.VariantProperty) ?: Defaults.imageVariant,
                accessibility = properties.bind(companion.AccessibilityProperty),
                modifier = modifier,
            )
        }
    }
}

/** `Image.scrim` (catalog-range). */
enum class ImageScrim(override val wire: String) : Wire { None("none"), Bottom("bottom"), Full("full") }

/**
 * An Image's catalog-range look, shared by every pack: [aspect] (width over height) fixes the box's
 * shape, `fit` filling it, at the variant's width or, with none written ([variantWritten]) or a variant
 * with no width, the width it is given; [muted] desaturates the picture and dims it to the recipe's
 * `imageMuted` opacity (its description unchanged); [scrim] lays the recipe's `scrim` colour over it, a
 * gradient up from the bottom or over the whole picture, for text placed over it in a Box. AndroidX's
 * typed Image has none of them, so each pack's Image declares them ([properties]) and reads them
 * around its typed content ([Local]), as Divider reads `label`.
 */
class ImageLook(val aspect: Float?, val muted: Boolean, val scrim: ImageScrim, val variantWritten: Boolean) {
    /** The picture's frame: the variant's ([imageFrame]), or with an aspect its width and the aspect's height. */
    fun frame(part: PartStyle): Modifier {
        val ratio = aspect ?: return Modifier.imageFrame(part)
        val own = variantWritten && part.width != Dp.Unspecified
        val width = if (!own) Modifier.fillMaxWidth() else Modifier.width(part.width)
        // Its height is the aspect's, its own; its width is its own where the variant gives one (renderer-parity).
        return Modifier.ownSize(width = own, height = true).then(width).aspectRatio(ratio)
    }

    /** The picture's colour filter: grey when muted. */
    val filter: ColorFilter? get() = if (muted) GREY else null

    /** The picture's alpha: the recipe's `imageMuted` opacity when muted. */
    fun alpha(recipe: Recipe): Float = if (muted) recipe.part("image", "Muted").opacity ?: 1f else 1f

    /** The scrim over the picture, in [recipe]'s `scrim` colour; nothing for `none`. */
    @Composable
    fun Scrim(scope: BoxScope, recipe: Recipe) {
        if (scrim == ImageScrim.None) return
        val color = recipe.part("scrim").background
        val brush = if (scrim == ImageScrim.Full) Brush.verticalGradient(listOf(color, color)) else Brush.verticalGradient(listOf(Color.Transparent, color))
        with(scope) { Box(Modifier.matchParentSize().background(brush).semantics { hideFromAccessibility() }) }
    }

    companion object {
        private val GREY = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

        val Aspect = A2uiProperty.stringEnum("aspect", listOf("1:1", "4:3", "3:2", "16:9", "3:4", "9:16"), false, "Fixes the box's shape; fit fills it.")
        val Muted = A2uiProperty.dynamicBoolean("muted", false, "Desaturated and dimmed; the description is unchanged.")
        val UrlDark = A2uiProperty.string("urlDark", false, "The picture in the dark appearance; absent, `url` in both.")
        val Scrim = A2uiProperty.stringEnum("scrim", ImageScrim.entries.map { it.wire }, false, "A gradient for text placed over the picture: none, bottom or full.")

        /** [declared] with the catalog-range properties added. */
        fun properties(declared: List<A2uiProperty<*>>): List<A2uiProperty<*>> =
            declared.filterNot { it.key in setOf(Aspect.key, Muted.key, Scrim.key, UrlDark.key) } + listOf(Aspect, Muted, Scrim, UrlDark)

        /** `"16:9"` as 16/9; null when it is not two positive whole numbers. */
        fun ratioOf(wire: String): Float? {
            val (w, h) = wire.split(':').takeIf { it.size == 2 }?.map { it.toIntOrNull() ?: return null } ?: return null
            return if (w > 0 && h > 0) w.toFloat() / h else null
        }

        /** The look of the Image being drawn. */
        val Local = compositionLocalOf { ImageLook(null, false, ImageScrim.None, false) }
    }
}
