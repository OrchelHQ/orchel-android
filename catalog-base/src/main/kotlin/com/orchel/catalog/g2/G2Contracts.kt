package com.orchel.catalog.g2

import com.orchel.catalog.drawn
import com.orchel.catalog.whole
import com.orchel.catalog.style.LookButtonGroup
import com.orchel.catalog.style.LookButton
import com.orchel.catalog.style.LookCheckBox
import com.orchel.catalog.style.LookChip
import com.orchel.catalog.style.LookSlider
import com.orchel.catalog.style.LookChoicePicker
import com.orchel.catalog.style.LookStepper
import com.orchel.catalog.style.LookRating
import com.orchel.catalog.style.LookSwitch
import com.orchel.catalog.style.LookTextField
import com.orchel.catalog.style.lookObject
import com.orchel.catalog.style.lookOpacity
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.runtime.A2uiComponentState
import androidx.a2ui.compose.runtime.A2uiProperty
import androidx.a2ui.compose.runtime.observeA2uiComponentState
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.a2ui.compose.ui.catalog.A2uiBasicCatalogV1
import androidx.a2ui.model.schema.A2uiArraySchema
import androidx.a2ui.model.schema.A2uiObjectSchema
import androidx.a2ui.model.schema.A2uiStringSchema
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.state.ToggleableState
import com.orchel.catalog.ActionWait
import com.orchel.catalog.LocalActionWaits
import com.orchel.catalog.booleanInput
import com.orchel.catalog.choiceInput
import com.orchel.catalog.boundAction
import com.orchel.catalog.boundButtonAction
import com.orchel.core.contract.ChipRemoveContract
import com.orchel.core.contract.ChoicePickerContract
import com.orchel.core.contract.StepperContract
import com.orchel.core.contract.TextFieldContract
import com.orchel.catalog.numberInput
import com.orchel.catalog.stringInput
import com.orchel.catalog.stringListInput
import com.orchel.core.media.MediaPolicy
import com.orchel.core.media.MediaRef
import com.orchel.core.media.MediaSource
import com.orchel.core.profile.BaseProfile
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.disabled

/*
 * Group G2 (actions and inputs) of catalog-base-components: what each component's properties are
 * (the schema the AndroidX A2UI processor validates a definition against, written from the
 * catalog's properties, so a definition the device's validator admits is never refused) and what
 * the component does (reads, two-way writes, actions). Each pack subclasses a component here and
 * implements only `Draw`: a pack changes how a component looks, never what it does. No Material
 * here, so the Orchel pack builds on it.
 */

/** Property definitions shared by the G2 components. */
internal object G2Properties {
    val weight = A2uiBasicCatalogV1.WeightProperty

    /** An icon of the project's set, by its own name (base@13): any name in the sets' form; the release carries its drawing. */
    fun icon() = A2uiProperty.string("icon", false, "An icon of the project's set.")

    fun literal(key: String, required: Boolean, description: String) = A2uiProperty.string(key, required, description)

    fun enum(key: String, values: List<String>, description: String) = A2uiProperty.stringEnum(key, values, false, description)

    fun number(key: String, required: Boolean, description: String) = A2uiProperty.number(key, required, description)

    fun flag(key: String, description: String) = A2uiProperty.boolean(key, false, description)

    /** An `input` property's schema: a binding (validated by the device's validator before hydration). */
    fun inputBoolean(key: String, required: Boolean, description: String) = A2uiProperty.dynamicBoolean(key, required, description)
    fun inputNumber(key: String, required: Boolean, description: String) = A2uiProperty.dynamicNumber(key, required, description)
    fun inputString(key: String, required: Boolean, description: String) = A2uiProperty.dynamicString(key, required, description)
    fun inputStringList(key: String, required: Boolean, description: String) = A2uiProperty.dynamicStringList(key, required, description)

    /** Only `true` enables; a wrong type disables (not AndroidX's `dynamicBoolean` conversion, as `visible`). */
    fun strictBoolean(key: String, description: String) =
        A2uiProperty.dynamicCustom(key, A2uiProperty.dynamicBoolean(key, false, description).schema, { it == true }, false)

    /** catalog-range `enabled` on an input: a boolean, a path or a call; anything but true disables it. */
    fun enabled() = strictBoolean("enabled", "Whether it takes input: a boolean, a path or a call; anything but true disables it.")

    /** catalog-range `error`: a bindable text; when it has text, the invalid state, announced. */
    fun error() = A2uiProperty.dynamicString("error", false, "When it has text, the invalid state, announced.")

    /** A Text child's `text`, read for the accessible name of an icon-only button. */
    val childText = A2uiProperty.dynamicString("text", false, "")
}

/**
 * The label style of the control drawn around here (design-foundations, brief 3.5): a label inside a
 * control takes the control's label style, whatever Text variant its child declares. Null outside a control.
 */
val LocalControlLabel = androidx.compose.runtime.compositionLocalOf<androidx.compose.ui.text.TextStyle?> { null }

/**
 * census-batch-4: false inside a disabled container (a ListItem with `enabled` not true): every control it
 * holds is then disabled too, whatever its own `enabled` says ([takesInput]).
 */
val LocalHeldEnabled = androidx.compose.runtime.compositionLocalOf { true }

/**
 * Whether a control takes input: its own [enabled] (absent, enabled; anything but true disables it) and
 * no disabled container around it ([LocalHeldEnabled]: a disabled ListItem disables what it holds, as
 * SwiftUI's `disabled` does a row's controls). Every control's `enabled` is read through this.
 */
@Composable
fun <T : Any> A2uiComponentScope.takesInput(properties: A2uiComponentProperties, enabled: androidx.a2ui.compose.runtime.DynamicA2uiProperty<T>): Boolean =
    LocalHeldEnabled.current && (!properties.contains(enabled) || properties.bind(enabled) == true)

/**
 * A child component by its state: drawn once it is ready; nothing while it loads or if it failed.
 * With [label], a Text child is drawn in that style ([LocalControlLabel]).
 */
@Composable
fun ChildContent(state: A2uiComponentState, modifier: Modifier = Modifier, label: androidx.compose.ui.text.TextStyle? = null, oneLine: Boolean = false) {
    if (state !is A2uiComponentState.Success) return
    if (label == null) A2uiComponent(state.component, modifier)
    else androidx.compose.runtime.CompositionLocalProvider(LocalControlLabel provides label, LocalControlOneLine provides oneLine) { A2uiComponent(state.component, modifier) }
}

/**
 * Whether the control label drawn here stays on one line (catalog-reach, fix 2: a Button's), ending in
 * an ellipsis once its control's sides have shrunk as far as they go ([shrinkingSides]); its accessible
 * name stays whole.
 */
val LocalControlOneLine = androidx.compose.runtime.compositionLocalOf { false }

/**
 * Side padding of [start] and [end] round this content that gives way when the content is narrower than
 * it would like (catalog-reach, fix 2: a Button in a row of weighted buttons): both sides shrink alike,
 * to [min] at the least (the pack's `sys.space.100`), before the content is measured narrower than its
 * own width, where a one-line label ends in an ellipsis. With room, it is the padding as given.
 */
fun Modifier.shrinkingSides(start: androidx.compose.ui.unit.Dp, end: androidx.compose.ui.unit.Dp, min: androidx.compose.ui.unit.Dp): Modifier =
    this.then(
        androidx.compose.ui.Modifier.layout { measurable, constraints ->
            val startPx = start.roundToPx()
            val endPx = end.roundToPx()
            val full = startPx + endPx
            val wanted = measurable.maxIntrinsicWidth(if (constraints.hasBoundedHeight) constraints.maxHeight else androidx.compose.ui.unit.Constraints.Infinity)
            val least = kotlin.math.min(full, min.roundToPx() * 2)
            val sides = if (constraints.hasBoundedWidth) (constraints.maxWidth - wanted).coerceIn(least, full) else full
            // Each side keeps its share of the padding as it shrinks.
            val before = if (full == 0) 0 else sides * startPx / full
            // Never wider than the content would like, so a label that fits is measured whole; narrower only when the room is.
            val innerMax = if (constraints.hasBoundedWidth) (constraints.maxWidth - sides).coerceAtLeast(0) else wanted
            val inner = constraints.copy(minWidth = (constraints.minWidth - sides).coerceIn(0, innerMax), maxWidth = innerMax)
            val placeable = measurable.measure(inner)
            val width = (placeable.width + sides).coerceIn(constraints.minWidth, constraints.maxWidth)
            layout(width, placeable.height) { placeable.placeRelative(before + (width - sides - placeable.width) / 2, 0) }
        },
    )

