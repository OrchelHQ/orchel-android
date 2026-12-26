package com.orchel.catalog.g3

import com.orchel.catalog.orZero
import com.orchel.catalog.overlay.OpensWhenDrawnOpen
import android.provider.Settings
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.runtime.A2uiComponentState
import androidx.a2ui.compose.runtime.ProvideActionInterceptor
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.staticCompositionLocalOf
import com.orchel.catalog.overlay.LocalOverlayHost
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.boundButtonAction
import com.orchel.catalog.overlay.OverlayTrigger
import com.orchel.catalog.overlay.overlayTrigger
import com.orchel.core.contract.MenuContract
import com.orchel.core.contract.MenuItemValues
import com.orchel.core.contract.MenuOpenOn
import com.orchel.core.contract.OpenableOverlayContract
import com.orchel.core.contract.OverlayControl
import com.orchel.core.contract.Raise
import com.orchel.core.contract.StepState
import com.orchel.core.contract.StepsContract
import com.orchel.core.profile.BaseProfile
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.coroutines.delay

/*
 * What group G3's components do in every pack (catalog-base-components): how an overlay opens from
 * its trigger, how long a toast stays, how a menu item dispatches, the tones of a banner and a
 * meter, and the words a screen reader hears. A pack changes how they look, never what they do. No
 * Material here: the Orchel pack draws on these too.
 */

/** A child by id in this component's data context: drawn once ready, nothing while it loads or if it failed. */
@Composable
internal fun A2uiComponentScope.G3Child(id: String, modifier: Modifier = Modifier) {
    val state = observeA2uiComponentState(id)
    if (state is A2uiComponentState.Success) A2uiComponent(state.component, modifier)
}

/**
 * The trigger of a Modal, BottomSheet, Menu, Popover, Alert or ActionSheet, drawn in place. Activating
 * it (its own action, dispatched as a Button's always is) also calls [onActivate], which opens the
 * overlay; the trigger's action still goes where it would. The trigger carries [trigger], so focus
 * returns to it when the overlay closes, and, when [expanded] is not null, the expanded or collapsed
 * state the contract announces on a menu's or popover's trigger.
 *
 * The overlay opens on the trigger's action, as A2UI's own Modal does through the same
 * interceptor, so a trigger must be a component that dispatches one (a Button, a Chip, a ListItem).
 *
 * With [onLongPress] (a Menu's `openOn: longPress`, catalog-range) the trigger is a context menu's: a
 * long press (or a secondary click) calls it and the rest of that gesture is the menu's, a tap does
 * only what the trigger does, and the trigger carries a long-click and a custom action named
 * [G3Strings.SHOW_MENU] so the menu is reachable without the gesture ([com.orchel.core.contract.MenuContract]).
 *
 * Drawn in place in a box with [modifier], unless the trigger is also placed elsewhere on the surface
 * ([PlacedTriggers]): then that copy opens the overlay and this one draws nothing, as with no [id]
 * (an overlay opened from state alone). Either way the overlay keeps no room in its parent.
 */
@Composable
internal fun A2uiComponentScope.TriggerChild(
    id: String?,
    trigger: OverlayTrigger,
    onActivate: () -> Unit,
    expanded: Boolean? = null,
    onCollapse: () -> Unit = {},
    onLongPress: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val opener = remember(trigger, id) { TriggerOpener(id.orEmpty(), trigger) }
    SideEffect {
        opener.activate = onActivate
        opener.expanded = expanded
        opener.collapse = onCollapse
        opener.longPress = onLongPress
    }
    // An overlay opened from state alone keeps only a marker: no node, so no room in its parent.
    if (id == null) return
    val host = LocalOverlayHost.current
    val properties = (observeA2uiComponentState(id) as? A2uiComponentState.Success)?.component?.properties
    if (host != null && properties != null) {
        DisposableEffect(host, properties, opener) {
            host.triggers.claim(properties, opener)
            onDispose { host.triggers.release(properties, opener) }
        }
        // Placed elsewhere on the surface: that copy opens the overlay, and this one draws nothing.
        if (host.triggers.isPlaced(properties)) return
    }
    Box(modifier) {
        DrawTrigger(opener)
    }
}

/**
 * The trigger [opener] names, observed again under the overlay's interceptor and drawn with [modifier]
 * ([OpensOverlay]); marked as drawn by its overlay, so the catalog's wrapper does not take it for a
 * placed copy. Used in place by [TriggerChild] and, for a trigger placed elsewhere, by that wrapper.
 */
