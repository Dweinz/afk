package com.dweinz.afk

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class MainActivityTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val newRunStats = arrayOf(
        "Hoe damage: 3/s",
        "Weed killer damage to each weed: 0/s",
        "Hose damage to the first 3 weeds: 0/s",
        "Rake damage to each weed: 0/sweep",
        "Gold over time: 0/s",
        "Damage bonus: 0%",
        "Crit chance: 10%",
        "Crit damage: 200%",
        "Bonus gold from weeds: 0%",
        "Time per level: 30 s",
        "Walk time to the next weed: 0.5 s",
    )

    private val cards = rule.onAllNodes(hasClickAction() and hasText("→", substring = true))

    /** Name, tag and change of each card. */
    private fun cardTexts() = cards.fetchSemanticsNodes().map { card ->
        card.config[SemanticsProperties.Text].map { it.text }
    }

    private fun assertShows(vararg texts: String) =
        texts.forEach { rule.onNodeWithText(it).performScrollTo().assertIsDisplayed() }

    private fun assertOwned(name: String, tag: String) =
        rule.onNode(hasText(name) and hasText(tag) and !hasClickAction()).performScrollTo().assertIsDisplayed()

    private fun top(text: String) = rule.onNodeWithText(text).getUnclippedBoundsInRoot().top

    private val viewModel get() = ViewModelProvider(rule.activity)[GameViewModel::class.java]

    /** Level 1 pays 10 gold; the offer has just started. */
    private fun finishLevel1() = rule.runOnIdle { while (viewModel.game.offer == null) viewModel.step() }

    /** How much there is depends on the crits. */
    private fun goldText() = rule.onNodeWithText("Gold: ", substring = true)
        .fetchSemanticsNode().config[SemanticsProperties.Text].single().text

    @Test
    fun showsNewRunOnLaunch() {
        assertShows(
            "Level 1",
            "Time left: 30 s",
            "Weeds left: 5",
            "Weed health: 10 / 10",
            "Gold: 0",
            "Inventory",
            "Weapons",
            "Passive upgrades",
            "None yet",
            "Stats",
            *newRunStats,
        )
        assertOwned("Hoe", "LVL 1")
        val hoeTop = rule.onNode(hasText("Hoe") and hasText("LVL 1")).getUnclippedBoundsInRoot().top
        val tops = listOf(top("Inventory"), top("Weapons"), hoeTop) +
            listOf("Passive upgrades", "None yet", "Stats", *newRunStats).map(::top)
        assertEquals(tops.sorted(), tops)
        cards.assertCountEquals(0)
    }

    @Test
    fun picksACardAfterALevel() {
        finishLevel1()
        rule.onNodeWithText("Level 1 cleared").assertIsDisplayed()
        // Screen readers announce the offer when it opens.
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Level 1 cleared")).assertExists()
        assertShows("Choose one. The first card is picked in 10 s", "Gold: 10")
        rule.onNodeWithText("Refresh (10 gold)").assertIsEnabled()
        rule.onNodeWithText("Weeds left", substring = true).assertDoesNotExist()
        cards.assertCountEquals(3)
        cards.fetchSemanticsNodes().forEach {
            assertEquals(Role.Button, it.config.getOrNull(SemanticsProperties.Role))
        }
        assertShows("Inventory", *newRunStats)

        val (name, tag, change) = cardTexts()[1]
        assertEquals(if (name == "Hoe") "LVL 1" else "NEW", tag)
        val (stat, values) = change.split(": ")
        val (old, new) = values.split("\u00A0→\u00A0")
        assertShows("$stat: $old")
        cards[1].performScrollTo().performClick()

        assertShows("Level 2", "Gold: 10", "$stat: $new")
        assertOwned(name, if (name == "Hoe") "LVL 2" else "LVL 1")
        cards.assertCountEquals(0)
    }

    @Test
    fun refreshShowsOtherCards() {
        finishLevel1()
        val before = cardTexts().map { it.first() }
        rule.onNodeWithText("Refresh (10 gold)").performScrollTo().performClick()
        assertShows("Gold: 0")
        rule.onNodeWithText("Refresh (15 gold)").assertIsNotEnabled()
        val after = cardTexts().map { it.first() }
        assertEquals(6, (before + after).toSet().size)
    }

    @Test
    fun untouchedOfferContinues() {
        finishLevel1()
        val (name) = cardTexts().first()
        rule.mainClock.advanceTimeBy(9_000)
        assertShows("Level 1 cleared", "Choose one. The first card is picked in 1 s")
        rule.mainClock.advanceTimeBy(1_000)
        assertShows("Level 2")
        assertOwned(name, if (name == "Hoe") "LVL 2" else "LVL 1")
    }

    @Test
    fun offerSurvivesTheBackgroundAndRecreation() {
        finishLevel1()
        rule.mainClock.advanceTimeBy(3_000)
        val before = cardTexts()
        assertShows("Choose one. The first card is picked in 7 s")
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.mainClock.advanceTimeBy(20_000)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        assertShows("Choose one. The first card is picked in 7 s")
        rule.activityRule.scenario.recreate()
        assertShows("Choose one. The first card is picked in 7 s")
        assertEquals(before, cardTexts())
        rule.mainClock.advanceTimeBy(2_000)
        assertShows("Choose one. The first card is picked in 5 s")
    }

    @Test
    fun failedRunCanStartOver() {
        rule.runOnIdle { while (!viewModel.game.isOver) viewModel.step() }
        assertShows("Run over", "You reached level ${viewModel.game.level}", "Start over")
        rule.onNodeWithText("Inventory").assertDoesNotExist()
        rule.onNodeWithText("Stats").assertDoesNotExist()

        rule.onNodeWithText("Start over").performClick()
        assertShows("Level 1", "Gold: 0", "Weeds left: 5", "None yet", *newRunStats)
        // The run is kept for the next launch.
        val saved = FileRunStore(File(rule.activity.filesDir, "runs.txt")).load()
        assertEquals(listOf(viewModel.runs.single()), saved)
    }

    @Test
    fun recreatingKeepsTheRun() {
        // Between two hits of the hoe, so that no crit changes the gold meanwhile.
        rule.mainClock.advanceTimeBy(5_600)
        assertShows("Time left: 25 s")
        // Even without crits, the first weed is gone after 3.5 s.
        val gold = goldText()
        assertNotEquals("Gold: 0", gold)
        rule.activityRule.scenario.recreate()
        assertShows("Time left: 25 s", gold)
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
    fun everythingIsReachableOnASmallScreen() {
        assertShows(*newRunStats)
        rule.onNodeWithText("Level 1").assertIsNotDisplayed()

        finishLevel1()
        rule.onNodeWithText("Level 1 cleared").assertIsDisplayed()
        repeat(3) { cards[it].performScrollTo().assertIsDisplayed() }
        assertShows("Refresh (10 gold)", "Inventory", "Weapons", "Passive upgrades", "None yet", "Stats", *newRunStats)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun offerFitsOnAPhone() {
        finishLevel1()
        repeat(2) {
            val refresh = rule.onNodeWithText("Refresh", substring = true)
            refresh.assertIsDisplayed()
            assertTrue(refresh.getUnclippedBoundsInRoot().bottom <= 800.dp)
            refresh.performClick()
        }
    }
}
