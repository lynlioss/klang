package app.lynli.klang.plugins

import kotlinx.coroutines.*

internal enum class PreparationTarget { SEARCH, COLLECTION, LIBRARY_COLLECTION, QUEUE, DISCOVER_WEEKLY, RELEASE_RADAR }

/** Prepares the current targets only. A foreground load keeps any work already started for its own song. */
internal class StreamPreparation(
    private val scope: CoroutineScope,
    private val prepare: suspend (String) -> Long,
    private val concurrency: Int = 3,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val targets = mutableMapOf<PreparationTarget, List<String>>()
    private val active = mutableMapOf<String, Job>()
    private val readyUntil = LinkedHashMap<String, Long>()
    private val foreground = mutableMapOf<String, Int>()
    private var buffering = false
    private var current: String? = null

    @Synchronized fun replace(group: PreparationTarget, ids: List<String>) {
        if (ids.isEmpty()) targets.remove(group) else targets[group] = ids
        reconcile()
    }

    @Synchronized fun pause(value: Boolean, keep: String? = null) {
        buffering = value
        current = if (value) keep else null
        reconcile()
    }

    suspend fun <T> prioritize(id: String, block: suspend () -> T): T {
        synchronized(this) {
            foreground[id] = foreground.getOrDefault(id, 0) + 1
            reconcile()
        }
        try { return block() }
        finally {
            synchronized(this) {
                val remaining = foreground.getValue(id) - 1
                if (remaining == 0) foreground.remove(id) else foreground[id] = remaining
                reconcile()
            }
        }
    }

    @Synchronized fun reset() {
        readyUntil.clear()
        val jobs = active.values.toList()
        active.clear()
        jobs.forEach { it.cancel() }
    }

    private fun reconcile() {
        readyUntil.entries.removeAll { it.value <= now() }
        val restricted = buffering || foreground.isNotEmpty()
        val desired = if (restricted) {
            active.keys.filter { it == current || it in foreground }
        } else {
            preparationOrder(targets).filter { it !in readyUntil }.take(concurrency)
        }
        for (id in active.keys.toList()) {
            if (id !in desired) active.remove(id)?.cancel()
        }
        if (restricted) return

        for (id in desired) {
            if (id in active || id in readyUntil || active.size >= concurrency) continue
            var until = 0L
            val job = scope.launch(start = CoroutineStart.LAZY) {
                try { until = withTimeout(35_000) { prepare(id) } }
                catch (error: CancellationException) {
                    currentCoroutineContext().ensureActive()
                    until = now() + RETRY_MS
                } catch (_: Exception) {
                    until = now() + RETRY_MS
                }
            }
            active[id] = job
            job.invokeOnCompletion { failure ->
                synchronized(this) {
                    if (active[id] === job) {
                        active.remove(id)
                        if (scope.isActive) {
                            if (failure == null) {
                                val time = now()
                                readyUntil[id] = if (until > time) until else time + RETRY_MS
                                if (readyUntil.size > 128) readyUntil.remove(readyUntil.keys.first())
                            }
                            if (failure !is CancellationException) reconcile()
                        }
                    }
                }
            }
            job.start()
        }
    }

    private companion object { const val RETRY_MS = 30_000L }
}

internal fun preparationOrder(targets: Map<PreparationTarget, List<String>>): List<String> {
    val search = targets[PreparationTarget.SEARCH].orEmpty()
    val collection = targets[PreparationTarget.COLLECTION] ?: targets[PreparationTarget.LIBRARY_COLLECTION].orEmpty()
    val weekly = targets[PreparationTarget.DISCOVER_WEEKLY].orEmpty()
    val radar = targets[PreparationTarget.RELEASE_RADAR].orEmpty()
    return buildList {
        (search.firstOrNull() ?: collection.firstOrNull())?.let(::add)
        addAll(targets[PreparationTarget.QUEUE].orEmpty())
        addAll(search)
        addAll(collection)
        repeat(maxOf(weekly.size, radar.size)) { index ->
            weekly.getOrNull(index)?.let(::add)
            radar.getOrNull(index)?.let(::add)
        }
    }.distinct()
}
