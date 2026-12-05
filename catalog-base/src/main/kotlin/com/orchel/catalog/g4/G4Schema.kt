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
    val tabs = A2uiProperty.nestedList("tabs", listOf(tabTitle, tabChild, tabIcon, tabBadge), true, "The tabs, in order.", 1, 12, false, null)
    val tabsSelected = A2uiProperty.any("selected", false, "The selected tab's index, a two-way number.")
    val tabsScrollable = A2uiProperty.boolean("scrollable", false, "Whether the tab row scrolls instead of sharing the width.")
    /** core-components: the tabs' visual height, small or medium. */
    val tabsSize = A2uiProperty.stringEnum("size", listOf("small", "medium"), false, "The tabs' visual height: small or medium.")
    val tabsAll = listOf(tabs, tabsSelected, tabsScrollable, tabsSize, weight)

    // Accordion ------------------------------------------------------------------------------------
    val itemTitle = A2uiProperty.string("title", true, "The header's title.")
    val itemChild = A2uiProperty.componentId("child", true, "The panel shown while expanded.")
    val accordionItems = A2uiProperty.nestedList("items", listOf(itemTitle, itemChild), true, "The items, in order.", 1, 16, false, null)
    val accordionMultiple = A2uiProperty.boolean("multiple", false, "Whether several items may be expanded at once.")
    val accordionAll = listOf(accordionItems, accordionMultiple, weight)

    // Carousel -------------------------------------------------------------------------------------
    val carouselChildren = A2uiProperty.childList("children", true, "The slides, one per child.")
    val carouselSnap = A2uiProperty.stringEnum("snap", listOf("item", "page"), false, "Snap to each item, or a page at a time.")
    val carouselShowIndicator = A2uiProperty.boolean("showIndicator", false, "Whether the page indicator shows.")
    val carouselAll = listOf(carouselChildren, carouselSnap, carouselShowIndicator, weight)

    // PageIndicator --------------------------------------------------------------------------------
    val pageCount = A2uiProperty.dynamicNumber("count", true, "The number of pages, 1 to 20.")
    val pageCurrent = A2uiProperty.any("current", true, "The current page's index, a two-way number.")
    val pageIndicatorAll = listOf(pageCount, pageCurrent, weight)

    // Video, AudioPlayer, ImageViewer --------------------------------------------------------------
    val mediaUrl = A2uiProperty.string("url", true, "An orchel-asset name or an allowlisted https URL.")
    val posterUrl = A2uiProperty.string("posterUrl", false, "The poster frame shown before playback.")
    val mediaDescription = A2uiProperty.dynamicString("description", false, "The media's accessible name and caption.")
    val requiredDescription = A2uiProperty.dynamicString("description", true, "The image's accessible name.")
    val videoAll = listOf(mediaUrl, posterUrl, mediaDescription, weight)
    val audioAll = listOf(mediaUrl, mediaDescription, weight)
    val imageViewerAll = listOf(mediaUrl, requiredDescription, weight)

    // Table ----------------------------------------------------------------------------------------
    val columnHeader = A2uiProperty.string("header", true, "The column's header.")
    val columnField = A2uiProperty.string("field", true, "The row field the column shows.")
    val columnNumeric = A2uiProperty.boolean("numeric", false, "Whether the column holds numbers, end-aligned.")
    val tableColumns = A2uiProperty.nestedList("columns", listOf(columnHeader, columnField, columnNumeric), true, "The columns, in order.", 1, 8, false, null)
    val tableRows = A2uiProperty.dynamicValue("rows", true, "A binding to the declared array of rows.")
    val tableAll = listOf(tableColumns, tableRows, weight)

    // Chart ----------------------------------------------------------------------------------------
    val chartType = A2uiProperty.stringEnum("type", listOf("bar", "line", "area", "pie", "sparkline"), true, "The chart's marks.")
    val chartData = A2uiProperty.dynamicValue("data", true, "A binding to the declared array of points.")
    val chartLabelField = A2uiProperty.string("labelField", true, "The point field that labels it.")
    val chartValueField = A2uiProperty.string("valueField", true, "The point field that holds its value.")
    val chartDescription = A2uiProperty.dynamicString("description", true, "The chart's text alternative.")
    val chartAll = listOf(chartType, chartData, chartLabelField, chartValueField, chartDescription, weight)

    // TopAppBar, Toolbar ---------------------------------------------------------------------------
    val barTitle = A2uiProperty.dynamicString("title", true, "The title, a heading.")
    val barSubtitle = A2uiProperty.dynamicString("subtitle", false, "The subtitle.")
    /** catalog-range adds `close` (flow.back with a close glyph), `menu` (opens the Scaffold's drawer) and `align`. */
    val barNavigation = A2uiProperty.stringEnum("navigation", listOf("back", "none", "menu", "close"), false, "Back and close raise flow.back; menu opens the Scaffold's drawer.")
    val barAlign = A2uiProperty.stringEnum("align", listOf("start", "center"), false, "The title's place on a small bar.")
    val barActions = A2uiProperty.childList("actions", false, "The action buttons.")
    val barSize = A2uiProperty.stringEnum("size", listOf("small", "medium", "large"), false, "The bar's size.")
    val topAppBarAll = listOf(barTitle, barSubtitle, barNavigation, barActions, barSize, barAlign, weight)
    val toolbarChildren = A2uiProperty.childList("children", true, "The controls, in order.")
    val toolbarAll = listOf(toolbarChildren, weight)

    // SearchBar ------------------------------------------------------------------------------------
    val searchValue = A2uiProperty.any("value", true, "The query, a two-way string.")
    val searchPlaceholder = A2uiProperty.string("placeholder", false, "The hint while empty, which is also the name.")
    val searchAction = A2uiProperty.action("action", false, "Raised when the person submits the query.")
    val searchBarAll = listOf(searchValue, searchPlaceholder, searchAction, weight)

    // NavigationBar --------------------------------------------------------------------------------
    val navLabel = A2uiProperty.string("label", true, "The destination's label.")
    val navIcon = A2uiProperty.string("icon", true, "The destination's icon, a catalog icon name.")
    val navAction = A2uiProperty.action("action", true, "Raised when the destination is chosen.")
    /** core-components: a dot on the destination's glyph, saying something there is new. */
    val navBadge = A2uiProperty.boolean("badge", false, "A dot on the destination's glyph: something there is new.")
    val navItems = A2uiProperty.nestedList("items", listOf(navLabel, navIcon, navAction, navBadge), true, "The destinations, in order.", 2, 5, false, null)
    val navSelected = A2uiProperty.any("selected", false, "The selected destination's index, a two-way number.")
    val navigationBarAll = listOf(navItems, navSelected, weight)

    // NavigationDrawer (catalog-range) -------------------------------------------------------------
    val drawerLabel = A2uiProperty.string("label", true, "The destination's label.")
    val drawerIcon = A2uiProperty.string("icon", false, "The destination's icon, a catalog icon name.")
    val drawerAction = A2uiProperty.action("action", true, "Raised when the destination is chosen.")
    val drawerBadge = A2uiProperty.boolean("badge", false, "A dot saying something there is new.")
    val drawerHeading = A2uiProperty.string("heading", false, "A group title drawn before this item.")
    val drawerItems = A2uiProperty.nestedList("items", listOf(drawerLabel, drawerIcon, drawerAction, drawerBadge, drawerHeading), true, "The destinations, in order.", 2, 24, false, null)
    val drawerSelected = A2uiProperty.any("selected", false, "The selected item's index, a two-way number.")
    val drawerHeader = A2uiProperty.componentId("header", false, "What is drawn above the items.")
    val navigationDrawerAll = listOf(drawerItems, drawerSelected, drawerHeader, weight)
}
