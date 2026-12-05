package com.orchel.catalog.g4

import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentReference
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.runtime.A2uiComponentState
import androidx.a2ui.compose.runtime.A2uiProperty
import androidx.a2ui.compose.runtime.observeA2uiComponentState
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.orchel.catalog.g1.LocalNavigationPlacement
import com.orchel.catalog.g1.NavigationPlacement
import com.orchel.catalog.media.MediaImage
import com.orchel.catalog.media.rememberMediaImage
import com.orchel.catalog.media.rememberMediaPlayer
import com.orchel.catalog.numberInput
import com.orchel.catalog.stringInput
import com.orchel.core.media.MediaSource
import com.orchel.catalog.overlay.overlayTrigger
import com.orchel.core.contract.BarNavigation
import com.orchel.core.contract.Raise
import com.orchel.core.contract.TabItemValues
import com.orchel.core.contract.TabsContract
import com.orchel.core.profile.BaseProfile

/*
 * Group G4's behaviour, shared by every pack (catalog-base-components): each component reads its
 * properties, keeps its state and dispatches its actions here, and a pack only draws the model it is
 * handed. So a pack changes how Tabs or a NavigationBar look and never what they write or raise.
 * Nothing here imports Material.
 */

// -- children --------------------------------------------------------------------------------------

/** A child by id, in this component's data context: drawn once ready, nothing while it loads or if it failed. */
@Composable
internal fun A2uiComponentScope.ChildById(id: String, modifier: Modifier = Modifier) = DrawState(observeA2uiComponentState(id), modifier)

/** A child by reference (a child list's item, a template's instance). */
@Composable
internal fun A2uiComponentScope.ChildRef(reference: A2uiComponentReference, modifier: Modifier = Modifier) =
    DrawState(observeA2uiComponentState(reference), modifier)

@Composable
private fun DrawState(state: A2uiComponentState, modifier: Modifier) {
    if (state is A2uiComponentState.Success) A2uiComponent(state.component, modifier)
}

// -- single selection (Tabs, NavigationBar, PageIndicator) --------------------------------------------

/**
 * One selected index of [count]: the bound two-way number when the property binds a path (drawn as
 * the data model holds it, written through the seam's `set`), else the component's own presentation
 * state. Out-of-range values are drawn clamped; nothing is written until the person chooses.
 */
internal class Selection(val index: Int, val count: Int, private val onSelect: (Int) -> Unit) {
    fun select(next: Int) {
        if (count > 0) onSelect(next.coerceIn(0, count - 1))
    }
}

@Composable
internal fun A2uiComponentScope.rememberSelection(properties: A2uiComponentProperties, key: String, count: Int): Selection {
    val input = numberInput(properties, key)
    var local by rememberSaveable { mutableIntStateOf(0) }
    val raw = if (input.writable) input.value?.toInt() ?: 0 else local
    return Selection(raw.coerceIn(0, (count - 1).coerceAtLeast(0)), count) { next ->
        if (input.writable) input.write(next.toDouble()) else local = next
    }
}

// -- Tabs ------------------------------------------------------------------------------------------

/** A tab's title and the id of the panel it shows; catalog-range adds its [icon] and a [badge] dot. */
internal class TabItem(val title: String, val panel: String, val icon: String? = null, val badge: Boolean = false)

/** [size] (core-components): the tabs' visual height and label, `medium` when absent; the target stays the platform's. */
internal class TabsModel(val tabs: List<TabItem>, val selection: Selection, val scrollable: Boolean, val size: com.orchel.catalog.g2.ControlSize = com.orchel.catalog.g2.ControlSize.MEDIUM) {
    /** Tab [index]'s accessible name ([TabsContract]): its title, with "new" when it carries a badge. */
    fun name(index: Int): String =
        TabsContract.semantics(tabs.map { TabItemValues(it.title, it.icon, it.badge) }, index, selection.index).name.orEmpty()
}

/**
 * `Tabs` (role tabList): the catalog's `tabs` of title and child, the two-way `selected` index and
 * `scrollable`. Only the selected tab's panel is composed. A pack draws [TabsModel] with a tab role
 * per tab, "selected, n of m", and 48 dp tabs.
 */
