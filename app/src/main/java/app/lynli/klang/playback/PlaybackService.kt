@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package app.lynli.klang.playback

import android.content.Context
import android.media.AudioManager
import android.media.AudioRouting
import android.media.MediaRouter2
import android.media.MediaRoute2Info
import android.media.RouteDiscoveryPreference
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.audio.AudioOffloadSupport
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import androidx.media3.exoplayer.audio.ForwardingAudioOutput
import androidx.media3.exoplayer.audio.ForwardingAudioOutputProvider
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackSelectionParameters
import app.lynli.klang.equalizer.EqAudioProcessor
import app.lynli.klang.equalizer.EqStore
import app.lynli.klang.equalizer.EqRuntime
import android.app.PendingIntent
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import app.lynli.klang.MainActivity
import app.lynli.klang.data.Track
import app.lynli.klang.plugins.SourceResolveTimeout
import app.lynli.klang.plugins.SourceServiceException
import app.lynli.klang.plugins.SourceStreams
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.*

class PlaybackService : MediaSessionService() {
    private val playbackDiagnostics by lazy { PlaybackDiagnostics.get(this) }
    private var diagnosticTrack: String? = null
    private lateinit var eq: EqStore
    private lateinit var router: MediaRouter2
    private lateinit var audioManager: AudioManager
    private var audioTrack: android.media.AudioTrack? = null
    private var destroyed = false
    private val lifecycleScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var queueRevision = 0L
    private var savedQueueRevision = -1L
    private var restoringQueue = false
    private val recovery = SourcePlaybackRecovery()
    private var recoveryTask: Runnable? = null
    private var sleepFadeJob: Job? = null
    private var stableSince = 0L
    private var bufferingSince = 0L
    private val routeCallback = object : MediaRouter2.ControllerCallback() {
        override fun onControllerUpdated(controller: MediaRouter2.RoutingController) { updateEqRoute() }
    }
    private val discoveryCallback = object : MediaRouter2.RouteCallback() {
        override fun onRoutesUpdated(routes: List<MediaRoute2Info>) { updateEqRoute() }
    }
    private lateinit var extensions: app.lynli.klang.plugins.ExtensionRuntime
    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private val handler = Handler(Looper.getMainLooper())
    private val save = object : Runnable {
        override fun run() { saveQueue(); prepareUpcoming(); checkSourcePlayback(); handler.postDelayed(this, 5_000) }
    }
    private val sleepTicker = object : Runnable {
        override fun run() {
            if (destroyed) return
            if (SleepTimerController.tick()) {
                fadeOutAndPauseForSleepTimer()
            } else if (SleepTimerController.state.value.mode == SleepTimerMode.DURATION) {
                handler.postDelayed(this, 500)
            }
        }
    }
    private fun fadeOutAndPauseForSleepTimer() {
        sleepFadeJob?.cancel()
        sleepFadeJob = lifecycleScope.launch {
            val startVolume = player.volume.coerceIn(0f, 1f)
            try {
                if (player.isPlaying && startVolume > 0f) {
                    val steps = 20
                    for (step in 1..steps) {
                        player.volume = startVolume * (1f - step.toFloat() / steps)
                        delay(150)
                    }
                }
                player.pause()
                SleepTimerController.notifyFinished("Sleep timer finished")
            } finally {
                player.volume = if (startVolume > 0f) startVolume else 1f
            }
        }
    }
    override fun onCreate() {
        super.onCreate()
        eq = EqStore.get(this)
        router = MediaRouter2.getInstance(this)
        audioManager = getSystemService(AudioManager::class.java)
        val processor = EqAudioProcessor(eq)
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean,
                enableAudioOutputPlaybackParameters: Boolean): AudioSink {
                val provider = AudioTrackAudioOutputProvider.Builder(context).build()
                val outputProvider = object : ForwardingAudioOutputProvider(provider) {
                    override fun getAudioOutput(config: AudioOutputProvider.OutputConfig): AudioOutput {
                        val output = provider.getAudioOutput(config)
                        val track = output.audioTrack
                        fun updateRouting() {
                            if (destroyed || audioTrack !== track) return
                            val devices = track.routedDevices.map { it.outputDevice() }
                            PlaybackOutput.update(devices)
                            updateEqRoute()
                        }
                        val routingListener = AudioRouting.OnRoutingChangedListener { updateRouting() }
                        track.addOnRoutingChangedListener(routingListener, handler)
                        handler.post { if (!destroyed) { audioTrack = track; updateRouting() } }
                        return object : ForwardingAudioOutput(output) {
                            override fun play() { super.play(); handler.post { updateRouting() } }
                            override fun pause() { super.pause(); handler.post { updateRouting() } }
                            override fun stop() { super.stop(); handler.post { updateRouting() } }
                            override fun release() {
                                track.removeOnRoutingChangedListener(routingListener)
                                handler.post {
                                    if (!destroyed && audioTrack === track) {
                                        audioTrack = null
                                        PlaybackOutput.update(emptyList())
                                        updateEqRoute()
                                    }
                                }
                                super.release()
                            }
                        }
                    }
                }
                val sink = DefaultAudioSink.Builder(context).setAudioOutputProvider(outputProvider).setAudioProcessors(arrayOf(processor))
                    .setEnableFloatOutput(false).build()
                return object : ForwardingAudioSink(sink) {
                    // Decode compressed audio even on HDMI/USB devices supporting passthrough.
                    override fun supportsFormat(format: Format) = getFormatSupport(format) != AudioSink.SINK_FORMAT_UNSUPPORTED
                    override fun getFormatSupport(format: Format): Int = if (format.sampleMimeType == MimeTypes.AUDIO_RAW)
                        super.getFormatSupport(format) else AudioSink.SINK_FORMAT_UNSUPPORTED
                    override fun getFormatOffloadSupport(format: Format) = AudioOffloadSupport.DEFAULT_UNSUPPORTED
                }
            }
        }
        player = ExoPlayer.Builder(this, renderers).setSeekBackIncrementMs(15_000).setSeekForwardIncrementMs(30_000).setLoadControl(androidx.media3.exoplayer.DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 50_000, 300, 1_500).build()).setMediaSourceFactory(
            PodcastMediaSourceFactory(this,
                androidx.media3.exoplayer.source.DefaultMediaSourceFactory(musicSourceDataSource(this))
                    .setLoadErrorHandlingPolicy(object : androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy(3) {
                        override fun getRetryDelayMsFor(info: androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo): Long {
                            if (info.exception is SourceServiceException || info.exception is SourceResolveTimeout ||
                                info.exception is SourceEncodingChanged ||
                                info.exception is SourceRangeInterrupted || info.errorCount > 3) return C.TIME_UNSET
                            return super.getRetryDelayMsFor(info)
                        }
                    }))).build().apply {
            // Offload/passthrough would bypass PCM effects; keep all music in the processing chain.
            trackSelectionParameters = trackSelectionParameters.buildUpon().setAudioOffloadPreferences(
                TrackSelectionParameters.AudioOffloadPreferences.Builder().setAudioOffloadMode(
                    TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED).build()).build()
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            setHandleAudioBecomingNoisy(true)
            setWakeMode(C.WAKE_MODE_LOCAL)
        }
        val intent = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        extensions = app.lynli.klang.plugins.ExtensionRuntime(this, player)
        session = MediaSession.Builder(this, app.lynli.klang.plugins.ExtensionPlayer(player, extensions)).setSessionActivity(intent).build()
        restoreQueue()
        player.addAnalyticsListener(object : androidx.media3.exoplayer.analytics.AnalyticsListener {
            override fun onAudioDecoderInitialized(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
                decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                if (eventTime.windowIndex !in 0 until eventTime.timeline.windowCount) return
                val id = eventTime.timeline.getWindow(eventTime.windowIndex, androidx.media3.common.Timeline.Window()).mediaItem.mediaId
                val trace = playbackDiagnostics.active(id) ?: return
                val step = trace.step("Initialize audio decoder", initializedTimestampMs - initializationDurationMs)
                trace.complete(step, decoderName.takeIf { it.matches(Regex("[A-Za-z0-9._-]{1,80}")) },
                    initializationDurationMs.coerceAtLeast(0))
            }
        })
        player.addListener(object : Player.Listener {
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                val item = oldPosition.mediaItem ?: return
                if (item.mediaMetadata.extras?.getBoolean("podcast") == true) {
                    val duration = item.mediaMetadata.extras?.getLong("durationMs") ?: 0
                    app.lynli.klang.data.PodcastProgressStore.get(this@PlaybackService)
                        .save(item.mediaId, oldPosition.positionMs, duration)
                }
            }
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                val podcast = mediaItem?.mediaMetadata?.extras?.getBoolean("podcast") == true
                player.setPlaybackSpeed(if (podcast) getSharedPreferences("klang", MODE_PRIVATE).getFloat("podcastSpeed", 1f) else 1f)
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && SleepTimerController.consumeEndOfTrack()) {
                    player.pause()
                    SleepTimerController.notifyFinished("Sleep timer finished")
                }
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED && SleepTimerController.consumeEndOfTrack()) {
                    player.pause()
                    SleepTimerController.notifyFinished("Sleep timer finished")
                }
            }
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.contains(Player.EVENT_TIMELINE_CHANGED)) queueRevision++
                saveQueue(); updateEqRoute()
                if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                    recovery.song(player.currentMediaItem?.mediaId)
                    stableSince = 0; bufferingSince = 0
                    recoveryTask?.let(handler::removeCallbacks); recoveryTask = null
                }
                val id = player.currentMediaItem?.mediaId
                if (id != diagnosticTrack) {
                    playbackDiagnostics.active(diagnosticTrack)?.finish("Switched songs")
                    diagnosticTrack = id
                    if (player.playWhenReady && playbackDiagnostics.active(id) == null)
                        playbackDiagnostics.begin(id, "Queue selected song")
                }
                if (events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED) && player.playWhenReady)
                    recovery.stable()
                val trace = if (id?.startsWith("klang-source:") == true &&
                    player.playWhenReady && player.playbackState == Player.STATE_BUFFERING) {
                    playbackDiagnostics.interruption(id)
                } else playbackDiagnostics.active(id)
                if (trace != null) {
                    if (player.playbackState == Player.STATE_BUFFERING) trace.markOnce("Player buffering")
                    if (player.playbackState == Player.STATE_READY) trace.markOnce("Player ready")
                    if (player.isPlaying) {
                        val audio = player.currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
                        if (audio != null) {
                            val selected = (0 until audio.length).firstOrNull(audio::isTrackSelected)
                            selected?.let { audio.getTrackFormat(it).sampleMimeType }
                                ?.takeIf { it.matches(Regex("audio/[a-zA-Z0-9.+_-]{1,40}")) }
                                ?.let { trace.mark("Audio decoder format", it) }
                        }
                        trace.finish("Playback started")
                    } else if (events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED) && !player.playWhenReady) {
                        trace.finish("Playback paused")
                    }
                }
                prepareUpcoming(); checkSourcePlayback()
            }
            override fun onPlayerError(error: PlaybackException) {
                val id = player.currentMediaItem?.mediaId
                if (id?.startsWith("klang-source:") != true) return
                val trace = playbackDiagnostics.interruption(id)
                trace?.mark("Player error", playbackIoDetail(error) ?: error.errorCodeName)
                val detail = app.lynli.klang.plugins.SourceStreams.get(this@PlaybackService).failureFor(id)
                if (error.needsSourceAction()) {
                    stopSourcePlayback(id, detail ?: "The music source needs your attention. Tap Play to retry.")
                    return
                }
                if (recovery.discardBadCache(id, player.playWhenReady, error.errorCode)) {
                    lifecycleScope.launch {
                        val removed = withContext(Dispatchers.IO) {
                            val key = app.lynli.klang.plugins.SourceMediaStore.get(this@PlaybackService).playbackCacheKey(id)
                            val cache = SourceAudioCache.get(this@PlaybackService)
                            if (key == null || !cache.hasBytes(key)) false else {
                                cache.discard(key)
                                true
                            }
                        }
                        if (player.currentMediaItem?.mediaId == id && player.playWhenReady) {
                            if (removed) {
                                trace?.mark("Discard malformed cached audio")
                                scheduleRecovery(id, 0)
                            } else stopSourcePlayback(id, "Klang couldn’t read this audio stream. Tap Play to retry.")
                        }
                    }
                    return
                }
                val retry = recovery.retry(id, player.playWhenReady, error.errorCode)
                if (retry != null) scheduleRecovery(id, retry)
                else if (player.playWhenReady) stopSourcePlayback(id, detail ?: "Playback couldn’t resume. Tap Play to retry.")
                else trace?.finish("Playback stopped")
            }
        })
        router.registerControllerCallback(mainExecutor, routeCallback)
        // Passive discovery registers for route changes without continuous Bluetooth scanning.
        router.registerRouteCallback(mainExecutor, discoveryCallback,
            RouteDiscoveryPreference.Builder(listOf(MediaRoute2Info.FEATURE_LIVE_AUDIO), false).build())
        updateEqRoute()
        handler.postDelayed(save, 5000)
        lifecycleScope.launch {
            SleepTimerController.state.collect { timer ->
                handler.removeCallbacks(sleepTicker)
                if (timer.mode == SleepTimerMode.DURATION) {
                    handler.post(sleepTicker)
                } else if (timer.mode == SleepTimerMode.OFF && sleepFadeJob?.isActive == true) {
                    sleepFadeJob?.cancel()
                    player.volume = 1f
                }
            }
        }
    }
    private fun prepareUpcoming() {
        val streams = app.lynli.klang.plugins.SourceStreams.get(this)
        val current = player.currentMediaItem?.mediaId
        val buffering = player.playbackState == Player.STATE_BUFFERING && player.playWhenReady
        if (buffering) streams.buffering(true, current)
        val timeline = player.currentTimeline
        // Media3 ignores repeat-one for manual skips. Still prepare the next two in shuffle order.
        val repeat = if (player.repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF else player.repeatMode
        val ids = queuePreparation(player.currentMediaItemIndex, player.mediaItemCount,
            { timeline.getNextWindowIndex(it, repeat, player.shuffleModeEnabled) },
            previous = { -1 }, upcoming = 2, history = 0).map { player.getMediaItemAt(it).mediaId }
        streams.prepare(app.lynli.klang.plugins.PreparationTarget.QUEUE, ids)
        if (!buffering) streams.buffering(false)
        val cache = SourceAudioCache.get(this)
        if (player.playWhenReady && player.playbackState == Player.STATE_READY) cache.prepare(ids)
        else cache.cancelPreparation()
    }
    private fun checkSourcePlayback() {
        val now = SystemClock.elapsedRealtime()
        if (player.isPlaying) {
            playbackDiagnostics.active(player.currentMediaItem?.mediaId)?.finish("Playback resumed")
            bufferingSince = 0
            if (stableSince == 0L) stableSince = now
            if (now - stableSince >= 30_000) recovery.stable()
        } else {
            stableSince = 0
            val id = player.currentMediaItem?.mediaId
            if (player.playWhenReady && player.playbackState == Player.STATE_BUFFERING && id?.startsWith("klang-source:") == true) {
                if (bufferingSince == 0L) bufferingSince = now
                if (SourceStreams.get(this).isResolving(id)) bufferingSince = now
                if (now - bufferingSince >= 60_000 && recoveryTask == null) {
                    playbackDiagnostics.interruption(id)?.mark("Buffering timed out")
                    val retry = recovery.retry(id, true, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)
                    if (retry == null) stopSourcePlayback(id, "Playback stalled. Tap Play to retry.")
                    else scheduleRecovery(id, retry)
                    bufferingSince = now
                }
            } else bufferingSince = 0
        }
        if (!player.playWhenReady) { recoveryTask?.let(handler::removeCallbacks); recoveryTask = null }
    }
    private fun stopSourcePlayback(id: String, message: String) {
        if (player.currentMediaItem?.mediaId != id) return
        recoveryTask?.let(handler::removeCallbacks)
        recoveryTask = null
        playbackDiagnostics.active(id)?.finish("Playback stopped")
        player.pause()
        player.stop()
        SourcePlaybackNotices.emit(id, message)
    }

    private fun scheduleRecovery(id: String, delayMs: Long) {
        if (recoveryTask != null) return
        playbackDiagnostics.active(id)?.mark("Retry playback", "${delayMs} ms delay")
        app.lynli.klang.plugins.SourceStreams.get(this).reject(id)
        recoveryTask = Runnable {
            recoveryTask = null
            if (!destroyed && player.currentMediaItem?.mediaId == id && player.playWhenReady) {
                val position = player.currentPosition.coerceAtLeast(0)
                val index = player.currentMediaItemIndex
                bufferingSince = 0
                player.stop()
                player.seekTo(index, position)
                player.prepare()
                player.play()
            }
        }.also { handler.postDelayed(it, delayMs) }
    }
    private fun updateEqRoute() {
        val controller = router.systemController
        val routes = (controller.selectedRoutes + controller.transferableRoutes + router.routes).distinctBy { it.id }
        val devices = currentAudioOutputs(audioManager, PlaybackOutput.devices.value)
        val selection = outputSelection(routes.map { it.outputRoute() }, controller.selectedRoutes.map { it.id }.toSet(), devices)
        val route = routes.firstOrNull { it.id in selection.routeIds }
        val device = devices.firstOrNull()
        val bluetooth = device?.let { isBluetoothOutput(it.type) } ?: (route?.type in setOf(MediaRoute2Info.TYPE_BLUETOOTH_A2DP,
            MediaRoute2Info.TYPE_BLE_HEADSET, MediaRoute2Info.TYPE_HEARING_AID))
        eq.runtime(EqRuntime(player.currentMediaItem?.mediaId,
            if (bluetooth) route?.id ?: device?.let { "audio:${it.type}:${it.address.ifBlank { it.name }}" } else null,
            route?.name?.toString() ?: device?.name ?: "This phone"))
    }
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session
    private fun saveQueue() {
        if (restoringQueue && player.mediaItemCount == 0) return
        if (::extensions.isInitialized && extensions.ownsPlayback) return
        if (player.currentMediaItem?.localConfiguration?.uri?.scheme == "file" &&
            player.currentMediaItem?.localConfiguration?.uri?.path?.startsWith(java.io.File(cacheDir, "extensions").path) == true) return
        val current = player.currentMediaItem
        if (current?.mediaMetadata?.extras?.getBoolean("podcast") == true) {
            app.lynli.klang.data.PodcastProgressStore.get(this).save(current.mediaId, player.currentPosition.coerceAtLeast(0),
                player.duration.takeIf { it > 0 } ?: current.mediaMetadata.extras?.getLong("durationMs") ?: 0)
        }
        val edit = getSharedPreferences("playback", MODE_PRIVATE).edit()
        if (savedQueueRevision != queueRevision) {
            savedQueueRevision = queueRevision
            val items = JSONArray()
            for (i in 0 until player.mediaItemCount) {
                val item = player.getMediaItemAt(i)
                items.put(JSONObject().put("uri", item.mediaId).put("title", item.mediaMetadata.title)
                    .put("artist", item.mediaMetadata.artist).put("album", item.mediaMetadata.albumTitle)
                    .put("podcast", item.mediaMetadata.extras?.getBoolean("podcast") == true)
                    .put("video", item.mediaMetadata.extras?.getBoolean("video") == true)
                    .put("duration", item.mediaMetadata.extras?.getLong("durationMs") ?: 0))
            }
            edit.putString("queue", items.toString())
        }
        edit
            .putInt("index", player.currentMediaItemIndex.coerceAtLeast(0)).putLong("position", player.currentPosition)
            .putString("source", player.playbackSourceOrNull())
            .putInt("repeat", player.repeatMode).putBoolean("shuffle", player.shuffleModeEnabled).apply()
    }
    private fun restoreQueue() {
        restoringQueue = true
        val prefs = getSharedPreferences("playback", MODE_PRIVATE)
        val serialized = prefs.getString("queue", "[]")
        val source = prefs.getString("source", null)
        val index = prefs.getInt("index", 0)
        val position = prefs.getLong("position", 0)
        val repeat = prefs.getInt("repeat", Player.REPEAT_MODE_OFF)
        val shuffle = prefs.getBoolean("shuffle", false)
        val captured = queueRevision
        lifecycleScope.launch {
            val items = withContext(Dispatchers.IO) { runCatching {
                val array = JSONArray(serialized)
                (0 until array.length()).map { i -> array.getJSONObject(i).let {
                    (app.lynli.klang.plugins.SourceMediaStore.get(this@PlaybackService).lookup(it.getString("uri")) ?:
                        Track(Uri.parse(it.getString("uri")), it.optString("title"), it.optString("artist"),
                            it.optString("album"), it.optLong("duration"),
                            kind = if (it.optBoolean("podcast")) app.lynli.klang.data.MediaKind.PODCAST else null,
                            video = it.optBoolean("video"))).mediaItem().withPlaybackSource(source)
                }}
            }.getOrDefault(emptyList()) }
            restoringQueue = false
            if (!destroyed && captured == queueRevision && player.mediaItemCount == 0 && items.isNotEmpty()) {
                player.setPlaylistMetadata(MediaMetadata.Builder().setExtras(Bundle().apply {
                    source?.let { putString(PLAYBACK_SOURCE_KEY, it) }
                }).build())
                player.setMediaItems(items, index.coerceIn(items.indices), position)
                player.repeatMode = repeat
                player.shuffleModeEnabled = shuffle
                player.prepare()
            }
        }
    }
    override fun onDestroy() {
        destroyed = true
        playbackDiagnostics.active(diagnosticTrack)?.finish("Player closed")
        lifecycleScope.cancel()
        sleepFadeJob?.cancel()
        handler.removeCallbacks(save)
        handler.removeCallbacks(sleepTicker)
        recoveryTask?.let(handler::removeCallbacks)
        SourceAudioCache.get(this).cancelPreparation()
        app.lynli.klang.plugins.SourceStreams.get(this).apply {
            prepare(app.lynli.klang.plugins.PreparationTarget.QUEUE, emptyList())
            buffering(false)
        }
        router.unregisterControllerCallback(routeCallback)
        router.unregisterRouteCallback(discoveryCallback)
        extensions.close()
        saveQueue(); session?.release(); player.release()
        audioTrack = null
        PlaybackOutput.update(emptyList())
        super.onDestroy()
    }
}

private fun Throwable.needsSourceAction(): Boolean = generateSequence(this) { it.cause }
    .any { it is SourceResolveTimeout || it is SourceServiceException && !it.retryable }
