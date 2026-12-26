package com.orchel.catalog.g2

import com.orchel.catalog.drawn
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.password
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import com.orchel.core.media.MediaRef

/*
 * Behaviour the G2 components share across packs: the text field's echo handling and keyboards,
 * the link's opener, and the semantics of the adjustable controls (stepper, rating, slider thumb)
 * and of choice options. A pack draws around these; it does not change what they announce or do.
 */

// -- TextField --------------------------------------------------------------------------------------

/**
 * The text a field edits, following the data model: what the person types is handed to
 * [onChange] once; the value the shell hydrates back is shown, and an echo of what was typed never
 * moves the cursor (an echo arrives after the person may already have typed further). A [private]
 * field's text ([isPrivate]) is held in memory only: the system never saves it with the activity.
 */
@Composable
fun rememberEchoingTextFieldState(value: String?, private: Boolean = false, onChange: (String) -> Unit): TextFieldState {
    val state = if (private) remember { TextFieldState(value.orEmpty()) } else rememberTextFieldState(value.orEmpty())
    val shown by rememberUpdatedState(value.orEmpty())
    val notify by rememberUpdatedState(onChange)
    // What this field dispatched and has not yet seen hydrated back, oldest first (bounded).
    val sent = remember { ArrayDeque<String>() }
    LaunchedEffect(value) {
        val incoming = value ?: return@LaunchedEffect
        val echoed = sent.indexOf(incoming)
        if (echoed >= 0) {
            repeat(echoed + 1) { sent.removeFirst() }
        } else {
            sent.clear()
            if (state.text.toString() != incoming) state.setTextAndPlaceCursorAtEnd(incoming)
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { text ->
            if (text != shown && text != sent.lastOrNull()) {
                sent.addLast(text)
                if (sent.size > MAX_PENDING) sent.removeFirst()
                notify(text)
            }
        }
    }
    return state
}

private const val MAX_PENDING = 32

/** A variant whose text is a secret: a password or a one-time code, never kept in saved state. */
val TextFieldVariant.isPrivate: Boolean get() = this == TextFieldVariant.PASSWORD || this == TextFieldVariant.ONE_TIME_CODE

/** The keyboard and IME action of each variant: digits, email, phone, a search key, a one-time code pad, a password's keyboard. */
val TextFieldVariant.keyboard: KeyboardOptions
    get() = when (this) {
        TextFieldVariant.SHORT_TEXT -> KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done)
        TextFieldVariant.LONG_TEXT -> KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Default)
        TextFieldVariant.NUMBER -> KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done)
        TextFieldVariant.EMAIL -> KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false, imeAction = ImeAction.Done)
        TextFieldVariant.PHONE -> KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done)
        TextFieldVariant.SEARCH -> KeyboardOptions(imeAction = ImeAction.Search)
        TextFieldVariant.ONE_TIME_CODE -> KeyboardOptions(keyboardType = KeyboardType.NumberPassword, autoCorrectEnabled = false, imeAction = ImeAction.Done)
        TextFieldVariant.PASSWORD -> KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done)
    }

val TextFieldVariant.lineLimits: TextFieldLineLimits
    get() = if (this == TextFieldVariant.LONG_TEXT) TextFieldLineLimits.MultiLine(minHeightInLines = 3) else TextFieldLineLimits.SingleLine

/** Autofill hints: a one-time code from an SMS, an email address, a phone number, a password. */
fun Modifier.textFieldContentType(variant: TextFieldVariant): Modifier = when (variant) {
    TextFieldVariant.ONE_TIME_CODE -> semantics { contentType = ContentType.SmsOtpCode }
    TextFieldVariant.PASSWORD -> semantics { contentType = ContentType.Password; password() }
    TextFieldVariant.EMAIL -> semantics { contentType = ContentType.EmailAddress }
    TextFieldVariant.PHONE -> semantics { contentType = ContentType.PhoneNumber }
    else -> this
}

/** The counter a field with `maxLength` shows under it. */
fun counterText(length: Int, maxLength: Int): String = "$length / $maxLength"

// -- Link -------------------------------------------------------------------------------------------

/**
 * Opens an admitted link (catalog-base-components, Link): the system browser through an
 * `ACTION_VIEW` intent restricted to browsable activities. Never a WebView, and only a URL
 * [com.orchel.core.media.MediaPolicy] admitted. `androidx.browser` (Custom Tabs) is not on the
 * classpath, so no Custom Tab is requested; the browser decides how to show it.
 */
object ExternalLinks {
    fun open(context: Context, link: MediaRef.Remote): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link.url)).addCategory(Intent.CATEGORY_BROWSABLE)
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    /** The click label a link announces: where it goes. */
    fun clickLabel(host: String): String = "Open $host"
}

/**
 * A link's text: for an admitted URL, the text as one `LinkAnnotation.Clickable` (exposed to
 * accessibility services as a link, activating [LinkModel.open]; not a `Url` annotation, which the
 * platform could open around the policy), underlined in [color]; plain text otherwise.
 */
fun linkText(model: LinkModel, color: Color): AnnotatedString {
    if (model.host == null) return AnnotatedString(model.text)
    return buildAnnotatedString {
        withLink(LinkAnnotation.Clickable(LINK_TAG, TextLinkStyles(SpanStyle(color = color, textDecoration = TextDecoration.Underline))) { model.open() }) {
            append(model.text)
        }
    }
}

const val LINK_TAG = "orchel-link"

// -- choice options ---------------------------------------------------------------------------------

