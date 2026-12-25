package com.dweinz.afk

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameTest {
    private fun Game.steps(random: Random = Random) = generateSequence(this) { it.step(random) }.take(100_000)

    private fun Game.stepUntil(done: (Game) -> Boolean): Game = steps().first(done)

    /** Level 1 has just been cleared. */
    private fun offering(vararg cards: Upgrade, gold: Double = 10.0, owned: Game = Game()) =
        owned.copy(gold = gold, weeds = emptyList(), stepsLeft = 130, offer = Offer(cards.toList()))

    private val someOffer = offering(Upgrade.Plant, Upgrade.Hoe, Upgrade.Sundial)

    @Test
    fun newRun() {
        val game = Game()
        assertEquals(1, game.level)
        assertEquals(0.0, game.gold, 0.0)
        assertEquals(listOf(1, 0, 0, 0, 0, 0), Upgrade.entries.map { game.upgradeLevel(it) })
        assertEquals(List(5) { 10.0 }, game.weeds)
        assertEquals(30 * STEPS_PER_SECOND, game.stepsLeft)
        assertNull(game.offer)

        val stepped = game.step()
        assertEquals(9.7, stepped.weeds.first(), 1e-9)
        assertEquals(List(4) { 10.0 }, stepped.weeds.drop(1))
    }

    @Test
    fun steppingClearsAWeedForGold() {
        val game = Game().stepUntil { it.weeds.size < 5 }
        assertEquals(4, game.weeds.size)
        assertEquals(2.0, game.gold, 0.0)
        // 10 health at 0.3 per step, and the excess does not carry over.
        assertEquals(300 - 34, game.stepsLeft)
        assertEquals(10.0, game.weeds.first(), 0.0)
    }

    @Test
    fun unattendedRunReachesLevel2AndEventuallyEnds() {
        repeat(50) { seed ->
            val run = Game().steps(Random(seed)).takeWhile { !it.isOver }.toList()
            val level2 = run.first { it.level == 2 }
            assertEquals(6, level2.weeds.size)
            assertEquals(10.0, level2.gold, 0.0)

            val over = run.last().step()
            assertTrue(over.isOver)
            assertTrue(over.level > 2)
            assertTrue(over.weeds.isNotEmpty())
            assertEquals(over, over.step())
            val rich = over.copy(gold = 1000.0)
            assertEquals(rich, rich.refresh())
            Upgrade.entries.forEach { assertEquals(rich, rich.pick(it)) }
        }
    }

    @Test
    fun level2WeedsAreTougherAndPayMore() {
        val level2 = Game(level = 2)
        assertEquals(13.0, level2.weeds.first(), 1e-9)
        assertEquals(3.0, level2.stepUntil { it.weeds.size < 6 }.gold, 0.0)
    }

    @Test
    fun clearingTheLastWeedStartsAnOffer() {
        val seen = mutableSetOf<Upgrade>()
        listOf(1, 100).forEach { stepsLeft ->
            repeat(50) { seed ->
                val before = Game(weeds = listOf(0.1), stepsLeft = stepsLeft)
                val game = before.step(Random(seed))
                val offer = game.offer!!
                assertEquals(3, offer.cards.toSet().size)
                assertEquals(3, offer.cards.size)
                assertEquals(before.copy(gold = 2.0, weeds = emptyList(), offer = Offer(offer.cards)), game)
                assertFalse(game.isOver)
                seen += offer.cards
            }
        }
        assertEquals(Upgrade.entries.toSet(), seen)
    }

    @Test
    fun onlyTheCountdownMovesDuringAnOffer() {
        val start = offering(Upgrade.Plant, Upgrade.Hoe, Upgrade.Sundial, owned = Game().raised(Upgrade.Plant))
        val steps = start.steps().take(100).toList()
        steps.forEachIndexed { i, game ->
            assertEquals(start.copy(offer = start.offer!!.copy(stepsLeft = 100 - i)), game)
        }
        // After 99 steps the offer is still there; the 100th picks the first card.
        assertEquals(start.pick(Upgrade.Plant), steps.last().step())
        assertEquals(2, steps.last().step().level)
    }

    @Test
    fun pickingRaisesOneUpgradeAndStartsTheNextLevel() {
        assertEquals(
            Game(level = 2, gold = 10.0, upgrades = mapOf(Upgrade.Hoe to 2)),
            someOffer.pick(Upgrade.Hoe),
        )
        val sundial = someOffer.pick(Upgrade.Sundial)
        assertEquals(mapOf(Upgrade.Hoe to 1, Upgrade.Sundial to 1), sundial.upgrades)
        assertEquals(35 * STEPS_PER_SECOND, sundial.stepsLeft)
        assertEquals(List(6) { 13.0 }, sundial.weeds)

        assertEquals(someOffer, someOffer.pick(Upgrade.Gloves))
        assertEquals(Game(), Game().pick(Upgrade.Hoe))
    }

    @Test
    fun refreshDealsTheOtherCardsForARisingPrice() {
        var game = offering(Upgrade.Plant, Upgrade.Hoe, Upgrade.Sundial).step()
        listOf(10.0, 15.0, 22.0, 33.0).forEach { price ->
            assertEquals(price, game.refreshPrice, 0.0)
            val before = game
            game = game.refresh()
            assertEquals(before.gold - price, game.gold, 0.0)
            assertEquals(3, game.offer!!.cards.size)
            assertEquals(Upgrade.entries.toSet() - before.offer!!.cards.toSet(), game.offer!!.cards.toSet())
            assertEquals(10 * STEPS_PER_SECOND, game.offer!!.stepsLeft)
            assertEquals(before.upgrades, game.upgrades)
            // The next use is in another offer.
            game = game.pick(game.offer!!.cards.first())
            assertEquals(game, game.refresh())
            game = game.copy(weeds = listOf(0.1), gold = 100.0).step().step()
        }

        val poor = someOffer.copy(gold = 9.99)
        assertFalse(poor.canRefresh)
        assertEquals(poor, poor.refresh())
    }

    @Test
    fun eachUpgradeHasItsEffect() {
        fun assertDamage(first: Double, others: Double, game: Game) {
            val damage = game.weeds.zip(game.step().weeds) { before, after -> (before - after) * STEPS_PER_SECOND }
            assertEquals(5, damage.size)
            assertEquals(first, damage.first(), 1e-9)
            damage.drop(1).forEach { assertEquals(others, it, 1e-9) }
        }
        val new = Game()
        assertDamage(5.0, 0.0, new.raised(Upgrade.Hoe))
        assertDamage(3.5, 0.5, new.raised(Upgrade.WeedKiller))
        assertDamage(3.6, 0.0, new.raised(Upgrade.Gloves))
        assertDamage(4.2, 0.6, new.raised(Upgrade.Gloves).raised(Upgrade.WeedKiller))

        assertEquals(0.05, new.raised(Upgrade.Plant).step().gold, 1e-9)
        assertEquals(0.05, new.raised(Upgrade.Plant).raised(Upgrade.Stall).step().gold, 1e-9)
        val almostCleared = new.copy(weeds = listOf(0.1, 10.0))
        assertEquals(2.0, almostCleared.step().gold, 1e-9)
        assertEquals(2.4, almostCleared.raised(Upgrade.Stall).step().gold, 1e-9)

        assertEquals(400, Game(upgrades = mapOf(Upgrade.Sundial to 2)).stepsLeft)
    }

    @Test
    fun statsOfNewRun() {
        assertEquals(listOf(3.0, 0.0, 0.0, 0.0, 0.0, 30.0), Upgrade.entries.map { Game().stat(it) })
    }

    @Test
    fun cardsShowTheStatBeforeAndAfterPicking() {
        val owned = Upgrade.entries.fold(Game()) { game, upgrade -> game.raised(upgrade) }
        listOf(Game(), Game().raised(Upgrade.Gloves), owned).forEach { start ->
            Upgrade.entries.forEach { upgrade ->
                val offer = offering(upgrade, owned = start)
                val after = offer.pick(upgrade)
                assertEquals(start.stat(upgrade), offer.stat(upgrade), 0.0)
                assertEquals(after.stat(upgrade), offer.raised(upgrade).stat(upgrade), 0.0)
                assertNotEquals(offer.stat(upgrade), after.stat(upgrade), 0.01)
            }
        }
        assertEquals(6.0, Game().raised(Upgrade.Gloves).raised(Upgrade.Hoe).stat(Upgrade.Hoe), 1e-9)
    }

    @Test
    fun numbersHaveAtMostOneDecimal() {
        assertEquals(
            listOf("0", "3", "3.6", "0.5", "120"),
            listOf(0.0, 3.0, 3 * 1.2, 0.5, 120.0).map(::formatNumber),
        )
    }

    @Test
    fun startingOverResetsEverything() {
        val viewModel = GameViewModel()
        while (viewModel.game.offer == null) viewModel.step()
        viewModel.refresh()
        assertEquals(15.0, viewModel.game.refreshPrice, 0.0)
        while (!viewModel.game.isOver) viewModel.step()
        assertTrue(viewModel.game.gold > 0)
        assertNotEquals(Game().upgrades, viewModel.game.upgrades)

        viewModel.startOver()
        assertEquals(Game(), viewModel.game)
        assertEquals(10.0, viewModel.game.refreshPrice, 0.0)
    }
}