@Composable
internal fun A2uiComponentScope.DrawTrigger(opener: TriggerOpener, modifier: Modifier = Modifier) {
    CompositionLocalProvider(LocalInlineTrigger provides true) {
        OpensOverlay(opener) { G3Child(opener.id, modifier.then(it)) }
    }
}

/**
 * The trigger [opener] describes, drawn by [content] with the modifier it is given: its action also
 * opens the overlay (the interceptor, so [content] must observe the trigger itself), focus returns to
 * it, and it carries the expanded state and the context menu's gesture and actions ([TriggerChild]).
 */
@Composable
internal fun A2uiComponentScope.OpensOverlay(opener: TriggerOpener, content: @Composable (Modifier) -> Unit) {
    ProvideActionInterceptor({ opener.activate(); false }) {
        val expanded = opener.expanded
        val state = if (expanded == null) Modifier else Modifier.semantics {
            if (expanded) collapse { opener.collapse(); true } else expand { opener.activate(); true }
        }
        val context = if (opener.longPress == null) Modifier else Modifier
            .longPressOpens { opener.longPress?.invoke() }
            .semantics {
                onLongClick(label = G3Strings.SHOW_MENU) { opener.longPress?.invoke(); true }
                customActions = listOf(CustomAccessibilityAction(G3Strings.SHOW_MENU) { opener.longPress?.invoke(); true })
            }
        content(Modifier.overlayTrigger(opener.trigger).then(state).then(context))
    }
}

/** True while an overlay draws its own trigger in place, so that copy is not taken for a placed one. */
internal val LocalInlineTrigger = staticCompositionLocalOf { false }

/** How an overlay opens from its trigger: what its activation, collapse and long press do, kept current. */
@Stable
internal class TriggerOpener(val id: String, val trigger: OverlayTrigger) {
    var activate by mutableStateOf({})
    var expanded by mutableStateOf<Boolean?>(null)
    var collapse by mutableStateOf({})
    var longPress by mutableStateOf<(() -> Unit)?>(null)
}

/**
 * The triggers of a surface's overlays that are also placed elsewhere in its tree (catalog-range: a
 * gallery places a Button in a Column and names it as an Alert's `trigger`). As the Studio and iOS
 * draw them, that is one control: the copy placed in the tree opens the overlay, and the overlay
 * keeps only a marker that takes no room. An overlay [claim]s its trigger by the component's
 * properties; the catalog's wrapper of every component ([com.orchel.catalog.Conditional]) finds a
 * claimed component drawn outside its overlay and [place]s it. Kept by the surface's overlay host.
 */
@Stable
internal class PlacedTriggers {
    private val claims = mutableStateMapOf<A2uiComponentProperties, TriggerOpener>()
    private val placed = mutableStateMapOf<A2uiComponentProperties, Int>()

    fun claimOf(properties: A2uiComponentProperties): TriggerOpener? = claims[properties]

    fun isPlaced(properties: A2uiComponentProperties): Boolean = (placed[properties] ?: 0) > 0

    fun claim(properties: A2uiComponentProperties, opener: TriggerOpener) {
        claims[properties] = opener
    }

    fun release(properties: A2uiComponentProperties, opener: TriggerOpener) {
        if (claims[properties] === opener) claims.remove(properties)
    }

    fun place(properties: A2uiComponentProperties) {
        placed[properties] = (placed[properties] ?: 0) + 1
    }

    fun unplace(properties: A2uiComponentProperties) {
        val count = (placed[properties] ?: 0) - 1
        if (count > 0) placed[properties] = count else placed.remove(properties)
    }
}

/**
 * A context menu's gesture on its trigger: a press held past the platform's long-press timeout without
 * moving past the touch slop, or a secondary click, calls [onLongPress]; the rest of that gesture is
 * consumed, so the trigger's own tap does not also fire. Read on the initial pass, before the
 * trigger's own clickable sees the press, and never consumed otherwise.
 */
internal fun Modifier.longPressOpens(onLongPress: () -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val secondary = currentEvent.buttons.isSecondaryPressed
        val ended = secondary || withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            var over = false
            while (!over) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                over = change == null || !change.pressed || (change.position - down.position).getDistance() > viewConfiguration.touchSlop
            }
            true
        } == true
        if (secondary || !ended) {
            onLongPress()
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }
}