/** A control's colours on a toned surface (catalog-reach, fix 1): its [fill] and its label's and icon's [content], from tone [tone]. */
class ControlColors(val fill: androidx.compose.ui.graphics.Color, val content: androidx.compose.ui.graphics.Color, val tone: String, val inverted: Boolean = false)

/**
 * The colours a control drawn here takes from the toned surface round it (catalog-reach, fix 1): on a
 * Box, Card, Row or Column whose tone is neither `default` nor `weak` and names a control, the tone's
 * `control` and `controlContent`; null elsewhere, and the control keeps its recipe's.
 */
@Composable
@androidx.compose.runtime.ReadOnlyComposable
fun controlColors(): ControlColors? {
    val tone = com.orchel.catalog.g1.LocalSurfaceTone.current?.takeIf { it.givesControls } ?: return null
    return ControlColors(tone.control!!, tone.controlContent!!, tone.name!!)
}

/**
 * The colours this button takes on the toned surface round it (catalog-reach, fix 1): a `weak`,
 * `outline` or `elevated` button takes [controlColors]; a `filled` brand button on the `brand` tone draws
 * inverted (the tone's content as its fill, its fill as the label), so it stays visible. Null otherwise,
 * and for a disabled button, which keeps its recipe's disabled look.
 */
@Composable
@androidx.compose.runtime.ReadOnlyComposable
fun ButtonModel.tonedColors(): ControlColors? {
    if (!enabled) return null
    val tone = com.orchel.catalog.g1.LocalSurfaceTone.current ?: return null
    if (style == ButtonStyle.FILLED && type == ButtonType.BRAND && tone.name == "brand") return ControlColors(tone.content, tone.fill, "brand", inverted = true)
    if (style != ButtonStyle.WEAK && style != ButtonStyle.OUTLINE && style != ButtonStyle.ELEVATED) return null
    return controlColors()
}

/** The text of a child that is a Text (its literal or bound `text`), in the child's own data context; null otherwise. */
@Composable
internal fun childText(state: A2uiComponentState): String? {
    val model = (state as? A2uiComponentState.Success)?.component ?: return null
    if (model.type != "Text") return null
    return with(model.scope) { model.properties.bind(G2Properties.childText) }
}

// -- Button -----------------------------------------------------------------------------------------

/** `Button.type` (core-components): what the button means. [detail] is its part detail's first half (`containerBrandFilled`). */
enum class ButtonType(val wire: String, val detail: String) {
    BRAND("brand", "Brand"), NEUTRAL("neutral", "Neutral"), ERROR("error", "Error");

    companion object {
        fun of(wire: String?): ButtonType? = entries.firstOrNull { it.wire == wire }
    }
}

/** `Button.style` (core-components): how loud it is. [detail] is its part detail's second half. */
enum class ButtonStyle(val wire: String, val detail: String) {
    FILLED("filled", "Filled"), OUTLINE("outline", "Outline"), WEAK("weak", "Weak"), LINK("link", "Link"),

    /** catalog-range: a raised surface with brand content (Material's elevated button). */
    ELEVATED("elevated", "Elevated");

    companion object {
        fun of(wire: String?): ButtonStyle? = entries.firstOrNull { it.wire == wire }
    }
}

/**
 * A control's size (core-components): `Button.size` (all three), `ButtonGroup.size` and `Tabs.size`
 * (small and medium). [detail] names its part detail (`containerSmall`).
 */
enum class ControlSize(val wire: String, val detail: String) {
    SMALL("small", "Small"), MEDIUM("medium", "Medium"), LARGE("large", "Large");

    companion object {
        fun of(wire: String?): ControlSize? = entries.firstOrNull { it.wire == wire }
    }
}

/**
 * `Button.variant`: two forms (`icon`, `fab`) and five styles kept from before the axes, each read
 * as a [type] and a [style] through the catalog's fixed mapping (`orchel_axes` on
 * `Button.variant`, core-components): `default` neutral weak, `primary` brand filled, `tonal` brand
 * weak, `outlined` neutral outline, `borderless` brand link; `icon` is neutral link and `fab` brand
 * filled. `G2RecipesTest` holds this table to the catalog's.
 */
enum class ButtonVariant(val wire: String, val type: ButtonType, val style: ButtonStyle) {
    DEFAULT("default", ButtonType.NEUTRAL, ButtonStyle.WEAK),
    PRIMARY("primary", ButtonType.BRAND, ButtonStyle.FILLED),
    BORDERLESS("borderless", ButtonType.BRAND, ButtonStyle.LINK),
    OUTLINED("outlined", ButtonType.NEUTRAL, ButtonStyle.OUTLINE),
    TONAL("tonal", ButtonType.BRAND, ButtonStyle.WEAK),
    ICON("icon", ButtonType.NEUTRAL, ButtonStyle.LINK),
    FAB("fab", ButtonType.BRAND, ButtonStyle.FILLED),
    ;

    /** Whether the icon is the whole face and the child is only the accessible name. */
    val iconOnly: Boolean get() = this == ICON || this == FAB

    companion object {
        fun of(wire: String?): ButtonVariant = entries.firstOrNull { it.wire == wire } ?: DEFAULT
    }
}

/**
 * A Button as a pack draws it: the [label] child (drawn, or for [ButtonVariant.iconOnly] only its
 * text as [name]), the [variant], a leading [icon], [selected] when it is a toggle button (null
 * otherwise), [enabled] once its child is ready, and [onClick], which toggles `selected` (when bound)
 * and dispatches the action. [type], [style] and [size] are the axes (core-components): each given
 * axis wins over the variant's mapping; [size] is `medium` when absent (or a group's, [LocalControlSize]).
 */
class ButtonModel(
    val label: A2uiComponentState,
    val name: String?,
    val variant: ButtonVariant,
    val icon: String?,
    val selected: Boolean?,
    val enabled: Boolean,
    val onClick: () -> Unit,
    val type: ButtonType = variant.type,
    val style: ButtonStyle = variant.style,
    val size: ControlSize = ControlSize.MEDIUM,
    /**
     * Busy (catalog-gaps): `busy` is true, or a declared action this button raised waits for its
     * answer. A pack keeps the button's size, draws its progress indicator in place of the icon and
     * label, and announces [BUSY]; [onClick] raises nothing meanwhile.
     */
    val busy: Boolean = false,
    /** catalog-range `iconPosition: trailing`: the icon after the label; leading otherwise. */
    val iconTrailing: Boolean = false,
    /**
     * catalog-range `extended` with `variant: fab`: the child drawn as a label beside the icon, so it
     * is the visible name, and the fab as wide as its content.
     */
    val extended: Boolean = false,
) {
    /** Whether the icon is the whole face: an icon variant, or a fab that is not [extended]. */
    val glyphOnly: Boolean get() = variant.iconOnly && !extended

    companion object {
        /** What a busy button announces as its state. */
        const val BUSY = "Busy"
    }

    /** The axis detail a part is read on after its size: `BrandFilled`, `NeutralWeak`. */
    val axes: String get() = type.detail + style.detail
}

/**
 * The size a ButtonGroup that is not connected gives its Buttons that set none (core-components); null
 * outside one, where a Button is `medium`.
 */
val LocalControlSize = androidx.compose.runtime.compositionLocalOf<ControlSize?> { null }

