package com.orchel.catalog.g3

import com.orchel.catalog.reportLooks
import com.orchel.catalog.textLook
import com.orchel.catalog.surfaceLook
import com.orchel.catalog.with
import com.orchel.catalog.ref

import androidx.compose.foundation.Indication
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.takeOrElse
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import com.orchel.catalog.LocalCatalogClock
import com.orchel.catalog.partSurface
import com.orchel.catalog.recipe
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle as DateTextStyle

/**
 * One month of days, the Calendar's parts `header` (month and year between previous and next
 * buttons), `weekdays` and `days` (catalog-base-components), shared by the Calendar of every pack and
 * the Orchel pack's date picker, drawn from the pack's recipe. The pack gives its [weekdayType], its
 * [navButton] and the [indication] a day shows when pressed. Each day is a button of `days`' minimum
 * size, its mark inset by `days`' `paddingX`, named by its full date, selected or not, with the
 * range's ends and the days between said as such; days outside [min] and [max] are disabled, and with
 * [available] given (catalog-gaps) so is every day it lacks, each read as unavailable; [marked] days
 * carry the pack's indicator (the recipe's `marker`) and say so. The grid
 * is a collection (rows of weeks, seven columns); the month title is a heading announced politely
 * when the month changes; previous and next month are custom actions on every day and Page Up and
 * Page Down on a keyboard. Arrow keys move focus from day to day (Compose's two-dimensional focus
 * search over the grid).
 */
