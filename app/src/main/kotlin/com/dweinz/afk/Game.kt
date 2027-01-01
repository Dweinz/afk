package com.dweinz.afk

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.random.Random

// Balance values; n is the upgrade's current level.
const val STEPS_PER_SECOND = 10
const val STEPS_PER_OFFER = 10 * STEPS_PER_SECOND
private const val CARDS_PER_OFFER = 3

private fun weedCount(level: Int) = 4 + level
private fun weedHealth(level: Int) = 10 * 1.3.pow(level - 1)
private fun goldPerWeed(level: Int) = 1 + level

private const val REFRESH_BASE_PRICE = 10
private const val REFRESH_PRICE_GROWTH = 1.5

// Rainy levels: one level in RAINY_LEVEL_ODDS, from RAINY_LEVEL_FIRST on and never twice in a row.
// Not the same as the short rain showers below, which can fall on any level from RAIN_FIRST_LEVEL.
private const val RAINY_LEVEL_ODDS = 5
private const val RAINY_LEVEL_FIRST = 3
private const val RAINY_LEVEL_HEALTH_FACTOR = 1.5
private const val RAINY_LEVEL_GOLD_FACTOR = 1.5
/** Health each weed on a rainy level grows back per second, as a percentage of its maximum. */
private const val RAINY_LEVEL_GROWTH_PERCENT = 3.0

private fun maxWeedHealth(level: Int, isRaining: Boolean) =
    weedHealth(level) * if (isRaining) RAINY_LEVEL_HEALTH_FACTOR else 1.0

/** Leaves don't fall before this level, so that a run always gets going. */
private const val LEAF_FALL_FIRST_LEVEL = 3

/** Chance in each step that leaves start to fall: about once every 30 s. */
private const val LEAF_FALL_CHANCE = 1.0 / (30 * STEPS_PER_SECOND)

/** How long a leaf fall lasts, during which every weapon misses. */
const val LEAF_FALL_STEPS = 3 * STEPS_PER_SECOND

/** It doesn't rain before this level. */
private const val RAIN_FIRST_LEVEL = 5

/** Chance in each step that it starts to rain: about once every 40 s. */
private const val RAIN_CHANCE = 1.0 / (40 * STEPS_PER_SECOND)

/** How long the rain lasts, during which every weed heals. */
const val RAIN_STEPS = 5 * STEPS_PER_SECOND

/** Health each weed gets back per second of rain, as a percentage of a fresh weed's. */
private const val RAIN_HEAL_PERCENT = 5.0

/** Hits the first [targets] weeds every [interval] steps. Frida hits as many as her level. */
class Attack(val interval: Int, val targets: Int = Int.MAX_VALUE)

/** The ones with an [attack] are weapons. */
enum class Upgrade(val attack: Attack? = null) {
    Hoe(Attack(interval = STEPS_PER_SECOND / 2, targets = 1)),
    WeedKiller(Attack(interval = STEPS_PER_SECOND / 2)),
    Hose(Attack(interval = STEPS_PER_SECOND / 5, targets = 3)),
    Rake(Attack(interval = 4 * STEPS_PER_SECOND)),
    /** Clears weeds outright, then sleeps until her next visit. */
    Frida(Attack(interval = 10 * STEPS_PER_SECOND)),
    Plant,
    Gloves,
    Clover,
    Whetstone,
    Stall,
    Sundial,
    ;

    val isWeapon get() = attack != null
}

/**
 * The one stat [upgrade] controls: damage per second to each weed hit (per hit for
 * the rake), weeds Frida clears per visit, gold per second, a percentage, or seconds per level.
 */
private fun stat(upgrade: Upgrade, levels: Map<Upgrade, Int>): Double {
    val n = levels[upgrade] ?: 0
    fun damageFactor() = 1 + stat(Upgrade.Gloves, levels) / 100
    return when (upgrade) {
        Upgrade.Hoe -> (1 + 2 * n) * damageFactor()
        Upgrade.WeedKiller -> 0.5 * n * damageFactor()
        Upgrade.Hose -> 0.8 * n * damageFactor()
        Upgrade.Rake -> 2.5 * n * damageFactor()
        Upgrade.Frida -> n.toDouble()
        Upgrade.Plant -> 0.5 * n
        Upgrade.Gloves, Upgrade.Stall -> 20.0 * n
        Upgrade.Clover -> min(10.0 + 10 * n, 100.0)
        Upgrade.Whetstone -> 200.0 + 50 * n
        Upgrade.Sundial -> 30.0 + 5 * n
    }
}

