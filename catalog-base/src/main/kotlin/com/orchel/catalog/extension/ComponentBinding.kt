package com.orchel.catalog.extension

import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.runtime.A2uiProperty
import androidx.a2ui.compose.runtime.StaticA2uiProperty
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.setText
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.orchel.catalog.boundAction
import com.orchel.catalog.g2.ExternalLinks
import com.orchel.catalog.g2.formatNumber
import com.orchel.catalog.g2.linkText as drawLinkText
import com.orchel.catalog.g2.rememberEchoingTextFieldState
import com.orchel.catalog.g2.rememberLinkModel
import com.orchel.catalog.partSurface as drawPartSurface
import com.orchel.catalog.recipe
import com.orchel.catalog.booleanInput as baseBooleanInput
import com.orchel.catalog.numberInput as baseNumberInput
import com.orchel.catalog.stringInput as baseStringInput
import com.orchel.catalog.stringListInput as baseStringListInput
import kotlin.math.round

/*
 * What a generated component binding uses (catalog-editor): recipes per part, typed two-way inputs,
 * events, and the contract's semantics and floors. The same behaviour the base components have, so an
 * own component reads recipes, writes inputs and raises actions as they do.
 */

typealias PartStyle = com.orchel.catalog.PartStyle
typealias Recipe = com.orchel.catalog.Recipe
typealias InputState<T> = com.orchel.catalog.InputState<T>
typealias LinkModel = com.orchel.catalog.g2.LinkModel

/** The active pack's recipe for [component], with its [variant] and active [states]; a hot pack switch redraws what reads it. */
@Composable
@ReadOnlyComposable
fun recipeOf(component: String, variant: String? = null, states: Set<String> = emptySet()): Recipe = recipe(component, variant, states)

/** The part's fill and border in its shape, clipped to it. */
fun Modifier.partSurface(style: PartStyle, shape: Shape = style.shape): Modifier = drawPartSurface(style, shape)

/** A two-way boolean `input` property: what the data model holds, and the write that goes through the state engine. */
@Composable
fun A2uiComponentScope.booleanInput(properties: A2uiComponentProperties, key: String): InputState<Boolean> = baseBooleanInput(properties, key)

/** A two-way number `input` property. */
@Composable
fun A2uiComponentScope.numberInput(properties: A2uiComponentProperties, key: String): InputState<Double> = baseNumberInput(properties, key)

/** A two-way string `input` property. */
@Composable
fun A2uiComponentScope.stringInput(properties: A2uiComponentProperties, key: String): InputState<String> = baseStringInput(properties, key)

/**
 * What a `textField`'s drawer edits: the text its [input] holds, following the data model, with what the
 * person types written through [input] once, and an echo of it never moving the cursor.
 */
@Composable
fun rememberInputText(input: InputState<String>): TextFieldState = rememberEchoingTextFieldState(input.value, onChange = input::write)

/** A two-way string-list `input` property. */
@Composable
fun A2uiComponentScope.stringListInput(properties: A2uiComponentProperties, key: String): InputState<List<String>> = baseStringListInput(properties, key)

/** An `action` property's schema, as a component declares it. */
fun actionProperty(key: String, required: Boolean, description: String): StaticA2uiProperty<Any> = A2uiProperty.any(key, required, description)

/**
 * What raises the `action` property [key], with its context resolved in the component's own data
 * context, as a Button's is; null when the component has no action. The renderer hands it to the host
 * as a declared action, a navigate, a refresh or a back.
 */
@Composable
fun A2uiComponentScope.actionHandler(properties: A2uiComponentProperties, key: String): (() -> Unit)? {
    val action = boundAction(properties, key) ?: return null
    val scope = this
    return { scope.dispatchAction(action) }
}

/**
 * [text] as a link to [url], which only the binary's link origins admit (catalog-fixes); its `host` is
 * null, and it opens nothing, anywhere else.
 */
@Composable
fun linkModel(text: String?, url: String?): LinkModel = rememberLinkModel(text.orEmpty(), url)

/** A link's text: for an admitted URL, a link in [color] that opens it and nothing else; plain text otherwise. */
fun linkText(model: LinkModel, color: Color): AnnotatedString = drawLinkText(model, color)

/** The click label a link announces: where it goes. */
fun linkClickLabel(host: String): String = ExternalLinks.clickLabel(host)

/** The test tag of an own component's root, which [contractSemantics] sets and the contract test finds it by. */
fun componentTag(component: String): String = "orchel.component.$component"

/** The test tag of one anatomy part, which a drawer sets with [contractPart]. */
fun partTag(component: String, part: String): String = "${componentTag(component)}.$part"

