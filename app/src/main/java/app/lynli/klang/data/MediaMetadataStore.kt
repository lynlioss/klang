package app.lynli.klang.data

import android.content.Context
import org.json.JSONObject

/** App metadata overlays both local tags and source catalogs without rewriting another app's files. */
class MediaMetadataStore(context: Context) {
    private val prefs = context.getSharedPreferences("media_metadata", Context.MODE_PRIVATE)
    fun apply(track: Track, settings: PodcastPreferences): Track {
        val json = track.identities.firstNotNullOfOrNull { prefs.getString(it, null) }
            ?.let { runCatching { JSONObject(it) }.getOrNull() }
        val chosen = json?.optString("kind")?.let { runCatching { MediaKind.valueOf(it) }.getOrNull() }
            ?: track.kind
        val classified = track.copy(kind = classifyMedia(track.durationMs, settings, chosen))
        if (json == null) return classified
        return classified.copy(title = json.optString("title", track.title), artist = json.optString("artist", track.artist),
            album = json.optString("album", track.album), albumArtist = json.optString("albumArtist", track.albumArtist),
            genre = json.optString("genre", track.genre), composer = json.optString("composer", track.composer),
            releaseDate = json.optString("releaseDate", track.releaseDate), trackNumber = json.optInt("trackNumber", track.trackNumber),
            discNumber = json.optInt("discNumber", track.discNumber), description = json.optString("description", track.description),
            artworkUrl = json.optString("artwork").takeIf { it.isNotBlank() } ?: track.artworkUrl,
            showId = json.optString("showId", track.showId), seasonNumber = json.optInt("seasonNumber", track.seasonNumber),
            episodeNumber = json.optInt("episodeNumber", track.episodeNumber), explicit = json.optBoolean("explicit", track.explicit))
    }
    fun save(track: Track, value: EditableMetadata) {
        require(value.title.isNotBlank()) { "Enter a title" }
        val json = JSONObject().put("title", value.title.trim()).put("artist", value.artist.trim())
            .put("album", value.album.trim()).put("albumArtist", value.albumArtist.trim()).put("genre", value.genre)
            .put("composer", value.composer).put("releaseDate", value.releaseDate).put("trackNumber", value.trackNumber)
            .put("discNumber", value.discNumber).put("description", value.description).put("artwork", value.artwork.orEmpty())
            .put("kind", value.kind.name).put("showId", value.showId).put("seasonNumber", value.seasonNumber)
            .put("episodeNumber", value.episodeNumber).put("explicit", value.explicit).toString()
        prefs.edit().apply { track.identities.forEach { putString(it, json) } }.apply()
    }
}

fun Track.editableMetadata() = EditableMetadata(title, artist, album, albumArtist, genre, composer,
    releaseDate, trackNumber, discNumber, description, artworkUrl, kind ?: MediaKind.SONG, showId,
    seasonNumber, episodeNumber, explicit)
