package com.orchel.catalog.g1

import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.runtime.A2uiProperty
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import com.orchel.catalog.ActionWait
import com.orchel.catalog.LocalActionWaits
import com.orchel.catalog.boundAction
import com.orchel.core.contract.ListItemSwipeContract
import com.orchel.core.contract.ListRefreshContract
import com.orchel.core.contract.Raise
import com.orchel.core.contract.SwipeActionValues
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/*
 * The catalog-range behaviour of List and ListItem every pack shares: a ListItem's swipe actions
 * ([SwipeSpec], held to the core's [ListItemSwipeContract]), a List's pull to refresh ([ListRefresh],
 * the core's [ListRefreshContract]) and the place of a row in a grouped or inset list ([ListSegment]).
 * No Material here; each pack draws them.
 */

// -- ListItem.swipe ---------------------------------------------------------------------------------

/** One swipe action as a pack draws it: its [label] (its name), [icon], whether it is [destructive], and what [raise] dispatches. */
class SwipeAction(val label: String, val icon: String?, val destructive: Boolean, val raise: () -> Unit)

/**
 * A ListItem's `swipe` (catalog-range): up to two [leading] and three [trailing] actions. Which action a
 * full swipe, an accessibility action or a menu entry raises is the core's [ListItemSwipeContract]'s:
 * every action is also a custom accessibility action of the row and an entry of its long-press menu,
 * leading then trailing; a full swipe raises the outermost action of its edge.
 */
class SwipeSpec(val leading: List<SwipeAction>, val trailing: List<SwipeAction>) {
    private val contract = ListItemSwipeContract(
        leading.mapIndexed { index, action -> SwipeActionValues(action.label, JsonPrimitive(index), action.icon, action.destructive) },
        trailing.mapIndexed { index, action -> SwipeActionValues(action.label, JsonPrimitive(leading.size + index), action.icon, action.destructive) },
    )

    /** Every action, in the order the contract offers them: leading, then trailing. */
    val all: List<SwipeAction> get() = leading + trailing

    private fun run(raises: List<Raise>) {
        for (raise in raises) ((raise as? Raise.Dispatch)?.action as? JsonPrimitive)?.intOrNull?.let { all.getOrNull(it)?.raise?.invoke() }
    }

    /** A full swipe from the leading edge (or the trailing): the contract's outermost action of that edge. */
    fun fullSwipe(fromLeading: Boolean) = run(contract.fullSwipe(fromLeading))

    /** The outermost action a full swipe from that edge raises; null when the edge has none. */
    fun outermost(fromLeading: Boolean): SwipeAction? = if (fromLeading) leading.firstOrNull() else trailing.lastOrNull()

    /** The row's custom accessibility actions, one per swipe action, named by its label. */
    val customActions: List<CustomAccessibilityAction>
        get() = contract.customActions.mapIndexed { index, label -> CustomAccessibilityAction(label) { run(contract.customAction(index)); true } }

    /** Whether a long press offers the actions as a menu. */
    val longPressMenu: Boolean get() = contract.longPressMenu

