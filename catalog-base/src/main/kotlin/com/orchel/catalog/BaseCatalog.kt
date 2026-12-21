package com.orchel.catalog

import androidx.a2ui.compose.runtime.A2uiComponentProperties
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.a2ui.compose.runtime.A2uiProperty
import androidx.a2ui.compose.ui.A2uiCatalog
import androidx.a2ui.compose.ui.A2uiComponent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import com.orchel.catalog.extension.OrchelCatalog
import com.orchel.catalog.g3.DrawTrigger
import com.orchel.catalog.g3.LocalInlineTrigger
import com.orchel.catalog.g3.PlacedTriggers
import com.orchel.catalog.overlay.LocalOverlayHost
import com.orchel.catalog.style.LocalReadingHidden
import com.orchel.catalog.style.Reading
import com.orchel.catalog.style.StyleProperties
import com.orchel.catalog.style.reading
import com.orchel.catalog.style.lookOpacity
import com.orchel.catalog.style.styleObject
import com.orchel.catalog.style.lookObject
import com.orchel.core.profile.BaseProfile
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics

/**
 * `com.orchel/base@4`, or the app's own identity when it installed an extension ([OrchelCatalog]): the
 * components of the host's chosen [pack], the app's own and the catalog's functions, never the
 * upstream basic catalog. The pack decides how each component looks; what it does, and the catalog's
 * identity, do not change. Every component takes `visible` here ([Conditional]), so a pack needs no
 * code of its own for it.
 */
fun baseCatalog(pack: CatalogPack = Material3Pack): A2uiCatalog = A2uiCatalog(
    catalogId = BaseProfile.catalogId,
    components = (pack.components + OrchelCatalog.components.map(pack::ownComponent)).map(::Conditional),
    functions = BaseFunctions.all,
    themeSchema = null,
)

/**
 * The same catalog, drawn by whichever pack is in effect where each component is composed
 * ([LocalCatalogPack], set by [CatalogPack.Theme]) (style-packs): what lets a hot bundle change the
 * drawer set on a renderer that is already running. Every drawer set declares the same properties
 * (the group parity tests), so which one parsed them does not matter. An app's own component has one
 * drawer, which reads the active pack through its recipes.
 */
fun activeCatalog(): A2uiCatalog = A2uiCatalog(
    catalogId = BaseProfile.catalogId,
    components = Material3Pack.components.map { Conditional(ActivePackComponent(it)) } + OrchelCatalog.components.map { Conditional(ActiveOwnComponent(it)) },
    functions = BaseFunctions.all,
    themeSchema = null,
)

private class ActivePackComponent(private val shared: A2uiComponent) : A2uiComponent {
    override val name: String get() = shared.name
    override val description: String get() = shared.description
    override val properties: List<A2uiProperty<*>> get() = shared.properties

    @Composable
    override fun A2uiComponentScope.isReady(properties: A2uiComponentProperties): Boolean {
        val scope = this
        return with(LocalCatalogPack.current.component(name)) { scope.isReady(properties) }
    }

    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val scope = this
        with(LocalCatalogPack.current.component(name)) { scope.Content(properties, modifier) }
    }
}

/** An app's own [component], framed by whichever pack is in effect where it is composed ([CatalogPack.own]). */
private class ActiveOwnComponent(private val component: A2uiComponent) : A2uiComponent {
    override val name: String get() = component.name
    override val description: String get() = component.description
    override val properties: List<A2uiProperty<*>> get() = component.properties

    @Composable
    override fun A2uiComponentScope.isReady(properties: A2uiComponentProperties): Boolean {
        val scope = this
        return with(LocalCatalogPack.current.ownComponent(component)) { scope.isReady(properties) }
    }

    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        val scope = this
        with(LocalCatalogPack.current.ownComponent(component)) { scope.Content(properties, modifier) }
    }
}

/**
 * A pack's [component] under the catalog's `visible` (conditional-display). Absent means shown;
 * otherwise only `true` shows: anything else reports ready and draws nothing, so the component and
 * everything under it are out of the composition, with no layout slot, semantics, focus, media
 * request or action, and whatever it remembered is gone when it returns. Values in scopes stay.
 * `name` and the component's own properties carry through, so a parent still reads a child's
 * `weight` or a filling Spacer; on a hidden child they weigh nothing, since nothing is laid out.
 * A shown component an overlay names as its `trigger` and that is also placed here opens that
 * overlay ([PlacedTriggers]). A `Button`, `SplitButton` or `Chip` whose action navigates to a hidden
 * route ([LocalHiddenRoutes], screen-availability) is left out the same way.
 *
 * sdk-style (base@14): every component also takes here the `style`, `look` and `reading` the catalog
 * gives it ([StyleProperties]), so no drawer declares them, and its `reading` is applied here for
 * every drawer set ([readingOf]).
 */
