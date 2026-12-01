package app.lynli.klang.plugins

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class StreamRequestsTest {
    @Test fun playbackReusesACompletedPrefetch() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val requests = StreamRequests<String>(scope, now = { 0 })
            requests.get("song") { PreparedStream("prepared", 100_000) }
            assertEquals("prepared", requests.get("song", playback = true) { error("Unexpected second resolve") })
        } finally { scope.cancel() }
    }

    @Test fun cancellingPreparationDoesNotCancelPlaybackAndRepeatedPlaysUseCache() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try { withTimeout(5_000) {
            val streams = StreamRequests<String>(scope, now = { 0 })
            val opened = CompletableDeferred<Unit>()
            val response = CompletableDeferred<String>()
            var calls = 0
            val load: suspend () -> PreparedStream<String> = { calls++; opened.complete(Unit); PreparedStream(response.await(), 100_000) }
            val preparation = async(start = CoroutineStart.UNDISPATCHED) { streams.get("song", load = load) }
            opened.await()
            val playback = async(start = CoroutineStart.UNDISPATCHED) { streams.get("song", playback = true, load = load) }
            preparation.cancelAndJoin()
            assertTrue(playback.isActive)
            response.complete("audio")
            assertEquals("audio", playback.await())
            assertEquals("audio", streams.get("song") { error("Should use the prepared stream") })
            assertEquals(1, calls)
        } } finally { scope.cancel() }
    }

    @Test fun noWaitersCancelsNetworkWorkAndNextAttemptCanResolve() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try { withTimeout(5_000) {
            val streams = StreamRequests<String>(scope, now = { 0 })
            val cancelled = CompletableDeferred<Unit>()
            val caller = async(start = CoroutineStart.UNDISPATCHED) { streams.get("song") {
                try { awaitCancellation() } finally { cancelled.complete(Unit) }
            } }
            caller.cancelAndJoin(); cancelled.await()
            assertEquals("new", streams.get("song") { PreparedStream("new", 100_000) })
        } } finally { scope.cancel() }
    }

    @Test fun rejectedUrlRefreshDoesNotEvictOtherPreparedSongs() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val streams = StreamRequests<String>(scope, now = { 0 })
            streams.get("song|a") { PreparedStream("old", 100_000) }
            streams.get("other|a") { PreparedStream("other", 100_000) }
            streams.invalidate("song|")
            assertEquals("fresh", streams.get("song|a") { PreparedStream("fresh", 100_000) })
            assertEquals("other", streams.get("other|a") { error("Unrelated cache entry was evicted") })
        } finally { scope.cancel() }
    }

    @Test fun playbackRetriesAShedSpeculativeRequestAsForeground() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            supervisorScope {
                val requests = StreamRequests<String>(scope, now = { 0 })
                val gate = CompletableDeferred<Unit>()
                val speculative = async(start = CoroutineStart.UNDISPATCHED) {
                    requests.get("song") {
                        gate.await()
                        throw SourceServiceException("Busy", retryable = true)
                    }
                }
                val foreground = async(start = CoroutineStart.UNDISPATCHED) {
                    requests.get("song", playback = true) { PreparedStream("foreground", 100_000) }
                }
                gate.complete(Unit)
                assertEquals("foreground", foreground.await())
                assertTrue(runCatching { speculative.await() }.exceptionOrNull() is SourceServiceException)
            }
        } finally { scope.cancel() }
    }
}
