package com.orchel.catalog.material.g3

import com.orchel.catalog.style.LookToast
import com.orchel.catalog.style.lookObject
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDefaults
import com.orchel.catalog.material.materialTextLook
import com.orchel.catalog.material.materialPanelLook
import com.orchel.catalog.ref
import com.orchel.catalog.with
import com.orchel.catalog.PartLook
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.glyphLook
import com.orchel.catalog.textLook
import com.orchel.catalog.reportLooks
import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.overlay.overlayPanel
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.orchel.catalog.g3.G3Properties
import com.orchel.catalog.g3.G3Strings
import com.orchel.catalog.g3.ToastTimer
import com.orchel.catalog.g3.boundItemAction
import com.orchel.catalog.g3.dismissActions
import com.orchel.catalog.g3.rememberDismissible
import com.orchel.catalog.g3.swipeToDismiss
import com.orchel.catalog.g3.toastTimeoutMillis
import com.orchel.catalog.overlay.Overlay
import com.orchel.catalog.overlay.OverlayKind
import com.orchel.catalog.recipe
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import com.orchel.catalog.g3.Tone

/**
 * [com.orchel.catalog.Material3Pack]'s `Toast` (parts `container`, `text`, `action`): Material's
 * `Snackbar` in the recipe's colours, the inverse of the surface's, shown while its bound `open` is true at the bottom of the surface in the
 * overlay host's toast layer, a polite live region that never takes focus; an indefinite toast has
 * Material's dismiss action. It dismisses on its timeout (short, long; never for indefinite), a
 * horizontal swipe, the dismiss action or its action button, each writing `false`. Given a `title`, the
 * toast is its long form (core-components): the title (`title`) over the text in `textDescription`, the
 * tone's glyph at `iconTitled`'s size.
 */
internal object MaterialToast : A2uiComponent {
    override val name = "Toast"
    override val description = "A short message at the bottom of the surface."
    override val properties = G3Properties.toast

    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        // census-batch-5: a looked toast draws its look under every drawer set, where and for as long as the platform shows it.
        properties.lookObject()?.let { return LookToast(properties, it) }
        val text = properties.bind(G3Properties.toastText).orEmpty()
        val title = properties.bind(G3Properties.toastTitle)?.takeIf { it.isNotBlank() }
        val state = rememberDismissible(properties, alwaysWhenAbsent = false)
        val actionLabel = properties.get(G3Properties.actionLabel)
        val action = boundItemAction(properties)?.takeIf { actionLabel != null }
        val duration = properties.get(G3Properties.duration)
        val tone = Tone.orNull(properties.get(G3Properties.toastTone))
        ToastTimer(state.shown, toastTimeoutMillis(duration, hasAction = action != null)) { state.dismiss() }

        val scope = this
        Overlay(state.shown, onDismiss = { state.dismiss() }, kind = OverlayKind.TOAST) {
            val recipe = recipe("Toast", null, setOf("open"))
            val container = recipe.part("container")
            val outer = recipe.part("containerOuter")
            val actionColor = recipe.part("action").content
            val dismissColor = recipe.part("actionDismiss").content
            Snackbar(
                modifier = Modifier
                    // The host's toast layer is the surface's own size; on a short surface the toast
                    // keeps its height and rises above the layer rather than crushing its text.
                    .wrapContentHeight(Alignment.Bottom, unbounded = true)
                    .padding(horizontal = outer.paddingX, vertical = outer.paddingY)
                    .widthIn(max = container.width)
                    .swipeToDismiss { state.dismiss() }
                    .dismissActions { state.dismiss() }
                    .overlayPanel()
                    .reportLooks {
                        // Material's snackbar: its own shape and level-3 shadow round the recipe's fill.
                        listOf(materialPanelLook("container", container, SnackbarDefaults.shape, elevation = 6.dp, elevationSource = "platform.material.elevationLevel3")) // layout: Material's own snackbar level 3, reported, not drawn
                    },
                action = if (action != null && actionLabel != null) {
                    {
                        TextButton(
                            onClick = { state.dismiss(); scope.dispatchAction(action) },
                            colors = ButtonDefaults.textButtonColors(contentColor = actionColor),
                        ) { Text(actionLabel, Modifier.reportLooks { listOf(recipe.part("action").materialTextLook("action", MaterialTheme.typography.labelLarge, "platform.material.labelLarge")) }) }
                    }
                } else {
                    null
                },
                dismissAction = if (duration == "indefinite") {
                    { CatalogIconButton(iconRole("close"), G3Strings.DISMISS, { state.dismiss() }, tint = dismissColor) }
                } else {
                    null
                },
                containerColor = container.background,
                contentColor = recipe.part("text").content,
                actionContentColor = actionColor,
                dismissActionContentColor = dismissColor,
            ) {
                // A tone leads with its family's glyph in the family's colour (core-components); decorative, the name is the text.
                val form = if (title != null) "Titled" else ""
                val words = @Composable {
                    if (title == null) Text(text, Modifier.reportLooks { listOf(recipe.part("text").materialTextLook("text", MaterialTheme.typography.bodyMedium, "platform.material.bodyMedium")) })
                    else Column {
                        val heading = recipe.part("title")
                        val description = recipe.part("text", "Description")
                        Text(title, Modifier.reportLooks { listOf(heading.textLook("title")) }, style = LocalTextStyle.current.merge(heading.type), color = heading.content)
                        Text(text, Modifier.reportLooks { listOf(description.textLook("text")) }, style = LocalTextStyle.current.merge(description.type), color = description.content)
                    }
                }
                if (tone == null) words()
                else {
                    val glyph = recipe.part("icon", form, tone.detail)
                    Row(horizontalArrangement = Arrangement.spacedBy(container.gap), verticalAlignment = if (title != null) Alignment.Top else Alignment.CenterVertically) {
                        CatalogIcon(iconRole(tone.icon), modifier = Modifier.size(glyph.iconSize).reportLooks { listOf(glyph.glyphLook("icon", iconRole(tone.icon))) }, tint = glyph.content)
                        words()
                    }
                }
            }
        }
    }
}
