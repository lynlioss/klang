@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package app.lynli.klang.playback

import android.content.Context
import android.net.Uri
import androidx.media3.datasource.*
import app.lynli.klang.plugins.*
import kotlinx.coroutines.runBlocking
import java.io.IOException

/** The cache opens the logical song URI. Only a hole needs a signed URL or a provider call. */
internal fun musicSourceDataSource(context: Context, playback: Boolean = true): DataSource.Factory {
    val store = SourceMediaStore.get(context)
    val streams = SourceStreams.get(context)
    val network = DefaultDataSource.Factory(context, DefaultHttpDataSource.Factory()
        .setConnectTimeoutMs(8_000).setReadTimeoutMs(10_000))
    return DataSource.Factory {
        object : DataSource {
            private var source: DataSource? = null
            private val listeners = mutableListOf<TransferListener>()
            private var previousIdentity: String? = null
            private var previousKey: String? = null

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
                if (spec.uri.scheme != "klang-source") return open(network, spec)
                val identity = spec.uri.toString()
                store.ensureDeviceLibrary()
                store.offlineUri(identity)?.let { return open(network, spec.withUri(it)) }
                val cache = SourceAudioCache.get(context)
                fun resolve(refresh: Boolean): org.json.JSONObject {
                    if (refresh) streams.reject(identity)
                    return try { runBlocking { streams.resolve(identity, playback) } }
                    catch (e: IOException) { throw e }
                    catch (e: InterruptedException) {
                        Thread.currentThread().interrupt()
                        throw java.io.InterruptedIOException("Source playback was interrupted.")
                    }
                    catch (e: Exception) { throw IOException(e.message ?: "Couldn't resolve this song", e) }
                }
                try {
                    val saved = store.playbackCacheKey(identity)
                    var initial = if (saved == null || !cache.hasBytes(saved)) resolve(false) else null
                    val key = initial?.getString("_klangCacheKey") ?: requireNotNull(saved)
                    if (previousIdentity == identity) requireSameEncoding(previousKey, key)
                    previousIdentity = identity
                    previousKey = key
                    cache.register(identity, key)
                    val upstream = DataSource.Factory {
                        val http = network.createDataSource()
                        object : DataSource by http {
                            override fun open(hole: DataSpec): Long = openResolvedStream(resolve = { refresh ->
                                val result = initial?.takeUnless { refresh } ?: resolve(refresh)
                                initial = null
                                requireSameEncoding(key, result.getString("_klangCacheKey"))
                                val (url, headers) = MusicSourceProtocol.stream(result)
                                hole.withUri(Uri.parse(url)).withAdditionalHeaders(headers)
                            }, open = http::open, close = http::close)

                            // CacheDataSource persists redirected URIs. Never write signed URLs to disk.
                            override fun getUri(): Uri = spec.uri
                        }
                    }
                    return open(cache.factory(upstream), spec.buildUpon().setKey(key).build())
                } catch (e: IOException) { throw e }
                catch (e: Exception) { throw IOException(e.message ?: "Couldn't open this song", e) }
            }
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = requireNotNull(source).read(buffer, offset, length)
            override fun getUri(): Uri? = source?.uri
            override fun getResponseHeaders(): Map<String, List<String>> = source?.responseHeaders.orEmpty()
            override fun close() { val opened = source; source = null; opened?.close() }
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

internal fun sourceResponseNeedsRefresh(code: Int): Boolean = code in setOf(401, 403, 404, 410)
