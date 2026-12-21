package com.orchel.catalog.material.g3

import com.orchel.catalog.icons.iconRole
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.g3.CalendarSelection
import com.orchel.catalog.g3.calendarData
import com.orchel.catalog.g3.G3Properties
import com.orchel.catalog.g3.G3Strings
import com.orchel.catalog.g3.IsoValues
import com.orchel.catalog.g3.MonthGrid
import com.orchel.catalog.recipe
import com.orchel.catalog.stringListInput

/**
 * [com.orchel.catalog.Material3Pack]'s `Calendar` (parts `header`, `weekdays`, `days`): an inline
 * month grid ([MonthGrid]) in the pack's recipe with Material's ripple and `IconButton`
 * month arrows. Material 3 1.4.0's `DatePicker` draws 40 dp days and selects one day or a range,
 * never several, so the grid is the shared one, each day a 48 dp target. Picking a day writes the
 * selection as a list of ISO dates through the two-way helper.
 */
internal object MaterialCalendar : A2uiComponent {
    override val name = "Calendar"
    override val description = "An inline month grid that selects days."
    override val properties = G3Properties.calendar

    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val data = calendarData(properties)
        val input = data.input
        val selection = data.selection
        val values = data.values
        MonthGrid(
            selection = selection,
            values = values,
            min = IsoValues.date(properties.get(G3Properties.minDate)),
            max = IsoValues.date(properties.get(G3Properties.maxDate)),
            onPick = { day -> input.write(selection.pick(values, day).map(IsoValues::write)) },
            // Material's bodySmall, which the pack's type scale doesn't hold; the Material pack declares it fixed.
            weekdayType = MaterialTheme.typography.bodySmall,
            indication = ripple(bounded = false, radius = recipe("Calendar").part("days").minWidth / 2),
            navButton = { next, enabled, onClick -> MaterialMonthButton(next, enabled, onClick) },
            modifier = modifier.semantics { isTraversalGroup = true },
            available = data.available,
            marked = data.marked,
            weekdayTypeSource = "platform.material.bodySmall",
        )
    }
}

@Composable
internal fun MaterialMonthButton(next: Boolean, enabled: Boolean, onClick: () -> Unit) =
    CatalogIconButton(
        icon = iconRole(if (next) "chevronRight" else "chevronLeft"),
        description = if (next) G3Strings.NEXT_MONTH else G3Strings.PREVIOUS_MONTH,
        onClick = onClick,
        enabled = enabled,
    )
