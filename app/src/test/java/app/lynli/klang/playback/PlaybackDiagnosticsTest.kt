package app.lynli.klang.playback

import org.junit.Assert.*
import org.junit.Test

class PlaybackDiagnosticsTest {
    @Test fun traceReportsStartOffsetDurationAndInterruptedSteps() {
        var time = 100L
        val trace = PlaybackAttempt { time }
        time = 110
        val first = trace.step("Resolve stream")
        time = 112
        trace.complete(first)
        val second = trace.step("Open HTTP audio stream")
        time = 120
        trace.finish("Playback paused")
        trace.complete(second, "HTTP 403")

        val result = trace.timeline.value
        assertEquals("Playback paused", result.outcome)
        assertEquals(120L, result.finishedAt)
        assertEquals(listOf(PlaybackStep("Resolve stream", 10, 2),
            PlaybackStep("Open HTTP audio stream", 12, 8, "Interrupted")), result.steps)
    }

    @Test fun recordingAndHistoryAreOffUntilEnabledAndClearedOnOptOut() {
        val diagnostics = PlaybackDiagnostics(false) { 0 }
        assertNull(diagnostics.begin("track", "Tap"))
        diagnostics.setEnabled(true)
        val previous = requireNotNull(diagnostics.begin("track", "Tap"))
        val next = diagnostics.begin("track", "Tap again")
        assertEquals("Playback restarted", previous.timeline.value.outcome)
        assertSame(next, diagnostics.active("track"))
        repeat(13) { diagnostics.begin("other-$it", "Tap") }
        assertEquals(12, diagnostics.attempts.value.size)
        assertNull(diagnostics.active("track"))
        diagnostics.setEnabled(false)
        assertTrue(diagnostics.attempts.value.isEmpty())
    }

    @Test fun rawPluginResultNeverAppearsInATrace() {
        assertEquals("YouTube requested sign-in", pluginPlaybackResult("login_required"))
        assertEquals("HTTP 403", pluginPlaybackResult("http_403"))
        assertEquals("Failed", pluginPlaybackResult("https://example.com/play?token=secret"))
    }
}