/** A ChoicePicker's options container: a collection of [count] in one column, or one row when [horizontal]. */
fun Modifier.choiceCollection(count: Int, horizontal: Boolean = false): Modifier = semantics {
    collectionInfo = if (horizontal) CollectionInfo(rowCount = 1, columnCount = count) else CollectionInfo(rowCount = count, columnCount = 1)
}

/** One option of [choiceCollection], announced as "n of m" by its position. */
fun Modifier.choiceItem(index: Int, horizontal: Boolean = false): Modifier = semantics {
    collectionItemInfo = if (horizontal) CollectionItemInfo(0, 1, index, 1) else CollectionItemInfo(index, 1, 0, 1)
}

// -- adjustable controls ----------------------------------------------------------------------------

/**
 * A Stepper's value as one adjustable element: its label and value (with "minimum" or "maximum"
 * when reached), the range, `setProgress`, increment and decrement as custom actions, a polite live
 * region so each step is announced, and arrows, Home and End when it has key focus. Disabled (the
 * proof gate's TalkBack walk, 18 December 2026), it is announced disabled and offers no way to change
 * it: no `setProgress`, no step actions, no keys.
 */
fun Modifier.stepperValue(model: StepperModel): Modifier = clearAndSetSemantics {
    role = Role.ValuePicker
    contentDescription = model.label
    stateDescription = model.valueText
    liveRegion = LiveRegionMode.Polite
    progressBarRangeInfo = ProgressBarRangeInfo(model.value.drawn(), model.min.drawn()..model.max.drawn())
    if (model.enabled) {
        setProgress { target -> model.set(target.toDouble()) }
        customActions = listOf(
            CustomAccessibilityAction("Increase") { model.increment() },
            CustomAccessibilityAction("Decrease") { model.decrement() },
        )
    } else {
        disabled()
    }
}.onKeyEvent { event ->
    if (event.type != KeyEventType.KeyDown || !model.enabled) return@onKeyEvent false
    when (event.key) {
        Key.DirectionUp, Key.DirectionRight -> { model.increment(); true }
        Key.DirectionDown, Key.DirectionLeft -> { model.decrement(); true }
        Key.MoveHome -> { model.set(model.min); true }
        Key.MoveEnd -> { model.set(model.max); true }
        else -> false
    }
}

/**
 * A Rating as one adjustable element ("3 of 5"): its label, the range 0 to max in whole stars, and,
 * unless read-only, `setProgress`, increment and decrement, and arrows when it has key focus.
 */
fun Modifier.ratingValue(model: RatingModel): Modifier = clearAndSetSemantics {
    if (model.label != null) contentDescription = model.label
    stateDescription = model.valueText
    progressBarRangeInfo = ProgressBarRangeInfo(model.value.toFloat(), 0f..model.max.toFloat(), steps = model.max - 1)
    if (!model.readOnly) {
        setProgress { target -> model.rate(kotlin.math.round(target).toInt()); true }
        customActions = listOf(
            CustomAccessibilityAction("Increase") { model.rate(model.value.toInt() + 1); true },
            CustomAccessibilityAction("Decrease") { model.rate(kotlin.math.ceil(model.value).toInt() - 1); true },
        )
    }
}.then(
    if (model.readOnly) Modifier else Modifier.onKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
        when (event.key) {
            Key.DirectionUp, Key.DirectionRight -> { model.rate(model.value.toInt() + 1); true }
            Key.DirectionDown, Key.DirectionLeft -> { model.rate(kotlin.math.ceil(model.value).toInt() - 1); true }
            Key.MoveHome -> { model.rate(1); true }
            Key.MoveEnd -> { model.rate(model.max); true }
            else -> false
        }
    },
)

/**
 * A slider thumb's increase and decrease as custom actions, the single-pointer alternative to
 * dragging (with the tap on the track). [name] tells the two thumbs of a range apart.
 */
fun sliderStepActions(name: String?, value: Float, step: Float, write: (Float) -> Unit): List<CustomAccessibilityAction> = listOf(
    CustomAccessibilityAction(listOfNotNull("Increase", name).joinToString(" ")) { write(value + step); true },
    CustomAccessibilityAction(listOfNotNull("Decrease", name).joinToString(" ")) { write(value - step); true },
)

/** A range's thumb names: the label with "minimum" or "maximum". */
fun rangeThumbName(label: String?, end: Boolean): String = listOfNotNull(label, if (end) "maximum" else "minimum").joinToString(", ")

// -- ButtonGroup ------------------------------------------------------------------------------------

/** A connected group's button shape: [outer] corners at the group's ends, [inner] corners between buttons. */
fun connectedShape(item: ButtonGroupItem, outer: CornerSize, inner: CornerSize): RoundedCornerShape = RoundedCornerShape(
    topStart = if (item.first) outer else inner,
    bottomStart = if (item.first) outer else inner,
    topEnd = if (item.last) outer else inner,
    bottomEnd = if (item.last) outer else inner,
)

/** What a `password` TextField's show and hide toggle is called (core-components). English, as the rest of the catalog. */
internal object PasswordStrings {
    const val SHOW = "Show password"
    const val HIDE = "Hide password"
}

/**
 * A `password` TextField's mask (core-components): each character drawn as a bullet while it is not
 * [revealed]; the value itself is never changed. Null when revealed, or for any other variant.
 */
fun passwordMask(variant: TextFieldVariant, revealed: Boolean): OutputTransformation? =
    if (variant == TextFieldVariant.PASSWORD && !revealed) PasswordMask else null

internal object PasswordMask : OutputTransformation {
    override fun TextFieldBuffer.transformOutput() {
        val count = length
        if (count > 0) replace(0, count, BULLET.repeat(count))
    }

    private const val BULLET = "\u2022"
}
