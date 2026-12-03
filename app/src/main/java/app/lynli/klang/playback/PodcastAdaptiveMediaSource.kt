@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package app.lynli.klang.playback

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Timeline
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.CompositeMediaSource
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.upstream.Allocator
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import app.lynli.klang.plugins.MusicSourceProtocol
import app.lynli.klang.plugins.SourceMediaStore
import app.lynli.klang.plugins.SourceStreams
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Wraps the default MediaSource.Factory so podcast episodes that resolve to separate adaptive
 * audio + video streams (e.g. 720p/1080p MP4 from YouTube) seamlessly use MergingMediaSource,
 * while progressive MP4, audio-only, offline files and all music use the standard single source.
 */
internal class PodcastMediaSourceFactory(
    private val context: Context,
    private val delegate: MediaSource.Factory,
) : MediaSource.Factory {
    override fun setDrmSessionManagerProvider(drmSessionManagerProvider: DrmSessionManagerProvider): MediaSource.Factory {
        delegate.setDrmSessionManagerProvider(drmSessionManagerProvider)
        return this
    }

    override fun setLoadErrorHandlingPolicy(loadErrorHandlingPolicy: LoadErrorHandlingPolicy): MediaSource.Factory {
        delegate.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
        return this
    }

    override fun getSupportedTypes(): IntArray = delegate.supportedTypes

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val uri = mediaItem.localConfiguration?.uri
        val isPodcastSource = uri?.scheme == "klang-source" &&
            (mediaItem.mediaMetadata.extras?.getBoolean("podcast") == true ||
                mediaItem.mediaMetadata.mediaType == MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
        return if (isPodcastSource) PodcastAdaptiveMediaSource(context, mediaItem, delegate)
        else delegate.createMediaSource(mediaItem)
    }
}

private class PodcastAdaptiveMediaSource(
    private val context: Context,
    private val item: MediaItem,
    private val delegate: MediaSource.Factory,
) : CompositeMediaSource<Int>() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var resolveJob: Job? = null
    private var child: MediaSource? = null
    private var resolveError: IOException? = null
    private var playbackHandler: Handler? = null

    override fun getMediaItem(): MediaItem = item

    override fun prepareSourceInternal(mediaTransferListener: TransferListener?) {
        super.prepareSourceInternal(mediaTransferListener)
        resolveError = null
        child = null
        val handler = Handler(Looper.myLooper() ?: Looper.getMainLooper())
        playbackHandler = handler
        val identity = item.localConfiguration?.uri?.toString().orEmpty()
        resolveJob?.cancel()
        resolveJob = scope.launch {
            try {
                val store = SourceMediaStore.get(context)
                store.ensureDeviceLibrary()
                val offline = store.offlineUri(identity)
                val hasSeparateVideo = if (offline != null) {
                    false
                } else {
                    val result = SourceStreams.get(context).resolve(identity, playback = true)
                    MusicSourceProtocol.optionalVideoStream(result) != null
                }
                handler.post {
                    if (resolveJob?.isCancelled == true) return@post
                    val audioSource = delegate.createMediaSource(item)
                    val built = if (hasSeparateVideo) {
                        val videoUri = Uri.parse(identity.replaceFirst("klang-source://", "klang-source-video://"))
                        val videoItem = item.buildUpon().setUri(videoUri).build()
                        MergingMediaSource(audioSource, delegate.createMediaSource(videoItem))
                    } else {
                        audioSource
                    }
                    child = built
                    prepareChildSource(0, built)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: IOException) {
                handler.post { resolveError = error }
            } catch (error: Exception) {
                handler.post { resolveError = IOException(error.message ?: "Couldn't open this episode", error) }
            }
        }
    }

    override fun maybeThrowSourceInfoRefreshError() {
        resolveError?.let { throw it }
        super.maybeThrowSourceInfoRefreshError()
    }

    override fun onChildSourceInfoRefreshed(childSourceId: Int, mediaSource: MediaSource, newTimeline: Timeline) {
        refreshSourceInfo(newTimeline)
    }

    override fun createPeriod(id: MediaSource.MediaPeriodId, allocator: Allocator, startPositionUs: Long): MediaPeriod =
        requireNotNull(child).createPeriod(id, allocator, startPositionUs)

    override fun releasePeriod(mediaPeriod: MediaPeriod) {
        child?.releasePeriod(mediaPeriod)
    }

    override fun releaseSourceInternal() {
        resolveJob?.cancel()
        resolveJob = null
        child = null
        resolveError = null
        playbackHandler = null
        super.releaseSourceInternal()
    }
}