/**
 * How a Modal, BottomSheet or Alert is opened ([OpenableOverlayContract]): by its trigger, which [show]
 * opens and [close] forgets, or from its two-way `open`, which shows it while true and to which [close]
 * writes false, hiding it at once until the write is hydrated back.
 */
@Stable
internal class OverlayOpening(val open: Boolean, val control: OverlayControl, private val onShow: () -> Unit, private val onClose: () -> Unit) {
    fun show() = onShow()

    fun close() = onClose()
}

@Composable
internal fun A2uiComponentScope.rememberOverlayOpening(properties: A2uiComponentProperties): OverlayOpening {
    val control = OverlayControl.of(properties.contains(G3Properties.overlayOpen))
    val contract = OpenableOverlayContract(control)
    var local by rememberSaveable { mutableStateOf(false) }
    val bound = rememberDismissible(properties, alwaysWhenAbsent = false)
    OpensWhenDrawnOpen { local = true }
    val open = contract.isOpen(bound.shown, local)
    return OverlayOpening(open, control, onShow = { local = true }) {
        local = false
        if (contract.dismiss().any { it is Raise.WriteOpen }) bound.dismiss()
    }
}

/**
 * Menu-style items ([MenuItemValues]) as a pack reads them in this data context: each one's `selected`
 * (a check place only when given) and `enabled` (absent, enabled; given, only true enables, as a
 * Button's), a literal or a bound boolean. The action is a stand-in; the bound one is [boundItemAction].
 */
@Composable
internal fun A2uiComponentScope.menuItemValues(items: List<A2uiComponentProperties>): List<MenuItemValues> = items.map { item ->
    MenuItemValues(
        label = item.get(G3Properties.itemLabel).orEmpty(),
        action = JsonPrimitive(item.get(G3Properties.itemLabel).orEmpty()),
        icon = item.get(G3Properties.itemIcon),
        destructive = item.get(G3Properties.itemDestructive) == true,
        selected = if (item.contains(G3Properties.itemSelected)) item.bind(G3Properties.itemSelected) == true else null,
        enabled = !item.contains(G3Properties.itemEnabled) || item.bind(G3Properties.itemEnabled) == true,
    )
}

/**
 * The items of a Menu, an ActionSheet or a SplitButton that are drawn (screen-availability): every
 * one but those whose action navigates to a hidden route ([com.orchel.catalog.LocalHiddenRoutes]).
 */
@Composable
internal fun shownItems(items: List<A2uiComponentProperties>): List<A2uiComponentProperties> {
    val hidden = com.orchel.catalog.LocalHiddenRoutes.current
    if (hidden.isEmpty()) return items
    return items.filterNot { com.orchel.catalog.leadsToHidden(it, hidden) }
}

/**
 * One item of a Menu or an ActionSheet as a pack draws it: its [label] and [icon]; [destructive];
 * [selected] for a check mark (null for no check place); [enabled] false dims it and it raises nothing;
 * [press] closes the menu or sheet and raises its action (nothing at all when disabled).
 */
@Immutable
internal class MenuRow(val label: String, val icon: String?, val destructive: Boolean, val selected: Boolean?, val enabled: Boolean, val press: () -> Unit) {
    /** The details its row is read on, after the part's own name: destructive, then selected, then disabled. */
    val details: Array<String> get() = listOfNotNull("Destructive".takeIf { destructive }, "Selected".takeIf { selected == true }, "Disabled".takeIf { !enabled }).toTypedArray()
}

/**
 * A Menu's items as rows ([MenuContract]): each row's press raises its action through the host's
 * queue and calls [close], or does nothing at all when the item is disabled.
 */
@Composable
internal fun A2uiComponentScope.menuRows(contract: MenuContract, entries: List<A2uiComponentProperties>, close: () -> Unit): List<MenuRow> {
    val scope = this
    val actions = entries.map { scope.boundItemAction(it) }
    val latest by rememberUpdatedState(contract)
    val currentActions by rememberUpdatedState(actions)
    val currentClose by rememberUpdatedState(close)
    return contract.items.mapIndexed { index, item ->
        MenuRow(item.label, item.icon, item.destructive, item.selected, item.enabled) {
            val raises = latest.press(index)
            if (raises.isNotEmpty()) {
                currentClose()
                if (raises.any { it is Raise.Dispatch }) currentActions.getOrNull(index)?.let(scope::dispatchAction)
            }
        }
    }
}

