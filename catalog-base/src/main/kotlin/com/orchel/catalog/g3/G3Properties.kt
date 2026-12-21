package com.orchel.catalog.g3

import androidx.a2ui.compose.runtime.A2uiProperty
import androidx.a2ui.compose.ui.catalog.A2uiBasicCatalogV1

/**
 * The properties of group G3's twelve components as the AndroidX processor validates them, the same
 * for every pack (catalog-base-components): one entry per property the synced catalog declares,
 * with its key, its kind and whether it is required, so a definition the device's validator accepts
 * is never refused here. A two-way `input` (a `{"path": …}`) is a dynamic property of its value type;
 * a bindable text (`oneOf` string or path) a dynamic string; a bounded literal list a nested list.
 * The bounds the catalog sets (lengths, patterns, ranges) are the validator's (`BaseCatalogRules`).
 */
internal object G3Properties {
    private val weight = A2uiBasicCatalogV1.WeightProperty

    // -- shared -------------------------------------------------------------------------------------
    val label = A2uiProperty.string("label", false, "The visible label, also the accessible name.")
    val requiredLabel = A2uiProperty.string("label", true, "The visible label, also the accessible name.")
    val trigger = A2uiProperty.componentId("trigger", true, "The component that opens it.")
    /** catalog-range: a Modal's and a BottomSheet's trigger, now one of `trigger` and `open` (`PROPERTY_ONE_OF`, the validator's). */
    val overlayTrigger = A2uiProperty.componentId("trigger", false, "The component that opens it; exactly one of trigger and open.")
    /** catalog-range: open from state, a two-way boolean; closing writes false. */
    val overlayOpen = A2uiProperty.dynamicBoolean("open", false, "Two-way: the absolute path that opens it while true; closing writes false.")
    val content = A2uiProperty.componentId("content", true, "The content it shows.")
    val title = A2uiProperty.dynamicString("title", false, "The title, the pane's name.")
    val action = A2uiProperty.action("action", false, "The action its action button dispatches.")
    val actionLabel = A2uiProperty.string("actionLabel", false, "The action button's label.")
    val minDate = A2uiProperty.string("min", false, "The earliest value, ISO 8601 with no offset.")
    val maxDate = A2uiProperty.string("max", false, "The latest value, ISO 8601 with no offset.")

    // -- DateTimeInput ------------------------------------------------------------------------------
    val enableDate = A2uiProperty.boolean("enableDate", false, "Whether a date is picked.")
    val enableTime = A2uiProperty.boolean("enableTime", false, "Whether a time is picked.")
    val dateTimeInput = listOf(
        A2uiProperty.dynamicString("value", true, "Two-way: the absolute path the picked ISO 8601 value is written to."),
        enableDate, enableTime, minDate, maxDate, label, weight,
    )

    // -- Calendar -----------------------------------------------------------------------------------
    val selection = A2uiProperty.stringEnum("selection", listOf("single", "range", "multiple"), false, "How days are selected.")
    /**
     * catalog-gaps: the days that can be picked, as the device's v0.9 adapter writes a date list
     * binding, `{"items": {"path": p}, "date": leaf}`: a server-written list of records whose [leaf]
     * holds each date as `YYYY-MM-DD`; absent, every day in range.
     */
    val available = A2uiProperty.dynamicCustom<Any>("available", dateListSchema(), { it }, false)
    /** catalog-gaps: the days drawn with the pack's indicator, a date list binding as [available]. */
    val marked = A2uiProperty.dynamicCustom<Any>("marked", dateListSchema(), { it }, false)
    val calendar = listOf(
        A2uiProperty.dynamicStringList("value", true, "Two-way: the absolute path the selected ISO dates are written to, or one string for a single selection."),
        selection, minDate, maxDate, available, marked, weight,
    )

