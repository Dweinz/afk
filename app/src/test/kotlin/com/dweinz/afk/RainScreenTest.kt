package com.dweinz.afk

import androidx.activity.ComponentActivity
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