internal abstract class TabsComponent : A2uiComponent {
    final override val name = "Tabs"
    override val description = "A row of tabs, each showing its panel while selected."
    final override val properties: List<A2uiProperty<*>> = G4Schema.tabsAll

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val tabs = properties.get(G4Schema.tabs).orEmpty().mapNotNull { item ->
            val title = item.get(G4Schema.tabTitle) ?: return@mapNotNull null
            val panel = item.get(G4Schema.tabChild) ?: return@mapNotNull null
            TabItem(title, panel, item.get(G4Schema.tabIcon)?.takeIf { it.isNotBlank() }, item.get(G4Schema.tabBadge) ?: false)
        }
        if (tabs.isEmpty()) return
        val selection = rememberSelection(properties, "selected", tabs.size)
        // Bleeds (design-foundations): spans the gutter and re-applies it inside (LocalBled).
        com.orchel.catalog.g1.Bleeding(modifier) { bled -> DrawTabs(TabsModel(tabs, selection, properties.get(G4Schema.tabsScrollable) ?: false, com.orchel.catalog.g2.ControlSize.of(properties.get(G4Schema.tabsSize))?.takeIf { it != com.orchel.catalog.g2.ControlSize.LARGE } ?: com.orchel.catalog.g2.ControlSize.MEDIUM), bled) }
    }

    @Composable
    abstract fun A2uiComponentScope.DrawTabs(model: TabsModel, modifier: Modifier)
}

// -- Accordion -------------------------------------------------------------------------------------

/**
 * The accordion's items and which are expanded: presentation state, never written to the data model
 * (FR-K-07). With `multiple` false, opening one closes the other.
 */
internal class AccordionModel(val items: List<TabItem>, val expanded: Set<Int>, private val onToggle: (Int) -> Unit) {
    fun toggle(index: Int) = onToggle(index)
}

/** `Accordion` (role group): each header a button inside a heading, expanded or collapsed, its panel shown while expanded. */
internal abstract class AccordionComponent : A2uiComponent {
    final override val name = "Accordion"
    override val description = "Headers that expand and collapse their panels."
    final override val properties: List<A2uiProperty<*>> = G4Schema.accordionAll

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val items = properties.get(G4Schema.accordionItems).orEmpty().mapNotNull { item ->
            val title = item.get(G4Schema.itemTitle) ?: return@mapNotNull null
            val panel = item.get(G4Schema.itemChild) ?: return@mapNotNull null
            TabItem(title, panel)
        }
        if (items.isEmpty()) return
        val multiple = properties.get(G4Schema.accordionMultiple) ?: false
        var expanded by rememberSaveable { mutableStateOf(listOf<Int>()) }
        val model = AccordionModel(items, expanded.toSet()) { index ->
            expanded = when {
                index in expanded -> expanded - index
                multiple -> expanded + index
                else -> listOf(index)
            }
        }
        DrawAccordion(model, modifier)
    }

    @Composable
    abstract fun A2uiComponentScope.DrawAccordion(model: AccordionModel, modifier: Modifier)
}

// -- Carousel --------------------------------------------------------------------------------------

internal class CarouselModel(val slides: List<A2uiComponentReference>, val snapPage: Boolean, val showIndicator: Boolean)

/**
 * `Carousel` (role carousel): its children as slides in a horizontal pager, every slide composed
 * (no lazy slide inside the scrolling surface), snapping by item or page; it never advances by
 * itself. Swipe, plus previous and next as buttons and accessibility actions; "slide n of m"
 * announced politely when it changes.
 */
internal abstract class CarouselComponent : A2uiComponent {
    final override val name = "Carousel"
    override val description = "Slides in a row, swiped or stepped one at a time."
    final override val properties: List<A2uiProperty<*>> = G4Schema.carouselAll

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val slides = properties.bindChildReferences(G4Schema.carouselChildren).orEmpty()
        if (slides.isEmpty()) return
        val model = CarouselModel(
            slides = slides,
            snapPage = properties.get(G4Schema.carouselSnap) == "page",
            showIndicator = properties.get(G4Schema.carouselShowIndicator) ?: false,
        )
        // Bleeds (design-foundations): spans the gutter and re-applies it inside (LocalBled).
        com.orchel.catalog.g1.Bleeding(modifier) { bled -> DrawCarousel(model, bled) }
    }

    @Composable
    abstract fun A2uiComponentScope.DrawCarousel(model: CarouselModel, modifier: Modifier)
}

// -- PageIndicator ---------------------------------------------------------------------------------

internal class PageIndicatorModel(val selection: Selection)