    // -- Modal, BottomSheet, Popover ----------------------------------------------------------------
    val presentation = A2uiProperty.stringEnum("presentation", listOf("dialog", "fullScreen", "side"), false, "A centred dialog, a full-screen sheet or a side sheet.")
    val modal = listOf(overlayTrigger, overlayOpen, content, presentation, title, weight)
    val detent = A2uiProperty.stringEnum("detent", listOf("small", "medium", "large"), false, "The sheet's height.")
    val bottomSheet = listOf(overlayTrigger, overlayOpen, content, title, detent, weight)
    val popover = listOf(trigger, content, weight)

    // -- Menu -----------------------------------------------------------------------------------------
    val itemLabel = A2uiProperty.string("label", true, "The item's label.")
    val itemIcon = A2uiProperty.string("icon", false, "An icon from the catalog's IconName.")
    val itemAction = A2uiProperty.action("action", true, "The action the item dispatches.")
    val itemDestructive = A2uiProperty.boolean("destructive", false, "Whether the item is destructive (drawn in the error tone).")
    /** catalog-range: an item's check mark and whether it is enabled, each a literal or a bound boolean. */
    val itemSelected = A2uiProperty.dynamicBoolean("selected", false, "A check mark on the item.")
    val itemEnabled = A2uiProperty.dynamicBoolean("enabled", false, "False draws a dimmed item that stays and raises nothing.")
    val menuItems = A2uiProperty.nestedObjectList("items", listOf(itemLabel, itemIcon, itemAction, itemDestructive, itemSelected, itemEnabled), true, "The menu's items.", 1, 16)
    val openOn = A2uiProperty.stringEnum("openOn", listOf("tap", "longPress"), false, "How the trigger opens the menu: a tap, or a long press as a context menu.")
    val menu = listOf(trigger, menuItems, openOn, weight)

    // -- Alert, ActionSheet (catalog-range) -------------------------------------------------------------
    val alertTitle = A2uiProperty.string("title", true, "The title, the alert's name.")
    val alertText = A2uiProperty.dynamicString("text", false, "The statement or question under the title.")
    val answerLabel = A2uiProperty.string("label", true, "The answer's label.")
    val answerRole = A2uiProperty.stringEnum("role", listOf("default", "cancel", "destructive"), false, "Cancel is what back and Escape pick; destructive is drawn in the error style.")
    val alertActions = A2uiProperty.nestedObjectList("actions", listOf(answerLabel, action, answerRole), true, "One to three answers.", 1, 3)
    val alert = listOf(overlayTrigger, overlayOpen, alertTitle, alertText, alertActions, weight)
    val sheetTitle = A2uiProperty.string("title", false, "The title.")
    val sheetText = A2uiProperty.string("text", false, "The text under the title.")
    val sheetItems = A2uiProperty.nestedObjectList("items", listOf(itemLabel, itemIcon, itemAction, itemDestructive, itemSelected, itemEnabled), true, "The actions.", 1, 8)
    val cancelLabel = A2uiProperty.string("cancelLabel", false, "The cancel row's label; absent, the platform's own word.")
    val actionSheet = listOf(trigger, sheetTitle, sheetText, sheetItems, cancelLabel, weight)

    // -- Tooltip --------------------------------------------------------------------------------------
    val anchor = A2uiProperty.componentId("child", true, "The component the tooltip explains.")
    val tipText = A2uiProperty.dynamicString("text", true, "The tip.")
    val tooltip = listOf(anchor, tipText, weight)

    // -- Toast ----------------------------------------------------------------------------------------
    val toastText = A2uiProperty.dynamicString("text", true, "The message.")
    val duration = A2uiProperty.stringEnum("duration", listOf("short", "long", "indefinite"), false, "How long it shows.")
    /** core-components: a status family; given, the toast leads with the family's glyph in its colour. */
    val toastTone = A2uiProperty.stringEnum("tone", com.orchel.catalog.g1.StatusFamily.entries.map { it.wire }, false, "A status family; given, the toast leads with its glyph.")
    /** core-components: given, the toast is its long form, the title over the text as its description. */
    val toastTitle = A2uiProperty.dynamicString("title", false, "A short title above the text; given, the toast is its long form.")
    val toast = listOf(
        toastText, toastTitle, toastTone,
        A2uiProperty.dynamicBoolean("open", true, "Two-way: the absolute path that shows it while true; dismissing writes false."),
        actionLabel, action, duration, weight,
    )

