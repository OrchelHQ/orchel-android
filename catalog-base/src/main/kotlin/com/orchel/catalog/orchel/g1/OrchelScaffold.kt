package com.orchel.catalog.orchel.g1

import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.takeOrElse
import com.orchel.catalog.g1.ScaffoldContract
import com.orchel.catalog.g1.ScaffoldLayout
import com.orchel.catalog.g1.ScaffoldParts
import com.orchel.catalog.g4.LocalScaffoldDrawer
import com.orchel.catalog.g4.leadingEdgeDrag
import com.orchel.catalog.orchel.Child
import com.orchel.catalog.orchel.g4.OrchelScaffoldDrawer
import com.orchel.catalog.overlay.rememberOverlayTrigger
import com.orchel.catalog.orchel.packShadow
import com.orchel.catalog.partSurface
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Scaffold` (parts `body`, `bodyClearance`, `bottom`, `floating`; `top` above the body;
 * `navigation` a bar or a rail by width; `drawer`): the shared layout, its bottom a Box in the recipe's fill,
 * its compact bar floating over the body, which ends `bodyClearance` clear of it (core-components). With a
 * `drawer` (catalog-range) the scaffold keeps the drawer's open state ([OrchelScaffoldDrawer]), opened by a
 * TopAppBar's `menu` and by an inward drag on the content ([leadingEdgeDrag]); the NavigationDrawer draws
 * its panel through the overlay host.
 */
internal object OrchelScaffold : ScaffoldContract() {
    @Composable
    override fun A2uiComponentScope.Draw(parts: ScaffoldParts, modifier: Modifier) {
        val style = recipe("Scaffold").part("bottom")
        val layout: @Composable (Modifier) -> Unit = { m ->
            ScaffoldLayout(
                style,
                m,
                // The bottom is pinned: its elevation falls upward, on what scrolls under it.
                surface = { container, content -> Box(container.packShadow(style.elevation, style.shape, upward = true).partSurface(style)) { content() } },
                body = { Child(parts.body, it) },
                bottom = parts.bottom?.let { id -> { Child(id, it) } },
                navigation = parts.navigation?.let { id -> { Child(id, it) } },
                top = parts.top?.let { id -> { Child(id, it) } },
                fab = parts.floating?.let { id -> { Child(id, it) } },
                floatingStyle = recipe("Scaffold").part("floating"),
                bare = parts.bare,
                float = recipe("Scaffold").part("bodyClearance").height.takeOrElse { 0.dp }, // layout: no clearance, a docked bar
            )
        }
        val drawerId = parts.drawer ?: return layout(modifier)
        val trigger = rememberOverlayTrigger()
        val drawer = remember(trigger) { OrchelScaffoldDrawer(trigger) }
        CompositionLocalProvider(LocalScaffoldDrawer provides drawer) {
            Box(modifier.leadingEdgeDrag(drawer, LocalLayoutDirection.current == LayoutDirection.Rtl), propagateMinConstraints = true) {
                layout(Modifier)
                // Draws nothing in place: its panel is the overlay host's while open.
                Child(drawerId)
            }
        }
    }
}
