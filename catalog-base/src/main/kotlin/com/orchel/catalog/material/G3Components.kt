package com.orchel.catalog.material

import com.orchel.catalog.CatalogGroup
import com.orchel.catalog.PackGroup
import com.orchel.catalog.material.g3.MaterialActionSheet
import com.orchel.catalog.material.g3.MaterialAlert
import com.orchel.catalog.material.g3.MaterialBanner
import com.orchel.catalog.material.g3.MaterialBottomSheet
import com.orchel.catalog.material.g3.MaterialCalendar
import com.orchel.catalog.material.g3.MaterialDateTimeInput
import com.orchel.catalog.material.g3.MaterialMenu
import com.orchel.catalog.material.g3.MaterialMeter
import com.orchel.catalog.material.g3.MaterialModal
import com.orchel.catalog.material.g3.MaterialPopover
import com.orchel.catalog.material.g3.MaterialProgressIndicator
import com.orchel.catalog.material.g3.MaterialSteps
import com.orchel.catalog.material.g3.MaterialToast
import com.orchel.catalog.material.g3.MaterialTooltip

/**
 * [com.orchel.catalog.Material3Pack]'s dates, overlays and feedback (group G3), all fourteen built (Alert and ActionSheet with catalog-range)
 * (catalog-base-components) on Material 3 1.4.0. The overlays are drawn through
 * `com.orchel.catalog.overlay.OverlayHost` in Material's surfaces and items; the date and time pickers
 * are Material's own dialogs; the calendar is the shared month grid in Material's type and colours.
 * Behaviour shared with the Orchel pack lives in `com.orchel.catalog.g3`.
 */
internal val MaterialG3 = PackGroup.of(
    CatalogGroup.G3,
    implemented = listOf(
        MaterialDateTimeInput,
        MaterialCalendar,
        MaterialModal,
        MaterialBottomSheet,
        MaterialMenu,
        MaterialPopover,
        MaterialTooltip,
        MaterialToast,
        MaterialBanner,
        MaterialProgressIndicator,
        MaterialMeter,
        MaterialSteps,
        MaterialAlert,
        MaterialActionSheet,
    ),
    drawnParts = mapOf(
        // An outlined Surface field with its label; DatePickerDialog / TimePickerDialog.
        "DateTimeInput" to setOf("field", "label", "picker"),
        // The shared month grid in Material's type: month and IconButton arrows, weekday names, a 48 dp target per day.
        "Calendar" to setOf("header", "weekdays", "days"),
        // The trigger in place; the host's window scrim; a dialog-shaped Surface with title, close IconButton and content.
        "Modal" to setOf("trigger", "scrim", "container", "title", "content", "close"),
        // The trigger in place; the host's window scrim; Material's drag handle in a 48 dp target, the title and the content.
        "BottomSheet" to setOf("trigger", "scrim", "handle", "title", "content"),
        // The trigger in place; Material's menu Surface; DropdownMenuItems.
        "Menu" to setOf("trigger", "container", "items"),
        // The trigger in place; an anchored outlined Surface with the content.
        "Popover" to setOf("trigger", "container", "content"),
        // The anchor in a 48 dp long-press target; a plain-tooltip Surface in the host's tooltip layer.
        "Tooltip" to setOf("anchor", "tip"),
        // Material's Snackbar: its message and action TextButton.
        "Toast" to setOf("container", "icon", "title", "text", "action"),
        // An outlined toned Surface: tone icon, title, text, action TextButton and dismiss IconButton.
        "Banner" to setOf("container", "icon", "halo", "title", "text", "action", "dismiss"),
        // LinearProgressIndicator / CircularProgressIndicator: track and indicator.
        "ProgressIndicator" to setOf("track", "indicator"),
        // The label and value above a LinearProgressIndicator: track and toned indicator.
        "Meter" to setOf("label", "track", "indicator"),
        // Surface markers, titles and connectors; the current step's filled marker and bold title.
        "Steps" to setOf("steps", "current"),
        // catalog-range: the trigger in place; the host's window scrim; Material's alert-dialog Surface with title, text and TextButton answers.
        "Alert" to setOf("trigger", "scrim", "container", "title", "text", "actions"),
        // catalog-range: the trigger in place; the host's window scrim; a sheet-shaped Surface with title, text, DropdownMenuItems and a cancel TextButton.
        "ActionSheet" to setOf("trigger", "scrim", "container", "title", "text", "items", "cancel"),
    ),
)
