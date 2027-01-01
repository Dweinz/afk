package com.dweinz.afk

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GardenTest {
    private val widths = listOf(288f, 800f)

    private fun assertInside(bounds: Rect, width: Float) = assertTrue(
        "$bounds at width $width",
        bounds.left >= 0 && bounds.top >= 0 && bounds.right <= width && bounds.bottom <= GARDEN_HEIGHT,
    )

    @Test
    fun showsOneWeedPerRemainingWeed() {
        assertEquals(listOf(0, 1, 2, 3, 4), gardenState(Game()).weeds)
        assertEquals(listOf(2, 3, 4), gardenState(Game(weeds = listOf(4.0, 10.0, 10.0))).weeds)
        assertEquals((0..33).toList(), gardenState(Game(level = 30)).weeds)
    }

    @Test
    fun remainingWeedsKeepTheirPositions() {
        var game = Game(upgrades = mapOf(Upgrade.WeedKiller to 5))
        while (game.offer == null) {
            val before = gardenState(game)
            game = game.step()
            val after = gardenState(game)
            assertEquals(before.weeds.takeLast(after.weeds.size), after.weeds)
        }
    }

    @Test
    fun everythingFitsForAnyWeedCount() {
        for (width in widths) for (count in 5..100) {
            val weeds = (0 until count).map { weedBounds(it, count, width) }
            weeds.forEachIndexed { slot, weed ->
                val bar = healthBarBounds(weed, width)
                assertInside(weed, width)
                assertInside(bar, width)
                assertInside(hoeBounds(weed), width)
                assertTrue(weed.width >= 12)
                assertTrue(bar.top >= DECOR_BASE)
                val burst = burstBounds(weed).deflate(0.01f)
                assertEquals(burst, burst.intersect(weed))
                assertFalse(burst.overlaps(bar))
                assertFalse(burst.overlaps(waitingHealthBarBounds(weed)))
                // A waiting weed's bar stays within the weed, and so clear of the others.
                val waitingBar = waitingHealthBarBounds(weed)
                assertEquals(waitingBar, waitingBar.intersect(weed))
                // The bar covers neither the current weed nor the ones after it.
                weeds.drop(slot).forEach { assertFalse(bar.overlaps(it)) }
                weeds.drop(slot + 1).forEach { assertFalse(weed.deflate(0.01f).overlaps(it)) }
            }
            assertEquals(count, weeds.map { it.center }.toSet().size)
        }
    }

    @Test
    fun decorationsDoNotOverlap() {
        val decorations = listOf(Upgrade.Plant, Upgrade.WeedKiller, Upgrade.Hose, Upgrade.Rake)
        for (width in 288..800) {
            val bounds = decorations.map { decorBounds(it, width.toFloat()) }
            bounds.forEachIndexed { i, one ->
                assertInside(one, width.toFloat())
                bounds.drop(i + 1).forEach { assertFalse("$one $it at $width", one.overlaps(it)) }
            }
        }
    }

    @Test
    fun critsBurstOnTheWeedsTheyHit() {
        // Two weeds are already gone.
        fun hit(weapon: Upgrade, crits: Random, health: Double = 1000.0): Game {
            val start = Game(level = 4, upgrades = mapOf(weapon to 1), weeds = List(5) { health } + 1000.0)
            return generateSequence(start) { it.step(crits) }.first { it.hits.isNotEmpty() }
        }
        val expected = mapOf(
            Upgrade.Hoe to setOf(2),
            Upgrade.Hose to setOf(2, 3, 4),
            Upgrade.WeedKiller to (2..7).toSet(),
            Upgrade.Rake to (2..7).toSet(),
        )
        expected.forEach { (weapon, slots) ->
            assertEquals(slots, critWeeds(hit(weapon, AllCrits)))
            assertEquals(emptySet<Int>(), critWeeds(hit(weapon, NoCrits)))
            // Weeds cleared by the hit are included.
            val clearing = hit(weapon, AllCrits, health = 0.1)
            assertTrue(clearing.weeds.size < 6)
            assertEquals(slots, critWeeds(clearing))
        }
        assertEquals(emptySet<Int>(), critWeeds(Game()))
    }

    @Test
    fun theHoeWalksToTheNextWeed() {
        val width = 360f
        fun hoeAt(slot: Int) = hoeBounds(weedBounds(slot, 5, width))
        assertNull(gardenState(Game()).walkFrom)
        assertEquals(hoeAt(0), hoeBounds(gardenState(Game()), width))

        val steps = generateSequence(Game()) { it.step(NoCrits) }.dropWhile { it.weeds.size == 5 }.take(6).toList()
        val cleared = gardenState(steps[0])
        assertEquals(0, cleared.walkFrom)
        assertEquals(0f, cleared.walkProgress, 0f)
        assertEquals(hoeAt(0), hoeBounds(cleared, width))

        val onTheWay = gardenState(steps[2])
        assertEquals(0.4f, onTheWay.walkProgress, 1e-6f)
        assertEquals(lerp(hoeAt(0), hoeAt(1), onTheWay.walkProgress), hoeBounds(onTheWay, width))
        widths.forEach { assertInside(hoeBounds(onTheWay, it), it) }

        // It hits when it gets there.
        assertTrue(steps[5].hits.isNotEmpty())
        val arrived = gardenState(steps[5])
        assertNull(arrived.walkFrom)
        assertEquals(hoeAt(1), hoeBounds(arrived, width))
    }

    @Test
    fun healthFraction() {
        fun health(first: Double) = gardenState(Game(weeds = listOf(first, 10.0))).health.first()
        assertEquals(1f, health(10.0), 0f)
        assertEquals(0.5f, health(5.0), 0f)
        assertEquals(1f, health(11.0), 0f)
        assertEquals(0f, health(-1.0), 0f)
        assertEquals(List(34) { 1f }, gardenState(Game(level = 30)).health)
    }

    @Test
    fun weedKillerDamageShowsOnWaitingWeeds() {
        fun waitingAfterASecond(upgrades: Map<Upgrade, Int>) =
            gardenState((1..STEPS_PER_SECOND).fold(Game(upgrades = upgrades)) { game, _ -> game.step(NoCrits) }).health.drop(1)

        assertEquals(List(4) { 1f }, waitingAfterASecond(emptyMap()))
        // 0.5 of 10 health, as the stats say.
        val waiting = waitingAfterASecond(mapOf(Upgrade.WeedKiller to 1))
        assertEquals(4, waiting.size)
        waiting.forEach { assertEquals(0.95f, it, 1e-6f) }
    }

    @Test
    fun upgradesShow() {
        fun state(upgrade: Upgrade, level: Int) = gardenState(Game(upgrades = mapOf(upgrade to level)))
        assertEquals(listOf(0, 1, 2, 3, 3), (0..4).map { state(Upgrade.Plant, it).plantStage })
        assertEquals(listOf(false, true, true), (0..2).map { state(Upgrade.WeedKiller, it).hasWeedKiller })
        assertEquals(listOf(false, true, true), (0..2).map { state(Upgrade.Hose, it).hasHose })
        assertEquals(listOf(false, true, true), (0..2).map { state(Upgrade.Rake, it).hasRake })
    }

    @Test
    fun clearedWeedsLeave() {
        val last = gardenState(Game(weeds = listOf(1.0)))
        val three = gardenState(Game(weeds = listOf(1.0, 1.0, 1.0)))
        assertEquals(listOf(2, 3), clearedWeeds(three, last))
        assertEquals(listOf(4), clearedWeeds(last, gardenState(Game(level = 2))))
        assertEquals(emptyList<Int>(), clearedWeeds(three, three))
        // Starting over
        assertEquals(emptyList<Int>(), clearedWeeds(last, gardenState(Game())))
        assertEquals(emptyList<Int>(), clearedWeeds(gardenState(Game(level = 3)), gardenState(Game())))
    }

    @Test
    fun textIsReadable() {
        fun assertContrast(a: Color, b: Color) {
            val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
            val contrast = (light + 0.05) / (dark + 0.05)
            assertTrue("$a on $b: $contrast", contrast >= 4.5)
        }
        listOf<ColorScheme>(LightColors, DarkColors).forEach {
            assertContrast(it.onSurface, it.surface)
            assertContrast(it.onSurface, it.surfaceContainerHighest)
            assertContrast(it.primary, it.surface)
            assertContrast(it.primary, it.surfaceContainerHighest)
            assertContrast(it.onPrimary, it.primary)
        }
    }

    @Test
    fun showsFallingLeavesAndNoCritsForMisses() {
        assertFalse(gardenState(Game()).leafFall)
        val falling = Game(upgrades = mapOf(Upgrade.Rake to 1), leafFallStepsLeft = LEAF_FALL_STEPS)
        assertTrue(gardenState(falling).leafFall)
        val missed = falling.copy(stepsLeft = falling.stepsLeft - 39).step(AllCrits)
        assertTrue(missed.hits.isNotEmpty())
        assertEquals(emptySet<Int>(), critWeeds(missed))
    }

    @Test
    fun showsRain() {
        assertFalse(gardenState(Game()).rain)
        assertTrue(gardenState(Game(rainStepsLeft = RAIN_STEPS)).rain)
    }
}
