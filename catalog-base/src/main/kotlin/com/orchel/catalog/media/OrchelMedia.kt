package com.orchel.catalog.media

import android.content.Context
import com.orchel.catalog.OrchelPreviewOnly
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.RawResourceDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import coil3.ImageLoader
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.serviceLoaderEnabled
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import okio.Buffer
import okio.Path.Companion.toOkioPath
import okio.source
import com.orchel.core.files.StoredFiles
import com.orchel.core.media.MediaPolicy
import com.orchel.core.plugin.DeviceFiles
import java.io.File
import androidx.compose.runtime.staticCompositionLocalOf
import com.orchel.core.media.MediaRef
import com.orchel.core.media.MediaSource

/**
 * The media loaders of one app process (catalog-base-components, section Media): Coil's image
 * loader and Media3's data sources, both on [OrchelMediaHttp] so the media rule is enforced on every
 * request, and both resolving `orchel-asset://` names through the host's [OrchelAssets] with no
 * request at all. Coil keeps a memory cache only: no disk cache records what the person looked at.
 * Coil's service-loaded fetchers are off, so its only network fetcher is this one.
 */
class OrchelMedia private constructor(context: Context, val http: OrchelMediaHttp) {
    private val app = context.applicationContext

    val imageLoader: ImageLoader = ImageLoader.Builder(app)
        .serviceLoaderEnabled(false)
        .components {
            add(OkHttpNetworkFetcherFactory(callFactory = { http.images }))
            add(SampleFetcher.Factory(), MediaModel.Sample::class)
            add(PictureFetcher.Factory(), MediaModel.Picture::class)
            add(PictureKeyer(), MediaModel.Picture::class)
            add(StoredFetcher.Factory(), StoredPicture::class)
            add(StoredKeyer(), StoredPicture::class)
        }
        .diskCache(null)
        .build()

    /** Every record's picture held in memory goes: whoever they were loaded for is not here any more. */
    fun forgetStored() {
        val memory = imageLoader.memoryCache ?: return
        memory.keys.filter { it.key.startsWith(StoredKeyer.PREFIX) }.forEach(memory::remove)
    }

    @OptIn(UnstableApi::class)
    private val mediaSources = DefaultMediaSourceFactory(DefaultDataSource.Factory(app, OkHttpDataSource.Factory(http.streams)))

    /**
     * A player for [source], paused: nothing plays until the person starts it, so video and audio
     * never autoplay, with or without sound. It takes audio focus when it plays. The caller releases it.
     */
    @OptIn(UnstableApi::class)
    fun player(source: MediaModel): ExoPlayer = ExoPlayer.Builder(app)
        .setMediaSourceFactory(mediaSources)
        .build()
        .apply {
            setAudioAttributes(AudioAttributes.DEFAULT, true)
            playWhenReady = false
            setMediaItem(MediaItem.fromUri(source.uri))
            prepare()
        }

    companion object {
        @Volatile private var instance: OrchelMedia? = null

        /** The process's loaders, created on first use with [policy] (the profile's by default). */
        fun get(context: Context, policy: MediaPolicy = MediaPolicy.DEFAULT): OrchelMedia =
            instance ?: synchronized(this) { instance ?: OrchelMedia(context, OrchelMediaHttp(policy)).also { instance = it } }
    }
}

/**
 * A preview's sample picture ([MediaModel.Sample]), read from its file into memory and decoded from
 * there, so it decodes the same way everywhere a preview draws (on the JVM's native graphics, which has
 * no `ImageDecoder`, as on a device). A sample is a design-time picture of a few hundred kilobytes.
 */
private class SampleFetcher(private val sample: MediaModel.Sample, private val options: Options) : Fetcher {
    override suspend fun fetch(): FetchResult = SourceFetchResult(
        source = ImageSource(Buffer().apply { sample.file.source().use { writeAll(it) } }, options.fileSystem),
        mimeType = null,
        dataSource = DataSource.DISK,
    )

    class Factory : Fetcher.Factory<MediaModel.Sample> {
        override fun create(data: MediaModel.Sample, options: Options, imageLoader: ImageLoader): Fetcher = SampleFetcher(data, options)
    }
}

