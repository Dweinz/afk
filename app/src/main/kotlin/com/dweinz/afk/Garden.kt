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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the garden shows of a [Game]. */
data class GardenState(
    /** Weeds at the start of the level, which decides the layout. */
    val startingWeeds: Int,
    /** Slot of each remaining weed; the first is the next to be cleared. */
    val weeds: List<Int>,
    /** Health of each remaining weed, 0..1. */
    val health: List<Float>,
    /** 0 is no plant, 3 is fully grown. */
    val plantStage: Int,
    val hasWeedKiller: Boolean,
    val hasHose: Boolean,
    val hasRake: Boolean,
    /** Slot of the weed the hoe is walking from, or null when it is at the first weed. */
    val walkFrom: Int?,
    /** How far the hoe has walked to the first weed, 0..1. */
    val walkProgress: Float,
    /** Leaves are falling, and the weapons miss. */
    val leafFall: Boolean,
    /** It is raining, and the weeds heal. */
    val rain: Boolean,
)

fun gardenState(game: Game) = GardenState(
    startingWeeds = game.startingWeeds,
    weeds = game.weeds.indices.map { game.firstWeed + it },
    health = game.weeds.map { (it / game.maxWeedHealth).toFloat().coerceIn(0f, 1f) },
    plantStage = game.upgradeLevel(Upgrade.Plant).coerceAtMost(3),
    hasWeedKiller = game.upgradeLevel(Upgrade.WeedKiller) > 0,
    hasHose = game.upgradeLevel(Upgrade.Hose) > 0,
    hasRake = game.upgradeLevel(Upgrade.Rake) > 0,
    // Weeds are cleared from the front, so the hoe was at the one just before.
    walkFrom = if (game.walkStepsLeft > 0) game.firstWeed - 1 else null,
    walkProgress = 1 - game.walkStepsLeft.toFloat() / game.walkSteps,
    leafFall = game.isLeafFall,
    rain = game.isRain,
)

/** Slots of the weeds that took a crit in the latest step, including the ones it cleared. */
fun critWeeds(game: Game): Set<Int> = game.hits.filter { it.isCrit }.flatMap { it.weeds }.toSet()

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

/** Where the plant and the tools stand; everything about weeds is below it. */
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

/** A crit's burst, clear of both kinds of health bar. */
fun burstBounds(weed: Rect): Rect {
    val radius = (waitingHealthBarBounds(weed).top - weed.top) / 2
    return Rect(Offset(weed.center.x, weed.top + radius), radius)
}

/** Where the plant or a tool stands on the grass. */
private fun decorBase(upgrade: Upgrade, gardenWidth: Float) = Offset(
    gardenWidth * when (upgrade) {
        Upgrade.Plant -> 0.2f
        Upgrade.Hose -> 0.38f
        Upgrade.Rake -> 0.53f
        Upgrade.WeedKiller -> 0.7f
        else -> error("$upgrade doesn't stand on the grass")
    },
    DECOR_BASE,
)

/** The space the plant, fully grown, or a tool takes up. */
fun decorBounds(upgrade: Upgrade, gardenWidth: Float): Rect {
    val base = decorBase(upgrade, gardenWidth)
    fun around(left: Float, right: Float, height: Float) =
        Rect(base.x - left, base.y - height, base.x + right, base.y)
    return when (upgrade) {
        Upgrade.Plant -> around(23f, 23f, 63f)
        Upgrade.Hose -> around(17f, 21f, 35f)
        Upgrade.Rake -> around(12f, 12f, 56f)
        else -> around(22f, 11f, 45f)
    }
}

/** Everything the hoe touches during its swing. */
fun hoeBounds(weed: Rect) = Rect(weed.left - 30, weed.bottom - 36, weed.left + 2, weed.bottom)

/** Where the hoe is: at the first weed, or on its way there. */
fun hoeBounds(state: GardenState, gardenWidth: Float): Rect {
    val at = hoeBounds(weedBounds(state.weeds.first(), state.startingWeeds, gardenWidth))
    val from = state.walkFrom ?: return at
    return lerp(hoeBounds(weedBounds(from, state.startingWeeds, gardenWidth)), at, state.walkProgress)
}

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

/** What moves or shows up because of the hits in one level. */
private class HitEffects {
    /** The latest game whose hits have been shown. */
    var shown: Game? = null

    /** 0 and 1 are a hit, 0.5 is the raised hoe. */
    val swing = Animatable(0f)

    /** The rake's way across the bed; at 1 it is back in its place. */
    val sweep = Animatable(1f)

    /** The slots showing a crit, with the job that ends each. */
    val bursts = mutableStateMapOf<Int, Job>()
}

