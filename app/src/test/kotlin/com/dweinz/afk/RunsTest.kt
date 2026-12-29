package com.dweinz.afk

import java.nio.file.Files
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RunsTest {
    private fun run(level: Int, weeds: Int = 0, endedAt: Long = 0) = RunRecord(
        endedAt = endedAt,
        level = level,
        weedsCleared = weeds,
        goldEarned = 0.0,
        goldSpent = 0.0,
        refreshes = 0,
        autoPicks = 0,
        upgrades = mapOf(Upgrade.Hoe to 1),
    )

    @Test
    fun runKeepsItsTotals() {
        // Level 1 pays 2 gold for each of its 5 weeds.
        val cleared = generateSequence(Game()) { it.step(NoCrits) }.first { it.offer != null }
        assertEquals(5, cleared.weedsCleared)
        assertEquals(10.0, cleared.goldEarned, 0.0)

        val refreshed = cleared.refresh()
        assertEquals(10.0, refreshed.goldSpent, 0.0)
        assertEquals(10.0, refreshed.goldEarned, 0.0)

        val timedOut = generateSequence(refreshed) { it.step(NoCrits) }.first { it.level == 2 }
        assertEquals(1, timedOut.autoPicks)
        assertEquals(1, timedOut.refreshes)
        assertEquals(5, timedOut.weedsCleared)
        assertEquals(10.0, timedOut.goldSpent, 0.0)

        val picked = refreshed.pick(refreshed.offer!!.cards.last())
        assertEquals(0, picked.autoPicks)
        assertEquals(10.0, picked.goldEarned, 0.0)
    }

    @Test
    fun goldSpentIsWholeDespiteFractionalIncome() {
        // Income of 0.1 gold a step, with a refresh of 5 gold early on, leaves drift in earned minus gold.
        var earned = 0.0
        var gold = 0.0
        repeat(1000) { i ->
            earned += 0.1
            gold += 0.1
            if (i == 50) gold -= 5.0
        }
        assertEquals(5.0, Game(gold = gold, goldEarned = earned).goldSpent, 0.0)
    }

    @Test
    fun recordHoldsTheRun() {
        val game = Game(
            level = 4,
            gold = 7.5,
            upgrades = mapOf(Upgrade.Hoe to 2, Upgrade.Rake to 1, Upgrade.Clover to 0),
            refreshes = 2,
            weedsCleared = 21,
            goldEarned = 32.5,
            autoPicks = 1,
        )
        val record = game.toRecord(endedAt = 99)
        assertEquals(RunRecord(99, 4, 21, 32.5, 25.0, 2, 1, mapOf(Upgrade.Hoe to 2, Upgrade.Rake to 1)), record)
        assertEquals(7.5, record.goldLeft, 0.0)
    }

    @Test
    fun highscoresRankByLevelThenWeedsThenAge() {
        val runs = listOf(run(3, endedAt = 1), run(5, 30, 2), run(5, 31, 3), run(3, endedAt = 0), run(1, endedAt = 4))
        assertEquals(listOf(3L, 2L, 0L, 1L, 4L), highscores(runs).map { it.endedAt })
        assertEquals(10, highscores(List(15) { run(it + 1) }).size)
        assertEquals(15, highscores(List(15) { run(it + 1) }).first().level)
    }

    @Test
    fun encodingRoundTrips() {
        val record = RunRecord(1_700_000_000_000, 12, 140, 812.4, 507.5, 7, 3, mapOf(Upgrade.Hoe to 4, Upgrade.Sundial to 2))
        assertEquals(record, decodeRun(encodeRun(record)))
        val bare = record.copy(upgrades = emptyMap())
        assertEquals(bare, decodeRun(encodeRun(bare)))
    }

    @Test
    fun unreadableLinesAreSkipped() {
        assertNull(decodeRun(""))
        assertNull(decodeRun("garbage"))
        assertNull(decodeRun("2;1;1;1;1;1;1;1;Hoe=1"))
        assertNull(decodeRun("1;x;1;1;1;1;1;1;Hoe=1"))
        assertNull(decodeRun("1;1;1;1;1;1;1;1;Hoe=x"))
        // An upgrade that no longer exists doesn't spoil the run.
        assertEquals(mapOf(Upgrade.Hoe to 1), decodeRun("1;1;1;1;1;1;1;1;Hoe=1,Shovel=3")?.upgrades)
    }

    @Test
    fun fileStoreKeepsRunsInOrder() {
        val file = Files.createTempDirectory("runs").resolve("sub/runs.txt").toFile()
        assertEquals(emptyList<RunRecord>(), FileRunStore(file).load())
        FileRunStore(file).add(run(2, endedAt = 1))
        FileRunStore(file).add(run(5, endedAt = 2))
        file.appendText("broken line\n")
        assertEquals(listOf(run(2, endedAt = 1), run(5, endedAt = 2)), FileRunStore(file).load())
    }

    @Test
    fun unwritableFileDoesNotStopTheGame() {
        // A folder where the file should be can be neither read nor appended to.
        val file = Files.createTempDirectory("runs").resolve("runs.txt").toFile().apply { mkdirs() }
        val viewModel = GameViewModel(store = FileRunStore(file))
        while (!viewModel.game.isOver) viewModel.step()
        assertEquals(1, viewModel.runs.size)
        assertEquals(emptyList<RunRecord>(), FileRunStore(file).load())
    }

    @Test
    fun viewModelRecordsEachRunOnce() {
        val store = MemoryRunStore(listOf(run(9)))
        val viewModel = GameViewModel(store = store, clock = { 42 })
        assertEquals(1, viewModel.runs.size)
        while (!viewModel.game.isOver) viewModel.step()
        repeat(10) { viewModel.step() }
        val recorded = viewModel.game.toRecord(endedAt = 42)
        assertEquals(listOf(run(9), recorded), viewModel.runs)
        assertEquals(viewModel.runs, store.load())

        viewModel.startOver()
        assertFalse(viewModel.game.isOver)
        assertEquals(2, viewModel.runs.size)
    }

    @Test
    fun pagesGoBack() {
        val viewModel = GameViewModel()
        assertFalse(viewModel.back())
        viewModel.show(Page.Runs)
        viewModel.show(Page.RunDetail(run(3)))
        assertTrue(viewModel.back())
        assertEquals(Page.Runs, viewModel.page)
        assertTrue(viewModel.back())
        assertEquals(Page.Run, viewModel.page)
    }

    @Test
    fun unattendedRunsEndWithConsistentTotals() {
        repeat(20) { seed ->
            val random = Random(seed)
            val over = generateSequence(Game()) { it.step(random) }.first { it.isOver }
            assertTrue(over.weedsCleared >= 5)
            assertEquals(over.gold, over.goldEarned - over.goldSpent, 1e-9)
            assertEquals(over.level - 1, over.autoPicks)
        }
    }
}