/**
 * `PageIndicator` (role group): `count` dots, the two-way `current` one marked. Drawn as one
 * adjustable element at least 48 dp high (tap a dot, adjust, or step with the next and previous
 * page actions), "Page n of m".
 */
internal abstract class PageIndicatorComponent : A2uiComponent {
    final override val name = "PageIndicator"
    override val description = "Dots for a set of pages, the current one marked."
    final override val properties: List<A2uiProperty<*>> = G4Schema.pageIndicatorAll

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val count = (properties.bind(G4Schema.pageCount)?.toInt() ?: return).coerceIn(1, MAX_PAGES)
        DrawPageIndicator(PageIndicatorModel(rememberSelection(properties, "current", count)), modifier)
    }

    @Composable
    abstract fun A2uiComponentScope.DrawPageIndicator(model: PageIndicatorModel, modifier: Modifier)

    companion object {
        const val MAX_PAGES = 20
    }
}

// -- Video, AudioPlayer, ImageViewer -----------------------------------------------------------------

private val SOURCES = setOf(MediaSource.ASSET, MediaSource.ORIGIN)

internal class VideoModel(val playback: Playback, val poster: MediaImage?, val description: String?)

/**
 * `Video` (role media): the surface, a poster before the first play, and visible controls (play and
 * pause, seek, time); paused at start, it never autoplays. Media through `rememberMediaPlayer` and
 * `rememberMediaImage`, so the media rule holds on every request.
 */
internal abstract class VideoComponent : A2uiComponent {
    final override val name = "Video"
    override val description = "A video with its controls; it never plays by itself."
    final override val properties: List<A2uiProperty<*>> = G4Schema.videoAll

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val playback = rememberPlayback(rememberMediaPlayer(properties.get(G4Schema.mediaUrl), SOURCES))
        val posterUrl = properties.get(G4Schema.posterUrl)
        val poster = if (posterUrl != null) rememberMediaImage(posterUrl, SOURCES) else null
        DrawVideo(VideoModel(playback, poster, properties.bind(G4Schema.mediaDescription)?.takeIf { it.isNotBlank() }), modifier)
    }

    @Composable
    abstract fun A2uiComponentScope.DrawVideo(model: VideoModel, modifier: Modifier)
}

internal class AudioModel(val playback: Playback, val description: String?)

/** `AudioPlayer` (role media): its description as the title, and play and pause, seek and time; paused at start. */
internal abstract class AudioPlayerComponent : A2uiComponent {
    final override val name = "AudioPlayer"
    override val description = "A sound clip with its controls; it never plays by itself."
    final override val properties: List<A2uiProperty<*>> = G4Schema.audioAll

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val playback = rememberPlayback(rememberMediaPlayer(properties.get(G4Schema.mediaUrl), SOURCES))
        DrawAudio(AudioModel(playback, properties.bind(G4Schema.mediaDescription)?.takeIf { it.isNotBlank() }), modifier)
    }

    @Composable
    abstract fun A2uiComponentScope.DrawAudio(model: AudioModel, modifier: Modifier)
}

internal class ImageViewerModel(val image: MediaImage, val description: String, val zoom: ZoomState)

/**
 * `ImageViewer` (role image): the image, named by its description, zoomed by pinch or double tap and
 * panned while zoomed, with zoom in and out accessibility actions as the single-pointer alternative.
 */
internal abstract class ImageViewerComponent : A2uiComponent {
    final override val name = "ImageViewer"
    override val description = "An image that zooms by pinch and double tap."
    final override val properties: List<A2uiProperty<*>> = G4Schema.imageViewerAll

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val image = rememberMediaImage(properties.get(G4Schema.mediaUrl), SOURCES)
        val description = properties.bind(G4Schema.requiredDescription).orEmpty()
        DrawImageViewer(ImageViewerModel(image, description, rememberZoomState()), modifier)
    }

    @Composable
    abstract fun A2uiComponentScope.DrawImageViewer(model: ImageViewerModel, modifier: Modifier)
}

// -- Table, Chart ------------------------------------------------------------------------------------

internal class TableColumn(val header: String, val field: String, val numeric: Boolean)

/** The table's columns and its rows' cells as text, row by row ([TableModel.cell]). */
internal class TableModel(val columns: List<TableColumn>, val rows: List<Map<*, *>>) {
    fun cell(row: Int, column: Int): String = displayValue(rows[row][columns[column].field])
}

/**
 * `Table` (role table): column headers, then one row per item of the declared array `rows` binds
 * (read through the component's binding, as a list template reads its items; at most the record
 * budget), numeric columns end-aligned; scrolls sideways when wider than the surface.
 */
