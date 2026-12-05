package com.orchel.catalog.media

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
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
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { http.images })) }
        .diskCache(null)
        .build()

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
}

/**
 * [url] as something a loader may open: null when the rule refuses it for [sources], when it is an
 * asset the host has not registered, or when it is absent. Value-free: nothing is reported.
 */
fun resolveMedia(url: String?, assets: OrchelAssets, sources: Set<MediaSource> = MediaSource.FETCHED, policy: MediaPolicy = MediaPolicy.DEFAULT): MediaModel? =
    when (val ref = url?.let { policy.admit(it, sources) }) {
        is MediaRef.Asset -> assets.resolve(ref.name)?.let(MediaModel::Resource)
        is MediaRef.Remote -> MediaModel.Remote(ref.url)
        null -> null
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
    val model = remember(url, sources, assets) { resolveMedia(url, assets, sources) }
    if (model == null) return MediaImage(null, null)
    val data: Any = when (model) {
        is MediaModel.Resource -> model.resId
        is MediaModel.Remote -> model.url
    }
    val painter = rememberAsyncImagePainter(model = data, imageLoader = OrchelMedia.get(context).imageLoader)
    return MediaImage(painter, painter.state.collectAsState())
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

/** The app's store of the photos its device events kept (device-capabilities); the shell provides the host's. None draws no photo. */
val LocalOrchelFiles = staticCompositionLocalOf<DeviceFiles?> { null }

/**
 * The shared player for Video and AudioPlayer: [url] admitted by the media rule and resolved like
 * an image, then a paused Media3 player on the media client, released when it leaves composition
 * or the source changes. Null when the URL is refused or the asset unknown; no request is made then.
 */
@Composable
fun rememberMediaPlayer(url: String?, sources: Set<MediaSource> = MediaSource.FETCHED): Player? {
    val assets = LocalOrchelAssets.current
    val context = LocalContext.current
    val model = remember(url, sources, assets) { resolveMedia(url, assets, sources) } ?: return null
    val player = remember(model) { OrchelMedia.get(context).player(model) }
    DisposableEffect(player) { onDispose { player.release() } }
    return player
}