/** A Menu's behaviour as both packs read it: its items in this data context and its `openOn`. */
@Composable
internal fun A2uiComponentScope.menuContract(properties: A2uiComponentProperties, entries: List<A2uiComponentProperties>): MenuContract =
    MenuContract(menuItemValues(entries), MenuOpenOn.of(properties.get(G3Properties.openOn)))

/** An item's semantics beyond its role: selected when it has a check mark that is on, disabled when it is. */
internal fun SemanticsPropertyReceiver.menuRowSemantics(row: MenuRow) {
    row.selected?.let { selected = it }
    if (!row.enabled) disabled()
}

/**
 * The action an item, a toast's or a banner's action button dispatches: exactly as a Button's
 * (an event with a context resolved in this component's data context). Null when none.
 */
@Composable
internal fun A2uiComponentScope.boundItemAction(properties: A2uiComponentProperties): Map<String, Any?>? =
    // The seam reads `action` as a Button's, which requires it; a toast's or banner's is optional.
    if (properties.get(G3Properties.action) == null) null else boundButtonAction(properties)

/**
 * How long a toast shows before it writes `false`: four seconds short (the default), ten long, and
 * never for indefinite; lengthened to what the person's accessibility settings ask for (SC 2.2.1),
 * more when it carries an action.
 */
@Composable
internal fun toastTimeoutMillis(duration: String?, hasAction: Boolean): Long? {
    val base = when (duration) {
        "indefinite" -> return null
        "long" -> 10_000L
        else -> 4_000L
    }
    val manager = LocalAccessibilityManager.current
    return manager?.calculateRecommendedTimeoutMillis(base, containsIcons = true, containsText = true, containsControls = hasAction) ?: base
}

/** Calls [onTimeout] once [timeoutMillis] after [open] turned true; nothing for an indefinite toast. */
@Composable
internal fun ToastTimer(open: Boolean, timeoutMillis: Long?, onTimeout: () -> Unit) {
    val timeout by rememberUpdatedState(onTimeout)
    LaunchedEffect(open, timeoutMillis) {
        if (open && timeoutMillis != null && timeoutMillis != Long.MAX_VALUE) {
            delay(timeoutMillis)
            timeout()
        }
    }
}

/**
 * Whether the person asked for reduced motion: the system's animator duration scale set to zero
 * ("Remove animations"). An indeterminate indicator is then drawn still, and a sheet appears without
 * sliding (the contract's `reduceMotion`).
 */
@Composable
internal fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
}

/**
 * The tones of a Banner and a Toast (core-components: the pack's ten status families). A tone's
 * colours are the recipe's: [detail] names its parts (`iconError`, `haloWarning`; Material's
 * `containerError`). The tone is also carried by the icon's shape and its spoken name, never by
 * colour alone.
 */
internal enum class Tone(val family: com.orchel.catalog.g1.StatusFamily, val spoken: String) {
    NEUTRAL(com.orchel.catalog.g1.StatusFamily.Neutral, "Note"),
    INFO(com.orchel.catalog.g1.StatusFamily.Info, "Information"),
    ERROR(com.orchel.catalog.g1.StatusFamily.Error, "Error"),
    WARNING(com.orchel.catalog.g1.StatusFamily.Warning, "Warning"),
    AWAY(com.orchel.catalog.g1.StatusFamily.Away, "Away"),
    SUCCESS(com.orchel.catalog.g1.StatusFamily.Success, "Success"),
    FEATURE(com.orchel.catalog.g1.StatusFamily.Feature, "New"),
    VERIFIED(com.orchel.catalog.g1.StatusFamily.Verified, "Verified"),
    HIGHLIGHTED(com.orchel.catalog.g1.StatusFamily.Highlighted, "Highlighted"),
    STABLE(com.orchel.catalog.g1.StatusFamily.Stable, "Stable"),
    ;

    /** The family's part detail: `Error` reads `iconError` over `icon`. */
    val detail: String get() = family.detail

    /** The family's glyph, a catalog icon name, as the platform's `icons/status.json` maps it ([BaseProfile.statusIcons]). */
    val icon: String get() = BaseProfile.statusIcons.getValue(family.wire)

