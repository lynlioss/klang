@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package app.lynli.klang.playback

import android.content.Context
import android.net.Uri
import androidx.media3.datasource.*
import app.lynli.klang.plugins.*
import kotlinx.coroutines.runBlocking
import java.io.IOException

/** The cache opens the logical song URI. Only a hole needs a signed URL or a provider call. */
internal fun musicSourceDataSource(
    context: Context,
    playback: Boolean = true,
    httpFactory: DataSource.Factory = DefaultHttpDataSource.Factory()
        .setConnectTimeoutMs(8_000).setReadTimeoutMs(10_000),
): DataSource.Factory {
    val store = SourceMediaStore.get(context)
    val streams = SourceStreams.get(context)
    val diagnostics = PlaybackDiagnostics.get(context)
    val network = DefaultDataSource.Factory(context, httpFactory)
    return DataSource.Factory {
        object : DataSource {
            private var source: DataSource? = null
            private val listeners = mutableListOf<TransferListener>()
            private var previousIdentity: String? = null
            private var previousKey: String? = null
            private var trace: PlaybackAttempt? = null

            override fun addTransferListener(listener: TransferListener) {
                listeners += listener
                source?.addTransferListener(listener)
            }

            private fun open(factory: DataSource.Factory, spec: DataSpec): Long {
                val reader = factory.createDataSource()
                listeners.forEach(reader::addTransferListener)
                source = reader
                return reader.open(spec)
            }

            override fun open(spec: DataSpec): Long {
                val identity = spec.uri.toString()
                val attempt = if (playback) diagnostics.loading(identity) else null
                trace = attempt
                if (spec.uri.scheme == "klang-source-video") {
                    val logicalId = identity.replaceFirst("klang-source-video://", "klang-source://")
                    val http = network.createDataSource()
                    listeners.forEach(http::addTransferListener)
                    source = http
                    return openResolvedStream(resolve = { refresh ->
                        if (refresh) streams.reject(logicalId)
                        val resolved = (if (!refresh) streams.resolvedVideo(logicalId) else null) ?: run {
                            val json = runBlocking { streams.resolve(logicalId, playback, null) }
                            MusicSourceProtocol.optionalVideoStream(json)
                                ?: throw IOException("Video stream is no longer available.")
                        }
                        spec.withUri(Uri.parse(resolved.first)).withAdditionalHeaders(resolved.second)
                    }, open = { resolvedSpec ->
                        http.open(resolvedSpec)
                    }, close = http::close)
                }
                if (spec.uri.scheme != "klang-source") return attempt.measure("Open media") { open(network, spec) }
                val local = attempt.measure("Look for downloaded audio") {
                    store.ensureDeviceLibrary()
                    store.offlineUri(identity)
                }
                if (local != null) return attempt.measure("Open downloaded audio") { open(network, spec.withUri(local)) }
                val cache = SourceAudioCache.get(context)
                fun resolve(refresh: Boolean, resolving: PlaybackAttempt? = attempt): org.json.JSONObject {
                    if (refresh) {
                        resolving?.mark("Refresh rejected stream URL")
                        streams.reject(identity)
                    }
                    return try {
                        resolving.measure("Resolve stream address") { runBlocking { streams.resolve(identity, playback, resolving) } }
                    }
                    catch (e: IOException) { throw e }
                    catch (e: InterruptedException) {
                        Thread.currentThread().interrupt()
                        throw java.io.InterruptedIOException("Source playback was interrupted.")
                    }
                    catch (e: Exception) { throw IOException(e.message ?: "Couldn't resolve this song", e) }
                }
                try {
                    val saved = attempt.measure("Check audio cache") {
                        val quality = if (store.isEpisode(identity)) streams.preferredVideoQuality else null
                        store.playbackCacheKey(identity, quality)?.takeIf(cache::hasBytes)
                    }
                    if (attempt != null) {
                        val coverage = cache.coverage(saved)
                        attempt.markOnce("Audio cache", when {
                            coverage.complete -> "Complete · ${coverage.bytes} bytes"
                            coverage.bytes > 0 -> "Partial · ${coverage.bytes} bytes"
                            else -> "Empty"
                        })
                    }
                    var initial = if (saved == null) resolve(false) else null
                    val key = initial?.getString("_klangCacheKey") ?: requireNotNull(saved)
                    if (previousIdentity == identity) requireSameEncoding(previousKey, key)
                    previousIdentity = identity
                    previousKey = key
                    cache.register(identity, key)
                    val upstream = DataSource.Factory {
                        val http = network.createDataSource()
                        object : DataSource by http {
                            private lateinit var hole: DataSpec
                            private lateinit var reader: SourceRangeReader

                            private fun openRange(range: DataSpec, resolving: PlaybackAttempt?): Long =
                                openResolvedStream(resolve = { refresh ->
                                    val result = initial?.takeUnless { refresh } ?: resolve(refresh, resolving)
                                    initial = null
                                    requireSameEncoding(key, result.getString("_klangCacheKey"))
                                    val (url, headers) = MusicSourceProtocol.stream(result)
                                    range.withUri(Uri.parse(url)).withAdditionalHeaders(headers)
                                }, open = { resolved ->
                                    val opened = resolving.measure("Open HTTP audio stream") { http.open(resolved) }
                                    sourceRangeLength(resolved.position, resolved.length, opened, http.responseHeaders)
                                }, close = http::close)

                            override fun open(dataSpec: DataSpec): Long {
                                hole = dataSpec
                                val length = openRange(hole, diagnostics.active(identity).takeIf { playback })
                                reader = SourceRangeReader(length, resume = playback)
                                return length
                            }

                            override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                                reader.read(length, { http.read(buffer, offset, it) }) { consumed, error ->
                                    val resumed = hole.subrange(consumed)
                                    val recoveryTrace = diagnostics.interruption(identity)
                                    recoveryTrace?.mark("Resume HTTP audio at byte ${resumed.position}", playbackIoDetail(error))
                                    http.close()
                                    openRange(resumed, recoveryTrace)
                                }

                            // CacheDataSource persists redirected URIs. Never write signed URLs to disk.
                            override fun getUri(): Uri = spec.uri
                        }
                    }
                    return open(cache.factory(upstream), spec.buildUpon().setKey(key).build())
                } catch (e: IOException) { throw e }
                catch (e: Exception) { throw IOException(e.message ?: "Couldn't open this song", e) }
            }
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                val bytes = requireNotNull(source).read(buffer, offset, length)
                if (bytes > 0) {
                    trace?.markOnce("First media bytes read")
                    trace = null
                }
                return bytes
            }
            override fun getUri(): Uri? = source?.uri
            override fun getResponseHeaders(): Map<String, List<String>> = source?.responseHeaders.orEmpty()
            override fun close() { val opened = source; source = null; trace = null; opened?.close() }
        }
    }
}

internal class SourceEncodingChanged : IOException("The recording format changed. Reopen the song at its playback time.")
internal fun requireSameEncoding(expected: String?, actual: String) {
    if (expected != null && expected != actual) throw SourceEncodingChanged()
}

/** A rejected/expired URL is refreshed once at the same byte position, including after a seek. */
internal fun <T> openResolvedStream(resolve: (Boolean) -> T, open: (T) -> Long, close: () -> Unit,
    refreshable: (IOException) -> Boolean = { it is HttpDataSource.InvalidResponseCodeException && sourceResponseNeedsRefresh(it.responseCode) }): Long {
    try { return open(resolve(false)) }
    catch (error: IOException) {
        if (!refreshable(error)) throw error
        close()
        return open(resolve(true))
    }
}

internal fun sourceResponseNeedsRefresh(code: Int): Boolean = code in setOf(401, 403, 404, 410, 416)
