package com.orchel.catalog.media

import androidx.annotation.AnyRes
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * The assets compiled into the host app that `orchel-asset://<name>` names (catalog-base-components,
 * section Media): name to an Android resource, a drawable for images or a raw resource for video
 * and audio. Resolving one makes no request. A name the host did not register resolves to nothing,
 * and the component shows its placeholder. The host provides its registry through
 * [LocalOrchelAssets]; the sample app registers the galleries' samples.
 */
class OrchelAssets(entries: Map<String, Int>) {
    private val entries: Map<String, Int> = entries.also { all ->
        require(all.keys.all(NAME::matches)) { "asset names are lower-case letters, digits, '-' and '_'" }
    }

    /** The resource registered for [name], or null. */
    @AnyRes
    fun resolve(name: String): Int? = entries[name]

    val names: Set<String> get() = entries.keys

    companion object {
        private val NAME = Regex("[a-z0-9][a-z0-9_-]{0,63}")

        val NONE = OrchelAssets(emptyMap())
    }
}

/** The host's asset registry for the surfaces below; none by default. */
val LocalOrchelAssets = staticCompositionLocalOf { OrchelAssets.NONE }
