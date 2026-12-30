package com.dweinz.afk

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private object AnimationsOff : MotionDurationScale {
    override val scaleFactor = 0f
}

/** The new weapons and crits, with system animations turned off. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class WeaponScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>(AnimationsOff)

    // The cards with the longest texts.
    private val viewModel = GameViewModel(
        Game(gold = 10.0, weeds = emptyList(), offer = Offer(listOf(Upgrade.WeedKiller, Upgrade.Hose, Upgrade.Rake))),
    )

    private fun assertPicking(name: String, model: GameViewModel = viewModel) {
        rule.setContent { AfkTheme { GameScreen(model) } }
        rule.onNode(hasText(name) and hasText("NEW") and hasClickAction()).performClick()
        rule.onNodeWithText("Level 2").assertIsDisplayed()
        val row = rule.onNode(hasText(name) and hasText("LVL 1") and !hasClickAction())
        row.performScrollTo().assertIsDisplayed()
        val top = row.getUnclippedBoundsInRoot().top
        assertTrue(top > rule.onNodeWithText("Weapons").getUnclippedBoundsInRoot().top)
        assertTrue(top < rule.onNodeWithText("Passive upgrades").getUnclippedBoundsInRoot().top)
    }

    @Test
    fun pickingTheHoseAddsItToTheWeapons() = assertPicking("Garden hose")

    @Test
    fun pickingTheRakeAddsItToTheWeapons() = assertPicking("Rake")

    @Test
    fun pickingFridaAddsHerToTheWeapons() {
        val offer = Offer(listOf(Upgrade.Frida, Upgrade.Hose, Upgrade.Rake))
        assertPicking("Frida", GameViewModel(Game(gold = 10.0, weeds = emptyList(), offer = offer)))
    }

    @Test
    fun longestOfferFitsOnAPhone() {
        rule.setContent { AfkTheme { GameScreen(viewModel) } }
        val refresh = rule.onNodeWithText("Refresh", substring = true).assertIsDisplayed()
        assertTrue(refresh.getUnclippedBoundsInRoot().bottom <= 800.dp)
    }

    @Test
    fun burstsStayWithoutAnimationsAndRestart() {
        val start = Game(weeds = List(5) { 10.0 })
        fun afterHit(stepsLeft: Int, isCrit: Boolean) =
            start.copy(stepsLeft = stepsLeft, hits = listOf(Hit(Upgrade.Hoe, isCrit, 0..0)))

        var game by mutableStateOf(start)
        rule.setContent { AfkTheme { Garden(game) } }
        rule.mainClock.autoAdvance = false
        fun show(next: Game) {
            rule.runOnIdle { game = next }
            rule.waitForIdle()
            rule.mainClock.advanceTimeByFrame()
        }
        // The game's state is the same in the drawing, so only a burst can change the picture.
        fun picture() = rule.picture(rule.onNodeWithTag("garden"))
        val calm = picture()
        fun hasBurst() = !picture().sameAs(calm)

        show(afterHit(295, isCrit = false))
        assertFalse(hasBurst())
        show(afterHit(290, isCrit = true))
        assertTrue(hasBurst())
        rule.mainClock.advanceTimeBy(500)
        show(afterHit(285, isCrit = true))
        // The first crit's time is up, but not the second's.
        rule.mainClock.advanceTimeBy(500)
        assertTrue(hasBurst())
        rule.mainClock.advanceTimeBy(300)
        assertFalse(hasBurst())
    }
}