internal abstract class TableComponent : A2uiComponent {
    final override val name = "Table"
    override val description = "Rows of a bound list under column headers."
    final override val properties: List<A2uiProperty<*>> = G4Schema.tableAll

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val columns = properties.get(G4Schema.tableColumns).orEmpty().mapNotNull { column ->
            val header = column.get(G4Schema.columnHeader) ?: return@mapNotNull null
            val field = column.get(G4Schema.columnField) ?: return@mapNotNull null
            TableColumn(header, field, column.get(G4Schema.columnNumeric) ?: false)
        }
        if (columns.isEmpty()) return
        // Bleeds (design-foundations): spans the gutter and re-applies it inside (LocalBled).
        com.orchel.catalog.g1.Bleeding(modifier) { bled -> DrawTable(TableModel(columns, records(properties.bind(G4Schema.tableRows))), bled) }
    }

    @Composable
    abstract fun A2uiComponentScope.DrawTable(model: TableModel, modifier: Modifier)
}

internal enum class ChartType { BAR, LINE, AREA, PIE, SPARKLINE }

internal class ChartPoint(val label: String, val value: Double)

internal class ChartModel(val type: ChartType, val points: List<ChartPoint>, val description: String)

/**
 * `Chart` (role image): the marks drawn from the bound `data` by `labelField` and `valueField`, its
 * required `description` as the text alternative, and the values themselves readable as a list of
 * label and value.
 */
internal abstract class ChartComponent : A2uiComponent {
    final override val name = "Chart"
    override val description = "A bar, line, area, pie or sparkline chart of a bound list."
    final override val properties: List<A2uiProperty<*>> = G4Schema.chartAll

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val type = when (properties.get(G4Schema.chartType)) {
            "line" -> ChartType.LINE
            "area" -> ChartType.AREA
            "pie" -> ChartType.PIE
            "sparkline" -> ChartType.SPARKLINE
            else -> ChartType.BAR
        }
        val labelField = properties.get(G4Schema.chartLabelField) ?: return
        val valueField = properties.get(G4Schema.chartValueField) ?: return
        val points = records(properties.bind(G4Schema.chartData)).mapNotNull { record ->
            val value = (record[valueField] as? Number)?.toDouble()?.takeIf { it.isFinite() } ?: return@mapNotNull null
            ChartPoint(displayValue(record[labelField]), value)
        }
        DrawChart(ChartModel(type, points, properties.bind(G4Schema.chartDescription).orEmpty()), modifier)
    }

    @Composable
    abstract fun A2uiComponentScope.DrawChart(model: ChartModel, modifier: Modifier)
}

/** The objects of a bound list as the data model holds them; anything else is no rows. Bounded by the record budget. */
internal fun records(bound: Any?): List<Map<*, *>> = (bound as? List<*>).orEmpty().filterIsInstance<Map<*, *>>().take(MAX_RECORDS)

/** A cell or label value as text: whole numbers without a fraction, nothing for an absent value. */
internal fun displayValue(value: Any?): String = when (value) {
    null -> ""
    is Double -> if (value % 1.0 == 0.0 && kotlin.math.abs(value) < 1e15) value.toLong().toString() else value.toString()
    is Float -> displayValue(value.toDouble())
    else -> value.toString()
}

private const val MAX_RECORDS = 100

// -- TopAppBar, Toolbar ------------------------------------------------------------------------------

internal enum class BarSize { SMALL, MEDIUM, LARGE }

/** `TopAppBar.align` (catalog-range): the title's place on a small bar; null is the platform's own. */
internal enum class BarAlign { START, CENTER }

/**
 * A TopAppBar as a pack draws it. [navigation] is its button: back and close raise `flow.back` (a back or
 * close glyph), menu opens the Scaffold's drawer ([BarNavigation], [LocalScaffoldDrawer]); null draws none,
 * as does a menu with no drawer to open. [align] places a small bar's title.
 */
