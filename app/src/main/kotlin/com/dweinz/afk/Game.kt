package com.dweinz.afk

import kotlin.math.floor
import kotlin.math.min
import kotlin.math.pow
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

// Rain: one level in RAIN_ODDS, from RAIN_FIRST_LEVEL on and never twice in a row.
private const val RAIN_ODDS = 5
private const val RAIN_FIRST_LEVEL = 3
private const val RAIN_HEALTH_FACTOR = 1.5
private const val RAIN_GOLD_FACTOR = 1.5
/** Health each rainy weed grows back per second, as a percentage of its maximum. */
private const val RAIN_GROWTH_PER_SECOND = 3.0

private fun maxWeedHealth(level: Int, isRaining: Boolean) =
    weedHealth(level) * if (isRaining) RAIN_HEALTH_FACTOR else 1.0

/** Hits the first [targets] weeds every [interval] steps. */
class Attack(val interval: Int, val targets: Int = Int.MAX_VALUE)

/** The ones with an [attack] are weapons. */
enum class Upgrade(val attack: Attack? = null) {
    Hoe(Attack(interval = STEPS_PER_SECOND / 2, targets = 1)),
    WeedKiller(Attack(interval = STEPS_PER_SECOND / 2)),
    Hose(Attack(interval = STEPS_PER_SECOND / 5, targets = 3)),
    Rake(Attack(interval = 4 * STEPS_PER_SECOND)),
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
 * the rake), gold per second, a percentage, or seconds per level.
 */
private fun stat(upgrade: Upgrade, levels: Map<Upgrade, Int>): Double {
    val n = levels[upgrade] ?: 0
    fun damageFactor() = 1 + stat(Upgrade.Gloves, levels) / 100
    return when (upgrade) {
        Upgrade.Hoe -> (1 + 2 * n) * damageFactor()
        Upgrade.WeedKiller -> 0.5 * n * damageFactor()
        Upgrade.Hose -> 0.8 * n * damageFactor()
        Upgrade.Rake -> 2.5 * n * damageFactor()
        Upgrade.Plant -> 0.5 * n
        Upgrade.Gloves, Upgrade.Stall -> 20.0 * n
        Upgrade.Clover -> min(10.0 + 10 * n, 100.0)
        Upgrade.Whetstone -> 200.0 + 50 * n
        Upgrade.Sundial -> 30.0 + 5 * n
    }
}

private fun stepsPerLevel(upgrades: Map<Upgrade, Int>) = (stat(Upgrade.Sundial, upgrades) * STEPS_PER_SECOND).toInt()

/** One hit by [weapon] on [weeds], which are places in the level's bed counted from 0. */
data class Hit(val weapon: Upgrade, val isCrit: Boolean, val weeds: IntRange)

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
) {
    val isOver get() = stepsLeft == 0
    val maxWeedHealth get() = maxWeedHealth(level, isRaining)
    val startingWeeds get() = weedCount(level)

    /** Place of the first remaining weed. Weeds are always cleared from the front. */
    val firstWeed get() = startingWeeds - weeds.size
    val refreshPrice get() = floor(REFRESH_BASE_PRICE * REFRESH_PRICE_GROWTH.pow(refreshes))
    val canRefresh get() = offer != null && gold >= refreshPrice

    fun upgradeLevel(upgrade: Upgrade) = upgrades[upgrade] ?: 0

    fun stat(upgrade: Upgrade) = stat(upgrade, upgrades)

    /** This game with [upgrade] one level higher. */
    fun raised(upgrade: Upgrade) = copy(upgrades = upgrades + (upgrade to upgradeLevel(upgrade) + 1))

    /** Takes [upgrade] from the offer and starts the next level, which may be rainy. */
    fun pick(upgrade: Upgrade, random: Random = Random): Game {
        if (offer == null || upgrade !in offer.cards) return this
        val next = level + 1
        val rains = next >= RAIN_FIRST_LEVEL && !isRaining && random.nextInt(RAIN_ODDS) == 0
        return Game(
            level = next,
            isRaining = rains,
            gold = gold,
            upgrades = raised(upgrade).upgrades,
            refreshes = refreshes,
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

    /** The hits of the weapons whose turn it is in the coming step, with one crit roll each. */
    private fun nextHits(random: Random): List<Hit> {
        val step = stepsPerLevel(upgrades) - stepsLeft + 1
        return Upgrade.entries.mapNotNull { weapon ->
            val attack = weapon.attack
            if (attack == null || upgradeLevel(weapon) == 0 || step % attack.interval != 0) return@mapNotNull null
            Hit(
                weapon,
                isCrit = random.nextDouble() * 100 < stat(Upgrade.Clover),
                weeds = firstWeed until firstWeed + min(attack.targets, weeds.size),
            )
        }
    }

    /** What [hit] takes from each weed it hits. */
    private fun damage(hit: Hit): Double {
        val base = when (hit.weapon) {
            Upgrade.Rake -> stat(hit.weapon)
            else -> stat(hit.weapon) * hit.weapon.attack!!.interval / STEPS_PER_SECOND
        }
        return if (hit.isCrit) base * stat(Upgrade.Whetstone) / 100 else base
    }

    /** Advances the run by 0.1 s. */
    fun step(random: Random = Random): Game {
        if (isOver) return this
        if (offer != null) {
            return if (offer.stepsLeft == 1) {
                pick(offer.cards.first(), random)
            } else {
                copy(offer = offer.copy(stepsLeft = offer.stepsLeft - 1))
            }
        }
        val income = stat(Upgrade.Plant) / STEPS_PER_SECOND
        val rainGold = if (isRaining) RAIN_GOLD_FACTOR else 1.0
        val weedGold = goldPerWeed(level) * (1 + stat(Upgrade.Stall) / 100) * rainGold
        val growth = if (isRaining) maxWeedHealth * RAIN_GROWTH_PER_SECOND / 100 / STEPS_PER_SECOND else 0.0

        val newHits = nextHits(random)
        // No weed is hit harder than the ones before it, so they are cleared from the front.
        // Rain then grows every survivor by the same amount up to the same maximum, which keeps that order;
        // a weed already above the maximum doesn't grow, and isn't cut down either.
        val remaining = weeds
            .mapIndexed { i, health -> health - newHits.filter { firstWeed + i in it.weeds }.sumOf(::damage) }
            .filter { it > 0 }
            .map { maxOf(it, min(it + growth, maxWeedHealth)) }
        val newGold = gold + income + (weeds.size - remaining.size) * weedGold

        return if (remaining.isEmpty()) {
            copy(gold = newGold, weeds = remaining, offer = newOffer(random), hits = emptyList())
        } else {
            copy(gold = newGold, weeds = remaining, stepsLeft = stepsLeft - 1, hits = newHits)
        }
    }
}

private fun newWeeds(level: Int, isRaining: Boolean) = List(weedCount(level)) { maxWeedHealth(level, isRaining) }