/**
 * A release's picture ([MediaModel.Picture]; release-pictures): its bytes read from the release on
 * Coil's own thread, checked by the core (hash, chunks joined, type), and decoded by Coil downsampled to
 * the size it is drawn at. Its original size in pixels is kept on the model, read from the picture's
 * header, so the drawing takes its intrinsic size in dp from the release's scale. A picture that is no
 * longer held, or fails its check, is an error and the component draws its placeholder.
 */
private class PictureFetcher(private val picture: MediaModel.Picture, private val options: Options) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val bytes = picture.asset.read() ?: throw java.io.IOException("picture not held")
        if (picture.pixels == null) {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth > 0 && bounds.outHeight > 0) picture.pixels = androidx.compose.ui.unit.IntSize(bounds.outWidth, bounds.outHeight).also { PictureSizes.put(picture.asset.sha256, it) }
        }
        return SourceFetchResult(
            source = ImageSource(Buffer().write(bytes), options.fileSystem),
            mimeType = picture.asset.type,
            dataSource = DataSource.DISK,
        )
    }

    class Factory : Fetcher.Factory<MediaModel.Picture> {
        override fun create(data: MediaModel.Picture, options: Options, imageLoader: ImageLoader): Fetcher = PictureFetcher(data, options)
    }
}

/**
 * The original size in pixels of each release picture read, by its whole hash (the memory cache's key):
 * a picture drawn from the cache takes its intrinsic size from it, whatever model read it. Bounded.
 */
private object PictureSizes {
    private const val MAX = 512
    private val sizes = object : LinkedHashMap<String, androidx.compose.ui.unit.IntSize>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, androidx.compose.ui.unit.IntSize>?): Boolean = size > MAX
    }

    @Synchronized fun get(sha256: String): androidx.compose.ui.unit.IntSize? = sizes[sha256]

    @Synchronized fun put(sha256: String, pixels: androidx.compose.ui.unit.IntSize) {
        sizes[sha256] = pixels
    }
}

/** A release picture's memory-cache key: its whole hash, never its name. */
private class PictureKeyer : coil3.key.Keyer<MediaModel.Picture> {
    override fun key(data: MediaModel.Picture, options: Options): String = "orchel-picture:${data.asset.sha256}"
}

/** The pictures a record holds (app-files), given by the shell: the local file a stored file's [open] value names, or null when it cannot be had. */
fun interface StoredPictures {
    suspend fun open(value: String): File?
}

/**
 * A record's picture: the stored file [id], read at the address [value] that one load gave it. Coil keeps
 * it in memory by its id, so the same file at a later load's address is the picture already drawn.
 */
private class StoredPicture(val id: String, val value: String, val pictures: StoredPictures) {
    override fun equals(other: Any?): Boolean = other is StoredPicture && other.id == id && other.value == value && other.pictures === pictures
    override fun hashCode(): Int = id.hashCode()
    override fun toString(): String = "StoredPicture"
}

private class StoredFetcher(private val picture: StoredPicture, private val options: Options) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val file = picture.pictures.open(picture.value) ?: throw java.io.IOException("stored file not held")
        return SourceFetchResult(source = ImageSource(file.toOkioPath(), options.fileSystem), mimeType = null, dataSource = DataSource.DISK)
    }

    class Factory : Fetcher.Factory<StoredPicture> {
        override fun create(data: StoredPicture, options: Options, imageLoader: ImageLoader): Fetcher = StoredFetcher(data, options)
    }
}

private class StoredKeyer : coil3.key.Keyer<StoredPicture> {
    override fun key(data: StoredPicture, options: Options): String = PREFIX + data.id

    companion object {
        const val PREFIX = "orchel-stored:"
    }
}

/**
 * What a media URL loads once the rule and the host's assets have admitted it: an asset's
 * resource, or an allowlisted https URL. Built only by [resolveMedia]; never from a raw string.
 */
sealed interface MediaModel {
    val uri: Uri

    /** An app resource: a drawable for an image, a raw resource for video and audio. */
    data class Resource(val resId: Int) : MediaModel {
        @get:OptIn(UnstableApi::class)
        override val uri: Uri get() = RawResourceDataSource.buildRawResourceUri(resId)
    }

    data class Remote(val url: String) : MediaModel {
        override val uri: Uri get() = Uri.parse(url)
    }

