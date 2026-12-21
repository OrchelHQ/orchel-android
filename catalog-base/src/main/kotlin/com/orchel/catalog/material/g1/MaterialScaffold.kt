package com.orchel.catalog.material.g1

import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.material3.DrawerDefaults
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.isSpecified
import com.orchel.catalog.g1.ScaffoldContract
import com.orchel.catalog.g1.ScaffoldLayout
import com.orchel.catalog.g1.ScaffoldParts
import com.orchel.catalog.g4.LocalScaffoldDrawer
import com.orchel.catalog.g4.ScaffoldDrawer
import com.orchel.catalog.orchel.Child
import com.orchel.catalog.overlay.OverlayTrigger
import com.orchel.catalog.recipe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * [com.orchel.catalog.Material3Pack]'s `Scaffold` (parts `body`, `bottom`, `floating`; `top` above the
 * body; `navigation` a bar or a rail by width; `drawer`): the shared layout, its bottom on Material's
 * `Surface` in the part's fill and shape, the corners the `orchel` drawers round. With a `drawer`
 * (catalog-range) the layout is the content of Material's `ModalNavigationDrawer`, drawn in place (no
 * window of its own, so it never meets the overlay host): it opens from the leading-edge drag and a
 * TopAppBar's `menu` ([MaterialScaffoldDrawer]), and closes on its scrim, a swipe, back (the sheet's own
 * predictive back) and an item.
 */
internal object MaterialScaffold : ScaffoldContract() {
    @Composable
    override fun A2uiComponentScope.Draw(parts: ScaffoldParts, modifier: Modifier) {
        val style = recipe("Scaffold").part("bottom")
        val layout: @Composable (Modifier) -> Unit = { m ->
            ScaffoldLayout(
                style,
                m,
                surface = { container, content -> Surface(container, shape = style.shape, color = style.background, shadowElevation = style.elevationLevel, content = content) },
                body = { Child(parts.body, it) },
                bottom = parts.bottom?.let { id -> { Child(id, it) } },
                navigation = parts.navigation?.let { id -> { Child(id, it) } },
                top = parts.top?.let { id -> { Child(id, it) } },
                fab = parts.floating?.let { id -> { Child(id, it) } },
                floatingStyle = recipe("Scaffold").part("floating"),
                bare = parts.bare,
            )
        }
        val drawerId = parts.drawer ?: return layout(modifier)
        val state = rememberDrawerState(DrawerValue.Closed)
        val scope = rememberCoroutineScope()
        val drawer = remember(state, scope) { MaterialScaffoldDrawer(state, scope) }
        val scrim = recipe("NavigationDrawer").part("scrim").background
        CompositionLocalProvider(LocalScaffoldDrawer provides drawer) {
            ModalNavigationDrawer(
                drawerContent = { Child(drawerId) },
                modifier = modifier,
                drawerState = state,
                scrimColor = if (scrim.isSpecified) scrim else DrawerDefaults.scrimColor,
            ) { layout(Modifier) }
        }
    }
}

/** The Scaffold's drawer on Material's [DrawerState]: the sheet ([com.orchel.catalog.material.g4.MaterialNavigationDrawer]) reads [state]. */
@Stable
internal class MaterialScaffoldDrawer(val state: DrawerState, private val scope: CoroutineScope) : ScaffoldDrawer {
    override val isOpen: Boolean get() = state.isOpen
    override val trigger: OverlayTrigger? get() = null

    override fun open() {
        scope.launch { state.open() }
    }

    override fun close() {
        scope.launch { state.close() }
    }
}
