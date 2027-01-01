package com.dweinz.afk

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every crit, leaf fall and rain roll gives [roll]; other random choices are left alone. */
private class FixedRoll(private val roll: Double) : Random() {
    override fun nextBits(bitCount: Int) = Default.nextBits(bitCount)
    override fun nextDouble() = roll
}

internal val NoCrits: Random = FixedRoll(0.999)
// Under the lowest crit chance, but over the chances of a leaf fall and of rain.
internal val AllCrits: Random = FixedRoll(0.05)
internal val LeafFallNow: Random = FixedRoll(0.0)

/** Every rain roll comes up rain, or never does; crit rolls are left alone. */
private class RainRoll(private val rain: Boolean) : Random() {
    override fun nextBits(bitCount: Int) = Default.nextBits(bitCount)
    override fun nextInt(until: Int) = if (rain) 0 else until - 1
}

private val Rain: Random = RainRoll(true)
private val NoRain: Random = RainRoll(false)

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
        assertEquals(listOf(1) + List(10) { 0 }, Upgrade.entries.map { game.upgradeLevel(it) })
        assertEquals(List(5) { 10.0 }, game.weeds)
        assertEquals(30 * STEPS_PER_SECOND, game.stepsLeft)
        assertNull(game.offer)

        val steps = game.steps(NoCrits).take(6).toList()
        steps.dropLast(1).forEach { assertEquals(game.weeds, it.weeds) }
        assertEquals(listOf(8.5, 10.0, 10.0, 10.0, 10.0), steps.last().weeds)
    }

    @Test
    fun steppingClearsAWeedForGold() {
        val game = Game().steps(NoCrits).first { it.weeds.size < 5 }
        assertEquals(4, game.weeds.size)
        assertEquals(2.0, game.gold, 0.0)
        // Seven hits of 1.5 on 10 health, and the excess does not carry over.
        assertEquals(300 - 35, game.stepsLeft)
        assertEquals(10.0, game.weeds.first(), 0.0)
    }

    @Test
    fun unattendedRunReachesLevel2AndEventuallyEnds() {
        repeat(50) { seed ->
            val run = Game().steps(Random(seed)).zipWithNext()
                .takeWhile { (before, _) -> !before.isOver }.map { (_, after) -> after }.toList()
            val level2 = run.first { it.level == 2 }
            assertEquals(6, level2.weeds.size)
            assertEquals(10.0, level2.gold, 0.0)

            val over = run.last()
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
        listOf(1, 101).forEach { stepsLeft ->
            repeat(50) { seed ->
                val before = Game(weeds = listOf(0.1), stepsLeft = stepsLeft)
                val game = before.step(Random(seed))
                val offer = game.offer!!
                assertEquals(3, offer.cards.toSet().size)
                assertEquals(3, offer.cards.size)
                assertEquals(
                    before.copy(gold = 2.0, goldEarned = 2.0, weedsCleared = 1, weeds = emptyList(), offer = Offer(offer.cards)),
                    game,
                )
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
        assertEquals(start.pick(Upgrade.Plant).copy(autoPicks = 1), steps.last().step())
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
    fun refreshDealsOtherCardsForARisingPrice() {
        var game = offering(Upgrade.Plant, Upgrade.Hoe, Upgrade.Sundial).step()
        listOf(10.0, 15.0, 22.0, 33.0).forEach { price ->
            assertEquals(price, game.refreshPrice, 0.0)
            val before = game
            game = game.refresh()
            assertEquals(before.gold - price, game.gold, 0.0)
            assertEquals(3, game.offer!!.cards.size)
            assertEquals(6, (before.offer!!.cards + game.offer!!.cards).toSet().size)
            assertEquals(10 * STEPS_PER_SECOND, game.offer!!.stepsLeft)
            assertEquals(before.upgrades, game.upgrades)
            // The next use is in another offer.
            game = game.pick(game.offer!!.cards.first())
            assertEquals(game, game.refresh())
            game = game.copy(weeds = listOf(0.1), gold = 100.0).stepUntil { it.offer != null }.step()
        }

        val poor = someOffer.copy(gold = 9.99)
        assertFalse(poor.canRefresh)
        assertEquals(poor, poor.refresh())
    }

    /** Health taken from each weed by [steps] steps, on weeds too tough to be cleared. */
    private fun damage(upgrades: Map<Upgrade, Int>, steps: Int, random: Random = NoCrits): List<Double> {
        val start = Game(upgrades = upgrades, weeds = List(5) { 1000.0 })
        return start.weeds.zip(start.steps(random).elementAt(steps).weeds) { before, after -> before - after }
    }

    private fun assertDamage(expected: List<Double>, actual: List<Double>) {
        assertEquals(expected.size, actual.size)
        expected.zip(actual) { a, b -> assertEquals("$expected $actual", a, b, 1e-9) }
    }

    @Test
    fun eachWeaponHasItsRhythmAndTargets() {
        mapOf(
            Upgrade.Hoe to listOf(12.0, 0.0, 0.0, 0.0, 0.0),
            Upgrade.WeedKiller to List(5) { 2.0 },
            Upgrade.Hose to listOf(3.2, 3.2, 3.2, 0.0, 0.0),
            Upgrade.Rake to List(5) { 2.5 },
        ).forEach { (weapon, expected) ->
            assertDamage(expected, damage(mapOf(weapon to 1), 40))
            assertDamage(expected.map { it * 1.2 }, damage(mapOf(weapon to 1, Upgrade.Gloves to 1), 40))
        }
        val firstHit = mapOf(Upgrade.Hoe to 5, Upgrade.WeedKiller to 5, Upgrade.Hose to 2, Upgrade.Rake to 40)
        firstHit.forEach { (weapon, step) ->
            assertDamage(List(5) { 0.0 }, damage(mapOf(weapon to 1), step - 1))
            assertTrue(damage(mapOf(weapon to 1), step).first() > 0)
        }
    }

    @Test
    fun fridaClearsWeedsOnEachVisitAndSleepsInBetween() {
        // Fresh weeds of level 5, too tough for anything else to clear at once.
        val start = Game(level = 5, upgrades = mapOf(Upgrade.Frida to 1), stepsLeft = 300)
        val fresh = start.weeds.first()
        val steps = start.steps(NoCrits).take(201).toList()
        assertEquals(start.weeds, steps[99].weeds)
        assertEquals(List(8) { fresh }, steps[100].weeds)
        assertEquals(listOf(Hit(Upgrade.Frida, false, 0..0)), steps[100].hits)
        assertEquals(steps[100].weeds, steps[199].weeds)
        assertEquals(List(7) { fresh }, steps[200].weeds)
        assertEquals(2, steps[200].weedsCleared)
        assertEquals(12.0, steps[200].gold, 1e-9)

        val level2 = start.raised(Upgrade.Frida)
        assertEquals(2.0, level2.stat(Upgrade.Frida), 0.0)
        assertEquals(List(7) { fresh }, level2.steps(NoCrits).elementAt(100).weeds)
    }

    @Test
    fun theRhythmRestartsEachLevel() {
        val cleared = Game(weeds = listOf(0.1), stepsLeft = 296).step(NoCrits)
        val offer = cleared.offer!!
        val level2 = cleared.copy(offer = offer.copy(cards = listOf(Upgrade.Plant))).pick(Upgrade.Plant)
        assertEquals(level2.weeds, level2.steps(NoCrits).elementAt(4).weeds)
        assertEquals(11.5, level2.steps(NoCrits).elementAt(5).weeds.first(), 1e-9)
    }

    @Test
    fun critsMultiplyTheDamage() {
        val hoe = mapOf(Upgrade.Hoe to 1)
        assertDamage(listOf(3.0, 0.0, 0.0, 0.0, 0.0), damage(hoe, 5, AllCrits))
        assertDamage(listOf(3.75, 0.0, 0.0, 0.0, 0.0), damage(hoe + (Upgrade.Whetstone to 1), 5, AllCrits))
        assertDamage(List(5) { 5.0 }, damage(mapOf(Upgrade.Rake to 1), 40, AllCrits))
        assertDamage(List(5) { 6.25 }, damage(mapOf(Upgrade.Rake to 1, Upgrade.Whetstone to 1), 40, AllCrits))
    }

    @Test
    fun critChance() {
        fun critShare(clover: Int): Double {
            val random = Random(1)
            val start = Game(
                upgrades = mapOf(Upgrade.Hoe to 1, Upgrade.Clover to clover),
                weeds = List(5) { 1e9 },
                stepsLeft = 300,
            )
            // 60 hits a run
            val hits = (1..200).flatMap { start.steps(random).take(301).flatMap { it.hits } }
            assertTrue(hits.size >= 10_000)
            return hits.count { it.isCrit }.toDouble() / hits.size
        }
        assertEquals(0.1, critShare(0), 0.01)
        assertEquals(1.0, critShare(9), 0.0)
        assertEquals(1.0, critShare(20), 0.0)
        assertEquals(100.0, Game(upgrades = mapOf(Upgrade.Clover to 20)).stat(Upgrade.Clover), 0.0)
    }

    @Test
    fun weedsAreClearedFromTheFront() {
        val upgrades = Upgrade.entries.associateWith { 2 }
        repeat(200) { seed ->
            val level = Game(level = 1 + seed % 12, upgrades = upgrades)
            level.steps(Random(seed)).takeWhile { it.offer == null && !it.isOver }.zipWithNext { before, after ->
                val expected = before.weeds.mapIndexed { i, health ->
                    health - after.hits.filter { before.firstWeed + i in it.weeds && !it.isMiss }.sumOf { hit ->
                        val base = when (hit.weapon) {
                            Upgrade.Rake -> before.stat(hit.weapon)
                            Upgrade.Hose -> before.stat(hit.weapon) * 0.2
                            Upgrade.Frida -> before.maxWeedHealth
                            else -> before.stat(hit.weapon) * 0.5
                        }
                        base * if (hit.isCrit) before.stat(Upgrade.Whetstone) / 100 else 1.0
                    }
                }
                assertTrue(expected.dropLast(after.weeds.size).all { it <= 1e-9 })
                val heal = if (after.isRain) before.maxWeedHealth * 0.005 else 0.0
                assertDamage(expected.takeLast(after.weeds.size).map { minOf(it + heal, maxOf(it, before.maxWeedHealth)) }, after.weeds)
            }
        }
    }

    @Test
    fun hitsAreExposed() {
        val all = Game(upgrades = Upgrade.entries.associateWith { 1 }, weeds = List(5) { 1000.0 })
        val steps = all.steps(AllCrits).take(41).toList()
        assertEquals(emptyList<Hit>(), steps[0].hits)
        assertEquals(emptyList<Hit>(), steps[1].hits)
        assertEquals(listOf(Hit(Upgrade.Hose, true, 0..2)), steps[2].hits)
        assertEquals(listOf(Hit(Upgrade.Hoe, true, 0..0), Hit(Upgrade.WeedKiller, true, 0..4)), steps[5].hits)
        assertEquals(
            listOf(
                Hit(Upgrade.Hoe, true, 0..0),
                Hit(Upgrade.WeedKiller, true, 0..4),
                Hit(Upgrade.Hose, true, 0..2),
                Hit(Upgrade.Rake, true, 0..4),
            ),
            steps[40].hits,
        )
        assertTrue(all.steps(NoCrits).take(41).none { game -> game.hits.any { it.isCrit } })
        // Two weeds left, in the level's last two places.
        val two = all.copy(weeds = listOf(1000.0, 1000.0)).steps(NoCrits).elementAt(2)
        assertEquals(listOf(Hit(Upgrade.Hose, false, 3..4)), two.hits)

        val cleared = Game(weeds = listOf(0.1)).stepUntil { it.offer != null }
        assertEquals(emptyList<Hit>(), cleared.hits)
        assertEquals(emptyList<Hit>(), cleared.step().hits)
        assertEquals(emptyList<Hit>(), cleared.pick(cleared.offer!!.cards.first()).hits)
    }

    @Test
    fun passivesHaveTheirEffect() {
        val new = Game()
        assertEquals(0.05, new.raised(Upgrade.Plant).step().gold, 1e-9)
        assertEquals(0.05, new.raised(Upgrade.Plant).raised(Upgrade.Stall).step().gold, 1e-9)
        val almostCleared = new.copy(weeds = listOf(0.1, 10.0))
        assertEquals(2.0, almostCleared.steps(NoCrits).elementAt(5).gold, 1e-9)
        assertEquals(2.4, almostCleared.raised(Upgrade.Stall).steps(NoCrits).elementAt(5).gold, 1e-9)

        assertEquals(400, Game(upgrades = mapOf(Upgrade.Sundial to 2)).stepsLeft)
    }

    @Test
    fun offersOnlyHoldCardsThatChangeSomething() {
        repeat(200) { seed ->
            val random = Random(seed)
            listOf(8, 9).forEach { clover ->
                val start = Game(upgrades = mapOf(Upgrade.Hoe to 1, Upgrade.Clover to clover), weeds = listOf(0.1), gold = 1000.0)
                var game = start.steps(random).first { it.offer != null }
                val seen = game.offer!!.cards.toMutableSet()
                repeat(5) {
                    val showing = game.offer!!.cards
                    game = game.refresh(random)
                    val cards = game.offer!!.cards
                    assertEquals(3, cards.size)
                    assertEquals(3, cards.toSet().size)
                    assertEquals(emptySet<Upgrade>(), cards.toSet() intersect showing.toSet())
                    seen += cards
                }
                if (clover == 9) assertFalse(Upgrade.Clover in seen)
            }
        }
    }

    @Test
    fun statsOfNewRun() {
        assertEquals(listOf(3.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 10.0, 200.0, 0.0, 30.0), Upgrade.entries.map { Game().stat(it) })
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
    fun itCanRainFromLevel3ButNotTwiceInARow() {
        fun Game.cleared() = copy(weeds = emptyList(), offer = Offer(listOf(Upgrade.Plant)))
        assertFalse(Game().cleared().pick(Upgrade.Plant, Rain).isRaining)
        val level3 = Game(level = 2).cleared().pick(Upgrade.Plant, Rain)
        assertEquals(3, level3.level)
        assertTrue(level3.isRaining)
        assertFalse(Game(level = 2).cleared().pick(Upgrade.Plant, NoRain).isRaining)
        assertFalse(level3.cleared().pick(Upgrade.Plant, Rain).isRaining)
        // The offer's timeout passes its random on.
        val timingOut = Game(level = 5).cleared().let { it.copy(offer = it.offer!!.copy(stepsLeft = 1)) }
        assertTrue(timingOut.step(Rain).isRaining)
        assertFalse(timingOut.step(NoRain).isRaining)
        assertFalse(Game().isRaining)
    }

    @Test
    fun aboutOneLevelInFiveIsRainy() {
        val random = Random(1)
        val offer = Game(level = 4).copy(weeds = emptyList(), offer = Offer(listOf(Upgrade.Plant)))
        val share = (1..10_000).count { offer.pick(Upgrade.Plant, random).isRaining } / 10_000.0
        assertEquals(0.2, share, 0.02)
    }

    @Test
    fun rainyWeedsAreTougherAndPayMore() {
        val rainy = Game(level = 3, isRaining = true)
        assertEquals(25.35, rainy.maxWeedHealth, 1e-9)
        assertDamage(List(7) { 25.35 }, rainy.weeds)
        fun goldForOneWeed(game: Game) = game.copy(weeds = listOf(0.1, game.maxWeedHealth)).stepUntil { it.weeds.size < 2 }.gold
        assertEquals(6.0, goldForOneWeed(rainy), 1e-9)
        assertEquals(4.0, goldForOneWeed(Game(level = 3)), 1e-9)
    }

    @Test
    fun rainyWeedsGrowBackUpToTheirMaximum() {
        val rainy = Game(level = 3, isRaining = true, upgrades = emptyMap()).copy(weeds = listOf(10.0, 25.3, 25.35))
        // 3 % of 25.35 a second
        assertDamage(listOf(10.07605, 25.35, 25.35), rainy.step().weeds)
        assertDamage(listOf(10.0 + 0.7605, 25.35, 25.35), rainy.steps().elementAt(10).weeds)
        val dry = Game(level = 3, upgrades = emptyMap()).copy(weeds = listOf(10.0, 16.9))
        assertEquals(dry.weeds, dry.step().weeds)
    }

    @Test
    fun aShowerOnARainyLevelAddsToTheGrowth() {
        val game = Game(level = 5, isRaining = true, upgrades = emptyMap(), rainStepsLeft = RAIN_STEPS)
        val max = game.maxWeedHealth
        // 3 % of the rainy maximum a second, and 5 % more from the shower, but never past the maximum.
        val showered = game.copy(weeds = listOf(10.0, max - 0.1, max)).step(NoRain)
        assertDamage(listOf(10.0 + max * 0.008, max, max), showered.weeds)
        assertTrue(showered.isRain && showered.isRaining)
    }

    @Test
    fun rainyWeedsAreStillClearedFromTheFront() {
        val upgrades = Upgrade.entries.associateWith { 2 }
        repeat(100) { seed ->
            val level = Game(level = 3 + seed % 10, isRaining = true, upgrades = upgrades)
            level.steps(Random(seed)).takeWhile { it.offer == null && !it.isOver }.forEach { game ->
                game.weeds.zipWithNext { front, back -> assertTrue("$front $back", front <= back + 1e-9) }
            }
        }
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

    @Test
    fun leavesFallNowAndThenFromLevel3() {
        listOf(1, 2).forEach { level ->
            assertFalse(Game(level = level).steps(LeafFallNow).takeWhile { it.level == level }.any { it.isLeafFall })
        }
        val game = Game(level = 3)
        assertFalse(game.isLeafFall)
        assertFalse(game.steps(NoCrits).take(300).any { it.isLeafFall })
        val falling = game.step(LeafFallNow)
        assertTrue(falling.isLeafFall)
        assertEquals(LEAF_FALL_STEPS, falling.leafFallStepsLeft)
        assertEquals(game.stepsLeft - 1, falling.stepsLeft)

        // About once every 30 s.
        val random = Random(1)
        val starts = (1..100).sumOf { game.copy(weeds = List(5) { 1e9 }).steps(random).take(301).zipWithNext()
            .count { (before, after) -> !before.isLeafFall && after.leafFallStepsLeft == LEAF_FALL_STEPS } }
        assertEquals(1.0, starts / 100.0, 0.25)
    }

    @Test
    fun everyWeaponMissesWhileLeavesFall() {
        val all = Game(upgrades = Upgrade.entries.associateWith { 1 }, weeds = List(5) { 1000.0 })
        // The rake's and Frida's turns come during the leaf fall.
        val falling = all.copy(stepsLeft = all.stepsLeft - 79, leafFallStepsLeft = LEAF_FALL_STEPS)
        val steps = falling.steps(AllCrits).drop(1).take(LEAF_FALL_STEPS).toList()
        val during = steps.dropLast(1)
        during.forEach {
            assertTrue(it.isLeafFall)
            assertEquals(all.weeds, it.weeds)
        }
        val hits = during.flatMap { it.hits }
        assertEquals(Upgrade.entries.filter { it.isWeapon }.toSet(), hits.map { it.weapon }.toSet())
        assertTrue(hits.all { it.isMiss && !it.isCrit })
        assertEquals(falling.stepsLeft - during.size, during.last().stepsLeft)
        assertEquals(during.size * 0.05, during.last().gold, 1e-9) // The plant still pays.

        // Then the weapons hit again.
        val after = steps.last()
        assertFalse(after.isLeafFall)
        val next = after.steps(AllCrits).first { it.hits.isNotEmpty() }
        assertTrue(next.hits.none { it.isMiss })
        assertTrue(next.weeds.first() < 1000.0)
    }

    @Test
    fun leavesDoNotFallDuringAnOfferAndANewLevelStartsWithoutThem() {
        val cleared = Game(weeds = emptyList(), offer = Offer(listOf(Upgrade.Plant)), leafFallStepsLeft = 3)
        assertEquals(3, cleared.step(LeafFallNow).leafFallStepsLeft)
        assertFalse(cleared.pick(Upgrade.Plant).isLeafFall)
        val level3Offer = offering(Upgrade.Plant, Upgrade.Hoe, Upgrade.Sundial, owned = Game(level = 3))
        assertFalse(level3Offer.step(LeafFallNow).isLeafFall)

        // The last step of a leaf fall hits, and if it clears the level the offer has no leaf fall.
        val lastFallStep = Game(weeds = listOf(0.01), leafFallStepsLeft = 1).let { it.copy(stepsLeft = it.stepsLeft - 4) }
        val hit = lastFallStep.step(NoCrits)
        assertNotNull(hit.offer)
        assertFalse(hit.isLeafFall)
    }

    @Test
    fun itRainsNowAndThenFromLevel5() {
        (1..4).forEach { level ->
            assertFalse(Game(level = level).steps(LeafFallNow).takeWhile { it.level == level }.any { it.isRain })
        }
        val game = Game(level = 5)
        assertFalse(game.isRain)
        assertFalse(game.steps(NoCrits).take(300).any { it.isRain })
        val raining = game.step(LeafFallNow)
        assertTrue(raining.isRain)
        assertEquals(RAIN_STEPS, raining.rainStepsLeft)

        // About once every 40 s.
        val random = Random(1)
        val starts = (1..100).sumOf { game.copy(weeds = List(5) { 1e9 }, stepsLeft = 1000).steps(random).take(401).zipWithNext()
            .count { (before, after) -> !before.isRain && after.rainStepsLeft == RAIN_STEPS } }
        assertEquals(1.0, starts / 100.0, 0.25)
    }

    @Test
    fun weedsHealWhileItRains() {
        // The hoe is the only weapon, and its first hit is at 0.5 s.
        val raining = Game(level = 5, weeds = listOf(15.0, 20.0, 28.5), rainStepsLeft = RAIN_STEPS)
        val max = raining.maxWeedHealth
        val first = raining.step(NoCrits)
        assertTrue(first.isRain)
        assertDamage(listOf(15.0 + max * 0.005, 20.0 + max * 0.005, max), first.weeds)

        // 5 % of a fresh weed's health each second, never over it, while the hoe keeps hitting the first.
        val steps = raining.steps(NoCrits).drop(1).take(RAIN_STEPS).toList()
        val hoe = raining.stat(Upgrade.Hoe) * 0.5
        val hoeHits = steps.dropLast(1).sumOf { it.hits.size }
        val during = steps[RAIN_STEPS - 2]
        assertEquals(20.0 + (RAIN_STEPS - 1) * max * 0.005, during.weeds[1], 1e-9)
        assertEquals(15.0 + (RAIN_STEPS - 1) * max * 0.005 - hoeHits * hoe, during.weeds[0], 1e-9)
        assertTrue(steps.all { game -> game.weeds.all { it <= max } })
        // A weed tougher than a fresh one, as some tests make, does not get weaker.
        assertEquals(1000.0, raining.copy(weeds = listOf(1000.0)).step(NoCrits).weeds.first(), 0.0)

        // Then the weeds stop healing.
        val after = steps.last()
        assertFalse(after.isRain)
        assertEquals(during.weeds[1], after.weeds[1], 1e-9)
    }

    @Test
    fun rainDoesNotBringBackAClearedWeedOrLastIntoTheNextLevel() {
        val raining = Game(weeds = listOf(0.01, 5.0), rainStepsLeft = RAIN_STEPS).let { it.copy(stepsLeft = it.stepsLeft - 4) }
        val hit = raining.step(NoCrits)
        assertEquals(1, hit.weedsCleared)
        assertEquals(listOf(5.0 + hit.maxWeedHealth * 0.005), hit.weeds)

        val cleared = Game(weeds = listOf(0.01), rainStepsLeft = 1).let { it.copy(stepsLeft = it.stepsLeft - 4) }.step(NoCrits)
        assertNotNull(cleared.offer)
        assertFalse(cleared.isRain)
        val offer = Game(weeds = emptyList(), offer = Offer(listOf(Upgrade.Plant)), rainStepsLeft = 3)
        assertFalse(offer.pick(Upgrade.Plant).isRain)
        val level5Offer = offering(Upgrade.Plant, Upgrade.Hoe, Upgrade.Sundial, owned = Game(level = 5))
        assertFalse(level5Offer.step(LeafFallNow).isRain)
    }
}
