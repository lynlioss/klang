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
        val henke = show("henke", "Henke's Corner", "Popular with listeners of Edeltalk")
        val letsHugo = show("hugo", "LetsHugo", "Popular with listeners of Edeltalk")
        val zarbex = show("zarbex", "Zarbex", "Popular with listeners of Edeltalk")
        val sections = buildPodcastRecommendationSections(
            shows = listOf(henke, letsHugo, zarbex),
            episodes = emptyList(),
            verifiedShows = mapOf(
                henke.identity to true,
                letsHugo.identity to false,
                // Zarbex not yet verified -> hidden until verified as a real podcast
            ),
        )
        assertEquals(1, sections.size)
        assertEquals(listOf("Henke's Corner"), sections.first().second.map { it.title })

        // Median episode duration verification: YouTube channels (10-18 min) fail; real podcasts (60-140 min) pass.
        assertFalse(isVerifiedRealPodcastShow(listOf(12 * 60_000L, 15 * 60_000L, 18 * 60_000L)))
        assertFalse(isVerifiedRealPodcastShow(emptyList()))
        assertTrue(isVerifiedRealPodcastShow(listOf(65 * 60_000L, 90 * 60_000L, 140 * 60_000L)))

        // 15-minute YouTube-style video episode is filtered out; 86-minute podcast episode is kept.
        assertTrue(isLikelyNonPodcastEpisodeMetadata(isPodcast = true, durationMs = 15 * 60_000L))
        assertFalse(isLikelyNonPodcastEpisodeMetadata(isPodcast = true, durationMs = 86 * 60_000L))
        assertTrue(isLikelyNonPodcastEpisodeMetadata(isPodcast = true, durationMs = 45 * 60_000L, shareUrl = "https://youtu.be/abc12345678"))
    }

    @Test fun episodeSubtitleIncludesEpisodeNumberDateDurationAndShow() {
        assertEquals(
            "S4 · Episode 245 · Nov 28, 2026 · 2 hr 20 min · Edeltalk",
            formatPodcastEpisodeSubtitle(
                seasonNumber = 4,
                episodeNumber = 245,
                releaseDate = "2026-11-28",
                durationMs = 140 * 60_000L,
                album = "Edeltalk",
            ),
        )
    }

    @Test fun episodeSubtitleNeverShowsMisleadingPageCount() {
        val subtitle = formatPodcastEpisodeSubtitle(
            releaseDate = "2026-11-28",
            durationMs = 86 * 60_000L,
            album = "Henke's Corner",
        )
        assertEquals("Nov 28, 2026 · 1 hr 26 min · Henke's Corner", subtitle)
        assertFalse(subtitle.contains("of 25"))
    }
}
