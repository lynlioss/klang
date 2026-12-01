package app.lynli.klang.plugins

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class StreamPreparationTest {
    @Test fun focusedSearchAndNextTwoQueueSongsUseTheFirstThreeSlots() {
        val targets = mapOf(
            PreparationTarget.SEARCH to listOf("first", "second", "third"),
            PreparationTarget.QUEUE to listOf("next", "skip"),
            PreparationTarget.DISCOVER_WEEKLY to listOf("weekly1", "weekly2", "weekly3"),
            PreparationTarget.RELEASE_RADAR to listOf("radar1", "radar2", "radar3"),
        )
        assertEquals(listOf("first", "next", "skip", "second", "third",
            "weekly1", "radar1", "weekly2", "radar2", "weekly3", "radar3"), preparationOrder(targets))
    }

    @Test fun tappingKeepsThatSongAndCancelsOtherWorkUntilPlaybackCanYield() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val active = linkedSetOf<String>()
        val preparation = StreamPreparation(scope, prepare = { id ->
            active += id
            try { awaitCancellation() } finally { active -= id }
        })
        try {
            preparation.replace(PreparationTarget.SEARCH, listOf("first", "second", "third"))
            assertEquals(setOf("first", "second", "third"), active)
            preparation.pause(true, keep = "second")
            preparation.replace(PreparationTarget.SEARCH, emptyList())
            preparation.replace(PreparationTarget.QUEUE, listOf("next1", "next2"))
            preparation.prioritize("second") {
                preparation.pause(false)
                assertEquals(setOf("second"), active)
            }
            assertEquals(setOf("next1", "next2"), active)
        } finally { scope.cancel() }
    }

    @Test fun leavingSearchStopsOldJobsAndKeepsReadyUrlsUntilTheyExpire() = runBlocking {
        var time = 1L
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val started = mutableListOf<String>()
        val cancelled = mutableListOf<String>()
        val preparation = StreamPreparation(scope, prepare = { id ->
            started += id
            if (id == "ready") 100L
            else try { awaitCancellation() } finally { cancelled += id }
        }, now = { time })
        try {
            preparation.replace(PreparationTarget.SEARCH, listOf("ready", "old"))
            preparation.replace(PreparationTarget.SEARCH, listOf("ready", "new"))
            assertEquals(listOf("ready", "old", "new"), started)
            assertEquals(listOf("old"), cancelled)
            time = 100L
            preparation.replace(PreparationTarget.SEARCH, listOf("ready", "new"))
            assertEquals(listOf("ready", "old", "new", "ready"), started)
            preparation.replace(PreparationTarget.SEARCH, emptyList())
            assertEquals(listOf("old", "new"), cancelled)
        } finally { scope.cancel() }
    }
}
