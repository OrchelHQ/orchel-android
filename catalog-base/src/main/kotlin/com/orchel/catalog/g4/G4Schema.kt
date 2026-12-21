package com.orchel.catalog.g4

import androidx.a2ui.compose.runtime.A2uiProperty
import androidx.a2ui.compose.ui.catalog.A2uiBasicCatalogV1

/**
 * The property schemas of group G4 (catalog-base-components) as the AndroidX processor validates a
 * definition against them: exactly the synced catalog's properties, with its required set and list
 * bounds, so a definition the device's validator accepts is never refused here. Both packs register
 * the same schemas; only drawing differs. `G4ParityTest` holds them equal to `BaseProfile`'s rules.
 *
 * An `input` (a two-way binding, `{"path": …}`) is an untyped property read through
 * [com.orchel.catalog.numberInput] or [com.orchel.catalog.stringInput]; a `listBinding` is a dynamic
 * value whose path resolves to the declared array.
 */
internal object G4Schema {
    private val weight = A2uiBasicCatalogV1.WeightProperty

    // Tabs -----------------------------------------------------------------------------------------
    val tabTitle = A2uiProperty.string("title", true, "The tab's title.")
    val tabChild = A2uiProperty.componentId("child", true, "The panel shown while the tab is selected.")
    /** catalog-range: a tab's icon beside its title and a dot on it, read with its name as "new" (TabsContract). */
    val tabIcon = A2uiProperty.string("icon", false, "An icon from the catalog's IconName.")
    val tabBadge = A2uiProperty.boolean("badge", false, "A dot saying something there is new.")
    val tabs = A2uiProperty.nestedObjectList("tabs", listOf(tabTitle, tabChild, tabIcon, tabBadge), true, "The tabs, in order.", 1, 12, false, null)
    val tabsSelected = A2uiProperty.any("selected", false, "The selected tab's index, a two-way number.")
    val tabsScrollable = A2uiProperty.boolean("scrollable", false, "Whether the tab row scrolls instead of sharing the width.")
    /** core-components: the tabs' visual height, small or medium. */
    val tabsSize = A2uiProperty.stringEnum("size", listOf("small", "medium"), false, "The tabs' visual height: small or medium.")
    val tabsAll = listOf(tabs, tabsSelected, tabsScrollable, tabsSize, weight)

    // Accordion ------------------------------------------------------------------------------------
    val itemTitle = A2uiProperty.string("title", true, "The header's title.")
    val itemChild = A2uiProperty.componentId("child", true, "The panel shown while expanded.")
    /** census-batch-6: where an item starts, expanded or collapsed (absent, collapsed); presentation state, never written. */
    val itemExpanded = A2uiProperty.boolean("expanded", false, "Whether the item starts expanded; with multiple false, only the first so marked.")
    val accordionItems = A2uiProperty.nestedObjectList("items", listOf(itemTitle, itemChild, itemExpanded), true, "The items, in order.", 1, 16, false, null)
    val accordionMultiple = A2uiProperty.boolean("multiple", false, "Whether several items may be expanded at once.")
    /** census-batch-6: `enabled`, as a Button's: anything but true disables every header. */
    val accordionEnabled = com.orchel.catalog.g2.G2Properties.enabled()
    val accordionAll = listOf(accordionItems, accordionMultiple, accordionEnabled, weight)

    // Carousel -------------------------------------------------------------------------------------
    val carouselChildren = A2uiProperty.childList("children", true, "The slides, one per child.")
    val carouselSnap = A2uiProperty.stringEnum("snap", listOf("item", "page"), false, "Snap to each item, or a page at a time.")
    val carouselShowIndicator = A2uiProperty.boolean("showIndicator", false, "Whether the page indicator shows.")
    /** catalog-reach: false hides the previous and next buttons and the "Slide n of m" line; only with `snap: item`. */
    val carouselControls = A2uiProperty.boolean("controls", false, "false hides the previous and next buttons and the slide line; only with snap item.")
    val carouselAll = listOf(carouselChildren, carouselSnap, carouselShowIndicator, carouselControls, weight)