@Composable
private fun rememberHitEffects(game: Game): HitEffects {
    val effects = remember(game.level) { HitEffects() }
    val scope = rememberCoroutineScope()
    SideEffect {
        if (game == effects.shown) return@SideEffect
        val isFirst = effects.shown == null
        effects.shown = game
        fun hasHit(weapon: Upgrade) = game.hits.any { it.weapon == weapon }

        // Starting over at each hit keeps the swing in time with the damage.
        if (isFirst || hasHit(Upgrade.Hoe)) {
            scope.launch {
                effects.swing.snapTo(0f)
                effects.swing.animateTo(1f, infiniteRepeatable(tween(SWING_MILLIS, easing = LinearEasing)))
            }
        }
        if (hasHit(Upgrade.Rake)) {
            scope.launch {
                effects.sweep.snapTo(0f)
                effects.sweep.animateTo(1f, tween(SWEEP_MILLIS, easing = LinearEasing))
            }
        }
        critWeeds(game).forEach { slot ->
            effects.bursts[slot]?.cancel()
            effects.bursts[slot] = scope.launch {
                // Not an animation, so that the burst also stays when animations are off.
                delay(BURST_MILLIS)
                effects.bursts -= slot
            }
        }
    }
    return effects
}

private val SWING_MILLIS = Upgrade.Hoe.attack!!.interval * 1000 / STEPS_PER_SECOND
private const val SWEEP_MILLIS = 500
private const val BURST_MILLIS = 700L