    /**
     * A picture the active release carries (release-pictures); [pixels] is its original size once read,
     * by this model's fetch or by any fetch of the same bytes ([PictureSizes]): a memory-cache hit, keyed
     * by the hash alone, runs no fetch.
     */
    class Picture(val asset: ReleaseAsset) : MediaModel {
        @Volatile var pixels: androidx.compose.ui.unit.IntSize? = null
            get() = field ?: PictureSizes.get(asset.sha256)
        override val uri: Uri get() = Uri.parse("orchel-asset://${asset.name}")
        override fun equals(other: Any?): Boolean = other is Picture && other.asset == asset
        override fun hashCode(): Int = asset.hashCode()
    }

    /** A design-time sample picture a preview registered ([OrchelAssets.withSamples]): a local file, no request. */
    data class Sample(val file: File) : MediaModel {
        override val uri: Uri get() = Uri.fromFile(file)
    }
}

/**
 * [url] as something a loader may open: null when the rule refuses it for [sources], when it is an
 * asset the host has not registered, or when it is absent. Value-free: nothing is reported.
 */
fun resolveMedia(url: String?, assets: OrchelAssets, sources: Set<MediaSource> = MediaSource.FETCHED, policy: MediaPolicy = MediaPolicy.DEFAULT): MediaModel? =
    when (val ref = url?.let { policy.admit(it, sources) }) {
        is MediaRef.Asset -> assets.resolve(ref.name)?.let(MediaModel::Resource)
            ?: assets.picture(ref.name)?.let(MediaModel::Picture)
            ?: assets.sample(ref.name)?.let(MediaModel::Sample)
        is MediaRef.Remote -> MediaModel.Remote(ref.url)
        null -> null
    }

/** True in a preview drawn at rest ([MediaAtRest]); false on a device. */
private val LocalMediaAtRest = staticCompositionLocalOf { false }

/**
 * [content]'s video and audio drawn at rest (native preview): paused at the start, position 0, no
 * duration, the controls as before the first play, and no player created, so nothing is read from the
 * network or a file. A source the media rule refuses is still drawn as refused. For the render worker,
 * whose picture must not depend on a stream; a device plays as it always does.
 */
@OrchelPreviewOnly
@Composable
fun MediaAtRest(content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalMediaAtRest provides true, content = content)
}

/**
 * Whether [url] is drawn at rest ([MediaAtRest]): the media rule admits it, so a device would make a
 * player for it. An asset counts whether or not the preview holds it: a preview has sample pictures,
 * never the app's compiled video and audio. False outside a preview at rest.
 */
@Composable
internal fun playsAtRest(url: String?, sources: Set<MediaSource>): Boolean {
    if (!LocalMediaAtRest.current) return false
    return remember(url, sources) { url != null && MediaPolicy.DEFAULT.admit(url, sources) != null }
}

/** An image as a component draws it: the [painter] (null when refused) and where loading stands. */
class MediaImage(val painter: Painter?, private val state: State<AsyncImagePainter.State>?) {
    enum class Status { LOADING, LOADED, FAILED, REFUSED }

    val status: Status
        get() = when (state?.value) {
            null -> Status.REFUSED
            is AsyncImagePainter.State.Success -> Status.LOADED
            is AsyncImagePainter.State.Error -> Status.FAILED
            else -> Status.LOADING
        }
}

/**
 * The shared image loader for every image part (Image, Avatar, ImageViewer, a Video's poster,
 * a Carousel's slides): [url] admitted by the media rule for [sources] and resolved against the
 * host's [LocalOrchelAssets], then loaded by Coil on the media client. A refused URL or an unknown
 * asset makes no request and gives [MediaImage.Status.REFUSED]; the component draws its placeholder.
 */
@Composable
fun rememberMediaImage(url: String?, sources: Set<MediaSource> = MediaSource.FETCHED): MediaImage {
    val assets = LocalOrchelAssets.current
    val context = LocalContext.current
    // device-capabilities: a photo handle is drawn from the app's own file store, and only from there.
    DeviceFiles.idOf(url)?.let { id -> return rememberDeviceFile(id) }
    // app-files: a record's file is read by the shell, for the person it is open for.
    StoredFiles.idOf(url)?.let { id -> return rememberStoredFile(id, checkNotNull(url)) }
    val model = remember(url, sources, assets) { resolveMedia(url, assets, sources) }
    if (model == null) return MediaImage(null, null)
    val data: Any = when (model) {
        is MediaModel.Resource -> model.resId
        is MediaModel.Remote -> model.url
        is MediaModel.Sample -> model
        is MediaModel.Picture -> model
    }
    val painter = rememberAsyncImagePainter(model = data, imageLoader = OrchelMedia.get(context).imageLoader)
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val drawn = if (model is MediaModel.Picture) remember(painter, model, density) { ScaledPicture(painter, model, density) } else painter
    return MediaImage(drawn, painter.state.collectAsState())
}

