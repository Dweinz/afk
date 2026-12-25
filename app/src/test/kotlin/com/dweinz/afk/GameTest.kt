package com.dweinz.afk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GameTest {
    private fun Game.stepUntil(done: (Game) -> Boolean): Game =
        generateSequence(this) { it.step() }.take(10_000).first(done)

    @Test
    fun newRun() {
        val game = Game()
        assertEquals(1, game.level)
        assertEquals(0.0, game.gold, 0.0)
        Upgrade.entries.forEach { assertEquals(0, game.upgradeLevel(it)) }
        assertEquals(List(5) { 10.0 }, game.weeds)
        assertEquals(30 * STEPS_PER_SECOND, game.stepsLeft)
    }

    @Test
    fun steppingClearsAWeedForGold() {
        val game = Game().stepUntil { it.weeds.size < 5 }
        assertEquals(4, game.weeds.size)
        assertEquals(2.0, game.gold, 0.0)
        // 10 health at 0.3 per step, and the excess does not carry over.
        assertEquals(STEPS_PER_LEVEL - 34, game.stepsLeft)
        assertEquals(10.0, game.weeds.first(), 0.0)
    }

    @Test
    fun runWithoutPurchasesReachesLevel2AndEventuallyEnds() {
        val level2 = Game().stepUntil { it.level == 2 }
        assertEquals(6, level2.weeds.size)
        assertEquals(STEPS_PER_LEVEL, level2.stepsLeft)
        assertEquals(10.0, level2.gold, 0.0)

        val over = level2.stepUntil { it.isOver }
        assertEquals(3, over.level)
        assertTrue(over.weeds.isNotEmpty())
        assertEquals(over, over.step())
        val rich = over.copy(gold = 1000.0)
        Upgrade.entries.forEach { assertEquals(rich, rich.buy(it)) }
    }

    @Test
    fun level2WeedsAreTougherAndPayMore() {
        val level2 = Game(level = 2)
        assertEquals(13.0, level2.weeds.first(), 1e-9)
        assertEquals(3.0, level2.stepUntil { it.weeds.size < 6 }.gold, 0.0)
    }

    @Test
    fun clearingTheLastWeedOnTheFinalStepWins() {
        val game = Game(weeds = listOf(0.1), stepsLeft = 1).step()
        assertEquals(Game(level = 2, gold = 2.0), game)
    }

    @Test
    fun buyingSpendsGoldAndRaisesThePrice() {
        val prices = mapOf(
            Upgrade.Tool to listOf(10.0, 15.0, 22.0),
            Upgrade.Treatment to listOf(15.0, 22.0, 33.0),
            Upgrade.Plant to listOf(20.0, 30.0, 45.0),
        )
        prices.forEach { (upgrade, expected) ->
            var game = Game(gold = expected.sum())
            expected.forEachIndexed { n, price ->
                assertEquals(price, game.price(upgrade), 0.0)
                val before = game
                game = game.buy(upgrade)
                assertEquals(before.gold - price, game.gold, 0.0)
                assertEquals(n + 1, game.upgradeLevel(upgrade))
            }
            assertEquals(0.0, game.gold, 0.0)

            val poor = Game(gold = expected.first() - 0.01)
            assertEquals(poor, poor.buy(upgrade))
        }
    }

    @Test
    fun eachUpgradeHasItsEffect() {
        fun stepWith(upgrade: Upgrade) = Game(upgrades = mapOf(upgrade to 1)).step()

        val tool = stepWith(Upgrade.Tool)
        assertEquals(9.5, tool.weeds.first(), 1e-9)
        assertEquals(List(4) { 10.0 }, tool.weeds.drop(1))

        val treatment = stepWith(Upgrade.Treatment)
        assertEquals(9.65, treatment.weeds.first(), 1e-9)
        assertEquals(4, treatment.weeds.drop(1).size)
        treatment.weeds.drop(1).forEach { assertEquals(9.95, it, 1e-9) }

        val plant = stepWith(Upgrade.Plant)
        assertEquals(5, plant.weeds.size)
        assertEquals(0.05, plant.gold, 1e-9)
    }

    @Test
    fun startingOverResetsEverything() {
        val viewModel = GameViewModel()
        while (viewModel.game.gold < 10) viewModel.step()
        viewModel.buy(Upgrade.Tool)
        while (!viewModel.game.isOver) viewModel.step()
        assertTrue(viewModel.game.gold > 0)
        assertEquals(1, viewModel.game.upgradeLevel(Upgrade.Tool))

        viewModel.startOver()
        assertEquals(Game(), viewModel.game)
    }
}
