package app.lynli.klang.data

/** An explicit choice always wins over duration-based classification. */
enum class MediaKind { SONG, PODCAST }

data class PodcastPreferences(val enabled: Boolean = false, val autoClassify: Boolean = true,
    val thresholdMinutes: Int = 10)

fun classifyMedia(durationMs: Long, preferences: PodcastPreferences, explicit: MediaKind? = null): MediaKind =
    explicit ?: if (preferences.autoClassify && durationMs > preferences.thresholdMinutes * 60_000L)
        MediaKind.PODCAST else MediaKind.SONG

data class EpisodeProgress(val positionMs: Long, val durationMs: Long, val updatedAt: Long) {
    val completed: Boolean get() = durationMs > 0 && positionMs >= durationMs * .95
    val fraction: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val resumeMs: Long get() = if (completed) 0 else positionMs.coerceAtLeast(0)
}

/** Episodes are ordered oldest first so finishing one offers the next one. */
fun continueEpisode(ids: List<String>, progress: Map<String, EpisodeProgress>): String? {
    val latest = ids.filter { it in progress }.maxByOrNull { progress.getValue(it).updatedAt } ?: return null
    if (!progress.getValue(latest).completed) return latest
    return ids.drop(ids.indexOf(latest) + 1).firstOrNull { progress[it]?.completed != true }
}

/** Editable descriptive tags; technical properties such as codec and duration come from the file. */
data class EditableMetadata(val title: String, val artist: String, val album: String, val albumArtist: String = "",
    val genre: String = "", val composer: String = "", val releaseDate: String = "", val trackNumber: Int = 0,
    val discNumber: Int = 0, val description: String = "", val artwork: String? = null,
    val kind: MediaKind = MediaKind.SONG, val showId: String = "", val seasonNumber: Int = 0,
    val episodeNumber: Int = 0, val explicit: Boolean = false)
