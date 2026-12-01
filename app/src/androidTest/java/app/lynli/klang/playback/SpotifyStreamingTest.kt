@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package app.lynli.klang.playback

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lynli.klang.plugins.*
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Opt-in live check with the real source APK, Binder, Media3 loader and Android audio decoder. */
@RunWith(AndroidJUnit4::class)
class SpotifyStreamingTest {
    @Test fun streamSeekAndReplayWithoutTheProvider() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("spotifyLive") == "true")
        val fixture = InstrumentationRegistry.getArguments().getString("fixture") == "true"
        val provider = if (fixture) "fixture" else "spotify"
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val registry = PluginRegistry(context)
        val plugin = registry.entries.single { it.manifest.id == provider }
        val plugins = PluginStore(context) { registry.manifests }
        val wasEnabled = provider in plugins.read().enabled
        val store = SourceMediaStore.get(context)
        val cache = SourceAudioCache.get(context)
        val diagnostics = PlaybackDiagnostics.get(context)
        val item = JSONObject().put("kind", "track").put("id", "spotify:track:5S8VwnB4sLi6W0lYTWYylu")
            .put("url", "https://open.spotify.com/track/5S8VwnB4sLi6W0lYTWYylu")
            .put("title", "hey now (feat. dody6)").put("artist", "Kendrick Lamar, Dody6")
            .put("album", "GNX").put("durationMs", 217478).put("explicit", true)
        val track = store.track(plugin.manifest, item)
        val interrupted = AtomicBoolean()
        val resumedAt = AtomicLong(-1)
        val dropAfter = 2048
        val http = DataSource.Factory {
            val delegate = DefaultHttpDataSource.Factory().createDataSource()
            object : DataSource by delegate {
                private var position = 0L

                override fun open(dataSpec: DataSpec): Long {
                    position = dataSpec.position
                    if (interrupted.get()) resumedAt.compareAndSet(-1, position)
                    return delegate.open(dataSpec)
                }

                override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                    if (fixture && !interrupted.get() && position >= dropAfter && interrupted.compareAndSet(false, true)) {
                        return C.RESULT_END_OF_INPUT
                    }
                    val limit = if (fixture && !interrupted.get()) minOf(length, dropAfter - position.toInt()) else length
                    val bytes = delegate.read(buffer, offset, limit)
                    if (bytes > 0) position += bytes
                    return bytes
                }
            }
        }
        suspend fun play(seek: Boolean) = withContext(Dispatchers.Main) {
            val player = ExoPlayer.Builder(context)
                .setMediaSourceFactory(DefaultMediaSourceFactory(musicSourceDataSource(context, httpFactory = http))).build()
            try {
                val start = SystemClock.elapsedRealtime()
                player.setMediaItem(MediaItem.fromUri(track.uri))
                player.prepare()
                player.play()
                suspend fun advancing(target: Long) = withTimeout(70_000L) {
                    while (!player.isPlaying || player.currentPosition < target) {
                        player.playerError?.let { error ->
                            fail(SourceStreams.get(context).failureFor(track.id) ?: error.errorCodeName)
                        }
                        delay(100)
                    }
                    assertTrue(player.currentTracks.isTypeSelected(C.TRACK_TYPE_AUDIO))
                }
                advancing(300)
                Log.i("KlangStreamTest", "first audio and 300ms playback in ${SystemClock.elapsedRealtime() - start}ms, seek=$seek")
                if (seek) {
                    val position = if (fixture) 5_000L else 45_000L
                    player.seekTo(position)
                    advancing(position + 300)
                }
            } finally { player.release() }
        }

        try {
            plugins.enable(provider, true)
            diagnostics.setEnabled(true)
            val cold = requireNotNull(diagnostics.begin(track.id, "Song selected"))
            play(seek = true)
            if (fixture) assertEquals(dropAfter.toLong(), resumedAt.get())
            val coldSteps = cold.timeline.value.steps
            assertTrue(coldSteps.any { it.label == "Open HTTP audio stream" && it.durationMs != null })
            assertTrue(coldSteps.any { it.label == "First media bytes read" })
            assertTrue(coldSteps.any { it.label == "Request stream from YouTube player" && it.durationMs != null }
                || !fixture)
            cold.finish("Playback started")
            if (!fixture) {
                val status = MusicSourceClient.call(context, plugin, "lookup", JSONObject().put("statusOnly", true).put("item", item))
                    .getJSONObject("sourceStatus")
                assertEquals("linked", status.getString("state"))
                assertTrue(status.getBoolean("verified"))
            }
            // Finish populating the real cache so the second player can read every byte locally.
            val reader = musicSourceDataSource(context).createDataSource()
            try {
                reader.open(DataSpec(track.uri))
                val buffer = ByteArray(64 * 1024)
                while (reader.read(buffer, 0, buffer.size) != C.RESULT_END_OF_INPUT) { }
            } finally { reader.close() }
            assertTrue(cache.coverage(store.playbackCacheKey(track.id)).complete)
            plugins.enable(provider, false)
            SourceStreams.get(context).invalidate()
            val warm = requireNotNull(diagnostics.begin(track.id, "Song selected"))
            play(seek = false)
            val warmSteps = warm.timeline.value.steps
            assertTrue(warmSteps.any { it.label == "Audio cache" && it.result?.startsWith("Complete") == true })
            assertFalse(warmSteps.any { it.label == "Open HTTP audio stream" })
        } finally {
            diagnostics.setEnabled(false)
            plugins.enable(provider, wasEnabled)
            SourceStreams.get(context).invalidate()
        }
    }
}