@Composable
internal fun MonthGrid(
    selection: CalendarSelection,
    values: List<LocalDate>,
    min: LocalDate?,
    max: LocalDate?,
    onPick: (LocalDate) -> Unit,
    weekdayType: TextStyle,
    indication: Indication?,
    navButton: @Composable (next: Boolean, enabled: Boolean, onClick: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    available: Set<LocalDate>? = null,
    marked: Set<LocalDate> = emptySet(),
    weekdayTypeSource: String? = null,
) {
    val recipe = recipe("Calendar")
    val header = recipe.part("header")
    val weekdays = recipe.part("weekdays")
    val days = recipe.part("days")
    val locale = LocalConfiguration.current.locales[0]
    val first = values.firstOrNull()
    val clock = LocalCatalogClock.current
    // The first selected day's month, or this month; again once a value first arrives (hydrated after the grid appears).
    var month by remember(first == null) { mutableStateOf(YearMonth.from(IsoValues.clamp(first ?: LocalDate.now(clock), min, max))) }
    val canPrevious = min == null || month > YearMonth.from(min)
    val canNext = max == null || month < YearMonth.from(max)
    val previous = { if (canPrevious) month = month.minusMonths(1) }
    val next = { if (canNext) month = month.plusMonths(1) }
    val layout = remember(month, locale) { MonthLayout(month, locale) }
    val actions = listOf(
        CustomAccessibilityAction(G3Strings.PREVIOUS_MONTH) { canPrevious.also { previous() } },
        CustomAccessibilityAction(G3Strings.NEXT_MONTH) { canNext.also { next() } },
    )

    Column(
        modifier.onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (event.key) {
                Key.PageUp -> { previous(); true }
                Key.PageDown -> { next(); true }
                else -> false
            }
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // header: the month shown, between its buttons.
        Row(Modifier.width(days.minWidth * 7).heightIn(min = header.minHeight), verticalAlignment = Alignment.CenterVertically) {
            navButton(false, canPrevious, previous)
            // The title's node is its words alone, centred in the room between the buttons.
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                BasicText(
                    IsoValues.monthTitle(month, locale),
                    Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }.reportLooks { listOf(header.textLook("header")) },
                    style = header.text.copy(textAlign = TextAlign.Center),
                )
            }
            navButton(true, canNext, next)
        }
        // weekdays: the column names, read with each day's full date instead.
        // Its looks before the semantics are cleared, which would drop them.
        Row(Modifier.reportLooks { listOf(weekdays.textLook("weekdays", font = weekdayType, fontSource = weekdayTypeSource ?: weekdays.ref("type"))) }.clearAndSetSemantics { }) {
            for (weekday in layout.weekdays) {
                BasicText(
                    weekday.getDisplayName(DateTextStyle.NARROW_STANDALONE, locale),
                    Modifier.width(days.minWidth),
                    style = weekdayType.copy(color = weekdays.content, textAlign = TextAlign.Center),
                )
            }
        }
        // days. A range of two different days is one band (design-foundations) that runs under its ends' marks.
        val spans = selection == CalendarSelection.RANGE && values.size == 2 && values[0] != values[1]
        Column(Modifier.semantics { collectionInfo = CollectionInfo(rowCount = layout.weeks.size, columnCount = 7) }, verticalArrangement = Arrangement.Top) {
            layout.weeks.forEachIndexed { row, week ->
                Row {
                    week.forEachIndexed { column, day ->
                        if (day == null) {
                            Spacer(Modifier.size(width = days.minWidth, height = days.minHeight))
                        } else {
                            val enabled = (min == null || day >= min) && (max == null || day <= max) && (available == null || day in available)
                            Day(day, dayMark(day, selection, values), spans, enabled, row, column, locale, indication, actions, day in marked) { if (enabled) onPick(day) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Day(
    day: LocalDate,
    mark: DayMark,
    spans: Boolean,
    enabled: Boolean,
    row: Int,
    column: Int,
    locale: java.util.Locale,
    indication: Indication?,
    actions: List<CustomAccessibilityAction>,
    marked: Boolean,
    onClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val ends = mark == DayMark.SELECTED || mark == DayMark.RANGE_START || mark == DayMark.RANGE_END
    val today = day == LocalDate.now(LocalCatalogClock.current)
    val recipe = recipe(
        "Calendar",
        null,
        setOfNotNull("disabled".takeUnless { enabled }, "focused".takeIf { focused }, if (ends) "selected" else "unselected"),
    )
    val days = recipe.part("days")
    // The ring: focus, which the `focused` state puts on `days`, comes before today's.
    val ring = recipe.part(if (today && !ends && !focused) "daysToday" else "days")
    val range = recipe.part("daysRange")
    val number = when {
        !enabled -> recipe.part("daysMuted")
        mark == DayMark.IN_RANGE -> range
        else -> days
    }
    Box(
        Modifier
            .size(width = days.minWidth, height = days.minHeight)
            .drawBehind {
                // The band, as tall as a day's mark so it meets the ends' circles: across a day in the
                // range, and from an end's centre toward the range.
                val inset = days.paddingX.toPx()
                val rtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
                val (from, to) = when {
                    mark == DayMark.IN_RANGE -> 0f to size.width
                    spans && mark == DayMark.RANGE_START -> if (rtl) 0f to size.width / 2 else size.width / 2 to size.width
                    spans && mark == DayMark.RANGE_END -> if (rtl) size.width / 2 to size.width else 0f to size.width / 2
                    else -> return@drawBehind
                }
                drawRect(range.background, topLeft = Offset(from, inset), size = Size(to - from, size.height - inset * 2))
            }
            .semantics(mergeDescendants = true) {
                contentDescription = IsoValues.spoken(day, locale)
                selected = mark != DayMark.NONE
                when (mark) {
                    DayMark.SELECTED -> stateDescription = G3Strings.SELECTED
                    DayMark.RANGE_START -> stateDescription = G3Strings.RANGE_START
                    DayMark.RANGE_END -> stateDescription = G3Strings.RANGE_END
                    DayMark.IN_RANGE -> stateDescription = G3Strings.IN_RANGE
                    DayMark.NONE -> if (!enabled) stateDescription = G3Strings.UNAVAILABLE else if (marked) stateDescription = G3Strings.MARKED
                }
                collectionItemInfo = CollectionItemInfo(rowIndex = row, rowSpan = 1, columnIndex = column, columnSpan = 1)
                customActions = actions
            }
            .clickable(interactionSource = interactions, indication = indication, enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(width = days.minWidth - days.paddingX * 2, height = days.minHeight - days.paddingX * 2)
                .partSurface(ring)
                .reportLooks {
                    // The day's mark (a day in a range: the band behind it) and its number.
                    val surface = if (mark == DayMark.IN_RANGE) ring.surfaceLook("days", fill = range.background, fillSource = range.ref("background")) else ring.surfaceLook("days")
                    listOf(surface.with(number.textLook("days")))
                },
            contentAlignment = Alignment.Center,
        ) {
            if (marked) {
                // The pack's indicator: the recipe's `marker`, or the today ring's colour where the pack names none.
                val marker = recipe.part("marker")
                val dot = marker.width.takeOrElse { 4.dp }
                val color = marker.background.takeOrElse { if (ends) number.text.color else recipe.part("daysToday").content.takeOrElse { number.text.color } }
                Box(Modifier.align(Alignment.BottomCenter).padding(bottom = dot).size(dot).background(color, androidx.compose.foundation.shape.CircleShape))
            }
            BasicText(
                day.dayOfMonth.toString(),
                Modifier.clearAndSetSemantics { },
                // An unavailable day keeps a readable colour (4.5:1) and is struck through, not faded.
                style = if (enabled) {
                    number.text.copy(textAlign = TextAlign.Center)
                } else {
                    number.text.copy(textAlign = TextAlign.Center, textDecoration = TextDecoration.LineThrough)
                },
            )
        }
    }
}
