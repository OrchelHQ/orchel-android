package com.orchel.catalog

import com.orchel.core.profile.ValueType

import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.runtime.A2uiProperty
import androidx.a2ui.compose.ui.catalog.A2uiBasicCatalogV1
import androidx.a2ui.compose.runtime.DynamicA2uiProperty
import androidx.a2ui.compose.runtime.StaticA2uiProperty
import androidx.compose.runtime.Composable
import com.orchel.core.expr.InputValue
import com.orchel.core.expr.TwoWayInputs
import java.util.concurrent.ConcurrentHashMap

/*
 * Behaviour every pack's Button and TextField share, so a pack changes how they look and never
 * what they do. No Material here.
 */

/** The action with its paths resolved in the button's own data context. */
@Suppress("UNCHECKED_CAST")
private val resolvedAction = A2uiProperty.dynamicCustom(
    A2uiBasicCatalogV1.Button.ActionProperty.key,
    A2uiBasicCatalogV1.Button.ActionProperty.schema,
    { it as? Map<String, Any?> },
    true,
)

/**
 * The button's action as it is dispatched: an event with a context is resolved against the
 * button's own data context first. AndroidX A2UI 1.0.0-alpha02 resolves a dispatched action's
 * context against the surface root (`/`), not the list item the button sits in (verified from its
 * bytecode, 31 October 2026), so a card's relative `{"path": "position"}` would resolve to nothing.
 * Binding the action through the component's own scope resolves relative paths under the item: a
 * literal route and position, or a literal position, which the renderer's interceptor consumes.
 * Every other action is dispatched exactly as written. Null when the button has no action.
 */
@Composable
internal fun A2uiComponentScope.boundButtonAction(properties: A2uiComponentProperties): Map<String, Any?>? {
    val written = properties.get(A2uiBasicCatalogV1.Button.ActionProperty) ?: return null
    // An action that leads to a hidden route is no action (screen-availability).
    if (LocalHiddenRoutes.current.hides(written)) return null
    return if (resolvesContext(written)) properties.bind(resolvedAction) else written
}

/**
 * [boundButtonAction] for the `action` property [key] of any component, which may have none: null then.
 */
@Composable
internal fun A2uiComponentScope.boundAction(properties: A2uiComponentProperties, key: String): Map<String, Any?>? {
    val schema = A2uiBasicCatalogV1.Button.ActionProperty.schema
    val written = properties.get(writtenAction(key)) ?: return null
    if (LocalHiddenRoutes.current.hides(written)) return null
    if (!resolvesContext(written)) return written
    return properties.bind(resolvedActions.getOrPut(key) { A2uiProperty.dynamicCustom<Map<String, Any?>>(key, schema, ::actionOf, false) })
}

/** The `action` property [key] as written, of any component, which may have none: null then. */
private fun writtenAction(key: String): StaticA2uiProperty<Map<String, Any?>?> =
    writtenActions.getOrPut(key) { A2uiProperty.custom(key, A2uiBasicCatalogV1.Button.ActionProperty.schema, ::actionOf) }

/**
 * Whether the component's own `action`, as written, leads to one of the [hidden] routes
 * (screen-availability): a route is always written as a literal, so nothing is bound to tell.
 */
internal fun leadsToHidden(properties: A2uiComponentProperties, hidden: Set<String>, key: String = A2uiBasicCatalogV1.Button.ActionProperty.key): Boolean =
    hidden.isNotEmpty() && hidden.hides(properties.get(writtenAction(key)))

@Suppress("UNCHECKED_CAST")
private fun actionOf(raw: Any?): Map<String, Any?>? = raw as? Map<String, Any?>

private fun resolvesContext(action: Map<String, Any?>): Boolean =
    ((action["event"] as? Map<*, *>)?.get("context") as? Map<*, *>)?.isNotEmpty() == true

