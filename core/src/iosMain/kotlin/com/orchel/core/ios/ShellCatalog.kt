package com.orchel.core.ios

import com.orchel.core.profile.BaseProfile
import com.orchel.core.profile.CatalogRulesJson

/**
 * The app's own catalog on iOS: the counterpart of `OrchelCatalog.install(AppCatalog)` on Android. The
 * app hands over its rules as JSON ([CatalogRulesJson.FORMAT], from its own binary) once, when it starts,
 * before the first admit, the first bundle or the first [ShellBridge]; from then on its own components
 * pass the gate and anything it did not declare is refused. Without an install the catalog is the base's.
 * With the rules go each own component's contract digest (native-components, D5), generated into the
 * app's catalog package (`OrchelAppCatalog.components`), which the build advertises beside the base's.
 */
object ShellCatalog {
    private var installedText: String? = null

    /**
     * Installs [json]'s rules with [componentDigests], each own component's contract digest. Null when
     * installed (or the same document was installed already); otherwise why not: the document refused,
     * digests that are not exactly its components', a second catalog, a name of the base's, or the
     * catalog already read.
     */
    fun install(json: String, componentDigests: Map<String, String>): String? {
        if (json == installedText) return null
        val parsed = CatalogRulesJson.parse(json)
        val rules = parsed.rules ?: return parsed.detail
        return try {
            BaseProfile.install(rules, componentDigests)
            installedText = json
            null
        } catch (e: IllegalStateException) {
            e.message ?: "the catalog can't be installed"
        } catch (e: IllegalArgumentException) {
            e.message ?: "the catalog can't be installed"
        }
    }

    /** The catalog this binary advertises and validates: the installed one's id, or the base's. */
    val catalogId: String get() = BaseProfile.catalogId

    /** Every component this binary holds, base and own, to its contract digest: what it advertises as `components`. */
    val components: Map<String, String> get() = BaseProfile.componentDigests

    /** Tests only. */
    internal fun forgetForTests() {
        installedText = null
        BaseProfile.forgetForTests()
    }
}
