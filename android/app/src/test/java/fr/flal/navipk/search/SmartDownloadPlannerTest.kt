package fr.flal.navipk.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartDownloadPlannerTest {
    private val now = 1_000_000_000_000L
    private val rules = SmartDownloadPlanner.Rules(
        maxBytes = 25, maxSongs = 10, includeRecent = true, includeFrequent = true, minPlays = 5, autoCleanup = true
    )
    private fun song(id: String, plays: Int) = SmartDownloadPlanner.Candidate(id, plays, now - 10 * 86_400_000L, 10)
    private val history = listOf(song("a", 35), song("b", 22), song("c", 3), song("d", 1))

    @Test fun picksStrongestWithinBudget() {
        val plan = SmartDownloadPlanner.plan(history, emptyList(), emptySet(), emptySet(), rules, now)
        assertEquals(listOf("a", "b"), plan.download)
        assertTrue(plan.remove.isEmpty())
    }

    @Test fun skipsManualDownloads() {
        val plan = SmartDownloadPlanner.plan(history, emptyList(), setOf("a"), emptySet(), rules, now)
        assertEquals(listOf("b"), plan.download)
    }

    @Test fun removesOnlyWhenRoomIsNeeded() {
        val old = listOf(SmartDownloadPlanner.Existing("d", 10))
        val plan = SmartDownloadPlanner.plan(history, old, emptySet(), emptySet(), rules, now)
        assertEquals(listOf("d"), plan.remove)
        val roomy = SmartDownloadPlanner.plan(history, old, emptySet(), emptySet(), rules.copy(maxBytes = 100), now)
        assertTrue(roomy.remove.isEmpty())
    }

    @Test fun protectedAndNoCleanupFilesStay() {
        val old = listOf(SmartDownloadPlanner.Existing("d", 10))
        val playing = SmartDownloadPlanner.plan(history, old, emptySet(), setOf("d"), rules, now)
        assertTrue(playing.remove.isEmpty())
        assertEquals(listOf("a"), playing.download)
        val keep = SmartDownloadPlanner.plan(history, old, emptySet(), emptySet(), rules.copy(autoCleanup = false), now)
        assertTrue(keep.remove.isEmpty())
    }
}