/**
 * The photo a `device.photo` kept, by its [id] in the host's [LocalOrchelFiles]: a local file read by
 * Coil with no request. A store without it, or no store, draws nothing ([MediaImage.Status.REFUSED]).
 */
@Composable
private fun rememberDeviceFile(id: String): MediaImage {
    val files = LocalOrchelFiles.current
    val context = LocalContext.current
    val path = remember(id, files) { files?.pathOf(id) } ?: return MediaImage(null, null)
    val painter = rememberAsyncImagePainter(model = File(path), imageLoader = OrchelMedia.get(context).imageLoader)
    return MediaImage(painter, painter.state.collectAsState())
}

/**
 * The picture of a record, by its file's [id] in [LocalStoredPictures]. A new load gives the same file
 * another address, [url]: what is drawn stays, and only a picture that failed is asked for again by it.
 */
@Composable
private fun rememberStoredFile(id: String, url: String): MediaImage {
    val pictures = LocalStoredPictures.current ?: return MediaImage(null, null)
    val context = LocalContext.current
    var address by remember(id, pictures) { mutableStateOf(url) }
    val picture = StoredPicture(id, address, pictures)
    // A painter of its own for each: given another model, Coil's painter starts loading inside this
    // composition, and an answer from the phone's own disk may come before the composition is applied.
    val painter = key(picture) { rememberAsyncImagePainter(model = picture, imageLoader = OrchelMedia.get(context).imageLoader) }
    val state = painter.state.collectAsState()
    val failed = state.value is AsyncImagePainter.State.Error
    LaunchedEffect(url, failed) { if (failed) address = url }
    return MediaImage(painter, state)
}

/** Where a record's pictures are read from; the shell provides its own. None draws none. */
val LocalStoredPictures = staticCompositionLocalOf<StoredPictures?> { null }

/** The app's store of the photos its device events kept (device-capabilities); the shell provides the host's. None draws no photo. */
val LocalOrchelFiles = staticCompositionLocalOf<DeviceFiles?> { null }

/**
 * The shared player for Video and AudioPlayer: [url] admitted by the media rule and resolved like
 * an image, then a paused Media3 player on the media client, released when it leaves composition
 * or the source changes. Null when the URL is refused or the asset unknown; no request is made then.
 */
@Composable
fun rememberMediaPlayer(url: String?, sources: Set<MediaSource> = MediaSource.FETCHED): Player? {
    if (LocalMediaAtRest.current) return null
    val assets = LocalOrchelAssets.current
    val context = LocalContext.current
    val model = remember(url, sources, assets) { resolveMedia(url, assets, sources) }?.takeIf { it !is MediaModel.Picture } ?: return null
    val player = remember(model) { OrchelMedia.get(context).player(model) }
    DisposableEffect(player) { onDispose { player.release() } }
    return player
}

/**
 * A release picture's painter with its intrinsic size in dp (release-pictures): its original pixels
 * over its scale, whatever size Coil decoded it at; until those are known, the loading painter's own.
 */
private class ScaledPicture(private val painter: Painter, private val picture: MediaModel.Picture, private val density: Float) : Painter() {
    private var alpha = 1f
    private var colorFilter: androidx.compose.ui.graphics.ColorFilter? = null

    override val intrinsicSize: androidx.compose.ui.geometry.Size
        get() {
            val inner = painter.intrinsicSize
            val pixels = picture.pixels ?: return inner
            if (inner == androidx.compose.ui.geometry.Size.Unspecified) return inner
            val scale = picture.asset.scale.toFloat()
            return androidx.compose.ui.geometry.Size(pixels.width / scale * density, pixels.height / scale * density)
        }

    override fun applyAlpha(alpha: Float): Boolean {
        this.alpha = alpha
        return true
    }

    override fun applyColorFilter(colorFilter: androidx.compose.ui.graphics.ColorFilter?): Boolean {
        this.colorFilter = colorFilter
        return true
    }

    override fun androidx.compose.ui.graphics.drawscope.DrawScope.onDraw() {
        with(painter) { draw(size, alpha, colorFilter) }
    }
}
