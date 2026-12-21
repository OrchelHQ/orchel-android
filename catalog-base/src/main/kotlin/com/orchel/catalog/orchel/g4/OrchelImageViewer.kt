package com.orchel.catalog.orchel.g4

import com.orchel.catalog.PartLook
import com.orchel.catalog.with
import com.orchel.catalog.glyphLook
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.reportLooks
import com.orchel.catalog.icons.iconRole
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.g4.G4Strings
import com.orchel.catalog.g4.ImageViewerComponent
import com.orchel.catalog.g4.ImageViewerModel
import com.orchel.catalog.g4.zoomable
import com.orchel.catalog.media.MediaImage
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `ImageViewer` (parts `image`, `placeholder`): the image in a
 * 4:3 frame, one node with the image role named by its description; pinch and double-tap zoom,
 * one-finger pan while zoomed, zoom in and out as accessibility actions. While loading, or when
 * refused or failed, an icon placeholder filling the frame.
 */
internal object OrchelImageViewer : ImageViewerComponent() {
    @Composable
    override fun A2uiComponentScope.DrawImageViewer(model: ImageViewerModel, modifier: Modifier) {
        val zoom = model.zoom
        val status = model.image.status
        val state = when (status) {
            MediaImage.Status.LOADING -> "loading"
            MediaImage.Status.LOADED -> "loaded"
            MediaImage.Status.FAILED, MediaImage.Status.REFUSED -> "failed"
        }
        val recipe = recipe("ImageViewer", states = setOf(state))
        val image = recipe.part("image")
        val placeholder = recipe.part("placeholder")
        Box(
            modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(image.shape).background(image.background, image.shape)
                .semantics {
                    contentDescription = model.description
                    role = Role.Image
                }
                .zoomable(zoom)
                .reportLooks {
                    val loaded = status == MediaImage.Status.LOADED
                    listOfNotNull(
                        image.surfaceLook("image").with(PartLook("image", image = loaded)),
                        if (!loaded) placeholder.surfaceLook("placeholder").with(placeholder.glyphLook("placeholder", iconRole(if (status == MediaImage.Status.LOADING) "image" else "brokenImage"))) else null,
                    )
                }
                .clipToBounds(),
            contentAlignment = Alignment.Center,
        ) {
            model.image.painter?.let { painter ->
                Image(
                    painter,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        scaleX = zoom.scale
                        scaleY = zoom.scale
                        translationX = zoom.offset.x
                        translationY = zoom.offset.y
                    },
                    contentScale = ContentScale.Fit,
                )
            }
            if (status != MediaImage.Status.LOADED) {
                val unavailable = status == MediaImage.Status.FAILED || status == MediaImage.Status.REFUSED
                Column(Modifier.fillMaxSize().background(placeholder.background), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    OrchelG4Icon(iconRole(if (unavailable) "brokenImage" else "image"), placeholder.content, placeholder.iconSize)
                    if (unavailable) OrchelG4Text(G4Strings.IMAGE_UNAVAILABLE, placeholder.type, placeholder.content)
                }
            }
        }
    }
}