internal class Conditional(private val component: A2uiComponent) : A2uiComponent {
    override val name: String get() = component.name
    override val description: String get() = component.description
    override val properties: List<A2uiProperty<*>> = component.properties.filterNot { it.key == BaseProfile.VISIBLE }.let { own ->
        own + VisibleProperty + StyleProperties.of(component.name, own.map { it.key }.toSet())
    }

    @Composable
    override fun A2uiComponentScope.isReady(properties: A2uiComponentProperties): Boolean =
        hidden(properties) || with(component) { isReady(properties) }

    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        if (hidden(properties)) return
        val read = readingOf(properties, layerOpacity(properties, modifier))
        if (read !== modifier) {
            val reading = properties.reading()
            val hides = LocalReadingHidden.current || reading == Reading.HIDDEN
            CompositionLocalProvider(LocalReadingHidden provides hides) { Placed(properties, read) }
            return
        }
        Placed(properties, modifier)
    }

    @Composable
    private fun A2uiComponentScope.Placed(properties: A2uiComponentProperties, modifier: Modifier) {
        // An overlay's trigger also placed here (catalog-range): this copy opens the overlay ([PlacedTriggers]).
        val host = LocalOverlayHost.current
        val opener = if (host == null || LocalInlineTrigger.current) null else host.triggers.claimOf(properties)
        if (host == null || opener == null) {
            with(component) { Content(properties, modifier) }
            return
        }
        DisposableEffect(host, properties) {
            host.triggers.place(properties)
            onDispose { host.triggers.unplace(properties) }
        }
        // Observed again under the overlay's interceptor, so its action also opens the overlay.
        DrawTrigger(opener, modifier)
    }

    @Composable
    private fun A2uiComponentScope.hidden(properties: A2uiComponentProperties): Boolean {
        // A control that only leads to a hidden route is left out as an invisible one is (screen-availability).
        if (name in LEADING_CONTROLS && leadsToHidden(properties, LocalHiddenRoutes.current)) return true
        return properties.contains(VisibleProperty) && properties.bind(VisibleProperty) != true
    }

    /**
     * sdk-style `reading`, on the node the drawer draws its root on: `heading` marks a heading;
     * `hidden`, and any part under a hidden one ([LocalReadingHidden]), is hidden from accessibility
     * (one element merging its subtree, so a `group` around it, which merges what is under it, leaves
     * its text out of the group's label, while every part under it keeps its own node for the render map)
     * while still drawn and still named in the render map; `group` merges the part and everything
     * under it into one stop. [modifier] itself when there is nothing to add.
     */
    @Composable
    private fun readingOf(properties: A2uiComponentProperties, modifier: Modifier): Modifier {
        val reading = properties.reading()
        return when {
            LocalReadingHidden.current -> modifier.semantics { hideFromAccessibility() }
            // One hidden element over its whole subtree: merging, so a group around it never takes its text into its own label,
            // and never clearing, so the render map still names every part under it.
            reading == Reading.HIDDEN -> modifier.semantics(mergeDescendants = true) { hideFromAccessibility() }
            reading == Reading.HEADING -> modifier.semantics { heading() }
            reading == Reading.GROUP -> modifier.semantics(mergeDescendants = true) {}
            else -> modifier
        }
    }

    /**
     * census-batch-8: a style's `opacity` (container, row, column, text, icon, image, list, meter), and a
     * Card's, RichText's or Avatar's look's, over
     * the whole part and everything under it, as one group ([lookOpacity]: never clipping its shadow).
     * A Shape's style draws its own; a look's states keep theirs.
     */
    private fun layerOpacity(properties: A2uiComponentProperties, modifier: Modifier): Modifier {
        if (name == "Shape") return modifier
        val raw = properties.styleObject() ?: if (name in FADED_LOOKS) properties.lookObject() else null
        val opacity = (raw?.get("opacity") as? Number)?.toFloat() ?: return modifier
        return modifier.lookOpacity(opacity)
    }

    private companion object {
        /** The components that are a way to their action's route and nothing else: not drawn when it is hidden. */
        val LEADING_CONTROLS = setOf("Button", "SplitButton", "Chip")

        /** census-batch-8: the looks whose own `opacity` fades the whole part (a Card's, a RichText's, an Avatar's). */
        val FADED_LOOKS = setOf("Card", "RichText", "Avatar")
    }
}

/**
 * `visible`, bound with AndroidX's dynamic-boolean schema but not its `dynamicBoolean` conversion,
 * which takes the string `"true"` and any non-zero number as true (`TypeConversion.toBoolean`, A2UI
 * 1.0.0-alpha02, read from the bytecode, 4 November 2026). A wrong type hides.
 */
internal val VisibleProperty = A2uiProperty.dynamicCustom(
    BaseProfile.VISIBLE,
    A2uiProperty.dynamicBoolean(BaseProfile.VISIBLE, false, "Whether this component and everything under it are drawn.").schema,
    { it == true },
    false,
)
