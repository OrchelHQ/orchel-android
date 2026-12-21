package com.orchel.catalog.material.g1

import com.orchel.catalog.icons.orBlank
import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.g1.ownSize
import com.orchel.catalog.g1.avatarRing
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextOverflow
import com.orchel.catalog.g1.AvatarContract
import com.orchel.catalog.g1.G1Size
import com.orchel.catalog.g1.AvatarMarks
import com.orchel.catalog.g1.MarkedAvatar
import androidx.compose.ui.semantics.stateDescription
import com.orchel.catalog.g1.mediaStatus
import com.orchel.catalog.g1.recipeState
import com.orchel.catalog.g1.unscaled
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.media.MediaImage
import com.orchel.catalog.media.rememberMediaImage
import com.orchel.catalog.recipe
import com.orchel.core.media.MediaSource

/**
 * [com.orchel.catalog.Material3Pack]'s `Avatar` (parts `container`, `image`, `initials`): Material has
 * no avatar, so an `Image` from the shared media loader (assets only), clipped to the recipe's frame,
 * over its fill with the initials in Material's `Text` (or the `person` symbol), shown while the
 * picture loads, when it fails, or when there is none, at a size that does not grow with the font
 * ([unscaled]). One image node named by its description; hidden without one.
 */
internal object MaterialAvatar : AvatarContract() {
    @Composable
    override fun A2uiComponentScope.Draw(url: String?, initials: String?, description: String?, size: G1Size, marks: AvatarMarks, modifier: Modifier) {
        val image = rememberMediaImage(url, setOf(MediaSource.ASSET))
        val recipe = recipe("Avatar", states = setOfNotNull(image.status.recipeState.takeIf { url != null }))
        // The size's step (core-components: `xsmall` to `xlarge`), the frame and its initials alike.
        // catalog-reach `tone`: the frame in the tone's fill, its initials in its content colour.
        val container = marks.frame(recipe.part("container", size.detail))
        val label = marks.initials(recipe.part("initials", size.detail))
        // catalog-range: the ring round the frame (`ring<Brand|Family>`) and the status dot (`status<Family>`).
        val ring = marks.ringDetail?.let { recipe.part("ring", it) }
        val status = marks.status?.let { recipe.part("status", it.detail) }
        // The size step's frame: its own size, never stretched by a Row or Column (renderer-parity).
        MarkedAvatar(marks, ring, status, container.shape, modifier.ownSize()) { marked ->
        Box(
            marked
                .size(container.width, container.height)
                .avatarRing(recipe.part("ring"))
                .clip(container.shape)
                .clearAndSetSemantics {
                    mediaStatus = image.status
                    if (description != null) {
                        contentDescription = description
                        role = Role.Image
                    } else {
                        hideFromAccessibility()
                    }
                    marks.spokenStatus?.let { stateDescription = it }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (image.status != MediaImage.Status.LOADED) {
                Box(Modifier.fillMaxSize().background(container.background), contentAlignment = Alignment.Center) {
                    if (initials != null) {
                        Text(initials, color = label.content, style = label.type.unscaled(), maxLines = 1, overflow = TextOverflow.Clip)
                    } else {
                        // The symbol keeps its proportion of the frame, whatever size the pack gives it.
                        Icon(catalogIcon(iconRole("person"), container.width * 0.6f).orBlank(), contentDescription = null, tint = label.content, modifier = Modifier.size(container.width * 0.6f))
                    }
                }
            }
            image.painter?.let { Image(it, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        }
    }
}