    companion object {
        /** `swipe`: an object of `leading` and `trailing` lists of `SwipeAction`s. */
        val Property = A2uiProperty.any("swipe", false, "Actions a swipe reveals: leading and trailing lists.")

        @Suppress("UNCHECKED_CAST")
        private val Bound = A2uiProperty.dynamicCustom("swipe", Property.schema, { it as? Map<String, Any?> }, false)

        /**
         * The swipe [properties] write, each action dispatched through [scope] as a ListItem's own
         * `action` is: an event with a context resolved in the row's data context first (inside a list
         * template, the row's handle), every other action as written. Null when there is none.
         */
        @Composable
        fun of(scope: A2uiComponentScope, properties: A2uiComponentProperties): SwipeSpec? {
            if (!properties.contains(Property)) return null
            val written = properties.get(Property) as? Map<*, *> ?: return null
            val needsContext = listOf("leading", "trailing").any { edge -> (written[edge] as? List<*>).orEmpty().any { resolvesContext((it as? Map<*, *>)?.get("action")) } }
            val bound = if (needsContext) with(scope) { properties.bind(Bound) } else null
            val waits = LocalActionWaits.current
            fun edge(name: String, most: Int): List<SwipeAction> =
                (written[name] as? List<*>).orEmpty().take(most).mapIndexedNotNull { index, raw ->
                    val item = raw as? Map<*, *> ?: return@mapIndexedNotNull null
                    val label = (item["label"] as? String)?.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
                    @Suppress("UNCHECKED_CAST")
                    val action = ((if (resolvesContext(item["action"])) ((bound?.get(name) as? List<*>)?.getOrNull(index) as? Map<*, *>)?.get("action") else null) ?: item["action"]) as? Map<String, Any?>
                        ?: return@mapIndexedNotNull null
                    SwipeAction(label, item["icon"] as? String, item["destructive"] == true) { waits.raise(action) { scope.dispatchAction(it) } }
                }
            val spec = SwipeSpec(edge("leading", ListItemSwipeContract.MAX_LEADING), edge("trailing", ListItemSwipeContract.MAX_TRAILING))
            return spec.takeIf { it.all.isNotEmpty() }
        }

        private fun resolvesContext(action: Any?): Boolean =
            (((action as? Map<*, *>)?.get("event") as? Map<*, *>)?.get("context") as? Map<*, *>)?.isNotEmpty() == true
    }
}

/**
 * A row that swipes (catalog-range), on Compose foundation for a pack that draws its own: [content]
 * follows the finger horizontally over [actions] (each edge's actions, drawn by the pack under the row);
 * released past half the revealed actions' width it settles open, the actions there pressable; past
 * [FULL] of the row's width it raises the edge's outermost action and closes. An edge with no actions
 * does not move. The row puts every action on itself as a custom accessibility action ([SwipeSpec.customActions]).
 */
@Composable
fun SwipeRow(
    spec: SwipeSpec,
    modifier: Modifier,
    actions: @Composable (leading: Boolean, close: () -> Unit) -> Unit,
    content: @Composable () -> Unit,
) {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var width by remember { mutableIntStateOf(0) }
    var leadingWidth by remember { mutableIntStateOf(0) }
    var trailingWidth by remember { mutableIntStateOf(0) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // Offsets are in the reading direction: positive reveals the leading actions.
    val sign = if (rtl) -1f else 1f
    val close: () -> Unit = { scope.launch { offset.animateTo(0f) } }
    val drag = rememberDraggableState { delta ->
        val next = offset.value + delta * sign
        val bounded = next.coerceIn(if (spec.trailing.isEmpty()) 0f else -width.toFloat(), if (spec.leading.isEmpty()) 0f else width.toFloat())
        scope.launch { offset.snapTo(bounded) }
    }
    Box(modifier.clipToBounds().onSizeChanged { width = it.width }) {
        val shown = offset.value
        if (shown > 0f) Row(Modifier.matchParentSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.fillMaxHeight().onSizeChanged { leadingWidth = it.width }) { actions(true, close) }
        }
        if (shown < 0f) Row(Modifier.matchParentSize(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.fillMaxHeight().onSizeChanged { trailingWidth = it.width }) { actions(false, close) }
        }
        Box(
            Modifier
                .offset { IntOffset((offset.value * sign).roundToInt(), 0) }
                .draggable(drag, Orientation.Horizontal, onDragStopped = {
                    val value = offset.value
                    val revealed = if (value > 0f) leadingWidth else trailingWidth
                    when {
                        abs(value) > width * FULL -> {
                            spec.fullSwipe(fromLeading = value > 0f)
                            offset.animateTo(0f)
                        }
                        revealed > 0 && abs(value) > revealed / 2f -> offset.animateTo(if (value > 0f) revealed.toFloat() else -revealed.toFloat())
                        else -> offset.animateTo(0f)
                    }
                }),
        ) { content() }
    }
}

/** How far across the row a release raises the outermost action: past half of it. */
private const val FULL = 0.5f

// -- List.variant ----------------------------------------------------------------------------------

/** `List.variant` (catalog-range): `plain`, or the platform's grouped list, `grouped` or `inset`. */
enum class ListVariant(override val wire: String) : Wire {
    Plain("plain"), Grouped("grouped"), Inset("inset");

    val segmented: Boolean get() = this != Plain

