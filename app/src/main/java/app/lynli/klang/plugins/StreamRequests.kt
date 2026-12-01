package app.lynli.klang.plugins

import kotlinx.coroutines.*

internal data class PreparedStream<T>(val value: T, val expiresAt: Long)

/** Share one request per stream. A cancelled speculative waiter cannot cancel active playback. */
internal class StreamRequests<T>(private val scope: CoroutineScope, capacity: Int = 128,
    private val now: () -> Long = System::currentTimeMillis) {
    private class Pending<T>(val key: String, val work: Deferred<T>, var waiters: Int = 0)
    private val cache = StreamCache<T>(capacity)
    private val pending = mutableMapOf<String, Pending<T>>()

    suspend fun get(key: String, playback: Boolean = false, load: suspend () -> PreparedStream<T>): T {
        val foregroundKey = "$key|playback"
        if (playback) {
            val prefetch = synchronized(this) {
                if (foregroundKey in pending) null else pending[key]?.also { it.waiters++ }
            }
            if (prefetch != null) try {
                return await(prefetch)
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                if (e is SourceServiceException && !e.retryable) throw e
                // The provider may shed a speculative call. Retry as a real playback request.
            }
        }
        val pendingKey = if (playback) foregroundKey else key
        val request = synchronized(this) {
            cache.get(key, now())?.let { return it }
            val selected = pending[foregroundKey] ?: pending[pendingKey] ?: run {
                lateinit var created: Pending<T>
                created = Pending(pendingKey, scope.async(start = CoroutineStart.LAZY) {
                    val stream = load()
                    synchronized(this@StreamRequests) {
                        if (pending[pendingKey] === created) cache.put(key, stream.value, stream.expiresAt)
                    }
                    stream.value
                })
                pending[pendingKey] = created
                created
            }
            selected.waiters++
            selected.work.start()
            selected
        }
        return await(request)
    }

    private suspend fun await(request: Pending<T>): T {
        try { return request.work.await() }
        finally { synchronized(this) {
            if (--request.waiters == 0) {
                if (pending[request.key] === request) pending.remove(request.key)
                if (request.work.isActive) request.work.cancel()
            }
        } }
    }

    @Synchronized fun invalidate(prefix: String = "") {
        cache.removePrefix(prefix)
        val keys = pending.keys.filter { it.startsWith(prefix) }
        keys.forEach { pending.remove(it)?.work?.cancel() }
    }
}
