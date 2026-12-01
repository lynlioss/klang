package app.lynli.klang.podcasts

import app.lynli.klang.data.*
import org.junit.Assert.*
import org.junit.Test

class PodcastProgressTest {
    private val settings = PodcastPreferences(enabled = true)
    @Test fun classificationUsesStrictThresholdAndHonorsAnExplicitSongChoice() {
        assertEquals(MediaKind.SONG, classifyMedia(600_000, settings))
        assertEquals(MediaKind.PODCAST, classifyMedia(600_001, settings))
        assertEquals(MediaKind.SONG, classifyMedia(7_200_000, settings, MediaKind.SONG))
        assertEquals(MediaKind.PODCAST, classifyMedia(1000, settings.copy(autoClassify = false), MediaKind.PODCAST))
        assertEquals(MediaKind.SONG, classifyMedia(7_200_000, settings.copy(autoClassify = false)))
        assertEquals(MediaKind.SONG, classifyMedia(1_800_000, settings.copy(thresholdMinutes = 60)))
    }
    @Test fun longEpisodeKeepsItsBookmarkWhenOtherContentIsPlayed() {
        val episode = EpisodeProgress(5_400_000, 9_000_000, 1)
        val progress = mapOf("episode" to episode, "another-show" to EpisodeProgress(30_000, 120_000, 2))
        assertEquals("episode", continueEpisode(listOf("episode", "next"), progress))
        assertEquals(5_400_000L, progress.getValue("episode").resumeMs)
        assertEquals(.6f, episode.fraction, .001f)
    }
    @Test fun ninetyFivePercentOffersNextUnfinishedEpisodeAndNeverLoopsLastEpisode() {
        val episodes = listOf("first", "second", "third")
        val nearlyDone = EpisodeProgress(9_499, 10_000, 1)
        assertEquals("first", continueEpisode(episodes, mapOf("first" to nearlyDone)))
        val done = nearlyDone.copy(positionMs = 9_500)
        assertEquals("second", continueEpisode(episodes, mapOf("first" to done)))
        assertEquals("third", continueEpisode(episodes, mapOf("first" to done.copy(updatedAt = 2), "second" to done)))
        assertNull(continueEpisode(episodes, mapOf("third" to done)))
        assertEquals(0, done.resumeMs.toInt())
    }
    @Test fun unknownDurationNeverMarksAnEpisodeCompleted() {
        val progress = EpisodeProgress(1_000, 0, 1)
        assertFalse(progress.completed)
        assertEquals(0f, progress.fraction, .001f)
        assertNull(continueEpisode(listOf("unplayed"), emptyMap()))
    }
}
