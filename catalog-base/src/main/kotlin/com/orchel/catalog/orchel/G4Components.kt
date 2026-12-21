package com.orchel.catalog.orchel

import com.orchel.catalog.CatalogGroup
import com.orchel.catalog.PackGroup
import com.orchel.catalog.orchel.g4.OrchelAccordion
import com.orchel.catalog.orchel.g4.OrchelAudioPlayer
import com.orchel.catalog.orchel.g4.OrchelCarousel
import com.orchel.catalog.orchel.g4.OrchelChart
import com.orchel.catalog.orchel.g4.OrchelImageViewer
import com.orchel.catalog.orchel.g4.OrchelNavigationBar
import com.orchel.catalog.orchel.g4.OrchelNavigationDrawer
import com.orchel.catalog.orchel.g4.OrchelPageIndicator
import com.orchel.catalog.orchel.g4.OrchelSearchBar
import com.orchel.catalog.orchel.g4.OrchelTable
import com.orchel.catalog.orchel.g4.OrchelTabs
import com.orchel.catalog.orchel.g4.OrchelToolbar
import com.orchel.catalog.orchel.g4.OrchelTopAppBar
import com.orchel.catalog.orchel.g4.OrchelVideo

/**
 * [OrchelPack]'s in-content navigation, media, data and app chrome (group G4), all fourteen built:
 * behaviour shared with every pack (`com.orchel.catalog.g4`), drawn on Compose foundation, the copied
 * Unstyled tab group (`unstyled/g4`) and button, and the pack's recipes; nothing imports Material.
 * Media through `rememberMediaImage` and `rememberMediaPlayer`.
 */
internal val OrchelG4 = PackGroup.of(
    CatalogGroup.G4,
    implemented = listOf(
        OrchelTabs,
        OrchelAccordion,
        OrchelCarousel,
        OrchelPageIndicator,
        OrchelVideo,
        OrchelAudioPlayer,
        OrchelImageViewer,
        OrchelTable,
        OrchelChart,
        OrchelTopAppBar,
        OrchelToolbar,
        OrchelSearchBar,
        OrchelNavigationBar,
        OrchelNavigationDrawer,
    ),
    drawnParts = mapOf(
        // Unstyled TabGroup: the tab list, its tabs, the selected panel.
        "Tabs" to setOf("tabList", "tabs", "panel"),
        // UnstyledButton headers (heading + button) and their panels.
        "Accordion" to setOf("headers", "panels"),
        // Foundation pager viewport, its slides, and the dots when showIndicator.
        "Carousel" to setOf("viewport", "slides", "indicator"),
        // One adjustable row of dots.
        "PageIndicator" to setOf("dots"),
        // PlayerSurface, the poster before play, and the pack's controls.
        "Video" to setOf("poster", "surface", "controls"),
        // The description as title, and the pack's controls.
        "AudioPlayer" to setOf("controls", "title"),
        // The zoomable image and its icon placeholder.
        "ImageViewer" to setOf("image", "placeholder"),
        // The header row and one row per bound item.
        "Table" to setOf("header", "rows"),
        // The Canvas plot, and axis labels for bar, line and area.
        "Chart" to setOf("plot", "axes"),
        // A foundation bar: container, back, title (heading), subtitle, actions.
        "TopAppBar" to setOf("container", "navigation", "leading", "title", "subtitle", "actions"),
        // A rounded bar and its controls.
        "Toolbar" to setOf("container", "children"),
        // BasicTextField with icon, placeholder and clear button.
        "SearchBar" to setOf("container", "icon", "input", "placeholder", "clear"),
        // A selectable group of tab items.
        "NavigationBar" to setOf("container", "items"),
        // The overlay host's window scrim round a leading-edge panel: header, headings, 48 dp item rows.
        "NavigationDrawer" to setOf("scrim", "container", "header", "headings", "items"),
    ),
)