internal class TopAppBarModel(
    val title: String,
    val subtitle: String?,
    val navigation: BarNavigation?,
    val actions: List<A2uiComponentReference>,
    val size: BarSize,
    val align: BarAlign?,
    /** The drawer the menu button opens, and returns focus to it when it is drawn by the overlay host. */
    val drawer: ScaffoldDrawer?,
    private val onBack: () -> Unit,
) {
    /** Whether a navigation button is drawn. */
    val hasNavigation: Boolean get() = navigation != null

    /** The navigation button's glyph and accessible name. */
    val navigationIcon: String get() = when (navigation) {
        BarNavigation.CLOSE -> "close"
        BarNavigation.MENU -> "menu"
        else -> "arrowBack"
    }
    val navigationName: String get() = when (navigation) {
        BarNavigation.CLOSE -> G4Strings.CLOSE
        BarNavigation.MENU -> G4Strings.MENU
        else -> G4Strings.BACK
    }

    /** Pressing the navigation button: `flow.back` for back and close, exactly as a Button whose action is `flow.back` does; the drawer opened for menu. */
    fun navigate() {
        val nav = navigation ?: return
        if (nav.press().any { it is Raise.Back }) onBack() else drawer?.open()
    }

    /** The menu button's modifier: the overlay trigger focus returns to, when the drawer has one. */
    fun navigationTrigger(): Modifier =
        drawer?.trigger?.takeIf { navigation == BarNavigation.MENU }?.let { Modifier.overlayTrigger(it) } ?: Modifier
}

/** The back action every pack's TopAppBar raises: the catalog's `flow.back`, which the renderer hands to the host. */
internal val BACK_ACTION: Map<String, Any?> = mapOf("event" to mapOf("name" to BaseProfile.BACK_EVENT))

/** `TopAppBar` (role toolbar): its title a heading read first, an optional subtitle, back or close (`flow.back`) or menu (the drawer) and actions, in three sizes; a small bar's title at the start or centred. */
internal abstract class TopAppBarComponent : A2uiComponent {
    final override val name = "TopAppBar"
    override val description = "The bar at the top of a surface: title, back and actions."
    final override val properties: List<A2uiProperty<*>> = G4Schema.topAppBarAll

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val title = properties.bind(G4Schema.barTitle) ?: return
        val scope = this
        val drawer = LocalScaffoldDrawer.current
        val model = TopAppBarModel(
            title = title,
            subtitle = properties.bind(G4Schema.barSubtitle)?.takeIf { it.isNotBlank() },
            navigation = BarNavigation.of(properties.get(G4Schema.barNavigation)).takeIf { it != BarNavigation.MENU || drawer != null },
            actions = if (G4Schema.barActions in properties) properties.bindChildReferences(G4Schema.barActions).orEmpty() else emptyList(),
            size = when (properties.get(G4Schema.barSize)) {
                "medium" -> BarSize.MEDIUM
                "large" -> BarSize.LARGE
                else -> BarSize.SMALL
            },
            align = when (properties.get(G4Schema.barAlign)) {
                "start" -> BarAlign.START
                "center" -> BarAlign.CENTER
                else -> null
            },
            drawer = drawer,
            onBack = { scope.dispatchAction(BACK_ACTION) },
        )
        // Bleeds (design-foundations): spans the gutter and re-applies it inside (LocalBled).
        com.orchel.catalog.g1.Bleeding(modifier) { bled -> DrawTopAppBar(model, bled) }
    }

    @Composable
    abstract fun A2uiComponentScope.DrawTopAppBar(model: TopAppBarModel, modifier: Modifier)
}

/** `Toolbar` (role toolbar): its children, in order, in one bar read as a group. */
internal abstract class ToolbarComponent : A2uiComponent {
    final override val name = "Toolbar"
    override val description = "A bar of controls."
    final override val properties: List<A2uiProperty<*>> = G4Schema.toolbarAll

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        DrawToolbar(properties.bindChildReferences(G4Schema.toolbarChildren).orEmpty(), modifier)
    }

    @Composable
    abstract fun A2uiComponentScope.DrawToolbar(children: List<A2uiComponentReference>, modifier: Modifier)
}

// -- SearchBar ---------------------------------------------------------------------------------------

internal class SearchBarModel(val value: String?, val placeholder: String, private val onChange: (String) -> Unit, private val onSubmit: () -> Unit) {
    /** What the person typed, written as `set` on the bound path. */
    fun change(text: String) = onChange(text)

    /** The IME's search key: the `action`, when there is one. */
    fun submit() = onSubmit()
}

