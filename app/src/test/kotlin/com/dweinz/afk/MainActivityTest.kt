package com.dweinz.afk

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class MainActivityTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val buyButtons = listOf("Buy Better tool", "Buy Weed killer", "Buy Plant")

    private fun assertShows(vararg texts: String) =
        texts.forEach { rule.onNodeWithText(it).performScrollTo().assertIsDisplayed() }

    @Test
    fun showsNewRunOnLaunch() {
        assertShows(
            "Level 1",
            "Time left: 30 s",
            "Weeds left: 5",
            "Weed health: 10 / 10",
            "Gold: 0",
            "Better tool",
            "Level 0 · Price: 10 gold",
            "Weed killer",
            "Level 0 · Price: 15 gold",
            "Plant",
            "Level 0 · Price: 20 gold",
        )
        buyButtons.forEach { rule.onNodeWithContentDescription(it).assertIsNotEnabled() }
    }

    @Test
    fun buysToolOnceAffordable() {
        // Level 1 takes 17 s and pays 10 gold.
        rule.mainClock.advanceTimeBy(17_500)
        assertShows("Level 2", "Gold: 10")
        rule.onNodeWithContentDescription("Buy Weed killer").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Buy Better tool")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        assertShows("Level 1 · Price: 15 gold", "Gold: 0")
        rule.onNodeWithContentDescription("Buy Better tool").assertIsNotEnabled()
    }

    @Test
    fun failedRunCanStartOver() {
        rule.mainClock.advanceTimeBy(80_000)
        assertShows("You reached level 3", "Start over")
        buyButtons.forEach { rule.onNodeWithContentDescription(it).assertDoesNotExist() }

        rule.onNodeWithText("Start over").performClick()
        assertShows("Level 1", "Gold: 0", "Weeds left: 5")
    }

    @Test
    fun recreatingKeepsTheRun() {
        rule.mainClock.advanceTimeBy(5_500)
        assertShows("Time left: 25 s", "Gold: 2")
        rule.activityRule.scenario.recreate()
        assertShows("Time left: 25 s", "Gold: 2")
        rule.mainClock.advanceTimeBy(2_000)
        assertShows("Time left: 23 s")
    }

    @Test
    fun pausesInTheBackground() {
        rule.mainClock.advanceTimeBy(5_500)
        assertShows("Time left: 25 s")
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.mainClock.advanceTimeBy(10_000)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        assertShows("Time left: 25 s")
        rule.mainClock.advanceTimeBy(2_000)
        assertShows("Time left: 23 s")
    }

    @Test
    @Config(qualifiers = "w320dp-h480dp")
    fun shopIsReachableOnASmallScreen() {
        buyButtons.forEach {
            rule.onNodeWithContentDescription(it).performScrollTo().assertIsDisplayed()
        }
    }
}
