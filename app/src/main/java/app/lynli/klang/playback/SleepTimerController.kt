package app.lynli.klang.playback

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

enum class SleepTimerMode { OFF, DURATION, END_OF_TRACK }

data class SleepTimerState(
    val mode: SleepTimerMode = SleepTimerMode.OFF,
    val durationMinutes: Int = 0,
    val totalMs: Long = 0L,
    val endsAtElapsedMs: Long = 0L,
    val endsAtWallMs: Long = 0L,
    val remainingMs: Long = 0L,
) {
    val active: Boolean get() = mode != SleepTimerMode.OFF
    val progress: Float
        get() = if (mode == SleepTimerMode.DURATION && totalMs > 0L) {
            (remainingMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
        } else 0f
}

/**
 * Process-wide sleep timer state driven by [PlaybackService] so timers keep counting and reliably
 * fade out + pause playback even when the app UI is backgrounded or the screen is off.
 */
object SleepTimerController {
    private val mutableState = MutableStateFlow(SleepTimerState())
    val state = mutableState.asStateFlow()

    private val mutableFinished = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val finishedEvents = mutableFinished.asSharedFlow()

    fun setDuration(
        minutes: Int,
        nowElapsedMs: Long = SystemClock.elapsedRealtime(),
        nowWallMs: Long = System.currentTimeMillis(),
    ) {
        val clamped = minutes.coerceIn(0, 600)
        if (clamped <= 0) {
            cancel()
            return
        }
        val totalMs = clamped * 60_000L
        mutableState.value = SleepTimerState(
            mode = SleepTimerMode.DURATION,
            durationMinutes = clamped,
            totalMs = totalMs,
            endsAtElapsedMs = nowElapsedMs + totalMs,
            endsAtWallMs = nowWallMs + totalMs,
            remainingMs = totalMs,
        )
    }

    fun extend(
        deltaMinutes: Int,
        nowElapsedMs: Long = SystemClock.elapsedRealtime(),
        nowWallMs: Long = System.currentTimeMillis(),
    ) {
        if (deltaMinutes <= 0) return
        val current = mutableState.value
        if (current.mode != SleepTimerMode.DURATION) {
            setDuration(deltaMinutes, nowElapsedMs, nowWallMs)
            return
        }
        val extraMs = deltaMinutes * 60_000L
        val currentRemaining = (current.endsAtElapsedMs - nowElapsedMs).coerceAtLeast(0L)
        val newRemaining = (currentRemaining + extraMs).coerceAtMost(600 * 60_000L)
        val newTotal = maxOf(current.totalMs + extraMs, newRemaining)
        val newMinutes = ((newRemaining + 59_999L) / 60_000L).toInt().coerceIn(1, 600)
        mutableState.value = SleepTimerState(
            mode = SleepTimerMode.DURATION,
            durationMinutes = newMinutes,
            totalMs = newTotal,
            endsAtElapsedMs = nowElapsedMs + newRemaining,
            endsAtWallMs = nowWallMs + newRemaining,
            remainingMs = newRemaining,
        )
    }

    fun setEndOfTrack() {
        mutableState.value = SleepTimerState(mode = SleepTimerMode.END_OF_TRACK)
    }

    fun cancel() {
        mutableState.value = SleepTimerState()
    }

    /** Updates remaining time; returns true once when a duration timer expires. */
    internal fun tick(nowElapsedMs: Long = SystemClock.elapsedRealtime()): Boolean {
        val current = mutableState.value
        if (current.mode != SleepTimerMode.DURATION) return false
        val remaining = (current.endsAtElapsedMs - nowElapsedMs).coerceAtLeast(0L)
        if (remaining <= 0L) {
            mutableState.value = SleepTimerState()
            return true
        }
        if (current.remainingMs != remaining) {
            mutableState.value = current.copy(remainingMs = remaining)
        }
        return false
    }

    /** Consumes an active END_OF_TRACK timer; returns true if playback should pause now. */
    internal fun consumeEndOfTrack(): Boolean {
        if (mutableState.value.mode != SleepTimerMode.END_OF_TRACK) return false
        mutableState.value = SleepTimerState()
        return true
    }

    internal fun notifyFinished(message: String = "Sleep timer finished") {
        mutableFinished.tryEmit(message)
    }
}