private fun stepsPerLevel(upgrades: Map<Upgrade, Int>) = (stat(Upgrade.Sundial, upgrades) * STEPS_PER_SECOND).toInt()

/**
 * One hit by [weapon] on [weeds], which are places in the level's bed counted from 0.
 * A miss, in a leaf fall, does no damage and is never a crit.
 */
data class Hit(val weapon: Upgrade, val isCrit: Boolean, val weeds: IntRange, val isMiss: Boolean = false)

/** Upgrades to choose from after a cleared level. */
data class Offer(val cards: List<Upgrade>, val stepsLeft: Int = STEPS_PER_OFFER)

/** One run. The defaults are a new run. */
data class Game(
    val level: Int = 1,
    /** Rainy levels have tougher weeds that grow back, and pay more for them. */
    val isRaining: Boolean = false,
    val gold: Double = 0.0,
    val upgrades: Map<Upgrade, Int> = mapOf(Upgrade.Hoe to 1),
    /** Health of each remaining weed; the first is the next to be cleared. Empty during an offer. */
    val weeds: List<Double> = newWeeds(level, isRaining),
    val stepsLeft: Int = stepsPerLevel(upgrades),
    /** Set from when [level] is cleared until a card is picked. */
    val offer: Offer? = null,
    /** Times Refresh has been used in this run. */
    val refreshes: Int = 0,
    /** The hits in the latest step. Empty in a new level and during an offer. */
    val hits: List<Hit> = emptyList(),
    /** Weeds cleared in this run. */
    val weedsCleared: Int = 0,
    /** All gold gained in this run, whether spent or not. */
    val goldEarned: Double = 0.0,
    /** Offers whose time ran out, so that the first card was picked. */
    val autoPicks: Int = 0,
    /** Steps left of the leaf fall, including the latest. 0 when no leaves are falling. */
    val leafFallStepsLeft: Int = 0,
    /** Steps left of the rain, including the latest. 0 when it isn't raining. */
    val rainStepsLeft: Int = 0,
) {
    val isOver get() = stepsLeft == 0
    val isLeafFall get() = leafFallStepsLeft > 0
    val isRain get() = rainStepsLeft > 0
    val maxWeedHealth get() = maxWeedHealth(level, isRaining)
    val startingWeeds get() = weedCount(level)

    /** Place of the first remaining weed. Weeds are always cleared from the front. */
    val firstWeed get() = startingWeeds - weeds.size
    val refreshPrice get() = floor(REFRESH_BASE_PRICE * REFRESH_PRICE_GROWTH.pow(refreshes))
    val canRefresh get() = offer != null && gold >= refreshPrice
    /** Refresh prices are whole, so rounding drops only the drift of adding fractions of gold. */
    val goldSpent get() = round(goldEarned - gold)

    fun upgradeLevel(upgrade: Upgrade) = upgrades[upgrade] ?: 0

    fun stat(upgrade: Upgrade) = stat(upgrade, upgrades)

    /** This game with [upgrade] one level higher. */
    fun raised(upgrade: Upgrade) = copy(upgrades = upgrades + (upgrade to upgradeLevel(upgrade) + 1))

    /** Takes [upgrade] from the offer and starts the next level, which may be rainy. */
    fun pick(upgrade: Upgrade, random: Random = Random): Game {
        if (offer == null || upgrade !in offer.cards) return this
        val next = level + 1
        val rains = next >= RAINY_LEVEL_FIRST && !isRaining && random.nextInt(RAINY_LEVEL_ODDS) == 0
        return Game(
            level = next,
            isRaining = rains,
            gold = gold,
            upgrades = raised(upgrade).upgrades,
            refreshes = refreshes,
            weedsCleared = weedsCleared,
            goldEarned = goldEarned,
            autoPicks = autoPicks,
        )
    }

    /** Draws cards that would change their own stat, leaving out [showing]. */
    private fun newOffer(random: Random, showing: List<Upgrade> = emptyList()) = Offer(
        (Upgrade.entries - showing.toSet())
            .filter { raised(it).stat(it) != stat(it) }
            .shuffled(random)
            .take(CARDS_PER_OFFER),
    )

    /** Pays for an offer of upgrades that aren't showing. */
    fun refresh(random: Random = Random): Game {
        if (offer == null || !canRefresh) return this
        return copy(
            gold = gold - refreshPrice,
            offer = newOffer(random, showing = offer.cards),
            refreshes = refreshes + 1,
        )
    }

    /** The hits of the weapons whose turn it is in the coming step, with one crit roll each unless they [miss]. */
    private fun nextHits(random: Random, miss: Boolean): List<Hit> {
        val step = stepsPerLevel(upgrades) - stepsLeft + 1
        return Upgrade.entries.mapNotNull { weapon ->
            val attack = weapon.attack
            if (attack == null || upgradeLevel(weapon) == 0 || step % attack.interval != 0) return@mapNotNull null
            val targets = if (weapon == Upgrade.Frida) upgradeLevel(weapon) else attack.targets
            Hit(
                weapon,
                isCrit = !miss && random.nextDouble() * 100 < stat(Upgrade.Clover),
                weeds = firstWeed until firstWeed + min(targets, weeds.size),
                isMiss = miss,
            )
        }
    }

    /** What [hit] takes from each weed it hits. */
    private fun damage(hit: Hit): Double {
        val base = when (hit.weapon) {
            Upgrade.Rake -> stat(hit.weapon)
            // No weed is tougher than a fresh one.
            Upgrade.Frida -> maxWeedHealth
            else -> stat(hit.weapon) * hit.weapon.attack!!.interval / STEPS_PER_SECOND
        }
        return when {
            hit.isMiss -> 0.0
            hit.isCrit -> base * stat(Upgrade.Whetstone) / 100
            else -> base
        }
    }

    /** Advances the run by 0.1 s. */
    fun step(random: Random = Random): Game {
        if (isOver) return this
        if (offer != null) {
            return if (offer.stepsLeft == 1) {
                copy(autoPicks = autoPicks + 1).pick(offer.cards.first(), random)
            } else {
                copy(offer = offer.copy(stepsLeft = offer.stepsLeft - 1))
            }
        }
        val income = stat(Upgrade.Plant) / STEPS_PER_SECOND
        val rainGold = if (isRaining) RAINY_LEVEL_GOLD_FACTOR else 1.0
        val weedGold = goldPerWeed(level) * (1 + stat(Upgrade.Stall) / 100) * rainGold
        val growth = if (isRaining) maxWeedHealth * RAINY_LEVEL_GROWTH_PERCENT / 100 / STEPS_PER_SECOND else 0.0

        val leafFall = when {
            isLeafFall -> leafFallStepsLeft - 1
            level >= LEAF_FALL_FIRST_LEVEL && random.nextDouble() < LEAF_FALL_CHANCE -> LEAF_FALL_STEPS
            else -> 0
        }
        val rain = when {
            isRain -> rainStepsLeft - 1
            level >= RAIN_FIRST_LEVEL && random.nextDouble() < RAIN_CHANCE -> RAIN_STEPS
            else -> 0
        }
        val newHits = nextHits(random, miss = leafFall > 0)
        val heal = if (rain > 0) maxWeedHealth * RAIN_HEAL_PERCENT / 100 / STEPS_PER_SECOND else 0.0
        // No weed is hit harder than the ones before it, so they are cleared from the front. A rainy level's
        // growth and a shower's heal give every survivor the same amount, up to the same maximum, so they keep
        // that order; a weed already above the maximum doesn't grow, and isn't cut down either.
        val remaining = weeds
            .mapIndexed { i, health -> health - newHits.filter { firstWeed + i in it.weeds }.sumOf(::damage) }
            .filter { it > 0 }
            .map { min(it + growth + heal, max(it, maxWeedHealth)) }
        val cleared = weeds.size - remaining.size
        val earned = income + cleared * weedGold
        val progressed = copy(
            gold = gold + earned,
            goldEarned = goldEarned + earned,
            weedsCleared = weedsCleared + cleared,
            weeds = remaining,
            leafFallStepsLeft = leafFall,
            rainStepsLeft = rain,
        )

        return if (remaining.isEmpty()) {
            progressed.copy(offer = newOffer(random), hits = emptyList())
        } else {
            progressed.copy(stepsLeft = stepsLeft - 1, hits = newHits)
        }
    }
}

private fun newWeeds(level: Int, isRaining: Boolean) = List(weedCount(level)) { maxWeedHealth(level, isRaining) }