/**
 * Orchel's `Button` (catalog-base-components): A2UI's `child`, `action` and `variant` (with Orchel's
 * `outlined`, `tonal`, `icon` and `fab`), plus `icon` and `selected`, a two-way boolean that makes
 * it a toggle button. The action is bound by [boundButtonAction] in every pack.
 */
abstract class ButtonComponent : A2uiComponent {
    final override val name = "Button"
    final override val description = "A button: a child label, an action, a variant, an optional leading icon and an optional selected toggle."
    final override val properties = listOf(CHILD, VARIANT, TYPE, STYLE, SIZE, A2uiBasicCatalogV1.Button.ActionProperty, ICON, SELECTED, ENABLED, BUSY, ICON_POSITION, EXTENDED, G2Properties.weight)

    /**
     * `enabled` and `busy` (catalog-gaps): anything but `true` for `enabled` disables, as anything but
     * `true` for `visible` hides; a disabled or busy button runs no action of any kind, local ones and
     * its toggle included. It is also busy while a declared action it raised waits ([LocalActionWaits]).
     */
    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val child = properties.get(CHILD) ?: return
        val action = boundButtonAction(properties) ?: return
        val toggle = if (properties.contains(SELECTED)) booleanInput(properties, "selected") else null
        val label = observeA2uiComponentState(child)
        val current by rememberUpdatedState(action)
        val scope = this
        val variant = ButtonVariant.of(properties.get(VARIANT))
        val groupSize = LocalControlSize.current
        val allowed = takesInput(properties, ENABLED)
        val flagged = properties.contains(BUSY) && properties.bind(BUSY) == true
        val waits = LocalActionWaits.current
        var wait by remember { mutableStateOf<ActionWait?>(null) }
        val busy = flagged || wait?.waiting() == true
        val enabled = label is A2uiComponentState.Success && allowed
        val extended = variant == ButtonVariant.FAB && properties.get(EXTENDED) == true
        val model = ButtonModel(
            label = label,
            name = if (variant.iconOnly && !extended) childText(label) else null,
            variant = variant,
            icon = properties.get(ICON),
            selected = toggle?.let { it.value ?: false },
            enabled = enabled,
            onClick = {
                if (enabled && !busy) {
                    toggle?.let { it.write(!(it.value ?: false)) }
                    wait = waits.raise(current) { scope.dispatchAction(it) }
                }
            },
            type = ButtonType.of(properties.get(TYPE)) ?: variant.type,
            style = ButtonStyle.of(properties.get(STYLE)) ?: variant.style,
            size = ControlSize.of(properties.get(SIZE)) ?: groupSize ?: ControlSize.MEDIUM,
            busy = busy,
            iconTrailing = properties.get(ICON_POSITION) == "trailing",
            extended = extended,
        )
        // census-batch-6: in a looked ButtonGroup, every button says whether it is selected (no divider beside it).
        com.orchel.catalog.style.LocalButtonGroupFace.current?.let { group -> androidx.compose.runtime.SideEffect { group.report(model.selected == true) } }
        // sdk-style: a looked Button keeps all its behaviour and takes its whole look from `look`, on every drawer set.
        properties.lookObject()?.let { return LookButton(model, it, modifier) }
        Draw(model, modifier)
    }

    @Composable
    abstract fun Draw(model: ButtonModel, modifier: Modifier)

    internal companion object {
        val CHILD = A2uiProperty.componentId("child", true, "The button's label, usually a Text; for icon and fab, its accessible name.")
        val VARIANT = G2Properties.enum("variant", ButtonVariant.entries.map { it.wire }, "A form (icon, fab), or a style kept from before the axes.")
        val TYPE = G2Properties.enum("type", ButtonType.entries.map { it.wire }, "What the button means: brand, neutral or error.")
        val STYLE = G2Properties.enum("style", ButtonStyle.entries.map { it.wire }, "How loud it is: filled, outline, weak, link or elevated.")
        val SIZE = G2Properties.enum("size", ControlSize.entries.map { it.wire }, "The visual height: small, medium or large.")
        val ICON = G2Properties.icon()
        val SELECTED = G2Properties.inputBoolean("selected", false, "A two-way boolean: the button is a toggle button.")

        /** Only `true` enables; a wrong type disables (not AndroidX's `dynamicBoolean` conversion, as `visible`). */
        val ENABLED = strictBoolean("enabled", "Whether the button can be pressed: a boolean, a path or a call; anything but true disables it.")
        val BUSY = strictBoolean("busy", "Whether the button shows progress in place of its label and raises nothing.")
        val ICON_POSITION = G2Properties.enum("iconPosition", listOf("leading", "trailing"), "The icon's side of the label; leading when absent.")
        val EXTENDED = G2Properties.flag("extended", "With variant fab, the child drawn as a label beside the icon.")

        private fun strictBoolean(key: String, description: String) = G2Properties.strictBoolean(key, description)
    }
}

// -- ButtonGroup ------------------------------------------------------------------------------------

/** Where a Button sits in a [ButtonGroupComponent], so the pack's Button can draw a connected group's shape. */
class ButtonGroupItem(val index: Int, val count: Int, val connected: Boolean) {
    val first: Boolean get() = index == 0
    val last: Boolean get() = index == count - 1
}

/** The group item the current Button is drawn as; null outside a ButtonGroup. */
val LocalButtonGroupItem = androidx.compose.runtime.compositionLocalOf<ButtonGroupItem?> { null }

/**
 * A ButtonGroup as a pack draws it: [count] children, each drawn by [child] with its [ButtonGroupItem]
 * provided, and the group's [size] (core-components): a connected group's track and segments, or in a
 * spaced group the size of each Button that sets none.
 */
class ButtonGroupModel(val count: Int, val connected: Boolean, val child: @Composable (index: Int, modifier: Modifier) -> Unit, val size: ControlSize = ControlSize.MEDIUM)

/** Orchel's `ButtonGroup`: its Button `children` in a row, spaced or `connected`. */
abstract class ButtonGroupComponent : A2uiComponent {
    final override val name = "ButtonGroup"
    final override val description = "A row of buttons, spaced or connected."
    final override val properties = listOf(CHILDREN, CONNECTED, SIZE, G2Properties.weight)

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val references = properties.bindChildReferences(CHILDREN).orEmpty()
        val connected = properties.get(CONNECTED) ?: false
        val size = ControlSize.of(properties.get(SIZE))?.takeIf { it != ControlSize.LARGE } ?: ControlSize.MEDIUM
        val scope = this
        // census-batch-6: a looked group draws its look under every drawer set; its buttons keep their own looks.
        properties.lookObject()?.let { return LookButtonGroup(references, connected, it, modifier) }
        Draw(
            ButtonGroupModel(
                references.size,
                connected,
                { index, childModifier ->
                    val item = remember(index, references.size, connected) { ButtonGroupItem(index, references.size, connected) }
                    androidx.compose.runtime.CompositionLocalProvider(LocalButtonGroupItem provides item, LocalControlSize provides size) {
                        ChildContent(scope.observeA2uiComponentState(references[index]), childModifier)
                    }
                },
                size,
            ),
            modifier,
        )
    }

    @Composable
    abstract fun Draw(model: ButtonGroupModel, modifier: Modifier)

    internal companion object {
        val CHILDREN = A2uiProperty.childList("children", true, "The Buttons, in order.")
        val CONNECTED = G2Properties.flag("connected", "Whether the buttons are drawn as one connected group.")
        val SIZE = G2Properties.enum("size", listOf(ControlSize.SMALL.wire, ControlSize.MEDIUM.wire), "The group's size: small or medium.")
    }
}

// -- Link -------------------------------------------------------------------------------------------

/**
 * A Link as a pack draws it: its [text]; [host], the destination host it announces, null when the
 * media policy refuses the URL (then it is drawn as plain text and opens nothing); and [open].
 */
class LinkModel(val text: String, val host: String?, val open: () -> Unit)

