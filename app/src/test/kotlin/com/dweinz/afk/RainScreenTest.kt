package com.dweinz.afk

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RainScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val rainText = "It's raining! Weeds grow back and are stronger."

    @Test
    fun rainIsShownOnlyOnRainyLevels() {
        var viewModel by mutableStateOf(GameViewModel(Game(level = 3)))
        rule.setContent { AfkTheme { GameScreen(viewModel) } }
        rule.onNodeWithText("Level 3").assertIsDisplayed()
        rule.onNodeWithText(rainText).assertDoesNotExist()

        rule.runOnIdle { viewModel = GameViewModel(Game(level = 3, isRaining = true)) }
        rule.onNodeWithText(rainText).assertIsDisplayed()

        rule.runOnIdle { viewModel = GameViewModel(Game(level = 3, isRaining = true, weeds = emptyList(), offer = Offer(listOf(Upgrade.Plant)))) }
        rule.onNodeWithText("Level 3 cleared").assertIsDisplayed()
        rule.onNodeWithText(rainText).assertDoesNotExist()
    }

    @Test
    fun statusTellsWhileItRains() {
        val viewModel = GameViewModel(Game(rainStepsLeft = RAIN_STEPS))
        rule.setContent { AfkTheme { GameScreen(viewModel) } }
        val message = "Rain! The weeds heal"
        rule.onNodeWithText(message).assertIsDisplayed()
        rule.runOnIdle { viewModel.startOver() }
        rule.onNodeWithText(message).assertDoesNotExist()
    }
}
