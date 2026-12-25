package com.dweinz.afk

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Writes pictures to app/build/garden-images for people to look at. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class GardenPicturesTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun save(name: String, bitmap: Bitmap) {
        val folder = File("build/garden-images").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    // captureToImage waits for a window redraw that Robolectric never makes.
    private fun picture(node: SemanticsNodeInteraction): Bitmap {
        val bounds = node.fetchSemanticsNode().boundsInWindow
        val bitmap = Bitmap.createBitmap(bounds.width.toInt(), bounds.height.toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.translate(-bounds.left, -bounds.top)
        rule.runOnUiThread { rule.activity.window.decorView.draw(canvas) }
        return bitmap
    }

    private fun saveGarden(name: String) = save(name, picture(rule.onNodeWithTag("garden")))

    @Test
    fun gardens() {
        val allUpgrades = Upgrade.entries.associateWith { 3 }
        val midLevel = Game(level = 6, upgrades = allUpgrades).let {
            it.copy(weeds = listOf(it.maxWeedHealth * 0.4) + it.weeds.drop(5).map { health -> health * 0.7 })
        }
        val level30 = Game(level = 30, upgrades = allUpgrades).let {
            it.copy(weeds = it.weeds.map { health -> health * 0.6 })
        }
        val games = mapOf(
            "new-run" to Game(),
            "mid-level-all-upgrades" to midLevel,
            "plant-1" to Game(upgrades = mapOf(Upgrade.Plant to 1)),
            "plant-2" to Game(upgrades = mapOf(Upgrade.Plant to 2)),
            "plant-3" to Game(upgrades = mapOf(Upgrade.Plant to 3)),
            "level-30" to level30,
        )
        var game by mutableStateOf(Game())
        rule.setContent { AfkTheme { Garden(game) } }
        games.forEach { (name, it) ->
            game = it
            rule.waitForIdle()
            saveGarden(name)
        }
    }

    @Test
    fun weedsOnTheirWayOut() {
        var game by mutableStateOf(Game(weeds = listOf(1.0, 1.0, 1.0)))
        rule.setContent { AfkTheme { Garden(game) } }
        rule.mainClock.autoAdvance = false
        rule.runOnIdle { game = Game(weeds = listOf(1.0)) }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(150)
        saveGarden("two-weeds-leaving")
    }

    @Test
    fun screenInLight() = saveScreen("screen-light", normalPlay())

    @Test
    @Config(qualifiers = "+night")
    fun screenInDark() = saveScreen("screen-dark", normalPlay())

    @Test
    fun offerInLight() = saveScreen("offer-light", offer())

    @Test
    @Config(qualifiers = "+night")
    fun offerInDark() = saveScreen("offer-dark", offer())

    /** An offer with the weed killer, whose text is the longest. */
    private fun offer() = generateSequence {
        GameViewModel().apply { while (game.offer == null) step() }
    }.first { Upgrade.WeedKiller in it.game.offer!!.cards }

    private fun normalPlay() = GameViewModel().apply { while (game.gold < 4) step() }

    private fun saveScreen(name: String, viewModel: GameViewModel) {
        rule.setContent { AfkTheme { GameScreen(viewModel) } }
        save(name, picture(rule.onRoot()))
    }

    @Test
    fun icon() {
        val icon = rule.activity.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        fun picture(draw: (Canvas) -> Unit) = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }
        fun Drawable.drawTo(canvas: Canvas) {
            setBounds(0, 0, 432, 432)
            draw(canvas)
        }
        save("icon", picture { icon.drawTo(it) })
        save("icon-monochrome", picture {
            it.drawColor(Color.rgb(30, 60, 30))
            icon.monochrome!!.drawTo(it)
        })
    }
}
