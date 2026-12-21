package com.orchel.catalog.orchel.g3

import com.orchel.catalog.icons.iconRole
import android.text.format.DateFormat
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.orchel.catalog.LocalCatalogClock
import com.orchel.catalog.g3.CalendarSelection
import com.orchel.catalog.g3.DateKind
import com.orchel.catalog.g3.DateTimeBounds
import com.orchel.catalog.g3.G3Properties
import com.orchel.catalog.g3.G3Strings
import com.orchel.catalog.g3.IsoValues
import com.orchel.catalog.g3.MonthGrid
import com.orchel.catalog.g3.minuteDown
import com.orchel.catalog.g3.minuteUp
import com.orchel.catalog.overlay.Overlay
import com.orchel.catalog.overlay.OverlayKind
import com.orchel.catalog.overlay.OpensWhenDrawnOpen
import com.orchel.catalog.overlay.overlayPanel
import com.orchel.catalog.overlay.overlayTrigger
import com.orchel.catalog.overlay.rememberOverlayTrigger
import com.orchel.catalog.recipe
import com.orchel.catalog.reportLooks
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.PartLook
import com.orchel.catalog.ref
import com.orchel.catalog.stringInput
import java.time.LocalTime
import java.util.Locale

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `DateTimeInput` (parts `field`, `label`, `picker`): a
 * bordered field on `UnstyledButton` (the Button role, its label and the value in the device's locale
 * read together) that opens the picker, a dialog drawn by the overlay host: the pack's month grid
 * ([MonthGrid]) for a date, an hour and minute selector for a time, both for a date and time, with
 * Cancel and OK. OK writes `YYYY-MM-DD`, `HH:mm` or the local `YYYY-MM-DDTHH:mm` (no offset; the
 * device's zone never leaves the device), within `min` and `max`, through the two-way helper. Back,
 * Escape, a tap outside and Cancel close it without writing, and focus returns to the field. No
 * Material: the picker is the pack's own.
 */
internal object OrchelDateTimeInput : A2uiComponent {
    override val name = "DateTimeInput"
    override val description = "A date, a time or both, picked in a dialog."
    override val properties = G3Properties.dateTimeInput

    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val input = stringInput(properties, "value")
        val kind = DateKind.of(properties.get(G3Properties.enableDate), properties.get(G3Properties.enableTime))
        val label = properties.get(G3Properties.label)
        val bounds = remember(properties.get(G3Properties.minDate), properties.get(G3Properties.maxDate)) {
            DateTimeBounds(properties.get(G3Properties.minDate), properties.get(G3Properties.maxDate))
        }
        val locale = LocalConfiguration.current.locales[0]
        val is24Hour = DateFormat.is24HourFormat(LocalContext.current)
        val shown = IsoValues.display(input.value, kind, locale, is24Hour)
        var open by rememberSaveable { mutableStateOf(false) }
        // Drawn open (render-open) as a tap on the field opens it.
        OpensWhenDrawnOpen { open = true }
        val trigger = rememberOverlayTrigger()
        val recipe = recipe("DateTimeInput", null, setOf(if (shown != null) "filled" else "empty", if (open) "open" else "closed"))
        val field = recipe.part("field")

        OrchelTarget(
            recipe,
            "field",
            onClick = { open = true },
            modifier = modifier.overlayTrigger(trigger).fillMaxWidth(),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(field.gap)) {
                Column(Modifier.weight(1f)) {
                    if (label != null) OrchelText(label, recipe.part("label"))
                    OrchelText(shown ?: G3Strings.NOT_SET, field)
                }
                OrchelIcon(iconRole(if (kind == DateKind.TIME) "schedule" else "calendarToday"), recipe.part("fieldIcon"))
            }
        }

        val title = label ?: if (kind == DateKind.TIME) G3Strings.CHOOSE_TIME else G3Strings.CHOOSE_DATE
        Overlay(open, onDismiss = { open = false }, kind = OverlayKind.DIALOG, title = title, trigger = trigger) {
            // Started from the value as it stands: drawn open on the first frame, the value may arrive after.
            key(input.value) {
                Picker(kind, title, input.value, bounds, locale, is24Hour, onCancel = { open = false }) { value ->
                    open = false
                    input.write(value)
                }
            }
        }
    }
}

