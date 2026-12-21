package com.orchel.catalog.g4

import com.orchel.catalog.overlay.OpensWhenDrawnOpen
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.runtime.A2uiProperty
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.hides
import com.orchel.catalog.style.LookDrawerPanel
import com.orchel.catalog.style.lookObject
import com.orchel.catalog.overlay.OverlayTrigger
import com.orchel.core.contract.DrawerItem
import com.orchel.core.contract.NavigationDrawerContract
import com.orchel.core.contract.Raise
import kotlinx.serialization.json.JsonPrimitive

/*
 * `NavigationDrawer` (catalog-range) and the `Scaffold`'s drawer it lives in, shared by every pack:
 * what it does is core's [NavigationDrawerContract]; a pack draws the panel and its items. The open
 * state is the scaffold's own ([ScaffoldDrawer]), never in data. No Material here.
 */

/**
 * A `Scaffold`'s drawer as its parts reach it: the `NavigationDrawer` in its `drawer` slot, opened by a
 * `TopAppBar` whose navigation is `menu` and by the platform's leading-edge drag, closed by back, the
 * scrim, a swipe or an item. Each pack's Scaffold provides one ([LocalScaffoldDrawer]) when it has a
 * drawer; [trigger], when the pack's drawer is drawn by the overlay host, is where focus returns.
 */
@Stable
internal interface ScaffoldDrawer {
    val isOpen: Boolean
    val trigger: OverlayTrigger?
    fun open()
    fun close()
}

/** The Scaffold's drawer around what is drawn; null on a surface whose Scaffold has none. */
internal val LocalScaffoldDrawer = compositionLocalOf<ScaffoldDrawer?> { null }

/** One destination as a pack draws it: its [label], [icon], [badge] dot and its place among the items. */
@Immutable
internal class DrawerEntry(val index: Int, val label: String, val icon: String?, val badge: Boolean)

/** A group of items under its [heading] (null for the items before the first heading). */
@Immutable
internal class DrawerGroup(val heading: String?, val entries: List<DrawerEntry>)

/**
 * A NavigationDrawer as a pack draws it: the optional [header] component, the [groups], the [selected]
 * index marked and [press], which writes the selection, dispatches the item's action and closes.
 */
internal class NavigationDrawerModel(
    val header: String?,
    val groups: List<DrawerGroup>,
    val selected: Int?,
    val drawer: ScaffoldDrawer,
    private val contract: NavigationDrawerContract,
    private val onPress: (Int) -> Unit,
) {
    val count: Int get() = contract.items.size

    fun press(index: Int) = onPress(index)

    /** The item's accessible name: its label, with "new" when it carries a badge. */
    fun name(index: Int): String = contract.itemSemantics(index).name.orEmpty()
}

/**
 * `NavigationDrawer` (role tabList): up to 24 destinations in groups, the two-way `selected` index
 * marked; pressing an item writes its index, raises its action and closes the panel. Drawn only in a
 * Scaffold's `drawer` slot ([LocalScaffoldDrawer]); elsewhere it draws nothing.
 */
