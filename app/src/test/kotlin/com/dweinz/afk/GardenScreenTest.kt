package com.dweinz.afk

import android.graphics.drawable.AdaptiveIconDrawable
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GardenScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val garden get() = rule.onNodeWithTag("garden")

    @Test
    fun gardenIsAboveTheInventoryDuringARun() {
        garden.assertIsDisplayed()
        val gardenBottom = garden.getUnclippedBoundsInRoot().bottom
        assertTrue(gardenBottom <= rule.onNodeWithText("Inventory").getUnclippedBoundsInRoot().top)

        val viewModel = ViewModelProvider(rule.activity)[GameViewModel::class.java]
        rule.runOnIdle { while (viewModel.game.offer == null) viewModel.step() }
        rule.onNodeWithText("Level 1 cleared").assertIsDisplayed()
        garden.assertDoesNotExist()

        rule.runOnIdle { while (!viewModel.game.isOver) viewModel.step() }
        rule.onNodeWithText("Run over").assertIsDisplayed()
        garden.assertDoesNotExist()

        rule.onNodeWithText("Start over").performClick()
        garden.assertIsDisplayed()
    }

    @Test
    fun gardenIsSilentForScreenReaders() {
        val node = garden.fetchSemanticsNode()
        assertEquals(listOf(SemanticsProperties.TestTag), node.config.map { it.key })
        assertTrue(node.children.isEmpty())
    }

    @Test
    fun iconHasAllLayers() {
        val icon = rule.activity.getDrawable(rule.activity.applicationInfo.icon) as AdaptiveIconDrawable
        assertNotNull(icon.background)
        assertNotNull(icon.foreground)
        assertNotNull(icon.monochrome)
    }
}
