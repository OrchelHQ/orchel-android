package com.orchel.catalog.extension

import androidx.a2ui.compose.ui.A2uiComponent
import com.orchel.core.profile.BaseProfile
import com.orchel.core.profile.CatalogRules

/** What a host adds to the catalog: its own components and their rules (catalog-editor). Generated as `AppCatalog`. */
interface CatalogExtension {
    val rules: CatalogRules
    val components: List<A2uiComponent>
}

/** The catalog this binary was built with: base, plus the one extension its host installed. */
object OrchelCatalog {
    @Volatile
    private var installed: CatalogExtension? = null

    internal val components: List<A2uiComponent> get() = installed?.components.orEmpty()

    /**
     * Once, when the app starts, before the first `FlowShell` or `SurfaceRenderer`. The same extension
     * again does nothing, so an activity may call it; a different one, or an install after the catalog
     * was read, throws.
     */
    fun install(extension: CatalogExtension) = synchronized(this) {
        if (installed === extension) return@synchronized
        val names = extension.components.map { it.name }.toSet()
        require(names == extension.rules.components.keys) { "the components $names don't match their rules ${extension.rules.components.keys}" }
        BaseProfile.install(extension.rules)
        installed = extension
    }
}
