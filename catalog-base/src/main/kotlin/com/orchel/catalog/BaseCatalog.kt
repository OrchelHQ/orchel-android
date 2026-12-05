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
import com.orchel.core.profile.BaseProfile

/**
 * `com.orchel/base@4`, or the app's own identity when it installed an extension ([OrchelCatalog]): the
 * components of the host's chosen [pack], the app's own and the catalog's functions, never the
 * upstream basic catalog. The pack decides how each component looks; what it does, and the catalog's
 * identity, do not change. Every component takes `visible` here ([Conditional]), so a pack needs no
 * code of its own for it.
 */
fun baseCatalog(pack: CatalogPack = Material3Pack): A2uiCatalog = A2uiCatalog(
    catalogId = BaseProfile.catalogId,
    components = (pack.components + OrchelCatalog.components).map(::Conditional),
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
    components = Material3Pack.components.map { Conditional(ActivePackComponent(it)) } + OrchelCatalog.components.map(::Conditional),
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

/**
 * A pack's [component] under the catalog's `visible` (conditional-display). Absent means shown;
 * otherwise only `true` shows: anything else reports ready and draws nothing, so the component and
 * everything under it are out of the composition, with no layout slot, semantics, focus, media
 * request or action, and whatever it remembered is gone when it returns. Values in scopes stay.
 * `name` and the component's own properties carry through, so a parent still reads a child's
 * `weight` or a filling Spacer; on a hidden child they weigh nothing, since nothing is laid out.
 * A shown component an overlay names as its `trigger` and that is also placed here opens that
 * overlay ([PlacedTriggers]).
 */
internal class Conditional(private val component: A2uiComponent) : A2uiComponent {
    override val name: String get() = component.name
    override val description: String get() = component.description
    override val properties: List<A2uiProperty<*>> = component.properties.filterNot { it.key == BaseProfile.VISIBLE } + VisibleProperty

    @Composable
    override fun A2uiComponentScope.isReady(properties: A2uiComponentProperties): Boolean =
        hidden(properties) || with(component) { isReady(properties) }

    @Composable
    override fun A2uiComponentScope.Content(properties: A2uiComponentProperties, modifier: Modifier) {
        if (hidden(properties)) return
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
    private fun A2uiComponentScope.hidden(properties: A2uiComponentProperties): Boolean =
        properties.contains(VisibleProperty) && properties.bind(VisibleProperty) != true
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
