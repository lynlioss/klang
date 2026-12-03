package app.lynli.klang.ui

import app.lynli.klang.plugins.SourceCollection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PodcastExperienceTest {
    private fun show(
        id: String,
        title: String,
        section: String,
        subtitle: String = "",
        payload: String = """{"id":"$id","kind":"show","title":"$title"}""",
    ) = SourceCollection(
        providerId = "spotify",
        id = id,
        kind = "show",
        title = title,
        subtitle = subtitle,
        artwork = null,
        total = 50,
        section = section,
        payload = payload,
    )

    @Test fun removesDuplicateYourShowsSection() {
        val sections = buildPodcastRecommendationSections(
            shows = listOf(
                show("s1", "Edeltalk", "Your shows"),
                show("s2", "Gemischtes Hack", "Popular podcasts"),
            ),
            episodes = emptyList(),
        )
        assertEquals(1, sections.size)
        assertEquals("Popular podcasts", sections.first().first)
        assertEquals(listOf("Gemischtes Hack"), sections.first().second.map { it.title })
    }

    @Test fun filtersOutYouTubeCreatorShowsAndShortVideos() {
        val sections = buildPodcastRecommendationSections(
            shows = listOf(
                show("henke", "Henke's Corner", "Popular with listeners of Edeltalk"),
                show(
                    "yt-creator",
                    "Random Creator",
                    "Popular with listeners of Edeltalk",
                    payload = """{"id":"yt-creator","kind":"show","title":"Random Creator","description":"Watch on youtube.com/creator"}""",
                ),
                show(
                    "yt-url",
                    "Simplicissimus",
                    "Popular with listeners of Edeltalk",
                    payload = """{"id":"yt-url","kind":"show","title":"Simplicissimus","url":"https://youtube.com/@Simplicissimus"}""",
                ),
            ),
            episodes = emptyList(),
        )
        assertEquals(1, sections.size)
        assertEquals(listOf("Henke's Corner"), sections.first().second.map { it.title })

        // 15-minute YouTube-style video episode is filtered out; 86-minute podcast episode is kept.
        assertTrue(isLikelyNonPodcastEpisodeMetadata(isPodcast = true, durationMs = 15 * 60_000L))
        assertFalse(isLikelyNonPodcastEpisodeMetadata(isPodcast = true, durationMs = 86 * 60_000L))
        assertTrue(isLikelyNonPodcastEpisodeMetadata(isPodcast = true, durationMs = 45 * 60_000L, shareUrl = "https://youtu.be/abc12345678"))
    }

    @Test fun episodeSubtitleIncludesEpisodeNumberDateAndShow() {
        assertEquals(
            "S4 · Episode 245 · Nov 28, 2026 · Edeltalk",
            formatPodcastEpisodeSubtitle(
                seasonNumber = 4,
                episodeNumber = 245,
                releaseDate = "2026-11-28",
                album = "Edeltalk",
            ),
        )
    }

    @Test fun episodeSubtitleFallsBackToQueuePositionAndShow() {
        val subtitle = formatPodcastEpisodeSubtitle(
            album = "Edeltalk",
            queueSize = 2,
            queueIndex = 1,
        )
        assertEquals("Episode 2 of 2 · Edeltalk", subtitle)
    }
}
