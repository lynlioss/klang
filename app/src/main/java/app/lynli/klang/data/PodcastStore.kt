package app.lynli.klang.data

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.util.AtomicFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** One durable bookmark per episode, independent of the service's current music queue. */
class PodcastProgressStore private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("podcast_progress", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(prefs.all.mapNotNull { (id, raw) -> runCatching {
        val json = JSONObject(raw as String)
        id to EpisodeProgress(json.getLong("position"), json.getLong("duration"), json.getLong("updated"))
    }.getOrNull() }.toMap())
    val progress = mutable.asStateFlow()
    @Synchronized fun save(id: String, position: Long, duration: Long) {
        if (duration <= 0 || position < 0) return
        val previous = mutable.value[id]
        if (previous?.positionMs == position && previous.durationMs == duration) return
        val value = EpisodeProgress(position, duration, System.currentTimeMillis())
        prefs.edit().putString(id, JSONObject().put("position", position).put("duration", duration)
            .put("updated", value.updatedAt).toString()).apply()
        mutable.value = mutable.value + (id to value)
    }
    companion object {
        @Volatile private var instance: PodcastProgressStore? = null
        fun get(context: Context): PodcastProgressStore = instance ?: synchronized(this) {
            instance ?: PodcastProgressStore(context.applicationContext).also { instance = it }
        }
    }
}

/** Podcast imports and downloads share a private device folder, including their video files. */
class PodcastFiles(private val context: Context) {
    val directory = File(context.getExternalFilesDir(Environment.DIRECTORY_PODCASTS) ?: context.filesDir, "Klang")
    private val index = context.getSharedPreferences("podcast_files", Context.MODE_PRIVATE)
    fun tracks(): List<Track> = index.all.values.mapNotNull { raw -> runCatching {
        val json = JSONObject(raw as String); val file = File(directory, json.getString("file"))
        if (!file.isFile) return@runCatching null
        Track(Uri.fromFile(file), json.getString("title"), json.optString("artist"), json.optString("album"),
            json.optLong("duration"), json.optLong("added"), kind = MediaKind.PODCAST,
            video = json.optBoolean("video"), artworkUrl = json.optString("artwork").takeIf { it.isNotBlank() },
            showId = json.optString("showId"), description = json.optString("description"),
            releaseDate = json.optString("releaseDate"), episodeNumber = json.optInt("episodeNumber"),
            seasonNumber = json.optInt("seasonNumber"))
    }.getOrNull() }
    @Synchronized fun import(track: Track, extension: String, copy: (java.io.OutputStream) -> Unit): Track {
        directory.mkdirs()
        val file = File(directory, "${UUID.randomUUID()}.${extension.lowercase().filter { it.isLetterOrDigit() }.take(8)}")
        val atomic = AtomicFile(file); val stream = atomic.startWrite()
        try { copy(stream); atomic.finishWrite(stream) } catch (error: Throwable) { atomic.failWrite(stream); throw error }
        val json = JSONObject().put("file", file.name).put("title", track.title).put("artist", track.artist)
            .put("album", track.album).put("duration", track.durationMs).put("added", System.currentTimeMillis() / 1000)
            .put("video", track.video).put("artwork", track.artworkUrl.orEmpty()).put("showId", track.showId)
            .put("description", track.description).put("releaseDate", track.releaseDate)
            .put("episodeNumber", track.episodeNumber).put("seasonNumber", track.seasonNumber)
        val result = track.copy(uri = Uri.fromFile(file), kind = MediaKind.PODCAST)
        if (!index.edit().putString(result.id, json.toString()).commit()) {
            file.delete(); error("Couldn't save this episode")
        }
        return result
    }
    fun delete(track: Track): Boolean {
        val file = File(track.uri.path ?: return false)
        require(file.canonicalFile.parentFile == directory.canonicalFile) { "This file isn't in the podcast folder" }
        check(!file.exists() || file.delete()) { "Couldn't delete this episode" }
        index.edit().remove(track.id).apply()
        return true
    }
}
