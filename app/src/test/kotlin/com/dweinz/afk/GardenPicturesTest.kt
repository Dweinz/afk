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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.rules.ActivityScenarioRule
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

internal typealias ComponentRule = AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>

// captureToImage waits for a window redraw that Robolectric never makes.
internal fun ComponentRule.picture(node: SemanticsNodeInteraction): Bitmap {
    val bounds = node.fetchSemanticsNode().boundsInWindow
    val bitmap = Bitmap.createBitmap(bounds.width.toInt(), bounds.height.toInt(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.translate(-bounds.left, -bounds.top)
    runOnUiThread { activity.window.decorView.draw(canvas) }
    return bitmap
}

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

    private fun saveGarden(name: String) = save(name, rule.picture(rule.onNodeWithTag("garden")))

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
            "rainy-level" to Game(level = 3, isRaining = true).let { it.copy(weeds = listOf(it.maxWeedHealth * 0.6) + it.weeds.drop(3)) },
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
    fun leafFall() {
        val start = Game(level = 3, upgrades = mapOf(Upgrade.Hoe to 2, Upgrade.Rake to 1), leafFallStepsLeft = LEAF_FALL_STEPS)
        rule.setContent { AfkTheme { Garden(start) } }
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(400)
        saveGarden("leaf-fall")
    }

    @Test
    fun rain() {
        val start = Game(level = 5, upgrades = mapOf(Upgrade.Hoe to 2, Upgrade.Hose to 1), rainStepsLeft = RAIN_STEPS)
        rule.setContent { AfkTheme { Garden(start.copy(weeds = start.weeds.map { it * 0.6 })) } }
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(400)
        saveGarden("rain")
    }

    /** Shows [game] right after a hit that crits, [millis] into the effects. */
    private fun saveCrit(name: String, game: Game, millis: Long) {
        fun Game.nextHit() = generateSequence(this) { it.step(AllCrits) }.first { it.hits.isNotEmpty() }
        var shown by mutableStateOf(game)
        rule.setContent { AfkTheme { Garden(shown) } }
        rule.mainClock.autoAdvance = false
        rule.runOnIdle { shown = game.nextHit() }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(millis)
        saveGarden(name)
        // Bursts and sweeps are silent for screen readers.
        val node = rule.onNodeWithTag("garden").fetchSemanticsNode()
        assertEquals(listOf(SemanticsProperties.TestTag), node.config.map { it.key })
        assertTrue(node.children.isEmpty())
    }

    @Test
    fun critOnTheCurrentWeed() = saveCrit("crit", Game(weeds = listOf(6.0, 10.0, 10.0, 10.0)), 100)

    @Test
    fun rakeSweepWithCrits() {
        val upgrades = mapOf(Upgrade.Rake to 2, Upgrade.Hose to 1)
        val start = Game(level = 4, upgrades = upgrades, weeds = List(2) { 3.0 } + List(5) { 20.0 })
        // The next step is the rake's.
        saveCrit("rake-sweep", start.copy(stepsLeft = start.stepsLeft - 39), 250)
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

    /** The cards with the longest texts. */
    private fun offer() = GameViewModel(
        Game(gold = 10.0, weeds = emptyList(), offer = Offer(listOf(Upgrade.WeedKiller, Upgrade.Hose, Upgrade.Rake))),
    )

    @Test
    @Config(qualifiers = "h1500dp")
    fun inventoryWithEverything() =
        saveScreen("inventory-all", GameViewModel(Game(level = 6, upgrades = Upgrade.entries.associateWith { 1 })))

    private val pastRuns = listOf(
        RunRecord(1_766_000_000_000, 3, 18, 40.0, 10.0, 1, 2, mapOf(Upgrade.Hoe to 2)),
        RunRecord(
            1_766_100_000_000, 7, 63, 251.3, 185.0, 5, 1,
            mapOf(Upgrade.Hoe to 2, Upgrade.Rake to 2, Upgrade.Hose to 1, Upgrade.Clover to 1, Upgrade.Stall to 1),
        ),
        RunRecord(1_766_200_000_000, 2, 11, 20.0, 0.0, 0, 1, mapOf(Upgrade.Hoe to 1)),
    )

    private fun pastRunsPage(page: Page) = GameViewModel(store = MemoryRunStore(pastRuns)).apply { show(page) }

    @Test
    fun highscoresAndHistory() = saveScreen("runs", pastRunsPage(Page.Runs))

    @Test
    @Config(qualifiers = "+night")
    fun runSummaryInDark() = saveScreen("run-summary-dark", pastRunsPage(Page.RunDetail(pastRuns[1])))

    @Test
    fun runOver() = saveScreen(
        "run-over",
        GameViewModel(store = MemoryRunStore(pastRuns.take(1))).apply { while (!game.isOver) step() },
    )

    private fun normalPlay() = GameViewModel().apply { while (game.gold < 4) step() }

    private fun saveScreen(name: String, viewModel: GameViewModel) {
        rule.setContent { AfkTheme { GameScreen(viewModel) } }
        save(name, rule.picture(rule.onRoot()))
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
