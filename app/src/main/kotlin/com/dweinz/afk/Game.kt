package com.dweinz.afk

import kotlin.math.floor
import kotlin.math.pow

// Balance values. Rates are per second; n is the upgrade's current level.
const val STEPS_PER_SECOND = 10
const val STEPS_PER_LEVEL = 30 * STEPS_PER_SECOND

private fun weedCount(level: Int) = 4 + level
private fun weedHealth(level: Int) = 10 * 1.3.pow(level - 1)
private fun goldPerWeed(level: Int) = 1 + level

private fun toolDamage(n: Int) = 3.0 + 2 * n
private fun treatmentDamage(n: Int) = 0.5 * n
private fun plantIncome(n: Int) = 0.5 * n

private const val PRICE_GROWTH = 1.5

enum class Upgrade(val basePrice: Int) { Tool(10), Treatment(15), Plant(20) }

/** One run. The defaults are a new run. */
data class Game(
    val level: Int = 1,
    val gold: Double = 0.0,
    val upgrades: Map<Upgrade, Int> = emptyMap(),
    /** Health of each remaining weed; the first is the one being attacked. */
    val weeds: List<Double> = newWeeds(level),
    val stepsLeft: Int = STEPS_PER_LEVEL,
) {
    val isOver get() = stepsLeft == 0
    val maxWeedHealth get() = weedHealth(level)
    val startingWeeds get() = weedCount(level)

    fun upgradeLevel(upgrade: Upgrade) = upgrades[upgrade] ?: 0

    fun price(upgrade: Upgrade) = floor(upgrade.basePrice * PRICE_GROWTH.pow(upgradeLevel(upgrade)))

    fun canBuy(upgrade: Upgrade) = !isOver && gold >= price(upgrade)

    fun buy(upgrade: Upgrade): Game {
        if (!canBuy(upgrade)) return this
        return copy(
            gold = gold - price(upgrade),
            upgrades = upgrades + (upgrade to upgradeLevel(upgrade) + 1),
        )
    }

    /** Advances the run by 0.1 s. */
    fun step(): Game {
        if (isOver) return this
        val tool = toolDamage(upgradeLevel(Upgrade.Tool)) / STEPS_PER_SECOND
        val treatment = treatmentDamage(upgradeLevel(Upgrade.Treatment)) / STEPS_PER_SECOND
        val income = plantIncome(upgradeLevel(Upgrade.Plant)) / STEPS_PER_SECOND

        val remaining = weeds
            .mapIndexed { i, health -> health - treatment - if (i == 0) tool else 0.0 }
            .filter { it > 0 }
        val newGold = gold + income + (weeds.size - remaining.size) * goldPerWeed(level)

        return if (remaining.isEmpty()) {
            Game(level = level + 1, gold = newGold, upgrades = upgrades)
        } else {
            copy(gold = newGold, weeds = remaining, stepsLeft = stepsLeft - 1)
        }
    }
}

private fun newWeeds(level: Int) = List(weedCount(level)) { weedHealth(level) }