    // PageIndicator --------------------------------------------------------------------------------
    val pageCount = A2uiProperty.dynamicNumber("count", true, "The number of pages, 1 to 20.")
    val pageCurrent = A2uiProperty.any("current", true, "The current page's index, a two-way number.")
    val pageIndicatorAll = listOf(pageCount, pageCurrent, weight)

    // Video, AudioPlayer, ImageViewer --------------------------------------------------------------
    val mediaUrl = A2uiProperty.string("url", true, "An orchel-asset name or an allowlisted https URL.")
    val posterUrl = A2uiProperty.string("posterUrl", false, "The poster frame shown before playback.")
    val mediaDescription = A2uiProperty.dynamicString("description", false, "The media's accessible name and caption.")
    val requiredDescription = A2uiProperty.dynamicString("description", true, "The image's accessible name.")
    val mediaPosition = A2uiProperty.dynamicNumber("position", false, "The moment shown until the media has loaded, in seconds from the start; never sought to.")
    val mediaDuration = A2uiProperty.dynamicNumber("duration", false, "The length shown until the media has loaded, in seconds; absent or 0, unknown.")
    val mediaPlaying = A2uiProperty.dynamicBoolean("playing", false, "Whether the player shows as playing until its media has loaded; it never starts playback.")
    val videoAll = listOf(mediaUrl, posterUrl, mediaDescription, mediaPosition, mediaDuration, mediaPlaying, weight)
    val audioAll = listOf(mediaUrl, mediaDescription, mediaPosition, mediaDuration, mediaPlaying, weight)
    val imageViewerAll = listOf(mediaUrl, requiredDescription, weight)

    // Table ----------------------------------------------------------------------------------------
    val columnHeader = A2uiProperty.string("header", true, "The column's header.")
    val columnField = A2uiProperty.string("field", true, "The row field the column shows.")
    val columnNumeric = A2uiProperty.boolean("numeric", false, "Whether the column holds numbers, end-aligned.")
    val tableColumns = A2uiProperty.nestedObjectList("columns", listOf(columnHeader, columnField, columnNumeric), true, "The columns, in order.", 1, 8, false, null)
    val tableRows = A2uiProperty.dynamicAny("rows", true, "A binding to the declared array of rows.")
    val tableAll = listOf(tableColumns, tableRows, weight)

    // Chart ----------------------------------------------------------------------------------------
    val chartType = A2uiProperty.stringEnum("type", listOf("bar", "line", "area", "pie", "sparkline"), true, "The chart's marks.")
    val chartData = A2uiProperty.dynamicAny("data", true, "A binding to the declared array of points.")
    val chartLabelField = A2uiProperty.string("labelField", true, "The point field that labels it.")
    val chartValueField = A2uiProperty.string("valueField", true, "The point field that holds its value.")
    val chartDescription = A2uiProperty.dynamicString("description", true, "The chart's text alternative.")
    /** catalog-reach: the point whose label equals it is stressed. */
    val chartHighlight = A2uiProperty.dynamicString("highlight", false, "The label of the point to stress.")
    /** catalog-reach: `none` draws no axis labels or baseline. */
    val chartAxis = A2uiProperty.stringEnum("axis", listOf("labels", "none"), false, "labels, or none: no axis labels or baseline.")
    /** catalog-reach: the plot's height from the recipe. */
    val chartHeight = A2uiProperty.stringEnum("height", listOf("small", "medium", "large"), false, "The plot's height: small, medium or large.")
    val chartAll = listOf(chartType, chartData, chartLabelField, chartValueField, chartDescription, chartHighlight, chartAxis, chartHeight, weight)