    companion object {
        /** The tone [wire] names; [INFO] when absent or unknown (a Banner's default). */
        fun of(wire: String?): Tone = orNull(wire) ?: INFO

        /** The tone [wire] names; null when absent or unknown (a Toast without a tone has no glyph). */
        fun orNull(wire: String?): Tone? = entries.firstOrNull { it.family.wire == wire }
    }
}

/** A Meter's value against its low and high: outside them it is drawn in the warning tone and said to be low or high. */
internal enum class MeterLevel { LOW, NORMAL, HIGH }

/**
 * A Meter as every pack reads it: the value within `min` (0 when absent) and `max` (1 when absent,
 * or one more than `min` when not above it), its share of the track, and its level against `low`
 * and `high`; shown as a number and spoken with "low" or "high" when it is.
 */
@Immutable
internal class MeterReading(
    val label: String,
    val value: Double,
    val min: Double,
    val max: Double,
    val level: MeterLevel,
    /** catalog-reach `format: percent`: shown as the share of the range, a whole percent in the platform's format, and said as a percent. */
    val percent: Boolean = false,
) {
    val fraction: Float get() = ((value - min) / (max - min)).toFloat().orZero().coerceIn(0f, 1f)
    val outside: Boolean get() = level != MeterLevel.NORMAL

    /** The share of the range as a whole percent (not held to 0 to 100: a value past the range says so). */
    private val wholePercent: Long get() = Math.round((value - min) / (max - min) * 100)

    val shown: String get() = when {
        // The platform's percent format (sign, its place and digits by the locale), whole.
        percent -> java.text.NumberFormat.getPercentInstance().apply { maximumFractionDigits = 0 }.format(wholePercent / 100.0)
        value % 1.0 == 0.0 -> value.toLong().toString()
        else -> "%.1f".format(value)
    }
    private val said: String get() = if (percent) G3Strings.percent(wholePercent) else shown
    val spoken: String get() = when (level) {
        MeterLevel.LOW -> "$said, ${G3Strings.LOW}"
        MeterLevel.HIGH -> "$said, ${G3Strings.HIGH}"
        MeterLevel.NORMAL -> said
    }

    companion object {
        fun of(properties: A2uiComponentProperties, value: Double): MeterReading = of(
            label = properties.get(G3Properties.requiredLabel).orEmpty(),
            value = value,
            min = properties.get(G3Properties.min)?.toDouble(),
            max = properties.get(G3Properties.max)?.toDouble(),
            low = properties.get(G3Properties.low)?.toDouble(),
            high = properties.get(G3Properties.high)?.toDouble(),
            percent = properties.get(G3Properties.meterFormat) == "percent",
        )

        fun of(label: String, value: Double, min: Double?, max: Double?, low: Double?, high: Double?, percent: Boolean = false): MeterReading {
            val least = min ?: 0.0
            val most = (max ?: 1.0).let { if (it > least) it else least + 1.0 }
            val level = when {
                low != null && value < low -> MeterLevel.LOW
                high != null && value > high -> MeterLevel.HIGH
                else -> MeterLevel.NORMAL
            }
            return MeterReading(label, value, least, most, level, percent)
        }
    }
}

/**
 * What G3's components say beyond their own text: the names of their controls and the states a
 * screen reader announces. English until the SDK's strings are localized with the rest of it.
 */
internal object G3Strings {
    const val CLOSE = "Close"
    const val DISMISS = "Dismiss"
    const val DRAG_HANDLE = "Drag handle"
    const val EXPAND = "Expand"
    const val COLLAPSE = "Collapse"
    const val PREVIOUS_MONTH = "Previous month"
    const val NEXT_MONTH = "Next month"
    const val SELECTED = "Selected"
    const val RANGE_START = "Range start"
    const val RANGE_END = "Range end"
    const val IN_RANGE = "In range"
    const val UNAVAILABLE = "Unavailable"
    /** A calendar day the document marks (catalog-gaps). */
    const val MARKED = "Marked"
    const val CHOOSE_DATE = "Choose a date"
    const val CHOOSE_TIME = "Choose a time"
    const val NOT_SET = "Not set"
    const val OK = "OK"
    const val CANCEL = "Cancel"
    const val HOUR = "Hour"
    const val MINUTE = "Minute"
    const val INCREASE = "Increase"
    const val DECREASE = "Decrease"
    const val SHOW_TIP = "Show tip"
    const val LOW = "low"
    const val HIGH = "high"
    const val DONE = "done"
    const val CURRENT = "current"
    const val TO_COME = "to come"
    const val COMPLETE = "Complete"
    const val FAILED = "failed"
    /** The long-click and custom action a context menu's trigger carries (catalog-range `openOn: longPress`). */
    const val SHOW_MENU = "Show menu"