internal abstract class NavigationDrawerComponent : A2uiComponent {
    final override val name = "NavigationDrawer"
    override val description = "The app's destinations in a panel from the leading edge."
    final override val properties: List<A2uiProperty<*>> = G4Schema.navigationDrawerAll

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val drawer = LocalScaffoldDrawer.current ?: return
        OpensWhenDrawnOpen { drawer.open() }
        val entries = properties.get(G4Schema.drawerItems).orEmpty().take(NavigationDrawerContract.MAX_ITEMS)
        val written = entries.mapIndexedNotNull { i, item ->
            val label = item.get(G4Schema.drawerLabel) ?: return@mapIndexedNotNull null
            DrawerItem(label, JsonPrimitive(i), item.get(G4Schema.drawerIcon), item.get(G4Schema.drawerBadge) ?: false, item.get(G4Schema.drawerHeading))
        }
        // A destination whose route is hidden is not drawn, and a drawer left under its minimum is not drawn at all (screen-availability).
        val hidden = com.orchel.catalog.LocalHiddenRoutes.current
        val shownAt = written.indices.filterNot { hidden.hides(entries[(written[it].action as JsonPrimitive).content.toInt()].get(G4Schema.drawerAction)) }
        if (shownAt.size < written.size && shownAt.size < NavigationDrawerContract.MIN_ITEMS) return
        val items = shownAt.map { written[it] }
        if (items.isEmpty()) return
        val actions = items.map { item -> entries[(item.action as JsonPrimitive).content.toInt()].get(G4Schema.drawerAction) }
        val bound = G4Schema.drawerSelected in properties
        val selection = rememberSelection(properties, "selected", written.size).over(shownAt)
        val contract = NavigationDrawerContract(items, if (bound) selection.index else null)
        val latest by rememberUpdatedState(contract)
        val currentActions by rememberUpdatedState(actions)
        val currentSelection by rememberUpdatedState(selection)
        val scope = this
        val model = NavigationDrawerModel(
            header = properties.get(G4Schema.drawerHeader),
            groups = contract.groups.map { (heading, indices) ->
                DrawerGroup(heading, indices.map { i -> items[i].let { DrawerEntry(i, it.label, it.icon, it.badge) } })
            },
            selected = contract.selected,
            drawer = drawer,
            contract = contract,
        ) { index ->
            // The selection written, then the item's action through the host's queue, then the panel closed.
            for (raise in latest.press(index)) when (raise) {
                is Raise.WriteSelected -> currentSelection.select(raise.index)
                is Raise.Dispatch -> currentActions.getOrNull(index)?.let(scope::dispatchAction)
                else -> Unit
            }
            drawer.close()
        }
        // census-batch-7: a looked drawer's panel is drawn by its look in the pack's own host (opening, scrim, motion, gesture).
        properties.lookObject()?.let { look ->
            DrawLookedDrawer(model, modifier, com.orchel.catalog.style.drawerLookWidth(look)) { panel -> LookDrawerPanel(model, look, panel) }
            return
        }
        DrawDrawer(model, modifier)
    }

    @Composable
    abstract fun A2uiComponentScope.DrawDrawer(model: NavigationDrawerModel, modifier: Modifier)

    /**
     * census-batch-7: the pack's host for a looked panel no wider than [width]: it opens, slides, draws the
     * scrim, takes the gesture and back exactly as for its own panel, and [panel] draws in the modifier it gives.
     */
    @Composable
    abstract fun A2uiComponentScope.DrawLookedDrawer(model: NavigationDrawerModel, modifier: Modifier, width: androidx.compose.ui.unit.Dp, panel: @Composable (Modifier) -> Unit)
}

/** The items' column: one selectable group, read as a list of [count] (the contract's "n of m"). */
internal fun Modifier.drawerItems(count: Int): Modifier = selectableGroup().semantics { collectionInfo = CollectionInfo(count, 1) }

/**
 * An item's target in every pack: a tab (role tab, selected, "n of m"), named by its label and "new"
 * when badged, pressing it [NavigationDrawerModel.press]. Material's own item already selects; it takes
 * only the semantics ([drawerItemSemantics]).
 */
internal fun Modifier.drawerItem(model: NavigationDrawerModel, entry: DrawerEntry, indication: androidx.compose.foundation.Indication?, interactions: androidx.compose.foundation.interaction.MutableInteractionSource): Modifier =
    selectable(selected = model.selected == entry.index, onClick = { model.press(entry.index) }, role = Role.Tab, interactionSource = interactions, indication = indication)
        .drawerItemSemantics(model, entry)

/** An item's position and name (its label, with "new" when badged). */
internal fun Modifier.drawerItemSemantics(model: NavigationDrawerModel, entry: DrawerEntry): Modifier = semantics {
    collectionItemInfo = CollectionItemInfo(entry.index, 1, 0, 1)
    if (entry.badge) contentDescription = model.name(entry.index)
}

/**
 * The platform's drag that opens [drawer] from its leading edge (its alternative is the menu button,
 * `dragAlternative`), taken as Material's modal drawer takes it: on Android the edges themselves are the
 * system's back gesture, so an inward drag anywhere on the content past the touch slop, not taken by
 * anything under it (a swipe on a row, a carousel, a scroll), opens it.
 */
internal fun Modifier.leadingEdgeDrag(drawer: ScaffoldDrawer, rtl: Boolean): Modifier = this.then(
    Modifier.pointerInput(drawer, rtl) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (drawer.isOpen) return@awaitEachGesture
            var inward = false
            awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                if ((if (rtl) -over else over) > 0f && !change.isConsumed) {
                    inward = true
                    change.consume()
                }
            }
            if (inward) drawer.open()
        }
    },
)
