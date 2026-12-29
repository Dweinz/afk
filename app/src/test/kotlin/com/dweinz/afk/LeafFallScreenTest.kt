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
class LeafFallScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun statusTellsWhileLeavesFall() {
        val viewModel = GameViewModel(Game(leafFallStepsLeft = LEAF_FALL_STEPS))
        rule.setContent { AfkTheme { GameScreen(viewModel) } }
        val message = "Falling leaves! The weapons miss"
        rule.onNodeWithText(message).assertIsDisplayed()
        rule.runOnIdle { viewModel.startOver() }
        rule.onNodeWithText(message).assertDoesNotExist()
    }
}
