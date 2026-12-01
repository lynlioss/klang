package app.lynli.klang.data

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Local source boundary; future streaming sources can supply the same MediaItem contract. */
data class Track(
    val uri: Uri,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val added: Long = 0,
    val albumArtist: String = "",
    val providerId: String? = null,
    val sourceId: String? = null,
    val sourceBadge: String = "device",
    val sourceLabel: String = "On Device",
    val shareUrl: String? = null,
    val artworkUrl: String? = null,
    val sourcePayload: String? = null,
    val offline: Boolean = true,
    val localUri: Uri? = null,
    val aliases: Set<String> = emptySet(),
    val kind: MediaKind? = null,
    val video: Boolean = false,
    val showId: String = "",
    val description: String = "",
    val genre: String = "",
    val composer: String = "",
    val releaseDate: String = "",
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val episodeNumber: Int = 0,
    val seasonNumber: Int = 0,
    val explicit: Boolean = false,
) {
    val id: String get() = uri.toString()
    val isPodcast: Boolean get() = kind == MediaKind.PODCAST
    val podcastShowKey: String get() = showId.ifBlank {
        "local:${artist.trim().lowercase()}:${album.takeUnless { it.isBlank() || it == "Unknown album" }?.trim()?.lowercase() ?: title.trim().lowercase()}"
    }
    val identities: Set<String> get() = aliases + id
    fun mediaItem(): MediaItem = MediaItem.Builder().setMediaId(id).setUri(uri)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist(artist)
            .setAlbumTitle(album).setArtworkUri(artworkUrl?.let(Uri::parse))
            .setMediaType(if (isPodcast) MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE else MediaMetadata.MEDIA_TYPE_MUSIC)
            .setExtras(android.os.Bundle().apply { putLong("durationMs", durationMs); putBoolean("podcast", isPodcast); putBoolean("video", video) }).build()).build()
}

