package com.orchel.catalog.orchel.g1

import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.icons.orBlank
import com.orchel.catalog.g1.heroBleed
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.runtime.A2uiProperty
import com.orchel.catalog.g1.ImageLook
import com.orchel.catalog.g1.boundImage
import androidx.a2ui.compose.ui.catalog.A2uiBasicCatalogV1
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.g1.contentScaleOf
import com.orchel.catalog.g1.g1Tag
import com.orchel.catalog.g1.mediaStatus
import com.orchel.catalog.g1.recipeState
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.media.MediaImage
import com.orchel.catalog.media.rememberMediaImage
import com.orchel.catalog.orchel.packShadow
import com.orchel.catalog.recipe
import com.orchel.catalog.PartLook
import com.orchel.catalog.glyphLook
import com.orchel.catalog.reportLooks
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.with
import com.orchel.catalog.unstyled.g1.UnstyledIcon

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Image` (parts `image`, `placeholder`): the picture from the
 * shared media loader, fitted by `fit` in the variant's frame, over the recipe's placeholder while
 * it loads, which shows the `brokenImage` symbol when it fails or is refused. An image named by its
 * description; decorative and hidden without one.
 */
internal object OrchelImage : A2uiBasicCatalogV1.Image {
    override val properties: List<A2uiProperty<*>> get() = ImageLook.properties(super.properties)

    /** Ready with nothing at its path (catalog-gaps): it draws the placeholder rather than waiting. */
    @Composable
    override fun A2uiComponentScope.isReady(properties: A2uiComponentProperties): Boolean = true

    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) = boundImage(this@OrchelImage, properties, modifier)

    @Composable
    override fun A2uiComponentScope.TypedContent(
        url: String,
        description: String?,
        fit: A2uiBasicCatalogV1.Image.Fit,
        variant: A2uiBasicCatalogV1.Image.Variant,
        accessibility: A2uiBasicCatalogV1.AccessibilityAttributes?,
        modifier: Modifier,
    ) {
        val image = rememberMediaImage(url)
        val recipe = recipe("Image", variant.value, setOf(image.status.recipeState))
        val frame = recipe.part("image")
        val placeholder = recipe.part("placeholder")
        val name = description?.takeIf { it.isNotBlank() }
        val look = ImageLook.Local.current
        Box(
            modifier
                .then(heroBleed(variant == A2uiBasicCatalogV1.Image.Variant.Header))
                .testTag(g1Tag("Image"))
                .then(look.frame(frame))
                // The picture's `elevation` in its shape, outside the clip (orchel-drawer-fidelity).
                .packShadow(frame.elevation, frame.shape)
                .clip(frame.shape)
                .reportLooks {
                    val loaded = image.status == MediaImage.Status.LOADED
                    listOfNotNull(
                        frame.surfaceLook("image", fill = null).with(PartLook("image", image = loaded)),
                        if (!loaded) placeholder.surfaceLook("placeholder", shadowed = false).with(placeholder.glyphLook("placeholder", "brokenImage".takeIf { image.status == MediaImage.Status.FAILED || image.status == MediaImage.Status.REFUSED })) else null,
                    )
                }
                .semantics {
                    mediaStatus = image.status
                    if (name != null) {
                        contentDescription = name
                        role = Role.Image
                    } else {
                        hideFromAccessibility()
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (image.status != MediaImage.Status.LOADED) Box(Modifier.fillMaxSize().background(placeholder.background))
            if (image.status == MediaImage.Status.FAILED || image.status == MediaImage.Status.REFUSED) {
                UnstyledIcon(catalogIcon(iconRole("brokenImage"), placeholder.iconSize).orBlank(), contentDescription = null, tint = placeholder.content, modifier = Modifier.size(placeholder.iconSize))
            }
            image.painter?.let { Image(it, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = contentScaleOf(fit), alpha = look.alpha(recipe), colorFilter = look.filter) }
            look.Scrim(this, recipe)
        }
    }
}
