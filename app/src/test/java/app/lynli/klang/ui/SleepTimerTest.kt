package app.lynli.klang.ui

import app.lynli.klang.playback.SleepTimerController
import app.lynli.klang.playback.SleepTimerMode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerTest {
    @After fun reset() {
        SleepTimerController.cancel()
    }

    @Test fun countdownShowsSecondsBelowAnHour() {
        assertEquals("0:05", remainingText(5_000))
        assertEquals("12:34", remainingText(754_000))
    }

    @Test fun countdownShowsHoursWhenNeeded() {
        assertEquals("1:00:00", remainingText(3_600_000))
        assertEquals("2:03:04", remainingText(7_384_000))
    }

    @Test fun expiredCountdownsStayAtZero() {
        assertEquals("0:00", remainingText(-10_000))
        assertEquals("0:00", remainingText(0))
    }

    @Test fun durationTimerTicksAndExpires() {
        SleepTimerController.setDuration(10, nowElapsedMs = 1_000L, nowWallMs = 5_000L)
        assertEquals(SleepTimerMode.DURATION, SleepTimerController.state.value.mode)
        assertEquals(600_000L, SleepTimerController.state.value.remainingMs)

        assertFalse(SleepTimerController.tick(nowElapsedMs = 301_000L))
        assertEquals(300_000L, SleepTimerController.state.value.remainingMs)

        assertTrue(SleepTimerController.tick(nowElapsedMs = 601_000L))
        assertEquals(SleepTimerMode.OFF, SleepTimerController.state.value.mode)
        assertFalse(SleepTimerController.tick(nowElapsedMs = 700_000L))
    }

    @Test fun extendAddsMinutesToActiveTimer() {
        SleepTimerController.setDuration(15, nowElapsedMs = 1_000L, nowWallMs = 1_000L)
        SleepTimerController.extend(5, nowElapsedMs = 61_000L, nowWallMs = 61_000L)
        assertEquals(SleepTimerMode.DURATION, SleepTimerController.state.value.mode)
        // 14 min remaining + 5 min = 19 min = 1_140_000 ms
        assertEquals(1_140_000L, SleepTimerController.state.value.remainingMs)
    }

    @Test fun endOfTrackModeConsumesOnce() {
        SleepTimerController.setEndOfTrack()
        assertEquals(SleepTimerMode.END_OF_TRACK, SleepTimerController.state.value.mode)
        assertTrue(SleepTimerController.consumeEndOfTrack())
        assertEquals(SleepTimerMode.OFF, SleepTimerController.state.value.mode)
        assertFalse(SleepTimerController.consumeEndOfTrack())
    }
}