    // -- Banner ---------------------------------------------------------------------------------------
    val bannerText = A2uiProperty.dynamicString("text", true, "The message.")
    val tone = A2uiProperty.stringEnum("tone", com.orchel.catalog.g1.StatusFamily.entries.map { it.wire }, false, "A status family, info when absent.")
    val banner = listOf(
        title, bannerText, tone,
        A2uiProperty.dynamicBoolean("open", false, "Two-way: the absolute path that shows it while true; bound, it can be dismissed."),
        actionLabel, action, weight,
    )

    // -- ProgressIndicator, Meter ---------------------------------------------------------------------
    val shape = A2uiProperty.stringEnum("shape", listOf("linear", "circular"), false, "A bar or a ring.")
    val progressValue = A2uiProperty.dynamicNumber("value", false, "From 0 to 1; absent, indeterminate.")
    /** catalog-reach: the indicator's colour, the brand's or a status family's fill. */
    val progressTone = A2uiProperty.stringEnum("tone", listOf("brand", "neutral", "success", "warning", "error", "info"), false, "The indicator's colour: brand, or a status family's fill.")
    val progressIndicator = listOf(shape, progressValue, label, progressTone, weight)
    val meterValue = A2uiProperty.dynamicNumber("value", true, "The measured value.")
    val min = A2uiProperty.number("min", false, "The least value (0 when absent).")
    val max = A2uiProperty.number("max", false, "The greatest value (1 when absent).")
    val low = A2uiProperty.number("low", false, "Below it the value is low.")
    val high = A2uiProperty.number("high", false, "Above it the value is high.")
    /** catalog-reach: the value as a whole percent of the range. */
    val meterFormat = A2uiProperty.stringEnum("format", listOf("value", "percent"), false, "value, or percent: the share of the range as a whole percent.")
    /** catalog-reach: the ring's size for `shape: circular`. */
    val meterSize = A2uiProperty.stringEnum("size", listOf("small", "medium", "large"), false, "The ring's size; at large the label is inside it.")
    val meter = listOf(requiredLabel, meterValue, min, max, low, high, shape, meterFormat, meterSize, weight)

    // -- Steps ----------------------------------------------------------------------------------------
    val stepTitle = A2uiProperty.string("title", true, "The step's title.")
    val stepDescription = A2uiProperty.string("description", false, "A line under the title.")
    val stepCaption = A2uiProperty.string("caption", false, "A short caption, such as a time.")
    val stepState = A2uiProperty.stringEnum("state", listOf("done", "current", "upcoming", "error"), false, "The step's own state; it wins over the set's current.")
    val steps = A2uiProperty.nestedObjectList("steps", listOf(stepTitle, stepDescription, stepCaption, stepState), true, "The steps, in order.", 2, 10)
    val current = A2uiProperty.dynamicNumber("current", false, "The current step's index, from 0.")
    val orientation = A2uiProperty.stringEnum("orientation", listOf("horizontal", "vertical"), false, "A row, or a timeline down the side.")
    val stepsList = listOf(steps, current, orientation, weight)

    /** A date list binding as the v0.9 adapter writes it: the list in data and the leaf of each record holding its date. */
    private fun dateListSchema() = androidx.a2ui.model.schema.A2uiObjectSchema(
        mapOf(
            "items" to androidx.a2ui.model.schema.commontypes.A2uiDataBindingSchema("The list in data whose records hold the dates."),
            "date" to androidx.a2ui.model.schema.A2uiStringSchema("The leaf of each record that holds its date, YYYY-MM-DD."),
        ),
        setOf("items", "date"),
        false,
        null,
    )
}
