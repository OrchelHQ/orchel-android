package com.orchel.catalog.orchel.g3

import com.orchel.catalog.icons.iconRole
import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.ui.A2uiComponent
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
 * [com.orchel.catalog.orchel.OrchelPack]'s `Calendar` (parts `header`, `weekdays`, `days`): an inline
 * month grid ([MonthGrid]) in the pack's recipe, each day a target of the interaction size, the
 * month changed by arrow buttons drawn on `UnstyledButton`. Picking a day writes the selection as a
 * list of ISO dates through the two-way helper: one day, a range's two ends, or any set of days. On
 * Compose foundation.
 */
internal object OrchelCalendar : A2uiComponent {
    override val name = "Calendar"
    override val description = "An inline month grid that selects days."
    override val properties = G3Properties.calendar

    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val data = calendarData(properties)
        val input = data.input
        val selection = data.selection
        val values = data.values
        val recipe = recipe("Calendar")
        MonthGrid(
            selection = selection,
            values = values,
            min = IsoValues.date(properties.get(G3Properties.minDate)),
            max = IsoValues.date(properties.get(G3Properties.maxDate)),
            onPick = { day -> input.write(selection.pick(values, day).map(IsoValues::write)) },
            weekdayType = recipe.part("weekdays").type,
            indication = recipe.indication("days"),
            navButton = { next, enabled, onClick -> OrchelMonthButton(next, enabled, onClick) },
            modifier = modifier.semantics { isTraversalGroup = true },
            available = data.available,
            marked = data.marked,
        )
    }
}

/** The previous or next month button: the recipe's `header`. */
@Composable
internal fun OrchelMonthButton(next: Boolean, enabled: Boolean, onClick: () -> Unit) {
    OrchelIconButton(
        icon = iconRole(if (next) "chevronRight" else "chevronLeft"),
        description = if (next) G3Strings.NEXT_MONTH else G3Strings.PREVIOUS_MONTH,
        recipe = recipe("Calendar", null, setOfNotNull("disabled".takeUnless { enabled })),
        part = "header",
        onClick = onClick,
        enabled = enabled,
    )
}