    // TopAppBar, Toolbar ---------------------------------------------------------------------------
    val barTitle = A2uiProperty.dynamicString("title", true, "The title, a heading.")
    val barSubtitle = A2uiProperty.dynamicString("subtitle", false, "The subtitle.")
    /** catalog-range adds `close` (flow.back with a close glyph), `menu` (opens the Scaffold's drawer) and `align`. */
    val barNavigation = A2uiProperty.stringEnum("navigation", listOf("back", "none", "menu", "close"), false, "Back and close raise flow.back; menu opens the Scaffold's drawer.")
    val barAlign = A2uiProperty.stringEnum("align", listOf("start", "center"), false, "The title's place on a small bar.")
    val barActions = A2uiProperty.childList("actions", false, "The action buttons.")
    val barSize = A2uiProperty.stringEnum("size", listOf("small", "medium", "large"), false, "The bar's size.")
    /** t3-gaps: one part before the title, in the navigation button's place: an Avatar, an Icon, or a Button holding one (`LEADING_PART`, the validator's). */
    val barLeading = A2uiProperty.componentId("leading", false, "An Avatar, an Icon or a Button holding one, before the title.")
    val topAppBarAll = listOf(barTitle, barSubtitle, barNavigation, barLeading, barActions, barSize, barAlign, weight)
    val toolbarChildren = A2uiProperty.childList("children", true, "The controls, in order.")
    val toolbarAll = listOf(toolbarChildren, weight)

    // SearchBar ------------------------------------------------------------------------------------
    val searchValue = A2uiProperty.any("value", true, "The query, a two-way string.")
    val searchPlaceholder = A2uiProperty.string("placeholder", false, "The hint while empty, which is also the name.")
    val searchAction = A2uiProperty.action("action", false, "Raised when the person submits the query.")
    /** census-batch-4 `enabled`: anything but true disables; a disabled bar keeps its value, takes no input and raises nothing. */
    val searchEnabled = com.orchel.catalog.g2.G2Properties.enabled()
    val searchBarAll = listOf(searchValue, searchPlaceholder, searchAction, searchEnabled, weight)

    // NavigationBar --------------------------------------------------------------------------------
    val navLabel = A2uiProperty.string("label", true, "The destination's label.")
    val navIcon = A2uiProperty.string("icon", true, "The destination's icon, a catalog icon name.")
    val navAction = A2uiProperty.action("action", true, "Raised when the destination is chosen.")
    /** core-components: a dot on the destination's glyph, saying something there is new. */
    val navBadge = A2uiProperty.boolean("badge", false, "A dot on the destination's glyph: something there is new.")
    val navItems = A2uiProperty.nestedObjectList("items", listOf(navLabel, navIcon, navAction, navBadge), true, "The destinations, in order.", 2, 5, false, null)
    val navSelected = A2uiProperty.any("selected", false, "The selected destination's index, a two-way number.")
    val navigationBarAll = listOf(navItems, navSelected, weight)

    // NavigationDrawer (catalog-range) -------------------------------------------------------------
    val drawerLabel = A2uiProperty.string("label", true, "The destination's label.")
    val drawerIcon = A2uiProperty.string("icon", false, "The destination's icon, a catalog icon name.")
    val drawerAction = A2uiProperty.action("action", true, "Raised when the destination is chosen.")
    val drawerBadge = A2uiProperty.boolean("badge", false, "A dot saying something there is new.")
    val drawerHeading = A2uiProperty.string("heading", false, "A group title drawn before this item.")
    val drawerItems = A2uiProperty.nestedObjectList("items", listOf(drawerLabel, drawerIcon, drawerAction, drawerBadge, drawerHeading), true, "The destinations, in order.", 2, 24, false, null)
    val drawerSelected = A2uiProperty.any("selected", false, "The selected item's index, a two-way number.")
    val drawerHeader = A2uiProperty.componentId("header", false, "What is drawn above the items.")
    val navigationDrawerAll = listOf(drawerItems, drawerSelected, drawerHeader, weight)
}