/** [text] as a link to [url], admitted on the binary's link origins only (catalog-fixes): off them, or with no URL, it opens nothing. */
@Composable
fun rememberLinkModel(text: String, url: String?): LinkModel {
    val context = LocalContext.current
    val admitted = remember(url) { url?.let { MediaPolicy.DEFAULT.admit(it, setOf(MediaSource.LINK)) } as? MediaRef.Remote }
    return LinkModel(text, admitted?.origin?.removePrefix("https://")) { if (admitted != null) ExternalLinks.open(context, admitted) }
}

/**
 * Orchel's `Link`: `text` and an https `url` on an origin the app's link list holds. Activating it opens
 * the URL in the system browser (an `ACTION_VIEW` intent; never a WebView) only after [MediaPolicy] admits it.
 */
abstract class LinkComponent : A2uiComponent {
    final override val name = "Link"
    final override val description = "A link that opens an https URL on an origin the app's link list holds, in the browser."
    final override val properties = listOf(TEXT, URL, ENABLED, G2Properties.weight)

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val text = properties.bind(TEXT) ?: return
        val url = properties.get(URL) ?: return
        val model = rememberLinkModel(text, url)
        // census-batch-6 `enabled`: false, the link opens nothing and is announced disabled.
        val enabled = takesInput(properties, ENABLED)
        properties.lookObject()?.let { return com.orchel.catalog.style.LookLink(model, enabled, it, modifier) }
        if (enabled) return Draw(model, modifier)
        // A pack's disabled link: its words as plain text at the pack's disabled opacity, opening nothing.
        Draw(LinkModel(model.text, null) {}, modifier.semantics { disabled() }.lookOpacity(com.orchel.catalog.LocalOrchelTokens.current.opacity.disabled))
    }

    @Composable
    abstract fun Draw(model: LinkModel, modifier: Modifier)

    internal companion object {
        val TEXT = A2uiProperty.dynamicString("text", true, "The link text.")
        val URL = G2Properties.literal("url", true, "An https URL on an origin the app's link list holds.")
        val ENABLED = G2Properties.enabled()
    }
}

// -- Chip -------------------------------------------------------------------------------------------

/**
 * A Chip as a pack draws it: its [label], a leading [icon], [selected] when it is a filter chip
 * (null otherwise), and [onClick], null for a chip with neither an action nor a selection (drawn,
 * not activatable). [onRemove] (catalog-range `remove`) is a trailing close button, its own target
 * named [removeName], raising `remove` and never the chip's action; null without one.
 */
class ChipModel(
    val label: String,
    val icon: String?,
    val selected: Boolean?,
    val onClick: (() -> Unit)?,
    val onRemove: (() -> Unit)? = null,
    /** catalog-reach `dropdown`: a trailing chevron (`expandMore`, the recipe's `chevron`), announced as opening a list. */
    val dropdown: Boolean = false,
    /** looked-controls `enabled`: disabled, the chip is drawn and announced disabled and neither it nor its remove takes a press. */
    val enabled: Boolean = true,
) {
    /** The remove button's accessible name ([ChipRemoveContract]): "Remove" and the label. */
    val removeName: String get() = ChipRemoveContract(label, null).removeSemantics().name.orEmpty()
}

/**
 * Orchel's `Chip`: an action chip (`action`) or a filter chip (`selected`, two-way), with a label and
 * an icon, and (catalog-range) a trailing `remove` button.
 */
abstract class ChipComponent : A2uiComponent {
    final override val name = "Chip"
    final override val description = "A compact action or filter."
    final override val properties = listOf(LABEL, ICON, ACTION, SELECTED, REMOVE, DROPDOWN, ENABLED, G2Properties.weight)

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val label = properties.get(LABEL) ?: return
        // A2UI's action property is required in its own schema: read only when the chip has one.
        val action = if (properties.contains(ACTION)) boundButtonAction(properties) else null
        val toggle = if (properties.contains(SELECTED)) booleanInput(properties, "selected") else null
        // looked-controls `enabled`: anything but true disables; a disabled chip writes and raises nothing.
        val enabled = takesInput(properties, ENABLED)
        val current by rememberUpdatedState(action)
        val live by rememberUpdatedState(enabled)
        val scope = this
        val onClick: (() -> Unit)? = if (action == null && toggle == null) null else {
            {
                if (live) {
                    toggle?.let { it.write(!(it.value ?: false)) }
                    current?.let(scope::dispatchAction)
                }
            }
        }
        val remove = boundAction(properties, REMOVE.key)
        val currentRemove by rememberUpdatedState(remove)
        val onRemove: (() -> Unit)? = if (remove == null) null else ({ if (live) currentRemove?.let(scope::dispatchAction) })
        val model = ChipModel(label, properties.get(ICON), toggle?.let { it.value ?: false }, onClick, onRemove, properties.get(DROPDOWN) ?: com.orchel.catalog.g1.Defaults.chipDropdown, enabled)
        // looked-controls: a looked Chip keeps its action, selection, dropdown and remove and takes its whole look from `look`.
        properties.lookObject()?.let { return LookChip(model, it, modifier) }
        Draw(model, modifier)
    }

    @Composable
    abstract fun Draw(model: ChipModel, modifier: Modifier)

    internal companion object {
        val LABEL = G2Properties.literal("label", true, "The chip's text.")
        val ICON = G2Properties.icon()
        val ACTION = A2uiProperty.action("action", false, "What the chip does when activated.")
        val SELECTED = G2Properties.inputBoolean("selected", false, "A two-way boolean: the chip is a filter chip.")
        val REMOVE = A2uiProperty.action("remove", false, "A trailing close button raising this, not the chip's action.")
        val DROPDOWN = A2uiProperty.boolean("dropdown", false, "A trailing chevron; the chip is announced as opening a list.")
        val ENABLED = G2Properties.enabled()
    }
}

// -- TextField --------------------------------------------------------------------------------------

enum class TextFieldVariant(val wire: String) {
    SHORT_TEXT("shortText"), LONG_TEXT("longText"), NUMBER("number"), EMAIL("email"), PHONE("phone"), SEARCH("search"), ONE_TIME_CODE("oneTimeCode"),

    /** core-components: a masked password with a show and hide toggle. */
    PASSWORD("password");

    companion object {
        fun of(wire: String?): TextFieldVariant = entries.firstOrNull { it.wire == wire } ?: SHORT_TEXT
    }
}

/**
 * A TextField as a pack draws it: [label], the [value] the data model holds, the [variant] (its
 * keyboard and IME action from [textKeyboard]), [placeholder], [supportingText], [maxLength] (with
 * a counter), and [onChange], which dispatches what the person types. [prefix] and [suffix] are fixed
 * text around the input, never part of the value, and [icon] a leading glyph (core-components).
 */
class TextFieldModel(
    val label: String,
    val value: String?,
    val variant: TextFieldVariant,
    val placeholder: String?,
    val supportingText: String?,
    val maxLength: Int?,
    val onChange: (String) -> Unit,
    val prefix: String? = null,
    val suffix: String? = null,
    val icon: String? = null,
    /** catalog-range `error`: with text, the invalid state, shown in place of [supportingText] and announced when it appears. */
    val error: String? = null,
    /** catalog-range `enabled`: a disabled field keeps its value and takes no input. */
    val enabled: Boolean = true,
    /** catalog-range `readOnly`: the value shows and can be selected and copied, never changed. */
    val readOnly: Boolean = false,
    /** catalog-range `boxes`: one box per character, 4 to 8; null for a plain field. */
    val boxes: Int? = null,
    /** catalog-range `action`: raised by the keyboard's return key, and by a box field once it is full; null without one. */
    val onAction: (() -> Unit)? = null,
) {
    /** The field's behaviour ([TextFieldContract]): editable, invalid, the boxes' clamp. */
    val contract: TextFieldContract get() = TextFieldContract(enabled, readOnly, error, boxes, onAction?.let { ACTION_MARK })

    /** The help line under the field: the error while invalid, the supporting text otherwise. */
    val help: String? get() = if (contract.invalid) error else supportingText

    /** The return key: [onAction] when the field has one (and is enabled); true when it was raised. */
    fun submit(): Boolean {
        if (contract.imeAction().isEmpty()) return false
        onAction?.invoke()
        return true
    }

    private companion object {
        /** A stand-in for the bound action in the contract, which only asks whether there is one. */
        val ACTION_MARK = kotlinx.serialization.json.JsonPrimitive("action")
    }
}

