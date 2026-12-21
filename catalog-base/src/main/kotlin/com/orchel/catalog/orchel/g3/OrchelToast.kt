package com.orchel.catalog.orchel.g3

import com.orchel.catalog.style.LookToast
import com.orchel.catalog.style.lookObject
import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.reportLooks
import com.orchel.catalog.ref
import com.orchel.catalog.overlay.overlayPanel
import com.orchel.catalog.glyphLook
import com.orchel.catalog.PartStyle
import com.orchel.catalog.PartLook
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.orchel.catalog.g1.screenGutter
import com.orchel.catalog.g3.G3Properties
import com.orchel.catalog.g3.G3Strings
import com.orchel.catalog.g3.Tone
import com.orchel.catalog.g3.ToastTimer
import com.orchel.catalog.g3.boundItemAction
import com.orchel.catalog.g3.dismissActions
import com.orchel.catalog.g3.rememberDismissible
import com.orchel.catalog.g3.swipeToDismiss
import com.orchel.catalog.g3.toastTimeoutMillis
import com.orchel.catalog.overlay.Overlay
import com.orchel.catalog.overlay.OverlayKind
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Toast` (parts `container`, `icon`, `text`, `action`; the long form's
 * `containerTitled`, `iconTitled`, `title` and `textDescription`): shown while its
 * bound `open` is true, at the bottom of the surface in the overlay host's toast layer, on the gutter and
 * above the navigation bar, a polite live
 * region that never takes focus. A rounded bar in the recipe's colours, the inverse of the surface's, with the
 * message led by its `tone`'s glyph in the family's colour when a tone is given (`icon` ⊕
 * `icon<Family>`, core-components; the card does not change), the action button (when `actionLabel` and `action` are given; activating it dispatches the
 * action and dismisses) and, for an indefinite toast, a dismiss button. It dismisses on its timeout
 * (short, long; never for indefinite), a horizontal swipe, or the dismiss action, each writing
 * `false`. Given a `title`, the toast is its long form (core-components): the title over the text, which
 * reads as its description, and a larger glyph; the one-line form is one row of `container`'s minimum
 * height, its buttons keeping their 48 target frames over it. Nothing is drawn in place. On Compose foundation.
 */
internal object OrchelToast : A2uiComponent {
    private const val TITLED = "Titled"
    private const val DESCRIPTION = "Description"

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
            val titled = title != null
            // The long form reads `containerTitled`, `iconTitled` and `textDescription` over the one-line parts.
            val form = if (titled) TITLED else ""
            val container = recipe.part("container", form)
            val outer = recipe.part("containerOuter")
            val message = recipe.part("text", if (titled) DESCRIPTION else "")
            // On the gutter on both sides and above the navigation bar (design-foundations): a toast lines up
            // with the content it reports on and never sits under the gesture bar.
            val gutter = screenGutter()
            // The one-line bar is shorter than a target: the buttons keep their 48 frames, centred over its height.
            val overhang = if (titled) Modifier else Modifier.height(container.minHeight).wrapContentHeight(Alignment.CenterVertically, unbounded = true)
            Row(
                Modifier
                    // The host's toast layer is the surface's own size; on a short surface the toast
                    // keeps its height and rises above the layer rather than crushing its text.
                    .wrapContentHeight(Alignment.Bottom, unbounded = true)
                    .navigationBarsPadding()
                    .padding(horizontal = gutter, vertical = outer.paddingY)
                    .widthIn(max = container.width)
                    .fillMaxWidth()
                    .swipeToDismiss { state.dismiss() }
                    .dismissActions { state.dismiss() }
                    .heightIn(min = container.minHeight)
                    .partPanel(container)
                    .overlayPanel()
                    .reportLooks { listOf(toastLook(container, recipe.part("containerEnd"))) }
                    .padding(start = container.paddingX, end = recipe.part("containerEnd").paddingX, top = container.paddingTop, bottom = container.paddingBottom),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(container.gap),
            ) {
                // The tone's glyph is decorative: the toast's name is its text (the contract's semantics).
                if (tone != null) {
                    val glyph = recipe.part("icon", form, tone.detail)
                    OrchelIcon(iconRole(tone.icon), glyph, (if (titled) Modifier.align(Alignment.Top) else Modifier).reportLooks { listOf(glyph.glyphLook("icon", iconRole(tone.icon))) })
                }
                if (title != null) {
                    Column(Modifier.weight(1f)) {
                        OrchelText(title, recipe.part("title"), Modifier.textLooks(recipe.part("title"), "title"))
                        OrchelText(text, message, Modifier.padding(vertical = message.paddingY).textLooks(message, "text"))
                    }
                } else {
                    OrchelText(text, message, Modifier.weight(1f).padding(vertical = message.paddingY).textLooks(message, "text"))
                }
                if (action != null && actionLabel != null) {
                    OrchelTextButton(actionLabel, recipe, "action", onClick = { state.dismiss(); scope.dispatchAction(action) }, modifier = overhang.targetLooks(recipe.part("action"), "action"))
                }
                if (duration == "indefinite") OrchelIconButton(iconRole("close"), G3Strings.DISMISS, recipe, "actionDismiss", { state.dismiss() }, overhang)
            }
        }
    }
}

/**
 * The bar's look: [container]'s surface and inset, its end inset [end]'s (the buttons keep their own
 * frames), named `padding.start` and `padding.end` where the two tokens differ.
 */
private fun toastLook(container: PartStyle, end: PartStyle): PartLook {
    val look = container.surfaceLook("container", inset = true)
    val startRef = container.ref("paddingX")
    val endRef = end.ref("paddingX")
    val sources = look.source.toMutableMap()
    if (endRef != startRef) {
        sources.remove("padding.x")
        sources.remove("padding")?.let { sources["padding.y"] = it }
        startRef?.let { sources["padding.start"] = it }
        endRef?.let { sources["padding.end"] = it }
    }
    return PartLook(
        part = look.part, fill = look.fill, ink = look.ink, borderWidth = look.borderWidth, borderColor = look.borderColor,
        radius = look.radius, shadow = look.shadow, opacity = look.opacity,
        padding = listOf(container.paddingTop, end.paddingX, container.paddingBottom, container.paddingX),
        gap = look.gap, source = sources,
    )
}
