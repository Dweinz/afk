package com.dweinz.afk

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class RunsScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val runs = listOf(
        RunRecord(1_000, 3, 18, 40.0, 10.0, 1, 2, mapOf(Upgrade.Hoe to 2)),
        RunRecord(2_000, 6, 47, 160.9, 135.0, 4, 0, mapOf(Upgrade.Hoe to 1, Upgrade.Rake to 2, Upgrade.Clover to 3)),
        RunRecord(3_000, 2, 11, 20.0, 0.0, 0, 1, mapOf(Upgrade.Hoe to 1)),
    )

    private fun show(viewModel: GameViewModel) = rule.setContent { AfkTheme { GameScreen(viewModel) } }

    private fun assertShows(vararg texts: String) =
        texts.forEach { rule.onNodeWithText(it).performScrollTo().assertIsDisplayed() }

    private fun top(text: String) = rule.onNodeWithText(text).performScrollTo().fetchSemanticsNode().boundsInRoot.top

    @Test
    fun highscoresAndHistoryOpenFromTheRun() {
        val viewModel = GameViewModel(store = MemoryRunStore(runs))
        show(viewModel)
        rule.onNodeWithText("Highscores and history").performScrollTo().performClick()

        assertShows("Highscores", "#1 · Level 6", "#2 · Level 3", "#3 · Level 2", "History", "3 runs played, newest first")
        assertTrue(top("#1 · Level 6") < top("#2 · Level 3"))
        // History is newest first.
        val history = rule.onAllNodes(hasText("Level ", substring = true) and !hasText("#", substring = true))
            .fetchSemanticsNodes().map { it.boundsInRoot.top }
        assertEquals(3, history.size)
        assertTrue(top("History") < history.min())

        rule.onNodeWithText("#1 · Level 6").performScrollTo().performClick()
        assertShows(
            "You reached level 6",
            "Summary",
            "Weeds cleared: 47",
            "Gold earned: 160",
            "Gold spent: 135 on 4 refreshes",
            "Gold left: 25",
            "Cards picked by the timer: 0",
            "Weapons",
            "Passive upgrades",
        )
        rule.onNode(hasText("Rake") and hasText("LVL 2")).performScrollTo().assertIsDisplayed()
        rule.onNode(hasText("Four-leaf clover") and hasText("LVL 3")).performScrollTo().assertIsDisplayed()

        rule.onNodeWithText("Back").performClick()
        assertShows("Highscores")
        rule.onNodeWithText("Back").performClick()
        assertShows("Level 1", "Highscores and history")
    }

    @Test
    fun systemBackLeavesTheHistory() {
        val viewModel = GameViewModel(store = MemoryRunStore(runs))
        show(viewModel)
        rule.onNodeWithText("Highscores and history").performScrollTo().performClick()
        rule.onNodeWithText("#2 · Level 3").performScrollTo().performClick()
        assertShows("Gold spent: 10 on 1 refresh")
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        assertShows("Highscores")
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        assertShows("Level 1")
    }

    @Test
    fun emptyHistory() {
        val viewModel = GameViewModel()
        show(viewModel)
        rule.onNodeWithText("Highscores and history").performScrollTo().performClick()
        assertShows("Highscores", "No finished runs yet. They show up here when the time runs out.")
        rule.onNodeWithText("History").assertDoesNotExist()
    }

    @Test
    fun finishedRunShowsItsSummaryAndJoinsTheHistory() {
        // Every unattended run gets past level 1, so the cards can't be mixed up.
        val viewModel = GameViewModel(store = MemoryRunStore(runs.take(1).map { it.copy(level = 1) }))
        show(viewModel)
        rule.runOnIdle { while (!viewModel.game.isOver) viewModel.step() }
        val game = viewModel.game
        assertShows("Run over", "Start over", "Summary", "Weeds cleared: ${game.weedsCleared}", "Weapons")

        rule.onNodeWithText("Highscores and history").performScrollTo().performClick()
        assertShows("2 runs played, newest first")
        val newest = rule.onNode(hasClickAction() and hasText("Level ${game.level}"))
        assertTrue(newest.fetchSemanticsNode().boundsInRoot.top < top("Level 1"))
    }

    @Test
    fun beatingTheBestRunIsCelebrated() {
        val viewModel = GameViewModel(store = MemoryRunStore(runs.take(1).map { it.copy(level = 1, weedsCleared = 0) }))
        show(viewModel)
        rule.runOnIdle { while (!viewModel.game.isOver) viewModel.step() }
        assertShows("New best run!")
    }
}