class MusicRepository(private val context: Context) {
    private val resolver = context.contentResolver
    private val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    fun hasLibraryPermission(): Boolean = ContextCompat.checkSelfPermission(context,
        Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED

    suspend fun tracks(): List<Track> = withContext(Dispatchers.IO) {
        val projection = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.DATE_ADDED, MediaStore.Audio.Media.ALBUM_ARTIST, MediaStore.Audio.Media.IS_PODCAST)
        val result = mutableListOf<Track>()
        // Android also exposes app-owned MediaStore entries without broad library permission.
        resolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection,
            "(${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.IS_PODCAST} != 0) AND ${MediaStore.Audio.Media.IS_PENDING} = 0",
            null, "${MediaStore.Audio.Media.DATE_ADDED} DESC")?.use { cursor ->
            while (cursor.moveToNext()) {
                val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cursor.getLong(0))
                val filename = cursor.getString(5).orEmpty().substringBeforeLast('.')
                result += Track(uri, usable(cursor.getString(1), filename),
                    usable(cursor.getString(2), "Unknown artist"), usable(cursor.getString(3), "Unknown album"),
                    cursor.getLong(4), cursor.getLong(6), usable(cursor.getString(7), ""),
                    kind = if (cursor.getInt(8) != 0) MediaKind.PODCAST else null)
            }
        }
        result + PodcastFiles(context).tracks()
    }

    /** App-owned files delete directly. Other owners require Android's per-file consent. */
    suspend fun deleteAudio(track: Track): android.app.PendingIntent? = withContext(Dispatchers.IO) {
        if (track.uri.scheme == "file") {
            PodcastFiles(context).delete(track)
            return@withContext null
        }
        require(track.uri.scheme == "content" && track.uri.authority == MediaStore.AUTHORITY) {
            "This audio file isn't in the device media library."
        }
        try {
            if (resolver.delete(track.uri, null, null) == 0) {
                val exists = requireNotNull(resolver.query(track.uri, arrayOf(MediaStore.Audio.Media._ID), null, null, null)) {
                    "Couldn't check the audio file."
                }.use { it.moveToFirst() }
                check(!exists) { "The audio file couldn't be deleted." }
            }
            null
        } catch (_: SecurityException) {
            MediaStore.createDeleteRequest(resolver, listOf(track.uri))
        }
    }

    /** Reads technical metadata for the properties sheet. Missing values stay null. */
    suspend fun details(track: Track): TrackDetails = withContext(Dispatchers.IO) {
        if (track.providerId != null) {
            val local = app.lynli.klang.plugins.SourceMediaStore.get(context).offlineUri(track.id)
            if (local != null) return@withContext details(track.copy(uri = local, providerId = null))
            return@withContext TrackDetails(track.durationMs, null, null, null, null, null, track.sourceLabel)
        }
        var displayName: String? = null
        var relativePath: String? = null
        var size: Long? = null
        var mimeFromStore: String? = null
        runCatching {
            resolver.query(track.uri, arrayOf(MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.RELATIVE_PATH, MediaStore.Audio.Media.SIZE,
                MediaStore.Audio.Media.MIME_TYPE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    displayName = cursor.getString(0)
                    relativePath = cursor.getString(1)
                    size = if (cursor.isNull(2)) null else cursor.getLong(2)
                    mimeFromStore = cursor.getString(3)
                }
            }
        }
        var duration = track.durationMs
        var bitrate: Int? = null
        var sampleRate: Int? = null
        var mime = mimeFromStore
        runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, track.uri)
                duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: duration
                bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                    ?.toLongOrNull()?.takeIf { it > 0 }?.let { (it / 1000).toInt() }
                sampleRate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                    ?.toIntOrNull()?.takeIf { it > 0 }
                if (mime.isNullOrBlank()) mime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
            } finally { retriever.release() }
        }
        // Fall back to the file size when the container omits an average bitrate.
        val estimated = bitrate ?: size?.takeIf { duration > 0 }?.let { bytes ->
            ((bytes * 8) / duration).toInt().takeIf { it in 8..10_000 }
        }
        val name = displayName ?: track.uri.lastPathSegment?.substringAfterLast('/')
        TrackDetails(
            durationMs = duration,
            format = formatLabel(mime, name),
            mimeType = mime?.takeIf { it.isNotBlank() },
            bitrateKbps = estimated,
            sampleRateHz = sampleRate,
            sizeBytes = size,
            location = when {
                name == null -> null
                relativePath.isNullOrBlank() -> name
                else -> relativePath.trimEnd('/') + "/" + name
            },
        )
    }

    suspend fun editable(track: Track): Track = withContext(Dispatchers.IO) {
        val local = track.localUri ?: track.uri
        if (local.scheme !in setOf("file", "content")) return@withContext track
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, local)
            fun tag(key: Int) = retriever.extractMetadata(key).orEmpty()
            track.copy(genre = tag(MediaMetadataRetriever.METADATA_KEY_GENRE), composer = tag(MediaMetadataRetriever.METADATA_KEY_COMPOSER),
                releaseDate = tag(MediaMetadataRetriever.METADATA_KEY_DATE).ifBlank { tag(MediaMetadataRetriever.METADATA_KEY_YEAR) },
                trackNumber = tag(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER).substringBefore('/').toIntOrNull() ?: track.trackNumber,
                discNumber = tag(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER).substringBefore('/').toIntOrNull() ?: track.discNumber)
        } catch (_: Exception) { track }
        finally { retriever.release() }
    }

    suspend fun importFiles(uris: List<Uri>, podcasts: Boolean = false): Int = withContext(Dispatchers.IO) {
        var count = 0
        for (source in uris) {
            val name = resolver.query(source, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Imported audio.mp3"
            val mime = resolver.getType(source).orEmpty()
            require(mime.startsWith("audio/") || podcasts && mime.startsWith("video/") || name.substringAfterLast('.').lowercase() in
                listOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav") || podcasts && name.substringAfterLast('.').lowercase() in listOf("mp4", "mkv", "webm", "mov")) { "Please choose an audio or podcast video file" }
            val retriever = MediaMetadataRetriever()
            val track = try {
                retriever.setDataSource(context, source)
                Track(source, usable(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE), name.substringBeforeLast('.')),
                    usable(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST), "Unknown artist"),
                    usable(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM), "Unknown album"),
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0,
                    albumArtist = usable(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST), ""))
            } finally { retriever.release() }
            val prefs = context.getSharedPreferences("klang", 0)
            val kind = classifyMedia(track.durationMs, PodcastPreferences(autoClassify = prefs.getBoolean("podcastAutoClassify", true),
                thresholdMinutes = prefs.getInt("podcastThreshold", 10)), if (podcasts) MediaKind.PODCAST else null)
            if (kind == MediaKind.PODCAST) {
                PodcastFiles(context).import(track.copy(kind = kind, video = mime.startsWith("video/")), name.substringAfterLast('.', "mp3")) { output ->
                    requireNotNull(resolver.openInputStream(source)).use { it.copyTo(output) }
                }
                count++
                continue
            }
            writeMusic(name, track.title, track.artist, track.album, track.durationMs, mime.ifBlank { "audio/mpeg" }, track.albumArtist) { output ->
                requireNotNull(resolver.openInputStream(source)) { "Could not open $name" }.use { it.copyTo(output) }
            }
            count++
        }
        count
    }

    /** Publishes a completely tagged file atomically; partial downloads never enter the library. */
    suspend fun importDownload(file: File): Track = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        val track = try {
            retriever.setDataSource(file.absolutePath)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            require(duration > 0) { "The downloaded file isn't playable audio." }
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            require(!title.isNullOrBlank() && !artist.isNullOrBlank()) { "The downloaded file is missing its music tags." }
            require(retriever.embeddedPicture?.isNotEmpty() == true) { "The downloaded file is missing embedded artwork. Retry the import." }
            Track(Uri.fromFile(file), title, artist,
                usable(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM), "Unknown album"), duration,
                albumArtist = usable(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST), ""))
        } finally { retriever.release() }
        val mime = when (file.extension.lowercase()) {
            "opus", "ogg" -> "audio/ogg"
            "flac" -> "audio/flac"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            else -> error("Unsupported downloaded audio format: ${file.extension}")
        }
        val name = "${track.artist} - ${track.title}".map { char ->
            if (char in "/\\:*?\"<>|" || char.isISOControl()) '_' else char
        }.joinToString("").take(160) + ".${file.extension}"
        val uri = writeMusic(name, track.title, track.artist, track.album, track.durationMs, mime, track.albumArtist) { output ->
            file.inputStream().use { it.copyTo(output) }
        }
        track.copy(uri = uri, added = System.currentTimeMillis() / 1000)
    }

    private fun writeMusic(name: String, title: String, artist: String, album: String, duration: Long,
        mime: String = "audio/mpeg", albumArtist: String = "", copy: (java.io.OutputStream) -> Unit): Uri {
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, name)
            put(MediaStore.Audio.Media.MIME_TYPE, mime)
            put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/Klang/")
            put(MediaStore.Audio.Media.TITLE, title); put(MediaStore.Audio.Media.ARTIST, artist)
            put(MediaStore.Audio.Media.ALBUM, album); put(MediaStore.Audio.Media.DURATION, duration)
            if (albumArtist.isNotBlank()) put(MediaStore.Audio.Media.ALBUM_ARTIST, albumArtist)
            put(MediaStore.Audio.Media.IS_MUSIC, 1); put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val dest = requireNotNull(resolver.insert(collection, values)) { "Could not create music file" }
        try {
            requireNotNull(resolver.openOutputStream(dest)).use(copy)
            resolver.update(dest, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
        } catch (error: Exception) { resolver.delete(dest, null, null); throw error }
        return dest
    }
}

internal fun usable(value: String?, fallback: String) = value?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: fallback
