package com.dweinz.afk

import kotlin.math.floor
import kotlin.math.pow
import kotlin.random.Random

// Balance values. Rates are per second; n is the upgrade's current level.
const val STEPS_PER_SECOND = 10
const val STEPS_PER_OFFER = 10 * STEPS_PER_SECOND
private const val CARDS_PER_OFFER = 3

private fun weedCount(level: Int) = 4 + level
private fun weedHealth(level: Int) = 10 * 1.3.pow(level - 1)
private fun goldPerWeed(level: Int) = 1 + level

private const val REFRESH_BASE_PRICE = 10
private const val REFRESH_PRICE_GROWTH = 1.5

enum class Upgrade(val isWeapon: Boolean) {
    Hoe(true),
    WeedKiller(true),
    Plant(false),
    Gloves(false),
    Stall(false),
    Sundial(false),
}

/**
 * The one stat [upgrade] controls: damage or gold per second, a bonus in percent,
 * or seconds per level.
 */
private fun stat(upgrade: Upgrade, levels: Map<Upgrade, Int>): Double {
    val n = levels[upgrade] ?: 0
    fun damageFactor() = 1 + stat(Upgrade.Gloves, levels) / 100
    return when (upgrade) {
        Upgrade.Hoe -> (1 + 2 * n) * damageFactor()
        Upgrade.WeedKiller -> 0.5 * n * damageFactor()
        Upgrade.Plant -> 0.5 * n
        Upgrade.Gloves, Upgrade.Stall -> 20.0 * n
        Upgrade.Sundial -> 30.0 + 5 * n
    }
}

/** Upgrades to choose from after a cleared level. */
data class Offer(val cards: List<Upgrade>, val stepsLeft: Int = STEPS_PER_OFFER)

/** One run. The defaults are a new run. */
data class Game(
    val level: Int = 1,
    val gold: Double = 0.0,
    val upgrades: Map<Upgrade, Int> = mapOf(Upgrade.Hoe to 1),
    /** Health of each remaining weed; the first is the one being attacked. Empty during an offer. */
    val weeds: List<Double> = newWeeds(level),
    val stepsLeft: Int = (stat(Upgrade.Sundial, upgrades) * STEPS_PER_SECOND).toInt(),
    /** Set from when [level] is cleared until a card is picked. */
    val offer: Offer? = null,
    /** Times Refresh has been used in this run. */
    val refreshes: Int = 0,
) {
    val isOver get() = stepsLeft == 0
    val maxWeedHealth get() = weedHealth(level)
    val startingWeeds get() = weedCount(level)
    val refreshPrice get() = floor(REFRESH_BASE_PRICE * REFRESH_PRICE_GROWTH.pow(refreshes))
    val canRefresh get() = offer != null && gold >= refreshPrice

    fun upgradeLevel(upgrade: Upgrade) = upgrades[upgrade] ?: 0

    fun stat(upgrade: Upgrade) = stat(upgrade, upgrades)

    /** This game with [upgrade] one level higher. */
    fun raised(upgrade: Upgrade) = copy(upgrades = upgrades + (upgrade to upgradeLevel(upgrade) + 1))

    /** Takes [upgrade] from the offer and starts the next level. */
    fun pick(upgrade: Upgrade): Game {
        if (offer == null || upgrade !in offer.cards) return this
        return Game(level = level + 1, gold = gold, upgrades = raised(upgrade).upgrades, refreshes = refreshes)
    }

    /** Pays for an offer of the upgrades that aren't showing. */
    fun refresh(random: Random = Random): Game {
        if (offer == null || !canRefresh) return this
        return copy(
            gold = gold - refreshPrice,
            offer = Offer((Upgrade.entries - offer.cards.toSet()).shuffled(random)),
            refreshes = refreshes + 1,
        )
    }

    /** Advances the run by 0.1 s. */
    fun step(random: Random = Random): Game {
        if (isOver) return this
        if (offer != null) {
            return if (offer.stepsLeft == 1) {
                pick(offer.cards.first())
            } else {
                copy(offer = offer.copy(stepsLeft = offer.stepsLeft - 1))
            }
        }
        val hoe = stat(Upgrade.Hoe) / STEPS_PER_SECOND
        val weedKiller = stat(Upgrade.WeedKiller) / STEPS_PER_SECOND
        val income = stat(Upgrade.Plant) / STEPS_PER_SECOND
        val weedGold = goldPerWeed(level) * (1 + stat(Upgrade.Stall) / 100)

        val remaining = weeds
            .mapIndexed { i, health -> health - weedKiller - if (i == 0) hoe else 0.0 }
            .filter { it > 0 }
        val newGold = gold + income + (weeds.size - remaining.size) * weedGold

        return if (remaining.isEmpty()) {
            val cards = Upgrade.entries.shuffled(random).take(CARDS_PER_OFFER)
            copy(gold = newGold, weeds = remaining, offer = Offer(cards))
        } else {
            copy(gold = newGold, weeds = remaining, stepsLeft = stepsLeft - 1)
        }
    }
}

private fun newWeeds(level: Int) = List(weedCount(level)) { weedHealth(level) }