/** The path a text field's `value` binds, as written; null for a literal value, which nothing writes. */
internal val textFieldBoundPath = A2uiProperty.custom(
    A2uiBasicCatalogV1.TextField.ValueProperty.key,
    A2uiBasicCatalogV1.TextField.ValueProperty.schema,
    { (it as? Map<*, *>)?.takeIf { binding -> binding.size == 1 }?.get("path") as? String },
)

/**
 * What typing does in every pack (expressions-and-local-actions): the local action `set` on the
 * path the field's `value` binds, dispatched to the renderer, which hands it to the shell; the
 * shell writes it as `user` through the state engine and hydrates it back. The field never writes
 * the surface data model itself, and the action never leaves the device.
 */
internal fun A2uiComponentScope.dispatchTyped(path: String?, text: String) = writeInput(path, InputValue.Text(text))

// -- two-way inputs of every value type (catalog-base-components) ------------------------------------

/**
 * What every two-way input does when the person changes it: the local action `set` of [value] on
 * the absolute [path] its `input` property binds, dispatched to the renderer, which hands it to the
 * shell; the shell writes it as `user` through the state engine (declared, the person's, of the
 * leaf's type and bounds) and hydrates it back. Nothing is requested and nothing leaves the device.
 * A literal or absent binding ([path] null) writes nothing. Never use `bindUpdater`, which would
 * write the data model behind the scope's back.
 */
fun A2uiComponentScope.writeInput(path: String?, value: InputValue) {
    inputAction(path, value)?.let(::dispatchAction)
}

/** The action [writeInput] dispatches: `set` of [value] on [path]; null when there is no path. */
internal fun inputAction(path: String?, value: InputValue): Map<String, Any?>? = path?.let { TwoWayInputs.plainAction(it, value) }

/**
 * The absolute path of a property's raw value when it is exactly `{"path": …}`; null for a literal, a
 * call or none. A component reads its properties as the AndroidX engine holds them: the v0.9 form the
 * renderer's adapter converts each validated 1.0 message to (a2ui-1-0), so `path`, not `@path`.
 */
internal fun boundPath(raw: Any?): String? = (raw as? Map<*, *>)?.takeIf { it.size == 1 }?.get("path") as? String

fun A2uiComponentScope.writeInput(path: String?, value: Boolean) = writeInput(path, InputValue.Flag(value))

fun A2uiComponentScope.writeInput(path: String?, value: Double) = writeInput(path, InputValue.Number(value))

fun A2uiComponentScope.writeInput(path: String?, value: String) = writeInput(path, InputValue.Text(value))

fun A2uiComponentScope.writeInput(path: String?, value: List<String>) = writeInput(path, InputValue.TextList(value))

/**
 * A two-way input as a component draws it: the bound [value] as the data model holds it now (null
 * before the scope has one, or when the property is absent), the [path] it binds, and [write], which
 * dispatches the person's change through [writeInput]. The drawn value follows [value] when the
 * shell hydrates the write back; a component keeps no copy of its own beyond what it needs while a
 * gesture is in progress.
 */
class InputState<T>(val value: T?, val path: String?, private val onWrite: (T) -> Unit) {
    /** Writes [next] as the person; nothing when the property binds no path. */
    fun write(next: T) = onWrite(next)

    /** Whether the property binds a path the person's change can be written to. */
    val writable: Boolean get() = path != null
}

/** The bound path of the `input` property [key], as written: an absolute `{"path": …}`; null for a literal or none. */
fun A2uiComponentProperties.inputPath(key: String): String? = get(inputPathProperty(key))

/** A `Switch.value`, `CheckBox.value`, `Chip.selected`, `Button.selected`, `Banner.open` or `Toast.open`. */
@Composable
fun A2uiComponentScope.booleanInput(properties: A2uiComponentProperties, key: String): InputState<Boolean> {
    val path = properties.inputPath(key)
    val value = if (key in properties) properties.bind(dynamicBoolean(key)) else null
    return InputState(value, path) { writeInput(path, it) }
}

