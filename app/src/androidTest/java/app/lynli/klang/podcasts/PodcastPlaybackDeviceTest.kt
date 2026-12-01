@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package app.lynli.klang.podcasts

import android.content.ComponentName
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.media3.ui.PlayerView
import org.junit.Rule
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lynli.klang.data.*
import app.lynli.klang.playback.PlaybackService
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class PodcastPlaybackDeviceTest {
    @get:Rule val compose = createComposeRule()
    @Test fun localVideoPlaysAndKeepsItsPodcastBookmarkAfterSwitchingToMusic() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val files = PodcastFiles(context)
        val episode = files.import(Track(android.net.Uri.EMPTY, "Fixture episode", "Fixture show", "Fixture show", 12_000,
            kind = MediaKind.PODCAST, video = true), "mp4") { output ->
            instrumentation.context.assets.open("podcast-fixture.mp4").use { it.copyTo(output) }
        }
        var future: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
        instrumentation.runOnMainSync {
            future = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync()
        }
        val controller = requireNotNull(future).get(15, TimeUnit.SECONDS)
        val ready = CountDownLatch(1)
        val rendered = CountDownLatch(1)
        compose.setContent {
            AndroidView(factory = { context ->
                (android.view.LayoutInflater.from(context).inflate(app.lynli.klang.R.layout.podcast_video, null) as PlayerView).apply {
                    player = controller
                    useController = false
                }
            }, modifier = Modifier.fillMaxSize(), onRelease = { it.player = null })
        }
        try {
            instrumentation.runOnMainSync {
                controller.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) { if (playbackState == Player.STATE_READY) ready.countDown() }
                    override fun onRenderedFirstFrame() { rendered.countDown() }
                })
                controller.setMediaItem(episode.mediaItem(), 4_000)
                controller.prepare()
            }
            assertTrue("Video should prepare", ready.await(20, TimeUnit.SECONDS))
            assertTrue("The session should render a video frame", rendered.await(20, TimeUnit.SECONDS))
            instrumentation.runOnMainSync {
                assertTrue(controller.currentTracks.groups.any { it.type == C.TRACK_TYPE_VIDEO })
                assertTrue(controller.currentTracks.groups.any { it.type == C.TRACK_TYPE_AUDIO })
                controller.setMediaItem(episode.copy(title = "Music fixture", kind = MediaKind.SONG).mediaItem())
                controller.prepare()
            }
            // Session callbacks are delivered on the service's main looper before the barrier.
            instrumentation.waitForIdleSync()
            val saved = PodcastProgressStore.get(context).progress.value[episode.id]
            assertNotNull("The episode bookmark survives a music selection", saved)
            assertTrue(requireNotNull(saved).positionMs >= 3_500)
            assertFalse(saved.completed)
        } finally {
            instrumentation.runOnMainSync { controller.stop(); controller.clearMediaItems(); controller.release() }
            files.delete(episode)
        }
    }
}