/**
 * Orchel's `TextField`: A2UI's `label`, `value` and `variant` (with Orchel's `email`, `phone`,
 * `search` and `oneTimeCode`), plus `placeholder`, `supportingText` and `maxLength`. What the person
 * types is written through the two-way helper (the local action `set` on the bound path); the value
 * the shell hydrates back is shown without moving the cursor ([rememberEchoingTextFieldState]).
 */
/**
 * While a field has focus, all of it follows the keyboard into view, label and help included: Compose
 * keeps in view only the line of text, and only once something is typed or while it was in view a frame
 * ago, and the inset moves faster than that (seen under a `Scaffold`'s bottom, catalog-fixes).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.staysAboveTheKeyboard(): Modifier {
    val requester = remember { BringIntoViewRequester() }
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current)
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(focused, keyboard) {
        if (focused && keyboard > 0) {
            withFrameNanos { }
            requester.bringIntoView()
        }
    }
    return bringIntoViewRequester(requester).onFocusEvent { focused = it.hasFocus }
}

abstract class TextFieldComponent : A2uiComponent {
    final override val name = "TextField"
    final override val description = "A text input with a visible label."
    final override val properties = listOf(LABEL, VALUE, VARIANT, PLACEHOLDER, SUPPORTING, MAX_LENGTH, PREFIX, SUFFIX, ICON, ERROR, ENABLED, READ_ONLY, BOXES, ACTION, G2Properties.weight)

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val label = properties.get(LABEL) ?: return
        val input = stringInput(properties, "value")
        val variant = TextFieldVariant.of(properties.get(VARIANT))
        val action = boundAction(properties, ACTION.key)
        val current by rememberUpdatedState(action)
        val scope = this
        // Boxes only with a code, a number or a password (the validator's rule), and only 4 to 8.
        val boxes = properties.get(BOXES)?.toInt()?.takeIf { it in 4..8 && variant in BOXED }
        val model = TextFieldModel(
            label = label,
            value = input.value,
            variant = variant,
            placeholder = properties.get(PLACEHOLDER),
            supportingText = properties.get(SUPPORTING),
            maxLength = (boxes ?: properties.get(MAX_LENGTH)?.toInt())?.takeIf { it > 0 },
            onChange = input::write,
            prefix = properties.get(PREFIX)?.takeIf { it.isNotBlank() },
            suffix = properties.get(SUFFIX)?.takeIf { it.isNotBlank() },
            icon = properties.get(ICON),
            error = if (properties.contains(ERROR)) properties.bind(ERROR)?.takeIf { it.isNotEmpty() } else null,
            enabled = takesInput(properties, ENABLED),
            readOnly = properties.get(READ_ONLY) == true,
            boxes = boxes,
            onAction = if (action == null) null else ({ current?.let(scope::dispatchAction) }),
        )
        // sdk-style: a looked TextField (not a box field) keeps its input and takes its whole look from `look`.
        properties.lookObject()?.takeIf { boxes == null }?.let { return LookTextField(model, it, modifier.staysAboveTheKeyboard()) }
        Draw(model, modifier.staysAboveTheKeyboard())
    }

    @Composable
    abstract fun Draw(model: TextFieldModel, modifier: Modifier)

    internal companion object {
        val LABEL = G2Properties.literal("label", true, "The visible label and the field's name.")
        val VALUE = G2Properties.inputString("value", true, "A two-way string.")
        val VARIANT = G2Properties.enum("variant", TextFieldVariant.entries.map { it.wire }, "The kind of text, which picks the keyboard.")
        val PLACEHOLDER = G2Properties.literal("placeholder", false, "A hint shown while the field is empty.")
        val SUPPORTING = G2Properties.literal("supportingText", false, "Help text under the field.")
        val MAX_LENGTH = G2Properties.number("maxLength", false, "The most characters the field takes.")
        val PREFIX = G2Properties.literal("prefix", false, "Fixed text before the input, never part of the value.")
        val SUFFIX = G2Properties.literal("suffix", false, "Fixed text after the input, never part of the value.")
        val ICON = G2Properties.icon()
        val ERROR = G2Properties.error()
        val ENABLED = G2Properties.enabled()
        val READ_ONLY = G2Properties.flag("readOnly", "The value shows and can be selected and copied, never changed.")
        val BOXES = G2Properties.number("boxes", false, "One box per character, 4 to 8, with oneTimeCode, number or password.")
        val ACTION = A2uiProperty.action("action", false, "Raised by the keyboard's return key.")

        /** The variants a field may draw as boxes. */
        private val BOXED = setOf(TextFieldVariant.ONE_TIME_CODE, TextFieldVariant.NUMBER, TextFieldVariant.PASSWORD)
    }
}

// -- CheckBox and Switch ----------------------------------------------------------------------------

/**
 * A CheckBox as a pack draws it: [label], the tri-state [state], and [onToggle] (mixed or off to on,
 * on to off); with a [description] (core-components) the label is the row's title and the description
 * a line under it, and the whole row toggles.
 */
class CheckBoxModel(val label: String, val state: ToggleableState, val onToggle: () -> Unit, val description: String? = null, val enabled: Boolean = true)

/** Orchel's `CheckBox`: a label, a two-way boolean `value` and a read-only `indeterminate` (tri-state, "partially checked"). */
abstract class CheckBoxComponent : A2uiComponent {
    final override val name = "CheckBox"
    final override val description = "A checkbox with a label; the whole row is the target."
    final override val properties = listOf(LABEL, VALUE, INDETERMINATE, DESCRIPTION, ENABLED, G2Properties.weight)

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val label = properties.get(LABEL) ?: return
        val input = booleanInput(properties, "value")
        val mixed = properties.contains(INDETERMINATE) && properties.bind(INDETERMINATE) == true
        val checked = input.value ?: false
        val state = when {
            mixed -> ToggleableState.Indeterminate
            checked -> ToggleableState.On
            else -> ToggleableState.Off
        }
        val enabled = takesInput(properties, ENABLED)
        val model = CheckBoxModel(label, state, { if (enabled) input.write(state != ToggleableState.On) }, properties.get(DESCRIPTION)?.takeIf { it.isNotBlank() }, enabled)
        // looked-controls: a looked CheckBox keeps its value, `indeterminate` and the whole row's toggle.
        properties.lookObject()?.let { return LookCheckBox(model, it, modifier) }
        Draw(model, modifier)
    }

    @Composable
    abstract fun Draw(model: CheckBoxModel, modifier: Modifier)

    internal companion object {
        val LABEL = G2Properties.literal("label", true, "The label; the whole row is the target.")
        val VALUE = G2Properties.inputBoolean("value", true, "A two-way boolean.")
        val INDETERMINATE = G2Properties.inputBoolean("indeterminate", false, "Shows the partially checked state.")
        val DESCRIPTION = G2Properties.literal("description", false, "A line under the label; with it, the label is the row's title.")
        val ENABLED = G2Properties.enabled()
    }
}

/** A Switch as a pack draws it: its [label], stable across states, [checked], [onChange], and an optional [description] under the label (core-components). */
class SwitchModel(val label: String, val checked: Boolean, val onChange: (Boolean) -> Unit, val description: String? = null, val enabled: Boolean = true)

