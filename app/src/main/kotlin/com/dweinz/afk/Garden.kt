package com.dweinz.afk

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.launch

/** What the garden shows of a [Game]. */
data class GardenState(
    /** Weeds at the start of the level, which decides the layout. */
    val startingWeeds: Int,
    /** Slot of each remaining weed; the first is the one being attacked. */
    val weeds: List<Int>,
    /** Health of each remaining weed, 0..1. */
    val health: List<Float>,
    /** 0 is no plant, 3 is fully grown. */
    val plantStage: Int,
    val hasWeedKiller: Boolean,
)

fun gardenState(game: Game) = GardenState(
    startingWeeds = game.startingWeeds,
    // Weeds are always cleared from the front, so the last one keeps the last slot.
    weeds = game.weeds.indices.map { game.startingWeeds - game.weeds.size + it },
    health = game.weeds.map { (it / game.maxWeedHealth).toFloat().coerceIn(0f, 1f) },
    plantStage = game.upgradeLevel(Upgrade.Plant).coerceAtMost(3),
    hasWeedKiller = game.upgradeLevel(Upgrade.WeedKiller) > 0,
)

/** Slots in [before]'s layout whose weeds are gone in [after]. */
fun clearedWeeds(before: GardenState, after: GardenState): List<Int> = when {
    after.startingWeeds > before.startingWeeds -> before.weeds
    after.startingWeeds == before.startingWeeds -> before.weeds - after.weeds.toSet()
    else -> emptyList() // The run started over.
}

// Layout, in dp. Rows fill from the back, left to right, and are cleared in the
// same order. So the space above and to the left of the current weed is always
// free for its health bar and the hoe.
const val GARDEN_HEIGHT = 180f
private const val HORIZON = 48f
private const val SOIL_TOP = 68f

/** Where the plant and the weed killer stand; everything about weeds is below it. */
const val DECOR_BASE = 66f
private const val BED_TOP = 82f
private const val BED_BOTTOM = 174f
private const val BED_LEFT = 32f
private const val BED_RIGHT_MARGIN = 8f
private const val MAX_WEED_SIZE = 48f

fun weedBounds(slot: Int, startingWeeds: Int, gardenWidth: Float): Rect {
    val bedWidth = gardenWidth - BED_LEFT - BED_RIGHT_MARGIN
    val bedHeight = BED_BOTTOM - BED_TOP
    fun columns(rows: Int) = (startingWeeds + rows - 1) / rows
    fun cellSize(rows: Int) = min(bedWidth / columns(rows), bedHeight / rows)

    val rows = (1..startingWeeds).maxBy(::cellSize)
    val columns = columns(rows)
    val center = Offset(
        BED_LEFT + bedWidth / columns * (slot % columns + 0.5f),
        BED_TOP + bedHeight / rows * (slot / columns + 0.5f),
    )
    return Rect(center, min(cellSize(rows), MAX_WEED_SIZE) / 2)
}

/** The current weed's health bar, above it. */
fun healthBarBounds(weed: Rect, gardenWidth: Float): Rect {
    val left = (weed.center.x - 20).coerceIn(2f, gardenWidth - 42)
    return Rect(Offset(left, weed.top - 10), Size(40f, 8f))
}

/** A waiting weed's smaller health bar, at its foot so that it never covers another weed. */
fun waitingHealthBarBounds(weed: Rect): Rect {
    val margin = weed.width * 0.1f
    val height = (weed.height * 0.12f).coerceIn(3f, 5f)
    return Rect(weed.left + margin, weed.bottom - height, weed.right - margin, weed.bottom)
}

/** Everything the hoe touches during its swing. */
fun hoeBounds(weed: Rect) = Rect(weed.left - 30, weed.bottom - 36, weed.left + 2, weed.bottom)

/** Weeds cleared in the same step, on their way out. */
private class Exit(val startingWeeds: Int, val slots: List<Int>) {
    val progress = Animatable(0f)
}

@Composable
private fun rememberExits(state: GardenState): List<Exit> {
    val exits = remember { mutableStateListOf<Exit>() }
    val shown = remember { arrayOf(state) }
    val scope = rememberCoroutineScope()
    // Runs before the frame is drawn, so a cleared weed never blinks.
    SideEffect {
        val before = shown[0]
        shown[0] = state
        val cleared = clearedWeeds(before, state)
        if (cleared.isNotEmpty()) {
            val exit = Exit(before.startingWeeds, cleared)
            exits += exit
            scope.launch {
                exit.progress.animateTo(1f, tween(EXIT_MILLIS))
                exits -= exit
            }
        }
    }
    return exits
}

private const val EXIT_MILLIS = 350

