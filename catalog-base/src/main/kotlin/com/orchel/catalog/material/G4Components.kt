package com.orchel.catalog.material

import com.orchel.catalog.CatalogGroup
import com.orchel.catalog.PackGroup
import com.orchel.catalog.material.g4.MaterialAccordion
import com.orchel.catalog.material.g4.MaterialAudioPlayer
import com.orchel.catalog.material.g4.MaterialCarousel
import com.orchel.catalog.material.g4.MaterialChart
import com.orchel.catalog.material.g4.MaterialImageViewer
import com.orchel.catalog.material.g4.MaterialNavigationBar
import com.orchel.catalog.material.g4.MaterialNavigationDrawer
import com.orchel.catalog.material.g4.MaterialPageIndicator
import com.orchel.catalog.material.g4.MaterialSearchBar
import com.orchel.catalog.material.g4.MaterialTable
import com.orchel.catalog.material.g4.MaterialTabs
import com.orchel.catalog.material.g4.MaterialToolbar
import com.orchel.catalog.material.g4.MaterialTopAppBar
import com.orchel.catalog.material.g4.MaterialVideo

/**
 * [com.orchel.catalog.Material3Pack]'s in-content navigation, media, data and app chrome (group G4),
 * all fourteen built: behaviour shared with every pack (`com.orchel.catalog.g4`), drawn with Material
 * 3 where it has the component (tabs, list items, app bars, toolbar, search bar, navigation bar,
 * slider, icon buttons) and from the recipes where it has none (carousel on foundation's pager, page
 * dots, table, chart). Media through `rememberMediaImage` and `rememberMediaPlayer`.
 */
internal val MaterialG4 = PackGroup.of(
    CatalogGroup.G4,
    implemented = listOf(
        MaterialTabs,
        MaterialAccordion,
        MaterialCarousel,
        MaterialPageIndicator,
        MaterialVideo,
        MaterialAudioPlayer,
        MaterialImageViewer,
        MaterialTable,
        MaterialChart,
        MaterialTopAppBar,
        MaterialToolbar,
        MaterialSearchBar,
        MaterialNavigationBar,
        MaterialNavigationDrawer,
    ),
    drawnParts = mapOf(
        // PrimaryTabRow / PrimaryScrollableTabRow of Material Tabs, then the selected panel.
        "Tabs" to setOf("tabList", "tabs", "panel"),
        // ListItem headers (heading + button) and their panels.
        "Accordion" to setOf("headers", "panels"),
        // Foundation pager viewport, its slides, and the dots when showIndicator.
        "Carousel" to setOf("viewport", "slides", "indicator"),
        // One adjustable row of dots.
        "PageIndicator" to setOf("dots"),
        // PlayerSurface, the poster before play, and Material controls.
        "Video" to setOf("poster", "surface", "controls"),
        // The description as title, and Material controls.
        "AudioPlayer" to setOf("controls", "title"),
        // The zoomable image and its icon placeholder.
        "ImageViewer" to setOf("image", "placeholder"),
        // The header row and one row per bound item.
        "Table" to setOf("header", "rows"),
        // The Canvas plot, and axis labels for bar, line and area.
        "Chart" to setOf("plot", "axes"),
        // Material app bar: container, back, title (heading), subtitle, actions.
        "TopAppBar" to setOf("container", "navigation", "leading", "title", "subtitle", "actions"),
        // Material's HorizontalFloatingToolbar and its controls.
        "Toolbar" to setOf("container", "children"),
        // DockedSearchBar with its input field, icon, placeholder and clear button.
        "SearchBar" to setOf("container", "icon", "input", "placeholder", "clear"),
        // Material NavigationBar of NavigationBarItems.
        "NavigationBar" to setOf("container", "items"),
        // Material's ModalNavigationDrawer (scrim, from the scaffold) round its ModalDrawerSheet: header, headings, NavigationDrawerItems.
        "NavigationDrawer" to setOf("scrim", "container", "header", "headings", "items"),
    ),
)
