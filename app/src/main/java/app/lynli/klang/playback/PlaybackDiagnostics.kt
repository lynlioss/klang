@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package app.lynli.klang.playback

import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.InterruptedIOException

internal const val DEVELOPER_MODE = "developerMode"

internal data class PlaybackStep(
    val label: String,
    val startMs: Long,
    val durationMs: Long? = null,
    val result: String? = null,
)

internal data class PlaybackTimeline(
    val startedAt: Long,
    val steps: List<PlaybackStep> = emptyList(),
    val outcome: String? = null,
    val finishedAt: Long? = null,
)

internal class PlaybackAttempt(private val now: () -> Long) {
    private val notifications = MutableStateFlow(PlaybackTimeline(now()))
    val timeline = notifications.asStateFlow()
    private val start = timeline.value.startedAt
    val running get() = timeline.value.finishedAt == null

    @Synchronized fun step(label: String, at: Long = now()): Int {
        if (!running || notifications.value.steps.size >= 96) return -1
        val steps = notifications.value.steps
        notifications.value = notifications.value.copy(steps = steps + PlaybackStep(label, (at - start).coerceAtLeast(0)))
        return steps.size
    }

    @Synchronized fun complete(index: Int, result: String? = null, duration: Long? = null) {
        if (!running) return
        val steps = notifications.value.steps.toMutableList()
        val step = steps.getOrNull(index) ?: return
        if (step.durationMs != null) return
        steps[index] = step.copy(durationMs = duration ?: (now() - start - step.startMs).coerceAtLeast(0), result = result)
        notifications.value = notifications.value.copy(steps = steps)
    }

    @Synchronized fun mark(label: String, result: String? = null) = complete(step(label), result, 0)

    @Synchronized fun markOnce(label: String, result: String? = null) {
        if (notifications.value.steps.none { it.label == label }) mark(label, result)
    }

    @Synchronized fun finish(outcome: String) {
        if (!running) return
        val end = now()
        val current = notifications.value
        notifications.value = current.copy(outcome = outcome, finishedAt = end, steps = current.steps.map {
            if (it.durationMs != null) it
            else it.copy(durationMs = (end - start - it.startMs).coerceAtLeast(0), result = "Interrupted")
        })
    }

    /** Each authenticated Binder request has its own remote step IDs. */
    fun pluginEvents(): (Bundle) -> Unit {
        val pending = mutableMapOf<Int, Pair<Int, Long>>()
        return events@{ event ->
            val label = pluginPlaybackStages[event.getString("stage")] ?: return@events
            val id = event.getInt("stepId", -1)
            val began = event.getLong("startMs", -1)
            val seen = now()
            if (id !in 1..64 || began !in start..seen) return@events
            val duration = event.getLong("durationMs", -1)
            if (duration == -1L) {
                if (id !in pending) pending[id] = step(label, began) to began
            } else if (duration in 0..(seen - began)) {
                val (index, originalStart) = pending.remove(id) ?: return@events
                if (originalStart == began) complete(index, pluginPlaybackResult(event.getString("result")), duration)
            }
        }
    }
}

internal inline fun <T> PlaybackAttempt?.measure(label: String, block: () -> T): T {
    if (this == null) return block()
    val index = step(label)
    val value = try { block() }
    catch (error: Throwable) {
        complete(index, when (error) {
            is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException -> "HTTP ${error.responseCode}"
            is java.net.SocketTimeoutException, is app.lynli.klang.plugins.SourceResolveTimeout -> "Timed out"
            is kotlinx.coroutines.TimeoutCancellationException -> "Timed out"
            is kotlinx.coroutines.CancellationException, is InterruptedException, is InterruptedIOException -> "Interrupted"
            else -> "Failed"
        })
        throw error
    }
    complete(index)
    return value
}

/** A small, opt-in history kept only in the Klang process. Track identities are lookup keys and never exported. */
internal class PlaybackDiagnostics(
    enabled: Boolean,
    private val clock: () -> Long,
) {
    @Volatile private var enabled = enabled
    private val mutableAttempts = MutableStateFlow<Map<String, PlaybackAttempt>>(emptyMap())
    val attempts = mutableAttempts.asStateFlow()

    @Synchronized fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
        if (!enabled) {
            mutableAttempts.value.values.forEach { it.finish("Developer mode turned off") }
            mutableAttempts.value = emptyMap()
        }
    }

    @Synchronized fun begin(id: String?, trigger: String): PlaybackAttempt? {
        if (!enabled || id == null) return null
        val recent = LinkedHashMap(mutableAttempts.value)
        recent.remove(id)?.finish("Playback restarted")
        val attempt = PlaybackAttempt(clock)
        attempt.mark(trigger)
        recent[id] = attempt
        if (recent.size > 12) recent.remove(recent.keys.first())?.finish("Superseded")
        mutableAttempts.value = recent
        return attempt
    }

    fun active(id: String?) = mutableAttempts.value[id]?.takeIf { it.running }

    @Synchronized fun loading(id: String): PlaybackAttempt? =
        if (id in mutableAttempts.value) active(id) else begin(id, "Media load requested")

    @Synchronized fun interruption(id: String?) =
        active(id) ?: begin(id, "Stream interrupted")

    companion object {
        private var instance: PlaybackDiagnostics? = null

        @Synchronized fun get(context: Context): PlaybackDiagnostics = instance ?: PlaybackDiagnostics(
            context.getSharedPreferences("klang", Context.MODE_PRIVATE).getBoolean(DEVELOPER_MODE, false),
            SystemClock::elapsedRealtime,
        ).also { instance = it }
    }
}

internal fun playbackIoDetail(error: Throwable): String? = generateSequence(error) { it.cause }
    .firstNotNullOfOrNull {
        when (it) {
            is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException -> "HTTP ${it.responseCode}"
            is java.net.SocketTimeoutException -> "Read timed out"
            is java.net.UnknownHostException -> "Host could not be reached"
            is java.io.EOFException -> "Incomplete audio response"
            is java.net.SocketException -> "Connection interrupted"
            is SourceEncodingChanged -> "Stream encoding changed"
            else -> null
        }
    }

private val pluginPlaybackStages = mapOf(
    "wait_for_recording" to "Wait for another request for this track",
    "resolve_audio" to "Resolve audio in plugin",
    "saved_stream_url" to "Use plugin’s temporary stream URL",
    "qobuz_lookup" to "Find Qobuz stream",
    "look_up_recording" to "Read saved YouTube matches",
    "search_youtube_music" to "Search YouTube Music catalog",
    "search_youtube" to "Search YouTube videos",
    "check_recording" to "Try matched YouTube recording",
    "save_recording" to "Save verified recording",
    "direct_player" to "Request stream from YouTube player",
    "start_extractor" to "Initialize fallback extractor",
    "extract_audio" to "Get temporary audio URL with extractor",
    "probe_audio" to "Check the stream’s first bytes",
)

internal fun pluginPlaybackResult(code: String?): String? = when (code) {
    "ok" -> null
    "timeout" -> "Timed out"
    "cancelled" -> "Interrupted"
    "engine_error" -> "Extractor could not start"
    "login_required" -> "YouTube requested sign-in"
    "rate_limited" -> "YouTube rate limit"
    "video_unavailable" -> "Video unavailable to this player"
    "no_audio" -> "No usable audio"
    "extraction_failed" -> "Extraction failed"
    "network_error" -> "Network error"
    else -> code?.takeIf { it.matches(Regex("http_[45][0-9]{2}")) }?.let { "HTTP ${it.takeLast(3)}" } ?: "Failed"
}