/** Orchel's `Switch`: a label that never changes with the state, and a two-way boolean `value`. */
abstract class SwitchComponent : A2uiComponent {
    final override val name = "Switch"
    final override val description = "An on/off switch with a label; the whole row is the target."
    final override val properties = listOf(LABEL, VALUE, DESCRIPTION, ENABLED, G2Properties.weight)

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val label = properties.get(LABEL) ?: return
        val input = booleanInput(properties, "value")
        val enabled = takesInput(properties, ENABLED)
        val model = SwitchModel(label, input.value ?: false, { if (enabled) input.write(it) }, properties.get(DESCRIPTION)?.takeIf { it.isNotBlank() }, enabled)
        // looked-controls: a looked Switch keeps its value and the whole row's toggle.
        properties.lookObject()?.let { return LookSwitch(model, it, modifier) }
        Draw(model, modifier)
    }

    @Composable
    abstract fun Draw(model: SwitchModel, modifier: Modifier)

    internal companion object {
        val LABEL = G2Properties.literal("label", true, "The label, stable across states.")
        val VALUE = G2Properties.inputBoolean("value", true, "A two-way boolean.")
        val DESCRIPTION = G2Properties.literal("description", false, "A line under the label; with it, the label is the row's title.")
        val ENABLED = G2Properties.enabled()
    }
}

// -- ChoicePicker -----------------------------------------------------------------------------------

class ChoiceOption(val label: String, val value: String, val icon: String?)

enum class ChoiceStyle(val wire: String) {
    CHECKBOX("checkbox"), CHIPS("chips"), RADIO("radio"), DROPDOWN("dropdown"), SEGMENTED("segmented"),

    /** catalog-range: one choice on a snapping wheel (single choice only). */
    WHEEL("wheel");

    companion object {
        fun of(wire: String?): ChoiceStyle = entries.firstOrNull { it.wire == wire } ?: CHECKBOX
    }
}

/**
 * A ChoicePicker as a pack draws it: its [label], [options], the [selected] values, [multiple]
 * (`multipleSelection`) or exclusive, the [style], [filterable], and [onSelect], which selects an
 * option (exclusive) or toggles it (multiple) and writes the whole list in the options' order.
 */
class ChoicePickerModel(
    val label: String?,
    val options: List<ChoiceOption>,
    val selected: List<String>,
    val multiple: Boolean,
    val style: ChoiceStyle,
    val filterable: Boolean,
    val onSelect: (String) -> Unit,
    /** catalog-range `enabled`: disabled, the options show and nothing is chosen. */
    val enabled: Boolean = true,
    /** catalog-range `error`: with text, the invalid state, shown under the options and announced. */
    val error: String? = null,
) {
    fun isSelected(option: ChoiceOption): Boolean = option.value in selected

    /** Whether the error shows ([ChoicePickerContract.invalid]). */
    val invalid: Boolean get() = !error.isNullOrEmpty()

    /** The selected options' labels, as a dropdown shows them. */
    val summary: String get() = options.filter(::isSelected).joinToString(", ") { it.label }

    /** The options whose label contains [query], ignoring case; all of them for a blank query. */
    fun filtered(query: String): List<ChoiceOption> =
        if (query.isBlank()) options else options.filter { it.label.contains(query.trim(), ignoreCase = true) }
}

/**
 * A disabled picker is one disabled group (a11y-audits): its label, options and error line sit inside a
 * node a screen reader and Android's audit read as disabled, so the dimmed label is known to belong to
 * an inactive control. Nothing changes while it is enabled.
 */
fun Modifier.pickerGroup(model: ChoicePickerModel): Modifier = if (model.enabled) this else semantics { disabled() }

/**
 * Orchel's `ChoicePicker`: A2UI's `label`, `variant`, `options`, `value` (two-way string list),
 * `displayStyle` (with Orchel's `radio`, `dropdown` and `segmented`) and `filterable`; options may
 * carry an `icon`.
 */
abstract class ChoicePickerComponent : A2uiComponent {
    final override val name = "ChoicePicker"
    final override val description = "A choice of one or several options."
    final override val properties = listOf(LABEL, VARIANT, OPTIONS, VALUE, DISPLAY_STYLE, FILTERABLE, ENABLED, ERROR, G2Properties.weight)

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        // Read when drawn: a literal list as written, or (catalog-gaps) the bound list as the data model holds it now.
        val resolved = properties.bind(OPTIONS_RESOLVED)
        val options = (if (resolved is Map<*, *>) boundOptions(resolved) else parseOptions(resolved))?.takeIf { it.isNotEmpty() } ?: return
        val variant = properties.get(VARIANT)
        val input = choiceInput(properties, "value", singleChoice = variant == "mutuallyExclusive")
        val selected = input.value.orEmpty()
        val multiple = variant == "multipleSelection"
        val enabled = takesInput(properties, ENABLED)
        // A wheel picks one ([ChoicePickerContract]); a multiple picker the validator would refuse draws its default style.
        val style = ChoiceStyle.of(properties.get(DISPLAY_STYLE)).let { if (it == ChoiceStyle.WHEEL && multiple) ChoiceStyle.CHECKBOX else it }
        val contract = ChoicePickerContract(enabled = enabled, wheel = style == ChoiceStyle.WHEEL, multiple = multiple)
        val model = ChoicePickerModel(
            label = properties.get(LABEL),
            options = options,
            selected = selected,
            multiple = multiple,
            style = style,
            filterable = properties.get(FILTERABLE) ?: false,
            enabled = enabled,
            error = if (properties.contains(ERROR)) properties.bind(ERROR)?.takeIf { it.isNotEmpty() } else null,
            onSelect = onSelect@{ value ->
                if (contract.choose(options.indexOfFirst { it.value == value }) == null) return@onSelect
                val next = when {
                    !multiple -> listOf(value)
                    value in selected -> selected - value
                    else -> options.map { it.value }.filter { it in selected || it == value }
                }
                if (next != selected) input.write(next)
            },
        )
        // census-batch-5: a looked segmented picker draws its look under every drawer set; other styles keep the pack's.
        if (style == ChoiceStyle.SEGMENTED) properties.lookObject()?.let { return LookChoicePicker(model, it, modifier) }
        Draw(model, modifier)
    }

    @Composable
    abstract fun Draw(model: ChoicePickerModel, modifier: Modifier)

    internal companion object {
        val LABEL = G2Properties.literal("label", false, "The group's label.")
        val VARIANT = G2Properties.enum("variant", listOf("multipleSelection", "mutuallyExclusive"), "One option or several.")
        val OPTIONS = A2uiProperty.custom(
            "options",
            // A literal list, or (catalog-gaps) an options binding as the device's v0.9 adapter writes it.
            androidx.a2ui.model.schema.A2uiAnySchema(
                "The options, in order: a literal list, or the items of a list in data by the leaves named for each option's label and value.",
                listOf(
                    androidx.a2ui.model.schema.A2uiSchemaKeyword.AnyOf(
                        listOf(
                            A2uiArraySchema(
                                A2uiObjectSchema(
                                    mapOf("label" to A2uiStringSchema("The option's text."), "value" to A2uiStringSchema("The option's stable value."), "icon" to A2uiStringSchema("A catalog icon name.")),
                                    setOf("label", "value"),
                                ),
                                "The options, in order.",
                            ),
                            A2uiObjectSchema(
                                mapOf(
                                    "items" to androidx.a2ui.model.schema.commontypes.A2uiDataBindingSchema("The list in data whose items are the options."),
                                    "label" to A2uiStringSchema("The leaf of each item that is its option's text."),
                                    "value" to A2uiStringSchema("The leaf of each item that is its option's stable value."),
                                ),
                                setOf("items", "label", "value"),
                                false,
                                null,
                            ),
                        ),
                    ),
                ),
            ),
            ::parseOptions,
            true,
        )
        val VALUE = G2Properties.inputStringList("value", true, "A two-way list of the selected values.")
        val DISPLAY_STYLE = G2Properties.enum("displayStyle", ChoiceStyle.entries.map { it.wire }, "How the options are presented.")
        val FILTERABLE = G2Properties.flag("filterable", "Whether a filter field narrows the options.")
        val ENABLED = G2Properties.enabled()
        val ERROR = G2Properties.error()

        /**
         * `options` resolved in the component's data context: the literal list, or (catalog-gaps) an
         * options binding as the device's v0.9 adapter writes it, `{"items": {"path": p}, "label": l,
         * "value": v}`, whose `items` the engine resolves to the list at `p` and keeps current.
         */
        private val OPTIONS_RESOLVED = A2uiProperty.dynamicCustom<Any>("options", OPTIONS.schema, { it }, false)

        /** The most options drawn from data, as the catalog's literal list allows. */
        const val MAX_OPTIONS = 32

        /**
         * Options from data (catalog-gaps): each item's [binding] `label` and `value` leaves; the first
         * [MAX_OPTIONS] items with a string label and value, the rest skipped. Empty while the list is
         * not yet filled.
         */
        private fun boundOptions(binding: Map<*, *>): List<ChoiceOption> {
            val labelKey = binding["label"] as? String ?: return emptyList()
            val valueKey = binding["value"] as? String ?: return emptyList()
            val items = binding["items"] as? List<*> ?: return emptyList()
            return items.asSequence().mapNotNull { item ->
                val option = item as? Map<*, *> ?: return@mapNotNull null
                val label = option[labelKey] as? String ?: return@mapNotNull null
                val value = option[valueKey] as? String ?: return@mapNotNull null
                ChoiceOption(label, value, null)
            }.take(MAX_OPTIONS).toList()
        }

        fun parseOptions(raw: Any?): List<ChoiceOption>? = (raw as? List<*>)?.mapNotNull { item ->
            val option = item as? Map<*, *> ?: return@mapNotNull null
            val label = option["label"] as? String ?: return@mapNotNull null
            val value = option["value"] as? String ?: return@mapNotNull null
            ChoiceOption(label, value, option["icon"] as? String)
        }
    }
}

