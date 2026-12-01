package app.lynli.klang.importing

import app.lynli.klang.data.MediaKind
import app.lynli.klang.data.PodcastPreferences
import app.lynli.klang.data.classifyMedia
import org.json.JSONObject

internal fun ImportSong.isPodcast(preferences: PodcastPreferences): Boolean = classifyMedia(durationMs, preferences,
    if (runCatching { JSONObject(payload).optString("kind") }.getOrNull() == "episode") MediaKind.PODCAST else null) == MediaKind.PODCAST
