package com.orchel.catalog.extension

import androidx.a2ui.compose.ui.A2uiComponent
import com.orchel.core.profile.BaseProfile
import com.orchel.core.profile.CatalogRules

/**
 * What a host adds to the catalog: its own components, device actions and functions, their rules and
 * their contract digests (catalog-editor; native-components; native-reach). Generated as `AppCatalog` by the platform's catalog compiler.
 */
interface CatalogExtension {
    val rules: CatalogRules
    val components: List<A2uiComponent>

    /** The app's own device actions (native-reach), one for each of [CatalogRules.actions]. */
    val actions: List<OwnAction<*, *>> get() = emptyList()

    /** The app's own functions (native-reach), one for each of [CatalogRules.functions]. */
    val functions: List<OwnFunction> get() = emptyList()

    /** The drawer API ([DrawerApi.VERSION]) this was generated for, `major.minor`. */
    val drawerApi: String

    /**
     * Each own component, action (`app.<name>`) and function to its contract digest (`sha256:` and 32 hex characters, generated from its
     * contract's cold fields): what the build advertises beside [com.orchel.core.profile.BaseComponentDigests],
     * and what a release's screens are matched against (native-components, D5).
     */
    val componentDigests: Map<String, String>
}

/**
 * The drawer API an app's own drawers are written against (native-components, D3), versioned on its
 * own as `major.minor`. Generated code names [Major1]: an SDK of another major has no such symbol, so
 * the app's build fails at that line, by name. 1.1 added own actions and functions (native-reach).
 * Within a major, [OrchelCatalog.install] refuses a
 * catalog generated for a newer minor than this SDK's, naming both.
 */
object DrawerApi {
    const val MAJOR: Int = 1
    const val MINOR: Int = 1
    const val VERSION: String = "$MAJOR.$MINOR"

    /** The symbol generated catalogs name for major 1 (`val drawerApiMajor: DrawerApi.Major1 = DrawerApi.Major1`). */
    object Major1

    /** Why a catalog generated for [generated] cannot run on this SDK, or null when it can. */
    fun refusal(generated: String): String? {
        val parts = generated.split('.')
        val major = parts.getOrNull(0)?.toIntOrNull()
        val minor = parts.getOrNull(1)?.toIntOrNull()
        return when {
            parts.size != 2 || major == null || minor == null -> "the catalog names drawer API \"$generated\", not major.minor; this SDK's is $VERSION"
            major != MAJOR -> "the catalog was generated for drawer API $generated and this SDK's is $VERSION: regenerate it for this SDK, or use an SDK of major $major"
            minor > MINOR -> "the catalog was generated for drawer API $generated, newer than this SDK's $VERSION: update the Orchel SDK"
            else -> null
        }
    }
}

/** The catalog this binary was built with: base, plus the one extension its host installed. */
object OrchelCatalog {
    @Volatile
    private var installed: CatalogExtension? = null

    internal val components: List<A2uiComponent> get() = installed?.components.orEmpty()

    internal val actions: List<OwnAction<*, *>> get() = installed?.actions.orEmpty()

    /**
     * Once, when the app starts, before the first `FlowShell` or `SurfaceRenderer`. The same extension
     * again does nothing, so an activity may call it; a different one, or an install after the catalog
     * was read, throws. A catalog generated for another drawer API major, or a newer minor, is refused
     * naming both versions; so are digests that are not exactly those of its
     * own components, actions and functions, and a name of the base's.
     */
    fun install(extension: CatalogExtension) = synchronized(this) {
        if (installed === extension) return@synchronized
        DrawerApi.refusal(extension.drawerApi)?.let { throw IllegalArgumentException(it) }
        val names = extension.components.map { it.name }.toSet()
        require(names == extension.rules.components.keys) { "the components $names don't match their rules ${extension.rules.components.keys}" }
        val events = extension.actions.map { it.event }
        require(events.toSet() == extension.rules.actions.keys && events.size == extension.rules.actions.size) { "the actions $events don't match their rules ${extension.rules.actions.keys}" }
        BaseProfile.install(extension.rules, extension.componentDigests, extension.functions.associate { it.name to it.handler() })
        installed = extension
    }
}