// -- Slider -----------------------------------------------------------------------------------------

/** The most divisions a slider draws and snaps to, the catalog's own bound (`steps`, 1 to 100). */
private const val MOST_DIVISIONS = 100

/**
 * A Slider as a pack draws it: its [label], the range [min]..[max], [value] and, for a range,
 * [valueEnd] (null for a single slider), [steps] intermediate stops (Compose's sense: 0 is
 * continuous), [onValue] and [onValueEnd], which quantize, keep the thumbs in order and write.
 */
class SliderModel(
    val label: String?,
    val min: Float,
    val max: Float,
    val value: Float,
    val valueEnd: Float?,
    val steps: Int,
    val onValue: (Float) -> Unit,
    val onValueEnd: (Float) -> Unit,
    /** census-batch-4 `enabled`: false, it takes no press or key, writes nothing and is announced disabled. */
    val enabled: Boolean = true,
) {
    /** One step: a division when [steps] is set, a hundredth of the range otherwise (keys and custom actions). */
    val step: Float get() = (max - min) / if (steps > 0) steps + 1 else 100

    /** [v] on the nearest stop, within the range. */
    fun snap(v: Float): Float {
        val bounded = v.coerceIn(min, max)
        if (steps <= 0) return bounded
        val k = kotlin.math.round((bounded - min) / step)
        return (min + k * step).coerceIn(min, max)
    }

    /** What a thumb at [v] announces. */
    fun valueText(v: Float): String = formatNumber(v.toDouble())
}

/**
 * Orchel's `Slider`: A2UI's `label`, `min`, `max`, `value` (two-way number), plus `steps` (divisions)
 * and `valueEnd`, a second two-way number that makes it a range.
 */
abstract class SliderComponent : A2uiComponent {
    final override val name = "Slider"
    final override val description = "A value, or a range, on a track."
    final override val properties = listOf(LABEL, MIN, MAX, VALUE, STEPS, VALUE_END, ENABLED, G2Properties.weight)

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val min = properties.get(MIN)?.drawn() ?: 0f
        val max = (properties.get(MAX)?.drawn() ?: return).let { if (it > min) it else min + 1f }
        val start = numberInput(properties, "value")
        val end = if (properties.contains(VALUE_END)) numberInput(properties, "valueEnd") else null
        val divisions = (properties.get(STEPS)?.whole() ?: 0).coerceIn(0, MOST_DIVISIONS)
        // census-batch-4 `enabled`: anything but true disables; a disabled slider writes nothing.
        val enabled = takesInput(properties, ENABLED)
        val endValue = end?.let { (it.value?.drawn() ?: max).coerceIn(min, max) }
        val value = (start.value?.drawn() ?: min).coerceIn(min, endValue ?: max)
        lateinit var model: SliderModel
        model = SliderModel(
            label = properties.get(LABEL),
            min = min,
            max = max,
            value = value,
            valueEnd = endValue,
            steps = (divisions - 1).coerceAtLeast(0),
            onValue = { v ->
                val next = model.snap(v).coerceAtMost(endValue ?: max)
                if (enabled && next != value) start.write(quantized(next, model))
            },
            onValueEnd = { v ->
                val next = model.snap(v).coerceAtLeast(value)
                if (enabled && end != null && next != endValue) end.write(quantized(next, model))
            },
            enabled = enabled,
        )
        // census-batch-4: a looked slider draws its look under every drawer set.
        properties.lookObject()?.let { return LookSlider(model, it, modifier) }
        Draw(model, modifier)
    }

    @Composable
    abstract fun Draw(model: SliderModel, modifier: Modifier)

    internal companion object {
        val LABEL = G2Properties.literal("label", false, "The label.")
        val MIN = G2Properties.number("min", false, "The least value; 0 when absent.")
        val MAX = G2Properties.number("max", true, "The greatest value.")
        val VALUE = G2Properties.inputNumber("value", true, "A two-way number: the value, or the range's start.")
        val STEPS = G2Properties.number("steps", false, "The number of divisions the value snaps to.")
        val VALUE_END = G2Properties.inputNumber("valueEnd", false, "A two-way number: the range's end.")
        val ENABLED = G2Properties.enabled()

        /** [v] as written: free of float noise (a stop computed in doubles, or two decimals when continuous). */
        private fun quantized(v: Float, model: SliderModel): Double {
            if (model.steps > 0) {
                val step = (model.max.toDouble() - model.min) / (model.steps + 1)
                val k = kotlin.math.round((v - model.min) / step)
                return round6(model.min + k * step)
            }
            return kotlin.math.round(v * 100.0) / 100.0
        }

        private fun round6(v: Double): Double = kotlin.math.round(v * 1e6) / 1e6
    }
}

// -- Stepper ----------------------------------------------------------------------------------------

/**
 * A Stepper as a pack draws it: its [label], [value], bounds and [step], [canDecrement] and
 * [canIncrement], [valueText] (the value, with "minimum" or "maximum" when reached), and
 * [onValue], which writes a value within the bounds.
 *
 * catalog-range ([StepperContract]): [compact] draws one pill of minus, value and plus with no visible
 * label (it stays the name); with [emptyLabel], at the minimum one button with that label stands in
 * for the pill ([showsEmpty]) and raises the increment; with [onIncrement] and [onDecrement] the value
 * is only shown and each button raises its action, the host writing the value ([displayOnly]);
 * [enabled] false disables both buttons and every adjustment.
 */