/** A picture of [game]. Purely decorative, and silent for screen readers. */
@Composable
fun Garden(game: Game) {
    val state = gardenState(game)
    val exits = rememberExits(state)
    val effects = rememberHitEffects(game)
    // Looks at rest at 0 and 1, where it stays when animations are off.
    val transition = rememberInfiniteTransition()
    val sway = transition.animateFloat(0f, 1f, infiniteRepeatable(tween(3000, easing = LinearEasing)))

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
                drawPlant(state.plantStage, decorBase(Upgrade.Plant, width))
                if (state.hasHose) drawHose(decorBase(Upgrade.Hose, width))
                val isSweeping = effects.sweep.value < 1
                if (state.hasRake && !isSweeping) drawRake(decorBase(Upgrade.Rake, width))
                if (state.hasWeedKiller) drawWeedKiller(decorBase(Upgrade.WeedKiller, width))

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
                // A walking hoe is carried, not swung.
                drawHoe(hoeBounds(state, width), if (state.walkFrom == null) effects.swing.value else 0f)
                if (isSweeping) drawSweepingRake(effects.sweep.value, width)
                effects.bursts.keys.forEach {
                    drawBurst(burstBounds(weedBounds(it, state.startingWeeds, width)))
                }
                // Last, so that nothing covers the health bars. A waiting weed has one once it is damaged.
                state.weeds.zip(state.health).drop(1).filter { (_, health) -> health < 1 }.forEach { (slot, health) ->
                    drawHealthBar(waitingHealthBarBounds(weedBounds(slot, state.startingWeeds, width)), health)
                }
                drawHealthBar(healthBarBounds(current, width), state.health.first())
                if (state.leafFall) drawFallingLeaves(sway.value, width)
                if (state.rain) drawRain(sway.value, width)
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
private val HoseBlue = Color(0xFF2F7FE0)
private val RainBlue = Color(0xFF6FA8DC)
private val AutumnLeaves = listOf(Color(0xFFE8892B), Color(0xFFD2452B), Color(0xFFF2C230))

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

/** A broad leaf from its stalk at the origin, pointing up, for a length of 1. */
private val fallingLeaf by lazy {
    Path().apply {
        moveTo(0f, 0f)
        quadraticTo(-0.55f, -0.45f, 0f, -1f)
        quadraticTo(0.55f, -0.45f, 0f, 0f)
        close()
    }
}

/** Leaves falling over the whole garden; [phase] 0..1 moves them down a round. */
private fun DrawScope.drawFallingLeaves(phase: Float, width: Float) {
    val count = 14
    repeat(count) { i ->
        // Spread across the width and staggered in height, so some are always in view.
        val x = width * (i + 0.5f) / count + 10 * sin(2 * PI.toFloat() * (2 * phase + i * 0.37f))
        val y = ((phase + i * 0.618f) % 1f) * (GARDEN_HEIGHT + 20) - 10
        withTransform({
            translate(x, y)
            rotate(60 * sin(2 * PI.toFloat() * (phase + i * 0.29f)) + i * 47, Offset.Zero)
            scale(14f, 14f, Offset.Zero)
        }) {
            drawPath(fallingLeaf, AutumnLeaves[i % AutumnLeaves.size])
            drawLine(Outline, Offset(0f, 0.1f), Offset(0f, -0.8f), 0.06f, alpha = 0.4f)
        }
    }
}

/** Rain slanting over the whole garden; [phase] 0..1 moves the drops down several rounds. */
private fun DrawScope.drawRain(phase: Float, width: Float) {
    val count = 40
    repeat(count) { i ->
        // Spread across the width and staggered in height, so the rain looks even.
        val x = width * (i + 0.5f) / count
        val y = ((4 * phase + i * 0.618f) % 1f) * (GARDEN_HEIGHT + 20) - 10
        drawLine(RainBlue, Offset(x, y), Offset(x - 4, y + 12), 1.5f, StrokeCap.Round, alpha = 0.8f)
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

/** [phase] 0 and 1 are the hit, 0.5 is the raised hoe. */
private fun DrawScope.drawHoe(bounds: Rect, phase: Float) {
    val grip = bounds.bottomLeft + Offset(4f, -4f)
    val lift = (1 - cos(2 * PI.toFloat() * phase)) / 2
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

/** A coiled hose on a reel, with the nozzle hanging down. */
private fun DrawScope.drawHose(base: Offset) {
    val hub = base + Offset(0f, -19f)
    listOf(-13f, 13f).forEach {
        drawLine(Outline, hub, base + Offset(it, -1.5f), 5f, StrokeCap.Round)
        drawLine(Wood, hub, base + Offset(it, -1.5f), 2.5f, StrokeCap.Round)
    }
    val end = base + Offset(17.5f, -10f)
    drawLine(Outline, hub + Offset(13f, 0f), end, 6f, StrokeCap.Round)
    drawCircle(Outline, 16f, hub)
    drawCircle(HoseBlue, 14.5f, hub)
    listOf(11f, 7.5f).forEach { drawCircle(Outline, it, hub, style = Stroke(1.2f)) }
    drawCircle(Outline, 4.5f, hub)
    drawCircle(Steel, 3f, hub)
    drawLine(HoseBlue, hub + Offset(13f, 0f), end, 3.5f, StrokeCap.Round)
    drawLine(Outline, end, end + Offset(0f, 6f), 6f, StrokeCap.Round)
    drawLine(Petal, end, end + Offset(0f, 6f), 3.5f, StrokeCap.Round)
}

private fun DrawScope.drawRake(base: Offset) =
    drawRake(base + Offset(0f, -8f), width = 19f, tines = 5, tineLength = 6.5f, handle = 46f, stroke = 2f)

/** Drawn along the bed's whole depth and pulled to the right by its handle. */
private fun DrawScope.drawSweepingRake(progress: Float, width: Float) {
    val head = Offset(BED_LEFT + (width - BED_LEFT) * progress, (BED_TOP + BED_BOTTOM) / 2)
    rotate(90f, head) {
        drawRake(head, width = BED_BOTTOM - BED_TOP - 6, tines = 9, tineLength = 13f, handle = 80f, stroke = 3.5f)
    }
}

/** Tines pointing down from [head], the middle of the crossbar, and the handle up. */
private fun DrawScope.drawRake(head: Offset, width: Float, tines: Int, tineLength: Float, handle: Float, stroke: Float) {
    val left = head - Offset(width / 2, 0f)
    fun draw(handleColor: Color, headColor: Color, stroke: Float) {
        drawLine(handleColor, head, head - Offset(0f, handle), stroke, StrokeCap.Round)
        drawLine(headColor, left, left + Offset(width, 0f), stroke, StrokeCap.Round)
        repeat(tines) {
            val tine = left + Offset(width * it / (tines - 1), 0f)
            drawLine(headColor, tine, tine + Offset(0f, tineLength), stroke * 0.8f, StrokeCap.Round)
        }
    }
    draw(Outline, Outline, stroke + 2)
    draw(Wood, Steel, stroke)
}

/** A star with a radius of 1. */
private val burst by lazy {
    Path().apply {
        repeat(24) {
            val angle = it * PI.toFloat() / 12
            val radius = if (it % 2 == 0) 1f else 0.68f
            val x = sin(angle) * radius
            val y = -cos(angle) * radius
            if (it == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
}

/** A spiky burst with an exclamation mark. */
private fun DrawScope.drawBurst(bounds: Rect) = withTransform({
    translate(bounds.center.x, bounds.center.y)
    scale(bounds.width / 2, bounds.width / 2, Offset.Zero)
}) {
    drawPath(burst, Outline)
    scale(0.86f, Offset.Zero) { drawPath(burst, Color.White) }
    drawLine(Health, Offset(0f, -0.4f), Offset(0f, 0.08f), 0.24f, StrokeCap.Round)
    drawCircle(Health, 0.14f, Offset(0f, 0.42f))
}