/** Marks what a drawer draws as the anatomy's [part], so the contract test checks its floor and contrast. */
fun Modifier.contractPart(component: String, part: String): Modifier = testTag(partTag(component, part))

/** The contract's Android interactive floor, in dp: the drawer that applies this modifier can't draw a smaller target. */
fun Modifier.contractFloor(android: Int): Modifier = sizeIn(minWidth = android.dp, minHeight = android.dp)

/**
 * The value of a `range` contract as one adjustable element. [discrete] moves in whole numbers; [write]
 * is the person's change, null while nothing can be written. [text] is what is announced.
 */
class ContractValue(
    val value: Float,
    val range: ClosedFloatingPointRange<Float>,
    val discrete: Boolean,
    val text: String = "${formatNumber(value.toDouble())} of ${formatNumber(range.endInclusive.toDouble())}",
    val write: ((Float) -> Unit)?,
) {
    private val step: Float get() = if (discrete) 1f else (range.endInclusive - range.start) / DEFAULT_STEPS

    internal val steps: Int get() = if (discrete) (range.endInclusive - range.start).toInt() - 1 else 0

    internal fun set(target: Float): Boolean {
        val next = (if (discrete) round(target) else target).coerceIn(range)
        write?.invoke(next)
        return write != null
    }

    internal fun increase() = set(value + step)

    internal fun decrease() = set(value - step)

    private companion object {
        const val DEFAULT_STEPS = 20f
    }
}

/**
 * The contract's semantics around a drawer: [role] from the contract's closed list, the accessible
 * [name], the [states] in effect, and the [value] of an adjustable component or what [onClick] raises.
 * A `textField` passes the [textInput] it edits, as editable text and set-text while it can be written;
 * another role with a text value passes it as [text], its state description. The component's parts
 * merge into this one element. Apply it to the modifier passed to the drawer, whose root takes it.
 */
fun Modifier.contractSemantics(
    component: String,
    role: String,
    name: String?,
    states: Set<String> = emptySet(),
    value: ContractValue? = null,
    onClick: (() -> Unit)? = null,
    textInput: InputState<String>? = null,
    text: String? = null,
): Modifier {
    val described = semantics(mergeDescendants = true) {
        testTag = componentTag(component)
        applyRole(role)
        if (name != null) contentDescription = name
        states.forEach { applyState(it) }
        if (value != null) applyValue(value)
        if (onClick != null) onClick { onClick(); true }
        if (textInput != null) {
            editableText = AnnotatedString(textInput.value.orEmpty())
            if (textInput.writable) setText { next -> textInput.write(next.text); true }
        }
        if (text != null) stateDescription = text
    }
    if (value?.write == null) return described
    return described.onKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
        when (event.key) {
            Key.DirectionUp, Key.DirectionRight -> value.increase()
            Key.DirectionDown, Key.DirectionLeft -> value.decrease()
            Key.MoveHome -> value.set(value.range.start)
            Key.MoveEnd -> value.set(value.range.endInclusive)
            else -> false
        }
    }
}

/** The Compose role a contract's [role] maps to; null for one Compose has no role for, which other semantics carry. */
fun composeRole(role: String): Role? = when (role) {
    "button", "menuItem" -> Role.Button
    "checkbox" -> Role.Checkbox
    "switch" -> Role.Switch
    "radio", "option" -> Role.RadioButton
    "tab" -> Role.Tab
    "image" -> Role.Image
    "combobox", "listbox" -> Role.DropdownList
    "spinbutton" -> Role.ValuePicker
    "carousel" -> Role.Carousel
    else -> null
}

private fun SemanticsPropertyReceiver.applyRole(name: String) {
    composeRole(name)?.let { role = it }
    when (name) {
        "heading" -> heading()
        "status" -> liveRegion = LiveRegionMode.Polite
        "alert" -> liveRegion = LiveRegionMode.Assertive
    }
}

private fun SemanticsPropertyReceiver.applyState(state: String) {
    when (state) {
        "disabled" -> disabled()
        "selected" -> selected = true
        "unselected" -> selected = false
        "on", "checked" -> toggleableState = ToggleableState.On
        "off", "unchecked" -> toggleableState = ToggleableState.Off
        "mixed" -> toggleableState = ToggleableState.Indeterminate
        "invalid" -> error("Invalid")
    }
}

private fun SemanticsPropertyReceiver.applyValue(value: ContractValue) {
    stateDescription = value.text
    progressBarRangeInfo = ProgressBarRangeInfo(value.value, value.range, value.steps)
    if (value.write != null) {
        setProgress { value.set(it) }
        customActions = listOf(
            CustomAccessibilityAction("Increase") { value.increase() },
            CustomAccessibilityAction("Decrease") { value.decrease() },
        )
    }
}