/** A picture of [game]. Purely decorative: the status text says the same. */
@Composable
fun Garden(game: Game) {
    val state = gardenState(game)
    val exits = rememberExits(state)
    // Both phases look at rest at 0 and 1, where they stay when animations are off.
    val transition = rememberInfiniteTransition()
    val sway = transition.animateFloat(0f, 1f, infiniteRepeatable(tween(3000, easing = LinearEasing)))
    val swing = transition.animateFloat(0f, 1f, infiniteRepeatable(tween(800, easing = LinearEasing)))

    val shape = MaterialTheme.shapes.medium // The same as the offer's cards
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(GARDEN_HEIGHT.dp)
            .testTag("garden"),
    ) {
        val width = size.width / density
        fun swayAngle(slot: Int) = 4 * sin(2 * PI.toFloat() * sway.value + slot)

        // Modifier.clip would add the shape to the semantics.
        clipPath(Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@Canvas)) }) {
            // Everything below is drawn in dp.
            scale(density, Offset.Zero) {
                drawScenery(width)
                drawPlant(state.plantStage, Offset(width * 0.2f, DECOR_BASE))
                if (state.hasWeedKiller) drawWeedKiller(Offset(width * 0.7f, DECOR_BASE))

                val current = weedBounds(state.weeds.first(), state.startingWeeds, width)
                drawSpotlight(current)
                state.weeds.forEach {
                    drawWeed(weedBounds(it, state.startingWeeds, width), swayAngle(it))
                }
                exits.forEach { exit ->
                    val left = 1 - exit.progress.value
                    exit.slots.forEach {
                        drawWeed(weedBounds(it, exit.startingWeeds, width), swayAngle(it), left)
                    }
                }
                // Only the weed killer damages waiting weeds.
                state.weeds.zip(state.health).drop(1).filter { (_, health) -> health < 1 }.forEach { (slot, health) ->
                    drawHealthBar(waitingHealthBarBounds(weedBounds(slot, state.startingWeeds, width)), health)
                }
                drawHoe(hoeBounds(current), swing.value)
                drawHealthBar(healthBarBounds(current, width), state.health.first())
            }
        }
    }
}

private val Sky = Color(0xFF9BDCF5)
private val Sun = Color(0xFFFFD54A)
private val Hill = Color(0xFF8FD06A)
private val Grass = Color(0xFF6DB84A)
private val Soil = Color(0xFF6B4328)
private val Furrow = Color(0xFF5C3820)
private val WeedLeaf = Color(0xFF86D04B)
private val PlantGreen = Color(0xFF2F7D32)
private val Petal = Color(0xFFFFC928)
private val PetalCenter = Color(0xFFF08A1D)
private val Outline = Color(0xFF2B1B10)
private val Health = Color(0xFFE5393F)
private val Wood = Color(0xFFE0A860)
private val Steel = Color(0xFFDDE5EA)
private val Bloom = Color(0xFFF0569A)
private val Bottle = Color(0xFFF7F7F2)

private fun DrawScope.drawScenery(width: Float) {
    drawRect(Sky, size = Size(width, HORIZON + 10))
    drawCircle(Sun, 13f, Offset(width - 26, 22f))
    listOf(Offset(width * 0.42f, 20f), Offset(width * 0.82f, 30f)).forEach {
        drawCircle(Color.White, 6f, it + Offset(-8f, 2f))
        drawCircle(Color.White, 8f, it)
        drawCircle(Color.White, 6f, it + Offset(9f, 2f))
    }
    drawOval(Hill, Offset(-width * 0.1f, HORIZON - 14), Size(width * 0.7f, 50f))
    drawOval(Hill, Offset(width * 0.5f, HORIZON - 9), Size(width * 0.65f, 40f))
    drawRect(Grass, Offset(0f, HORIZON), Size(width, SOIL_TOP - HORIZON))
    drawRect(Soil, Offset(0f, SOIL_TOP), Size(width, GARDEN_HEIGHT - SOIL_TOP))
    var y = SOIL_TOP + 14
    while (y < GARDEN_HEIGHT) {
        drawLine(Furrow, Offset(0f, y), Offset(width, y), 3f)
        y += 16
    }
}

/** Leaves pointing [angles] degrees from straight up, from the origin, for a height of 1. */
private fun leaves(vararg angles: Int) = Path().apply {
    angles.forEach {
        val angle = it * PI.toFloat() / 180
        val length = 0.85f - 0.4f * sin(angle) * sin(angle)
        val along = Offset(sin(angle), -cos(angle)) * length
        val across = Offset(cos(angle), sin(angle)) * 0.13f
        val middle = along * 0.55f
        moveTo(0f, 0f)
        quadraticTo(middle.x - across.x, middle.y - across.y, along.x, along.y)
        quadraticTo(middle.x + across.x, middle.y + across.y, 0f, 0f)
        close()
    }
}

private val weedLeaves by lazy { leaves(-75, -42, 42, 75) }