/** `SearchBar` (role searchField): the two-way `value`, named by its placeholder (or Search), its `action` raised on the IME's search key. */
internal abstract class SearchBarComponent : A2uiComponent {
    final override val name = "SearchBar"
    override val description = "A search field."
    final override val properties: List<A2uiProperty<*>> = G4Schema.searchBarAll

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val input = stringInput(properties, "value")
        val action = properties.get(G4Schema.searchAction)
        val scope = this
        val model = SearchBarModel(
            value = input.value,
            placeholder = properties.get(G4Schema.searchPlaceholder)?.takeIf { it.isNotBlank() } ?: G4Strings.SEARCH,
            onChange = { input.write(it) },
            onSubmit = { if (action != null) scope.dispatchAction(action) },
        )
        DrawSearchBar(model, modifier)
    }

    @Composable
    abstract fun A2uiComponentScope.DrawSearchBar(model: SearchBarModel, modifier: Modifier)
}

// -- NavigationBar -----------------------------------------------------------------------------------

/** A destination: its label, icon and action, and [badge], a dot saying something there is new (core-components). */
internal class NavigationItem(val label: String, val icon: String, val action: Map<String, Any?>?, val badge: Boolean = false)

internal class NavigationBarModel(val items: List<NavigationItem>, val selection: Selection, private val onChoose: (Int) -> Unit) {
    /** Selects [index] (the two-way `selected`) and raises its action. */
    fun choose(index: Int) = onChoose(index)
}

/**
 * `NavigationBar` (role tabList): two to five destinations, each icon and label, the selected one
 * marked, each raising its action. The marked one is the destination whose action navigates to the
 * route shown ([com.orchel.catalog.LocalShownRoute]) where there is one, else the two-way `selected`. As a `Scaffold`'s `navigation` at medium or expanded width it draws
 * as a rail ([LocalNavigationPlacement]), with the same `selected` path and actions.
 */
internal abstract class NavigationBarComponent : A2uiComponent {
    final override val name = "NavigationBar"
    override val description = "The destinations bar at the bottom of a surface."
    final override val properties: List<A2uiProperty<*>> = G4Schema.navigationBarAll

    @Composable
    final override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val items = properties.get(G4Schema.navItems).orEmpty().mapNotNull { item ->
            val label = item.get(G4Schema.navLabel) ?: return@mapNotNull null
            NavigationItem(label, item.get(G4Schema.navIcon).orEmpty(), item.get(G4Schema.navAction), item.get(G4Schema.navBadge) ?: false)
        }
        if (items.isEmpty()) return
        val bound = rememberSelection(properties, "selected", items.size)
        // The destination that is the screen shown is the one marked, on every screen carrying the bar:
        // a bar's `selected` lives in one surface's scope, so it cannot follow the person across screens.
        val shown = com.orchel.catalog.LocalShownRoute.current
        val here = shown?.let { route -> items.indexOfFirst { com.orchel.catalog.navigatedRoute(it.action) == route } }?.takeIf { it >= 0 }
        val selection = if (here == null) bound else Selection(here, items.size, bound::select)
        val scope = this
        val model = NavigationBarModel(items, selection) { index ->
            selection.select(index)
            items.getOrNull(index)?.action?.let(scope::dispatchAction)
        }
        // As a Scaffold's navigation at medium width a rail, at expanded the expanded rail (window-size, canonical-layouts); a bar everywhere else.
        when (LocalNavigationPlacement.current) {
            NavigationPlacement.BAR -> DrawNavigationBar(model, modifier)
            NavigationPlacement.RAIL -> DrawNavigationRail(model, modifier)
            NavigationPlacement.WIDE_RAIL -> DrawWideNavigationRail(model, modifier)
        }
    }

    /** The bar, its items above [com.orchel.catalog.g1.LocalNavigationInset], which its own colour runs under. */
    @Composable
    abstract fun A2uiComponentScope.DrawNavigationBar(model: NavigationBarModel, modifier: Modifier)

    /**
     * The same destinations as a navigation rail at the start edge, [modifier] holding its width and
     * height: items stacked from the top, each icon and label, the selected one marked, the same
     * semantics as the bar's (role tab, selected, its position, now in one column).
     */
    @Composable
    abstract fun A2uiComponentScope.DrawNavigationRail(model: NavigationBarModel, modifier: Modifier)

    /**
     * The same destinations as the expanded navigation rail (canonical-layouts), [modifier] holding
     * its width and height: items stacked from the top, each icon with its label beside it, the
     * selected one marked, the same semantics as the rail's.
     */
    @Composable
    abstract fun A2uiComponentScope.DrawWideNavigationRail(model: NavigationBarModel, modifier: Modifier)
}
