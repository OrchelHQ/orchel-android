package com.orchel.catalog.orchel

import com.orchel.catalog.CatalogGroup
import com.orchel.catalog.PackGroup
import com.orchel.catalog.orchel.g3.OrchelActionSheet
import com.orchel.catalog.orchel.g3.OrchelAlert
import com.orchel.catalog.orchel.g3.OrchelBanner
import com.orchel.catalog.orchel.g3.OrchelBottomSheet
import com.orchel.catalog.orchel.g3.OrchelCalendar
import com.orchel.catalog.orchel.g3.OrchelDateTimeInput
import com.orchel.catalog.orchel.g3.OrchelMenu
import com.orchel.catalog.orchel.g3.OrchelMeter
import com.orchel.catalog.orchel.g3.OrchelModal
import com.orchel.catalog.orchel.g3.OrchelPopover
import com.orchel.catalog.orchel.g3.OrchelProgressIndicator
import com.orchel.catalog.orchel.g3.OrchelSteps
import com.orchel.catalog.orchel.g3.OrchelToast
import com.orchel.catalog.orchel.g3.OrchelTooltip

/**
 * [OrchelPack]'s dates, overlays and feedback (group G3), all fourteen built (Alert and ActionSheet with catalog-range) (catalog-base-components)
 * on Compose foundation, the copied `UnstyledButton` for every target, and the pack's tokens; the
 * overlays are drawn through `com.orchel.catalog.overlay.OverlayHost`, the date picker and calendar
 * on the shared month grid (`com.orchel.catalog.g3.MonthGrid`). Behaviour shared with the Material
 * pack lives in `com.orchel.catalog.g3`; nothing here imports Material.
 */
internal val OrchelG3 = PackGroup.of(
    CatalogGroup.G3,
    implemented = listOf(
        OrchelDateTimeInput,
        OrchelCalendar,
        OrchelModal,
        OrchelBottomSheet,
        OrchelMenu,
        OrchelPopover,
        OrchelTooltip,
        OrchelToast,
        OrchelBanner,
        OrchelProgressIndicator,
        OrchelMeter,
        OrchelSteps,
        OrchelAlert,
        OrchelActionSheet,
    ),
    drawnParts = mapOf(
        // A bordered UnstyledButton field with its label; the pack's month grid and time selector in an overlay-host dialog.
        "DateTimeInput" to setOf("field", "label", "picker"),
        // The shared month grid: month and arrows, narrow weekday names, a 48 dp target per day.
        "Calendar" to setOf("header", "weekdays", "days"),
        // The trigger in place; the host's window scrim; a bordered surface with title, close button and content.
        "Modal" to setOf("trigger", "scrim", "container", "title", "content", "close"),
        // The trigger in place; the host's window scrim; a pill handle in a 48 dp target, the title and the content.
        "BottomSheet" to setOf("trigger", "scrim", "handle", "title", "content"),
        // The trigger in place; an anchored bordered list; an UnstyledButton per item.
        "Menu" to setOf("trigger", "container", "items"),
        // The trigger in place; an anchored bordered panel with the content.
        "Popover" to setOf("trigger", "container", "content"),
        // The anchor in a 48 dp long-press target; an inverse bubble in the host's tooltip layer.
        "Tooltip" to setOf("anchor", "tip"),
        // An inverse bar in the host's toast layer: the message and the action button.
        "Toast" to setOf("container", "icon", "title", "text", "action"),
        // A bordered toned box: tone icon, title, text, action and dismiss buttons.
        "Banner" to setOf("container", "icon", "halo", "title", "text", "action", "dismiss"),
        // A Canvas bar or ring: the edged track and the indicator.
        "ProgressIndicator" to setOf("track", "indicator"),
        // The label and value above a Canvas bar: the edged track and the toned indicator.
        "Meter" to setOf("label", "track", "indicator"),
        // Markers, titles and connectors; the current step's filled marker and bold title.
        "Steps" to setOf("steps", "current"),
        // catalog-range: the trigger in place; the host's window scrim; a panel with title, text and text-button answers.
        "Alert" to setOf("trigger", "scrim", "container", "title", "text", "actions"),
        // catalog-range: the trigger in place; the host's window scrim; a bottom panel with title, text, item rows and the cancel row.
        "ActionSheet" to setOf("trigger", "scrim", "container", "title", "text", "items", "cancel"),
    ),
)