/** A `Slider.value`/`valueEnd`, `Stepper.value`, `Rating.value`, `Tabs.selected`, `PageIndicator.current` or `NavigationBar.selected`. */
@Composable
fun A2uiComponentScope.numberInput(properties: A2uiComponentProperties, key: String): InputState<Double> {
    val path = properties.inputPath(key)
    val value = if (key in properties) properties.bind(dynamicNumber(key))?.toDouble() else null
    return InputState(value, path) { writeInput(path, it) }
}

/** A `TextField.value`, `SearchBar.value` or `DateTimeInput.value` (ISO 8601, no offset). */
@Composable
fun A2uiComponentScope.stringInput(properties: A2uiComponentProperties, key: String): InputState<String> {
    val path = properties.inputPath(key)
    val value = if (key in properties) properties.bind(dynamicString(key)) else null
    return InputState(value, path) { writeInput(path, it) }
}

/** A `ChoicePicker.value` or `Calendar.value` (ISO dates). */
@Composable
fun A2uiComponentScope.stringListInput(properties: A2uiComponentProperties, key: String): InputState<List<String>> {
    val path = properties.inputPath(key)
    val value = if (key in properties) properties.bind(dynamicStringList(key)) else null
    return InputState(value, path) { writeInput(path, it) }
}

/**
 * A `ChoicePicker.value` or `Calendar.value` (catalog-gaps): a list of strings as before, or, when the
 * document made it a [singleChoice] and the scope declares a string at its path ([LocalInputLeaves]),
 * one string: drawn as a list of that one value (none for the empty string), and written as the one
 * value picked, or the empty string when none is. The type follows the declared leaf, not the data.
 */
@Composable
fun A2uiComponentScope.choiceInput(properties: A2uiComponentProperties, key: String, singleChoice: Boolean): InputState<List<String>> {
    val path = properties.inputPath(key)
    val single = singleChoice && path != null && LocalInputLeaves.current.valueType(path) == ValueType.STRING
    if (!single) return stringListInput(properties, key)
    val value = if (key in properties) properties.bind(dynamicString(key))?.let { if (it.isEmpty()) emptyList() else listOf(it) } else null
    return InputState(value, path) { next -> writeInput(path, next.firstOrNull().orEmpty()) }
}

private operator fun A2uiComponentProperties.contains(key: String): Boolean = contains(anyProperty(key))

private val booleans = ConcurrentHashMap<String, DynamicA2uiProperty<Boolean>>()
private val numbers = ConcurrentHashMap<String, DynamicA2uiProperty<Number>>()
private val strings = ConcurrentHashMap<String, DynamicA2uiProperty<String>>()
private val stringLists = ConcurrentHashMap<String, DynamicA2uiProperty<List<String>>>()
private val pathProperties = ConcurrentHashMap<String, StaticA2uiProperty<String?>>()
private val anyProperties = ConcurrentHashMap<String, StaticA2uiProperty<Any>>()
private val writtenActions = ConcurrentHashMap<String, StaticA2uiProperty<Map<String, Any?>?>>()
private val resolvedActions = ConcurrentHashMap<String, DynamicA2uiProperty<Map<String, Any?>>>()

private fun dynamicBoolean(key: String) = booleans.getOrPut(key) { A2uiProperty.dynamicBoolean(key) }
private fun dynamicNumber(key: String) = numbers.getOrPut(key) { A2uiProperty.dynamicNumber(key) }
private fun dynamicString(key: String) = strings.getOrPut(key) { A2uiProperty.dynamicString(key) }
private fun dynamicStringList(key: String) = stringLists.getOrPut(key) { A2uiProperty.dynamicStringList(key) }

private fun anyProperty(key: String): StaticA2uiProperty<Any> = anyProperties.getOrPut(key) { A2uiProperty.any(key) }

private fun inputPathProperty(key: String): StaticA2uiProperty<String?> = pathProperties.getOrPut(key) {
    A2uiProperty.custom(key, anyProperty(key).schema, ::boundPath)
}
