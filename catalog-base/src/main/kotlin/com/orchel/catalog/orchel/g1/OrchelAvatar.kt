package com.orchel.catalog.orchel.g1

import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.icons.orBlank
import com.orchel.catalog.g1.ownSize
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.role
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
import com.orchel.catalog.partSurface
import com.orchel.catalog.g1.avatarRing
import com.orchel.catalog.recipe
import com.orchel.catalog.unstyled.g1.UnstyledAvatar
import com.orchel.catalog.unstyled.g1.UnstyledIcon
import com.orchel.core.media.MediaSource

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Avatar` (parts `container`, `image`, `initials`): Compose
 * Unstyled's `UnstyledAvatar`, the recipe's frame with the picture from the shared media loader
 * (assets only) over its underlay, the initials (or the `person` symbol), which shows while the
 * picture loads, when it fails, or when there is none. One image node named by its description;
 * hidden without one.
 */
internal object OrchelAvatar : AvatarContract() {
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
        UnstyledAvatar(
            painter = image.painter,
            modifier = marked
                .size(container.width, container.height)
                .avatarRing(recipe.part("ring"))
                .partSurface(container)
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
            underlay = {
                if (image.status != MediaImage.Status.LOADED) {
                    if (initials != null) {
                        BasicText(initials, style = label.text.unscaled(), maxLines = 1)
                    } else {
                        // The symbol keeps its proportion of the frame, whatever size the pack gives it.
                        UnstyledIcon(catalogIcon(iconRole("person"), container.width * 0.6f).orBlank(), contentDescription = null, tint = label.content, modifier = Modifier.size(container.width * 0.6f))
                    }
                }
            },
            contentScale = ContentScale.Crop,
        )
        }
    }
}