class StepperModel(
    val label: String,
    val value: Double,
    val min: Double,
    val max: Double,
    val step: Double,
    val onValue: (Double) -> Unit,
    val compact: Boolean,
    val emptyLabel: String?,
    val enabled: Boolean,
    val onIncrement: (() -> Unit)?,
    val onDecrement: (() -> Unit)?,
) {
    /** A plain stepper: labelled, writing its value, enabled. */
    constructor(label: String, value: Double, min: Double, max: Double, step: Double, onValue: (Double) -> Unit) :
        this(label, value, min, max, step, onValue, compact = false, emptyLabel = null, enabled = true, onIncrement = null, onDecrement = null)

    private val contract = StepperContract(
        value, min, max, step,
        increment = onIncrement?.let { INCREMENT_MARK },
        decrement = onDecrement?.let { DECREMENT_MARK },
        emptyLabel = emptyLabel,
        enabled = enabled,
    )

    /** Whether the value is only shown: the two actions are given, and the stepper never writes it. */
    val displayOnly: Boolean get() = contract.displayOnly

    val canDecrement: Boolean get() = contract.canDecrement()
    val canIncrement: Boolean get() = contract.canIncrement()
    val shown: String get() = formatNumber(value)
    val valueText: String get() = when {
        value <= min -> "$shown, minimum"
        value >= max -> "$shown, maximum"
        else -> shown
    }

    /** Whether the [emptyLabel] button shows in place of the pill: there is one and the value is at the minimum. */
    val showsEmpty: Boolean get() = emptyLabel != null && value <= min

    /** The empty button's accessible name: its label and the stepper's. */
    val emptyName: String get() = "$emptyLabel $label"

    fun decrement(): Boolean = carryOut(contract.decrement(), onDecrement)

    fun increment(): Boolean = carryOut(contract.increment(), onIncrement)

    /** A press as the contract answers it: its action raised, or the next value written; true when either happened. */
    private fun carryOut(answer: Pair<List<com.orchel.core.contract.Raise>, Double?>, raise: (() -> Unit)?): Boolean {
        val (raises, next) = answer
        if (raises.isNotEmpty()) {
            raise?.invoke()
            return true
        }
        return next?.let(::set) ?: false
    }

    /** Writes [v] within the bounds; true when the value changed. A display-only or disabled stepper writes nothing. */
    fun set(v: Double): Boolean {
        if (!enabled || displayOnly) return false
        val next = kotlin.math.round(v.coerceIn(min, max) * 1e6) / 1e6
        if (next == value) return false
        onValue(next)
        return true
    }

    private companion object {
        /** Stand-ins for the bound actions in the contract, which only asks whether there are any. */
        val INCREMENT_MARK = kotlinx.serialization.json.JsonPrimitive("increment")
        val DECREMENT_MARK = kotlinx.serialization.json.JsonPrimitive("decrement")
    }
}

/**
 * Orchel's `Stepper`: a label, a two-way number `value`, and `min`, `max` and `step`; catalog-range adds
 * `compact`, `emptyLabel`, `increment` and `decrement` (with both, the value is display-only) and `enabled`.
 */
abstract class StepperComponent : A2uiComponent {
    final override val name = "Stepper"
    final override val description = "A number changed one step at a time."
    final override val properties = listOf(LABEL, VALUE, MIN, MAX, STEP, COMPACT, EMPTY_LABEL, INCREMENT, DECREMENT, ENABLED, G2Properties.weight)

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val label = properties.get(LABEL) ?: return
        val input = numberInput(properties, "value")
        val min = properties.get(MIN)?.toDouble() ?: 0.0
        val max = (properties.get(MAX)?.toDouble() ?: DEFAULT_MAX).coerceAtLeast(min)
        val step = properties.get(STEP)?.toDouble()?.takeIf { it > 0 } ?: 1.0
        val value = (input.value ?: min).coerceIn(min, max)
        val increment = boundAction(properties, INCREMENT.key)
        val decrement = boundAction(properties, DECREMENT.key)
        val raiseUp by rememberUpdatedState(increment)
        val raiseDown by rememberUpdatedState(decrement)
        val scope = this
        // The actions take effect together ([StepperContract.displayOnly]); one alone is the validator's to refuse.
        val raises = increment != null && decrement != null
        val model = StepperModel(
            label = label,
            value = value,
            min = min,
            max = max,
            step = step,
            onValue = input::write,
            compact = properties.get(COMPACT) == true,
            emptyLabel = properties.get(EMPTY_LABEL)?.takeIf { it.isNotBlank() },
            enabled = takesInput(properties, ENABLED),
            onIncrement = if (raises) ({ raiseUp?.let(scope::dispatchAction) }) else null,
            onDecrement = if (raises) ({ raiseDown?.let(scope::dispatchAction) }) else null,
        )
        // census-batch-5: a looked stepper draws its look under every drawer set.
        properties.lookObject()?.let { return LookStepper(model, it, modifier) }
        Draw(model, modifier)
    }

    @Composable
    abstract fun Draw(model: StepperModel, modifier: Modifier)

    internal companion object {
        /** The greatest value when `max` is absent (the scope's own bounds still apply to the write). */
        const val DEFAULT_MAX = 999.0

        val LABEL = G2Properties.literal("label", true, "The label.")
        val VALUE = G2Properties.inputNumber("value", true, "A two-way number; display-only with increment and decrement.")
        val MIN = G2Properties.number("min", false, "The least value; 0 when absent.")
        val MAX = G2Properties.number("max", false, "The greatest value.")
        val STEP = G2Properties.number("step", false, "How much one press changes the value; 1 when absent.")
        val COMPACT = G2Properties.flag("compact", "No visible label, which stays the name; one pill of minus, value and plus.")
        val EMPTY_LABEL = G2Properties.literal("emptyLabel", false, "At the minimum, one button with this label in place of the pill.")
        val INCREMENT = A2uiProperty.action("increment", false, "Raised by plus, with decrement; the value is then only shown.")
        val DECREMENT = A2uiProperty.action("decrement", false, "Raised by minus, with increment; the value is then only shown.")
        val ENABLED = G2Properties.enabled()
    }
}

// -- Rating -----------------------------------------------------------------------------------------

/**
 * A Rating as a pack draws it: its [label], [value] of [max] stars, [readOnly], [valueText]
 * ("3 of 5"), and [onRate], which writes a whole number of stars from 1 to [max].
 */
class RatingModel(val label: String?, val value: Double, val max: Int, val readOnly: Boolean, val onRate: (Int) -> Unit) {
    val valueText: String get() = "${formatNumber(value)} of $max"

    /** How star [index] (0-based) is filled: 1 full, 0.5 half, 0 empty. */
    fun fill(index: Int): Float = when {
        value >= index + 1 -> 1f
        value >= index + 0.5 -> 0.5f
        else -> 0f
    }

    fun rate(stars: Int) {
        val next = stars.coerceIn(1, max)
        if (!readOnly && next.toDouble() != value) onRate(next)
    }
}

/** Orchel's `Rating`: a label, a two-way number `value`, `max` stars (3 to 10, 5 when absent) and `readOnly`. */
abstract class RatingComponent : A2uiComponent {
    final override val name = "Rating"
    final override val description = "A number of stars, shown or chosen."
    final override val properties = listOf(LABEL, VALUE, MAX, READ_ONLY, G2Properties.weight)

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val input = numberInput(properties, "value")
        val max = (properties.get(MAX)?.toInt() ?: 5).coerceIn(3, 10)
        val value = (input.value ?: 0.0).coerceIn(0.0, max.toDouble())
        // proof-lists (base@14): the label written or bound (a List row's own words), cut at 80; empty, none.
        val label = properties.bind(LABEL)?.take(LABEL_MAX)?.takeIf { it.isNotEmpty() }
        val model = RatingModel(label, value, max, properties.get(READ_ONLY) ?: false) { input.write(it.toDouble()) }
        // census-batch-5: a looked rating draws its look under every drawer set.
        properties.lookObject()?.let { return LookRating(model, it, modifier) }
        Draw(model, modifier)
    }

    @Composable
    abstract fun Draw(model: RatingModel, modifier: Modifier)

    internal companion object {
        const val LABEL_MAX = 80
        val LABEL = G2Properties.inputString("label", false, "What the stars are spoken as (and drawn as, when shown): written or bound, at most 80 characters.")
        val VALUE = G2Properties.inputNumber("value", true, "A two-way number of stars.")
        val MAX = G2Properties.number("max", false, "The number of stars, 3 to 10.")
        val READ_ONLY = G2Properties.flag("readOnly", "Shows the value without input.")
    }
}

// -- shared helpers ---------------------------------------------------------------------------------

/** [v] as a component announces and shows it: a whole number without decimals, any other with at most two. */
fun formatNumber(v: Double): String {
    if (v.isNaN() || v.isInfinite()) return v.toString()
    if (v == kotlin.math.floor(v) && kotlin.math.abs(v) < 1e15) return v.toLong().toString()
    return java.math.BigDecimal(v).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
}
