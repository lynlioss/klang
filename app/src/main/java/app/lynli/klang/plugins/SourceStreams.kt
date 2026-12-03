package app.lynli.klang.plugins

import android.content.Context
import app.lynli.klang.playback.PlaybackAttempt
import app.lynli.klang.playback.SourceAudioCache
import app.lynli.klang.playback.measure
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/** Bounded, memory-only stream preparation shared by browsing, playback and seeks. */
internal class SourceStreams private constructor(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store = SourceMediaStore.get(context)
    private val requests = StreamRequests<JSONObject>(scope)
    private val preparation = StreamPreparation(scope, prepare = { id ->
        val storedKey = store.playbackCacheKey(id, if (store.isEpisode(id)) preferredVideoQuality else null)
        if (store.offlineUri(id) != null || (storedKey != null && SourceAudioCache.get(context).coverage(storedKey).complete)) {
            System.currentTimeMillis() + 60_000
        } else {
            resolveStream(id, false, null).optLong("expiresAt", System.currentTimeMillis() + 60_000) - 30_000
        }
    })
    private val accounts = mutableMapOf<String, Pair<Long, JSONObject>>()
    private val accountLock = Mutex()
    private val rejected = mutableSetOf<String>()
    private val resolving = mutableMapOf<String, Int>()
    private val videoStreams = ConcurrentHashMap<String, Pair<String, Map<String, String>>>()
    private val mutableQualities = MutableStateFlow<Map<String, Pair<String, List<VideoQualityOption>>>>(emptyMap())
    val podcastQualities = mutableQualities.asStateFlow()
    private val appPrefs = context.getSharedPreferences("klang", Context.MODE_PRIVATE)
    @Volatile var preferredVideoQuality: String = appPrefs.getString("podcastVideoQuality", "auto") ?: "auto"
        private set

    fun setVideoQuality(quality: String) {
        preferredVideoQuality = quality
        appPrefs.edit().putString("podcastVideoQuality", quality).apply()
        videoStreams.clear()
        requests.invalidate()
    }

    fun resolvedVideo(identity: String): Pair<String, Map<String, String>>? = videoStreams[identity]

    @Synchronized fun isResolving(identity: String) = identity in resolving
    @Volatile private var playbackFailure: Pair<String, String>? = null
    fun failureFor(identity: String?) = playbackFailure?.takeIf { it.first == identity }?.second
    private var installed: Pair<Long, List<InstalledPlugin>>? = null

    private fun provider(id: String): InstalledPlugin {
        val entries = synchronized(this) { installed?.takeIf { System.currentTimeMillis() - it.first < 30_000 }?.second }
            ?: PluginRegistry(context).entries.also { synchronized(this) { installed = System.currentTimeMillis() to it } }
        val enabled = PluginStore(context) { entries.map { it.manifest } }.read().enabled
        return entries.firstOrNull { it.manifest.id == id && id in enabled && it.manifest.musicSource != null }
            ?: error("Enable this music source in Plugins, or download the song for offline playback.")
    }
    suspend fun resolve(identity: String, playback: Boolean = false, trace: PlaybackAttempt? = null): JSONObject {
        if (!playback) return resolveStream(identity, false, null)
        synchronized(this) { resolving[identity] = resolving.getOrDefault(identity, 0) + 1 }
        try {
            return preparation.prioritize(identity) {
                withTimeoutOrNull(65_000) { resolveStream(identity, true, trace) } ?: throw SourceResolveTimeout()
            }
        } catch (error: java.io.IOException) {
            if (error is SourceServiceException || error is SourceResolveTimeout)
                playbackFailure = identity to error.message.orEmpty()
            throw error
        } finally {
            synchronized(this) {
                val remaining = resolving.getValue(identity) - 1
                if (remaining == 0) resolving.remove(identity) else resolving[identity] = remaining
            }
        }
    }

    private suspend fun resolveStream(identity: String, playback: Boolean, trace: PlaybackAttempt?): JSONObject {
        val plugin = trace.measure("Find installed source plugin") {
            provider(requireNotNull(java.net.URI(identity).rawAuthority))
        }
        trace?.mark("Source plugin", plugin.manifest.version)
        val spec = requireNotNull(plugin.manifest.musicSource)
        require("stream.resolve" in spec.capabilities)
        val account = trace.measure("Read plugin account state") {
            accountLock.withLock {
                synchronized(this) { accounts[plugin.manifest.id]?.takeIf { System.currentTimeMillis() - it.first < 30_000 }?.second }
                    ?: (if ("accounts" in spec.capabilities) MusicSourceClient.call(context, plugin, "accounts") else JSONObject()).also {
                        observeAccount(plugin.manifest.id, it)
                    }
            }
        }
        val revision = account.optString("revision").ifBlank { "public" }
        val playbackRevision = account.optString("playbackRevision").ifBlank { "default" }
        val itemJson = withContext(Dispatchers.IO) { store.item(identity) }
        val isEpisode = itemJson.optString("kind") == "episode"
        val quality = if (isEpisode) preferredVideoQuality else null
        withContext(Dispatchers.IO) {
            if (store.acceptAccount(plugin.manifest.id, revision, playbackRevision)) {
                requests.invalidate()
                videoStreams.clear()
                SourceAudioCache.get(context).invalidate()
            }
        }
        val baseKey = "$identity|${plugin.manifest.version}|$revision|$playbackRevision"
        val key = if (quality != null) "$baseKey|$quality" else baseKey
        // Reuse speculative work for the selected song and retry foreground if the source sheds it.
        var contactedPlugin = false
        val result = requests.get(key, playback) {
            contactedPlugin = true
            val refresh = synchronized(this) { identity in rejected }
            val args = JSONObject().put("item", itemJson)
                // The source may shed speculative prefetch at capacity; playback must never be dropped.
                .put("playback", playback)
            if (quality != null) args.put("quality", quality)
            if (refresh) args.put("refresh", true)
            if (trace != null) args.put("playbackDiagnostics", true)
            val stream = trace.measure("Wait for plugin stream response") {
                MusicSourceClient.call(context, plugin, "stream.resolve", args, trace?.pluginEvents())
            }
            MusicSourceProtocol.stream(stream)
            stream.put("_klangCacheKey", sourceAudioKey(key, stream))
            synchronized(this) { rejected.remove(identity) }
            PreparedStream(JSONObject(stream.toString()), stream.optLong("expiresAt", System.currentTimeMillis() + 60_000))
        }
        // Always sync the resolved adaptive video URL and available qualities on both cache hits and misses.
        val optionalVideo = MusicSourceProtocol.optionalVideoStream(result)
        if (optionalVideo != null) videoStreams[identity] = optionalVideo else videoStreams.remove(identity)
        if (isEpisode) {
            val parsedQualities = result.optJSONArray("qualities")?.let { arr ->
                (0 until arr.length()).mapNotNull { idx ->
                    val q = arr.optJSONObject(idx) ?: return@mapNotNull null
                    val id = q.optString("id").takeIf(String::isNotBlank) ?: return@mapNotNull null
                    val label = q.optString("label").ifBlank { id }
                    VideoQualityOption(id, label, q.optInt("height"), q.optBoolean("audioOnly"))
                }
            }.orEmpty()
            if (parsedQualities.isNotEmpty()) {
                val selected = result.optString("selectedQuality").ifBlank { quality ?: "auto" }
                mutableQualities.value = mutableQualities.value + (identity to (selected to parsedQualities))
            }
        }
        withContext(Dispatchers.IO) {
            store.rememberPlayback(identity, result.optString("_klangCacheKey"), key, plugin.manifest.version,
                result.optJSONObject("recordingMetadata"))
        }
        if (!contactedPlugin) trace?.mark("Reuse a resolved or in-flight stream")
        if (trace != null) result.optString("format").takeIf { it.matches(Regex("(?:AAC|Opus|OPUS|FLAC)(?: · [0-9]{1,4} kbps)?")) }
            ?.let { trace.mark("Stream format", it) }
        if (playback) playbackFailure = null
        return JSONObject(result.toString())
    }
    fun prepare(group: PreparationTarget, ids: List<String>) {
        val limit = if (group == PreparationTarget.QUEUE) 2 else 3
        preparation.replace(group, ids.asSequence().filter { it.startsWith("klang-source:") }.distinct().take(limit).toList())
    }
    fun buffering(value: Boolean, current: String? = null) {
        preparation.pause(value, keep = current)
        if (value) SourceAudioCache.get(context).cancelPreparation()
    }
    @Synchronized fun reject(identity: String) {
        rejected.add(identity)
        videoStreams.remove(identity)
        requests.invalidate("$identity|")
    }
    @Synchronized fun observeAccount(id: String, account: JSONObject) {
        val previous = accounts[id]?.second
        if (previous != null && (previous.optString("revision") != account.optString("revision") ||
                previous.optString("playbackRevision") != account.optString("playbackRevision"))) {
            requests.invalidate(); videoStreams.clear(); preparation.reset(); rejected.clear()
            SourceAudioCache.get(context).invalidate()
        }
        accounts[id] = System.currentTimeMillis() to JSONObject(account.toString())
    }
    @Synchronized fun invalidate() {
        requests.invalidate(); videoStreams.clear(); preparation.reset(); accounts.clear(); rejected.clear(); installed = null; playbackFailure = null
        SourceAudioCache.get(context).invalidate()
    }
    companion object {
        private var instance: SourceStreams? = null
        @Synchronized fun get(context: Context) = instance ?: SourceStreams(context.applicationContext).also { instance = it }
    }
}

/** Expiry margins prevent a prepared URL from expiring during stream startup. */
internal class StreamCache<T>(private val capacity: Int) {
    private val entries = LinkedHashMap<String, Pair<Long, T>>(capacity, .75f, true)
    @Synchronized fun get(key: String, now: Long): T? {
        val entry = entries[key] ?: return null
        if (entry.first <= now + 30_000) { entries.remove(key); return null }
        return entry.second
    }
    @Synchronized fun put(key: String, value: T, expiresAt: Long) {
        entries[key] = expiresAt to value
        while (entries.size > capacity) entries.remove(entries.keys.first())
    }
    @Synchronized fun clear() = entries.clear()
    @Synchronized fun removePrefix(prefix: String) { entries.keys.removeAll { it.startsWith(prefix) } }
}

/** Signed URLs never become on-disk cache keys. A stable encoding ID permits safe URL refreshes. */
internal fun sourceAudioKey(scope: String, stream: JSONObject): String {
    val identity = stream.optString("cacheKey").takeIf { it.isNotBlank() && it != "null" && it.length <= 1024 }
        ?: stream.getString("url")
    return MessageDigest.getInstance("SHA-256").digest("$scope|$identity".toByteArray())
        .joinToString("") { "%02x".format(it) }
}