    companion object {
        val Property = A2uiProperty.stringEnum("variant", entries.map { it.wire }, false, "The platform's plain or grouped list: plain, grouped or inset.")

        fun of(wire: String?): ListVariant = entries.firstOrNull { it.wire == wire } ?: Defaults.listVariant
    }
}

/**
 * Where the row being drawn sits in a grouped or inset list (catalog-range): its [index] of [count],
 * in [variant]. A pack draws a segmented row: Material's `SegmentedListItem` shapes, or the `orchel`
 * drawers' cell with the `List` recipe's `items` radius at the group's outer corners.
 */
class ListSegment(val index: Int, val count: Int, val variant: ListVariant) {
    val first: Boolean get() = index == 0
    val last: Boolean get() = index == count - 1
}

/** The segment of the row being drawn; null outside a grouped or inset list. */
val LocalListSegment = compositionLocalOf<ListSegment?> { null }

// -- List.refresh ----------------------------------------------------------------------------------

/**
 * A List's pull to refresh as a pack draws it (catalog-range): whether it is [refreshing] (from the
 * pull until the action answers; the core's [ListRefreshContract]), how far a pull has come ([pull],
 * 0 to 1 at the threshold and on), and [refresh], which raises the action once, also the list's
 * custom accessibility action ([customActions]).
 */
class ListRefresh(val refreshing: Boolean, val pull: Float, val refresh: () -> Unit, val customActions: List<CustomAccessibilityAction>)

/**
 * The refresh [properties] write (`surface.refresh` or a declared action), raised through the renderer's
 * [LocalActionWaits], so [ListRefresh.refreshing] holds while the action waits for its answer; null
 * when there is none. [pull] is the pull gesture's progress ([pullGesture]).
 */
@Composable
fun A2uiComponentScope.listRefresh(properties: A2uiComponentProperties, pull: Float): ListRefresh? {
    val action = boundAction(properties, ListContract.Refresh.key) ?: return null
    val current by rememberUpdatedState(action)
    val contract = remember { ListRefreshContract(JsonPrimitive(ListContract.Refresh.key)) }
    val waits = LocalActionWaits.current
    var wait by remember { mutableStateOf<ActionWait?>(null) }
    val refreshing = wait?.waiting() == true
    LaunchedEffect(refreshing) { if (!refreshing) contract.settled() }
    val scope = this
    val refresh = { if (contract.pull().isNotEmpty()) wait = waits.raise(current) { scope.dispatchAction(it) } }
    val actions = contract.customActions.map { CustomAccessibilityAction(it) { refresh(); true } }
    return ListRefresh(refreshing, pull, refresh, actions)
}

/**
 * A pull's progress held for [pullGesture]; [fraction] is 0 at rest and 1 at the threshold, more
 * past it.
 */
class PullState {
    var fraction by mutableFloatStateOf(0f)
        internal set
}

/**
 * The pull gesture (catalog-range), on foundation: a downward drag that starts on the list while the
 * surface around it is scrolled to its top ([surface]; null, no scroller is known, taken as at the top)
 * pulls; released past [threshold] it raises [onRefresh]. Every other drag is left to the surface's own
 * scroll, so the list still scrolls the page. The list does not scroll itself (it is laid out in the
 * surface's own scroll), so a nested-scroll pull (Material's `pullToRefresh`) would never be offered.
 */
fun Modifier.pullGesture(state: PullState, surface: ScrollState?, threshold: Float, enabled: Boolean, onRefresh: () -> Unit): Modifier =
    if (!enabled) this else pointerInput(state, surface, threshold) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (surface != null && surface.value > 0) return@awaitEachGesture
            var pulled = 0f
            val start = awaitVerticalTouchSlopOrCancellation(down.id) { change, over ->
                if (over > 0f) {
                    change.consume()
                    pulled = over
                }
            } ?: return@awaitEachGesture
            state.fraction = pulled / threshold
            verticalDrag(start.id) { change ->
                pulled = (pulled + change.positionChange().y).coerceAtLeast(0f)
                state.fraction = pulled / threshold
                change.consume()
            }
            if (pulled >= threshold) onRefresh()
            state.fraction = 0f
        }
    }

private fun androidx.compose.ui.input.pointer.PointerInputChange.positionChange() = position - previousPosition
