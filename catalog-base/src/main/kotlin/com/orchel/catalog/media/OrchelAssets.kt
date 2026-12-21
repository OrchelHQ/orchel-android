package com.orchel.catalog.media

import androidx.annotation.AnyRes
import androidx.compose.runtime.staticCompositionLocalOf
import com.orchel.catalog.OrchelPreviewOnly
import com.orchel.core.bundle.BundleManager
import java.io.File

/**
 * What `orchel-asset://<name>` names (catalog-base-components, section Media): a picture the active
 * release carries (release-pictures; the shell's [fromRelease]), or, in a test or preview, an Android
 * resource registered by name or a design-time sample picture. Resolving one makes no request. A name
 * none of these holds resolves to nothing, and the component shows its placeholder. The shell provides
 * the release's through [LocalOrchelAssets]; the sample app and the tests register the galleries' samples.
 */
class OrchelAssets private constructor(
    entries: Map<String, Int>,
    files: Map<String, File>,
    private val release: ((String) -> ReleaseAsset?)? = null,
) {
    constructor(entries: Map<String, Int>) : this(entries, emptyMap())

    private val entries: Map<String, Int> = entries.also { all ->
        require(all.keys.all(NAME::matches)) { "asset names are lower-case letters, digits, '-' and '_'" }
    }

    private val files: Map<String, File> = files.also { all ->
        require(all.keys.all(NAME::matches)) { "asset names are lower-case letters, digits, '-' and '_'" }
    }

    /** The resource registered for [name], or null. */
    @AnyRes
    fun resolve(name: String): Int? = entries[name]

    /** The picture [name] the active release carries ([fromRelease]), or null. */
    fun picture(name: String): ReleaseAsset? = release?.invoke(name)

    /** The sample picture a preview registered for [name] ([withSamples]), or null; never set in an app. */
    fun sample(name: String): File? = files[name]

    val names: Set<String> get() = entries.keys + files.keys

    companion object {
        private val NAME = Regex("[a-z0-9][a-z0-9_-]{0,63}")

        val NONE = OrchelAssets(emptyMap())

        /**
         * The pictures of the release the app runs (release-pictures): [lookup] answers a name from the
         * active release's index alone, with no file read, so it may run on the main thread; the bytes are
         * read by [ReleaseAsset.read] when Coil loads the picture.
         */
        fun fromRelease(lookup: (String) -> ReleaseAsset?): OrchelAssets = OrchelAssets(emptyMap(), emptyMap(), lookup)

        /**
         * The pictures of the release [bundles] has active, as the shell provides them: a name answered
         * from the active release's index, its bytes read from the store or the baseline when Coil loads
         * it ([BundleManager.pictureBytes]). A name the active release lacks draws the placeholder.
         */
        fun fromRelease(bundles: BundleManager): OrchelAssets = fromRelease { name ->
            bundles.activePicture(name)?.let { picture ->
                ReleaseAsset(picture.name, picture.sha256, picture.type, picture.scale) { bundles.pictureBytes(picture.name, picture.sha256) }
            }
        }

        /**
         * [resources] and, for the names they lack, the design-time sample pictures in [samples] (native
         * preview: the render worker's `samples/<name>.png`), read from local files with no request.
         * Sample pictures never ship: an app's assets are compiled resources only.
         */
        @OrchelPreviewOnly
        fun withSamples(resources: Map<String, Int>, samples: Map<String, File>): OrchelAssets = withSamples(resources, samples, emptyMap())

        /**
         * As [withSamples], every picture of [samples] drawn as a release draws its picture
         * (release-pictures; the render job's `samples/scales.json`): its intrinsic size at the pixels per
         * dp [scales] gives its name, or 1 for a name it does not list (a design-time sample).
         */
        @OrchelPreviewOnly
        fun withSamples(resources: Map<String, Int>, samples: Map<String, File>, scales: Map<String, Int>): OrchelAssets {
            val own = (samples - resources.keys).mapValues { (name, file) ->
                val bytes = file.readBytes()
                val type = when (file.extension.lowercase()) {
                    "png" -> "image/png"
                    "webp" -> "image/webp"
                    else -> "image/jpeg"
                }
                ReleaseAsset(name, com.orchel.core.bundle.BundleParts.hash(bytes), type, scales[name] ?: 1) { bytes }
            }
            return OrchelAssets(resources, samples - resources.keys - own.keys, own.takeIf { it.isNotEmpty() }?.let { pictures -> { name: String -> pictures[name] } })
        }
    }
}

/**
 * A picture a release carries (release-pictures): its [name], the whole picture's [sha256] (what Coil's
 * memory cache keys it by, so another release's picture of the same name is never shown in its place),
 * its [type], and its [scale] in pixels per dp, which gives it its intrinsic size; [read] gives its
 * bytes, checked, or null (off the main thread).
 */
class ReleaseAsset(val name: String, val sha256: String, val type: String, val scale: Int, val read: () -> ByteArray?) {
    override fun equals(other: Any?): Boolean = other is ReleaseAsset && other.sha256 == sha256 && other.name == name
    override fun hashCode(): Int = sha256.hashCode()
    override fun toString(): String = "ReleaseAsset($name, $sha256)"
}

/** The host's asset registry for the surfaces below; none by default. */
val LocalOrchelAssets = staticCompositionLocalOf { OrchelAssets.NONE }