    fun step(index: Int, count: Int, title: String, state: String) = "Step ${index + 1} of $count: $title, $state"

    fun percent(fraction: Float) = "${(fraction * 100).toInt()} percent"

    /** A whole percent as said (catalog-reach `format: percent`). */
    fun percent(whole: Long) = "$whole percent"
}

/** One step as the catalog gives it (catalog-range adds [description], [caption] and its own [state]). */
@Immutable
internal class StepItem(val title: String, val description: String? = null, val caption: String? = null, val state: StepState? = null)

/**
 * A Steps list as every pack reads it: the steps, and the current step's index clamped to the list
 * (one past the last means every step is done); each step's state its own when it gives one, else by
 * its place against the current ([StepsContract.state]); each step spoken as "Step n of m: title,
 * state", then its description and caption.
 */
@Immutable
internal class StepsModel(val titles: List<String>, val current: Int, val items: List<StepItem> = titles.map(::StepItem), val vertical: Boolean = false) {
    fun stateOf(index: Int): StepState = StepsContract.state(index, current, items[index].state)

    fun state(index: Int): String = when (stateOf(index)) {
        StepState.DONE -> G3Strings.DONE
        StepState.CURRENT -> G3Strings.CURRENT
        StepState.UPCOMING -> G3Strings.TO_COME
        StepState.ERROR -> G3Strings.FAILED
    }

    fun spoken(index: Int): String {
        val item = items[index]
        return listOfNotNull(G3Strings.step(index, titles.size, titles[index], state(index)), item.description, item.caption).joinToString(". ")
    }

    /** Whether the connector from step [index] to the next is drawn as done: step [index] is. */
    fun connectorDone(index: Int): Boolean = stateOf(index) == StepState.DONE

    companion object {
        /** Past this font scale the steps run down the side, so no title is cut. */
        const val VERTICAL_FONT_SCALE = 1.3f

        fun of(properties: A2uiComponentProperties, current: Int?, fontScale: Float = 1f): StepsModel {
            val items = properties.get(G3Properties.steps).orEmpty().map {
                StepItem(
                    title = it.get(G3Properties.stepTitle).orEmpty(),
                    description = it.get(G3Properties.stepDescription)?.takeIf(String::isNotBlank),
                    caption = it.get(G3Properties.stepCaption)?.takeIf(String::isNotBlank),
                    state = StepState.of(it.get(G3Properties.stepState)),
                )
            }
            val vertical = properties.get(G3Properties.orientation) == "vertical" || fontScale > VERTICAL_FONT_SCALE
            return StepsModel(items.map { it.title }, (current ?: 0).coerceIn(0, items.size), items, vertical)
        }
    }
}

/**
 * A circular Meter's size (catalog-reach `size`): its ring ([ring], the recipe's `trackCircular<Size>`),
 * its value's style ([value], `labelValueCircular<Size>`), and whether its label is inside the ring under
 * the value ([inside], at `large`, in `labelInside`).
 */
internal enum class MeterSize(val wire: String, val ring: String, val value: String) {
    SMALL("small", "trackCircularSmall", "labelValueCircularSmall"),
    MEDIUM("medium", "trackCircular", "labelValueCircular"),
    LARGE("large", "trackCircularLarge", "labelValueCircularLarge"),
    ;

    val inside: Boolean get() = this == LARGE

    companion object {
        fun of(properties: A2uiComponentProperties): MeterSize {
            val wire = properties.get(G3Properties.meterSize) ?: com.orchel.catalog.g1.Defaults.meterSize
            return entries.firstOrNull { it.wire == wire } ?: MEDIUM
        }
    }
}

/**
 * A ProgressIndicator's `tone` (catalog-reach) as the recipe's `indicator` detail: `Neutral`, `Success`,
 * `Warning`, `Error` or `Info` (that family's fill); `brand` and absent read `indicator` alone.
 */
internal fun progressToneDetail(properties: A2uiComponentProperties): String =
    when (val tone = properties.get(G3Properties.progressTone)) {
        null, "brand" -> ""
        else -> tone.replaceFirstChar { it.uppercase() }
    }