@Composable
private fun Picker(
    kind: DateKind,
    title: String,
    value: String?,
    bounds: DateTimeBounds,
    locale: Locale,
    is24Hour: Boolean,
    onCancel: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val recipe = recipe("DateTimeInput", null, setOf("open"))
    val picker = recipe.part("picker")
    val outer = recipe.part("pickerOuter")
    val titleStyle = recipe.part("pickerTitle")
    val clock = LocalCatalogClock.current
    var date by remember { mutableStateOf(bounds.startDate(value, clock)) }
    var time by remember { mutableStateOf(bounds.startTime(value, kind, clock)) }
    Column(
        Modifier
            .padding(horizontal = outer.paddingX, vertical = outer.paddingY)
            .widthIn(max = picker.width)
            .partPanel(picker)
            // The panel is the overlay's drawn box; under a ruler it reports its look.
            .overlayPanel()
            .reportLooks { listOf(picker.surfaceLook("picker", inset = true)) }
            .padding(horizontal = picker.paddingX, vertical = picker.paddingY),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // The title's node is its words alone, its padding on the box around it.
        Box(Modifier.fillMaxWidth().padding(horizontal = titleStyle.paddingX, vertical = titleStyle.paddingY)) {
            OrchelText(title, titleStyle, Modifier.semantics { heading() }.textLooks(titleStyle, "pickerTitle"))
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            if (kind.hasDate) {
                MonthGrid(
                    selection = CalendarSelection.SINGLE,
                    values = listOf(date),
                    min = bounds.minDate,
                    max = bounds.maxDate,
                    onPick = { date = it },
                    weekdayType = recipe("Calendar").part("weekdays").type,
                    indication = recipe("Calendar").indication("days"),
                    navButton = { next, enabled, onClick -> OrchelMonthButton(next, enabled, onClick) },
                )
            }
            if (kind.hasTime) TimeSelector(time, locale, is24Hour) { time = it }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            val action = Modifier.targetLooks(recipe.part("pickerAction"), "pickerAction")
            OrchelTextButton(G3Strings.CANCEL, recipe, "pickerAction", onCancel, action)
            OrchelTextButton(G3Strings.OK, recipe, "pickerAction", { bounds.commit(kind, date, time)?.let(onConfirm) }, action)
        }
    }
}

/** The hour and the minute, each between buttons that step it (the hour by one, the minute by five), read as "Hour, 18". */
@Composable
private fun TimeSelector(time: LocalTime, locale: Locale, is24Hour: Boolean, onChange: (LocalTime) -> Unit) {
    val part = recipe("DateTimeInput", null, setOf("open")).part("pickerTime")
    Row(
        // The row paints nothing of its own: its inset above and below, and its gap.
        Modifier.reportLooks {
            val source = listOfNotNull(part.ref("paddingY")?.let { "padding.y" to it }, part.ref("gap")?.let { "gap" to it }).toMap()
            listOf(PartLook("pickerTime", padding = listOf(part.paddingY, 0.dp, part.paddingY, 0.dp), gap = part.gap, source = source)) // layout: a report of no side inset, not a style
        }
            .padding(vertical = part.paddingY),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(part.gap),
    ) {
        Spinner(G3Strings.HOUR, IsoValues.hour(time.hour, locale, is24Hour), up = { onChange(time.plusHours(1)) }, down = { onChange(time.minusHours(1)) })
        OrchelText(":", part, Modifier.textLooks(part, "pickerTime"))
        Spinner(G3Strings.MINUTE, "%02d".format(time.minute), up = { onChange(time.minuteUp()) }, down = { onChange(time.minuteDown()) })
    }
}

@Composable
private fun Spinner(name: String, value: String, up: () -> Unit, down: () -> Unit) {
    val recipe = recipe("DateTimeInput", null, setOf("open"))
    val lower = name.lowercase()
    val step = recipe.part("pickerStep")
    val time = recipe.part("pickerTime")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        OrchelIconButton(iconRole("expandLess"), "${G3Strings.INCREASE} $lower", recipe, "pickerStep", up, Modifier.targetLooks(step, "pickerStep", glyph = iconRole("expandLess")))
        OrchelText(
            value,
            time,
            Modifier.semantics {
                contentDescription = name
                stateDescription = value
            }.textLooks(time, "pickerTime"),
        )
        OrchelIconButton(iconRole("expandMore"), "${G3Strings.DECREASE} $lower", recipe, "pickerStep", down, Modifier.targetLooks(step, "pickerStep", glyph = iconRole("expandMore")))
    }
}