/** A dandelion growing from the bottom of [bounds]; [left] is how much of it is left, 0..1. */
private fun DrawScope.drawWeed(bounds: Rect, angle: Float, left: Float = 1f) {
    withTransform({
        translate(bounds.bottomCenter.x, bounds.bottom - bounds.height * 0.05f)
        rotate(angle, Offset.Zero)
        scale(bounds.height * left, bounds.height * left, Offset.Zero)
    }) {
        drawPath(weedLeaves, WeedLeaf, alpha = left)
        drawLine(WeedLeaf, Offset.Zero, Offset(0f, -0.7f), 0.07f, alpha = left)
        drawCircle(Petal, 0.17f, Offset(0f, -0.74f), alpha = left)
        drawCircle(PetalCenter, 0.08f, Offset(0f, -0.74f), alpha = left)
    }
}

private fun DrawScope.drawSpotlight(weed: Rect) {
    val height = weed.height * 0.3f
    val topLeft = Offset(weed.left + 1, weed.bottom - height - 1)
    val size = Size(weed.width - 2, height)
    drawOval(Color.White, topLeft, size, alpha = 0.3f)
    drawOval(Color.White, topLeft, size, style = Stroke(1.5f))
}

private fun DrawScope.drawHealthBar(bounds: Rect, health: Float) {
    drawRoundRect(Outline, bounds.topLeft, bounds.size, CornerRadius(bounds.height * 0.3f))
    val inside = bounds.deflate(bounds.height * 0.2f)
    drawRect(Color.White, inside.topLeft, inside.size)
    drawRect(Health, inside.topLeft, Size(inside.width * health, inside.height))
}

/** [phase] 0 and 1 are the raised hoe, 0.5 is the hit. */
private fun DrawScope.drawHoe(bounds: Rect, phase: Float) {
    val grip = bounds.bottomLeft + Offset(4f, -4f)
    val lift = (1 + cos(2 * PI.toFloat() * phase)) / 2
    // Drawn along the x axis, blade down.
    rotate(-25 - 45 * lift, grip) {
        val head = grip + Offset(26f, 0f)
        drawLine(Outline, grip, head, 4.5f, StrokeCap.Round)
        drawLine(Wood, grip, head, 2.5f, StrokeCap.Round)
        drawLine(Outline, head, head + Offset(0f, 7f), 6f, StrokeCap.Round)
        drawLine(Steel, head, head + Offset(0f, 7f), 4f, StrokeCap.Round)
    }
}

private val plantLeaves by lazy { leaves(-60, -30, 30, 60) }

private fun DrawScope.drawPlant(stage: Int, base: Offset) {
    if (stage == 0) return
    val height = stage * 18f
    fun drawLeaves(y: Float, size: Float) = withTransform({
        translate(base.x, y)
        scale(size, size, Offset.Zero)
    }) { drawPath(plantLeaves, PlantGreen) }

    fun drawBloom(center: Offset, radius: Float) {
        repeat(6) {
            val angle = it * PI.toFloat() / 3
            drawCircle(Bloom, radius * 0.5f, center + Offset(cos(angle), sin(angle)) * radius * 0.6f)
        }
        drawCircle(Petal, radius * 0.4f, center)
    }

    val top = base - Offset(0f, height)
    drawLine(PlantGreen, base, top, 2f + stage * 0.5f, StrokeCap.Round)
    repeat(stage) { drawLeaves(base.y - it * 14f, 14f + stage * 5) }
    if (stage == 2) drawBloom(top, 6f)
    if (stage == 3) {
        listOf(Offset(-15f, 16f), Offset(15f, 16f)).forEach {
            drawLine(PlantGreen, top + Offset(0f, 30f), top + it, 2.5f, StrokeCap.Round)
            drawBloom(top + it, 7f)
        }
        drawBloom(top + Offset(0f, 2f), 9f)
    }
}

/** A spray bottle with a green cross on the label. */
private fun DrawScope.drawWeedKiller(base: Offset) {
    fun box(color: Color, x: Float, y: Float, width: Float, height: Float, corner: Float = 1.5f) =
        drawRoundRect(color, base + Offset(x, y), Size(width, height), CornerRadius(corner))

    box(Outline, -11f, -29f, 22f, 29f, 5f)
    box(Bottle, -9.5f, -27.5f, 19f, 26f, 4f)
    box(Outline, -4f, -35f, 8f, 7f)
    box(Health, -12f, -42f, 18f, 8f, 2f)
    box(Outline, -15f, -40f, 4f, 4f, 1f)
    box(Health, -9f, -35f, 3f, 6f)
    drawCircle(PlantGreen, 6f, base + Offset(0f, -14f))
    drawLine(Color.White, base + Offset(-3f, -17f), base + Offset(3f, -11f), 2f, StrokeCap.Round)
    drawLine(Color.White, base + Offset(3f, -17f), base + Offset(-3f, -11f), 2f, StrokeCap.Round)
    listOf(-43f, -38f, -33f).forEach { drawCircle(Color.White, 1.3f, base + Offset(-20f, it)) }
}
