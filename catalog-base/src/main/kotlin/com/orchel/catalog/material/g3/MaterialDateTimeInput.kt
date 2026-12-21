package com.orchel.catalog.material.g3

import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.overlay.PackWindowDim
import android.text.format.DateFormat
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.LocalCatalogClock
import com.orchel.catalog.g3.DateKind
import com.orchel.catalog.g3.DateTimeBounds
import com.orchel.catalog.g3.G3Properties
import com.orchel.catalog.g3.G3Strings
import com.orchel.catalog.g3.IsoValues
import com.orchel.catalog.overlay.OverlayTrigger
import com.orchel.catalog.overlay.overlayTrigger
import com.orchel.catalog.overlay.rememberOverlayTrigger
import com.orchel.catalog.recipe
import com.orchel.catalog.stringInput
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/**
 * [com.orchel.catalog.Material3Pack]'s `DateTimeInput` (parts `field`, `label`, `picker`): an outlined
 * Material `Surface` field (the Button role, its label and the value in the device's locale read
 * together) that opens Material's pickers: `DatePickerDialog` with `DatePicker` (days outside `min`
 * and `max` not selectable) for a date, `TimePickerDialog` with `TimePicker` in the device's 12 or 24
 * hour clock for a time, the one after the other for a date and time. Material's dialogs are their
 * own windows and take focus themselves; when the last one closes focus returns to the field. OK
 * writes `YYYY-MM-DD`, `HH:mm` or the local `YYYY-MM-DDTHH:mm` (no offset: Material's UTC
 * milliseconds are read as a calendar date, never through the device's zone), within `min` and
 * `max`, through the two-way helper; Cancel, back and a tap outside write nothing.
 */
internal object MaterialDateTimeInput : A2uiComponent {
    override val name = "DateTimeInput"
    override val description = "A date, a time or both, picked in a dialog."
    override val properties = G3Properties.dateTimeInput

    private const val DATE = "date"
    private const val TIME = "time"

    @OptIn(ExperimentalMaterial3Api::class)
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
        var stage by rememberSaveable { mutableStateOf<String?>(null) }
        var picked by remember { mutableStateOf<LocalDate?>(null) }
        val trigger = rememberOverlayTrigger()
        val close = { stage = null }
        val recipe = recipe("DateTimeInput", null, setOf(if (shown != null) "filled" else "empty", if (stage != null) "open" else "closed"))
        val field = recipe.part("field")
        val fieldIcon = recipe.part("fieldIcon")

        Surface(
            onClick = { stage = if (kind.hasDate) DATE else TIME },
            modifier = modifier.overlayTrigger(trigger).fillMaxWidth().heightIn(min = field.minHeight).semantics { role = Role.Button },
            shape = field.shape,
            color = field.background,
            border = BorderStroke(field.borderWidth, field.border),
        ) {
            Row(Modifier.padding(horizontal = field.paddingX, vertical = field.paddingY), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(field.gap)) {
                Column(Modifier.weight(1f)) {
                    if (label != null) Text(label, color = recipe.part("label").content, style = MaterialTheme.typography.bodySmall)
                    Text(shown ?: G3Strings.NOT_SET, style = field.text)
                }
                CatalogIcon(iconRole(if (kind == DateKind.TIME) "schedule" else "calendarToday"), modifier = Modifier.size(fieldIcon.iconSize), tint = fieldIcon.content)
            }
        }

        val clock = LocalCatalogClock.current
        when (stage) {
            DATE -> {
                val state = rememberDatePickerState(
                    initialSelectedDateMillis = bounds.startDate(input.value, clock).utcMillis(),
                    selectableDates = remember(bounds) {
                        object : SelectableDates {
                            override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                                val day = utcTimeMillis.utcDate()
                                return (bounds.minDate == null || day >= bounds.minDate) && (bounds.maxDate == null || day <= bounds.maxDate)
                            }

                            override fun isSelectableYear(year: Int): Boolean =
                                (bounds.minDate == null || year >= bounds.minDate.year) && (bounds.maxDate == null || year <= bounds.maxDate.year)
                        }
                    },
                )
                DatePickerDialog(
                    onDismissRequest = close,
                    confirmButton = {
                        TextButton(onClick = {
                            val day = state.selectedDateMillis?.utcDate() ?: return@TextButton
                            if (kind == DateKind.DATE) {
                                bounds.commit(kind, day, null)?.let(input::write)
                                close()
                            } else {
                                picked = day
                                stage = TIME
                            }
                        }) { Text(G3Strings.OK) }
                    },
                    dismissButton = { TextButton(onClick = close) { Text(G3Strings.CANCEL) } },
                ) {
                    // Material's own dialog window, dimmed by the pack's scrim as the overlay host's are.
                    PackWindowDim()
                    // Material marks the system's today, which no clock can be passed to; where the catalog's
                    // clock says another day (a pinned clock), that mark would be on the wrong day, so it goes.
                    val colors = DatePickerDefaults.colors().let { base ->
                        if (LocalDate.now(clock) == LocalDate.now()) base
                        else base.copy(todayDateBorderColor = Color.Transparent, todayContentColor = base.dayContentColor)
                    }
                    DatePicker(state, colors = colors)
                }
            }
            TIME -> {
                val start = bounds.startTime(input.value, kind, clock)
                val state = rememberTimePickerState(initialHour = start.hour, initialMinute = start.minute, is24Hour = is24Hour)
                TimePickerDialog(
                    onDismissRequest = close,
                    confirmButton = {
                        TextButton(onClick = {
                            bounds.commit(kind, picked ?: bounds.startDate(input.value, clock), LocalTime.of(state.hour, state.minute))?.let(input::write)
                            close()
                        }) { Text(G3Strings.OK) }
                    },
                    title = { Text(label ?: G3Strings.CHOOSE_TIME) },
                    dismissButton = { TextButton(onClick = close) { Text(G3Strings.CANCEL) } },
                ) {
                    PackWindowDim()
                    TimePicker(state)
                }
            }
        }
        ReturnFocus(open = stage != null, trigger)
    }
}

/** Returns focus to the field once Material's dialog window has gone (its own windows bypass the overlay host). */
@Composable
private fun ReturnFocus(open: Boolean, trigger: OverlayTrigger) {
    var wasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (open) {
            wasOpen = true
        } else if (wasOpen) {
            wasOpen = false
            withFrameNanos { }
            trigger.restoreFocus()
        }
    }
}

private fun LocalDate.utcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun Long.utcDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()
