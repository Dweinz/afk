package com.dweinz.afk

import java.io.File
import java.io.IOException

/** How a finished run went. */
data class RunRecord(
    /** When it ended, in milliseconds since the epoch. */
    val endedAt: Long,
    /** The level the time ran out on. */
    val level: Int,
    val weedsCleared: Int,
    val goldEarned: Double,
    val goldSpent: Double,
    val refreshes: Int,
    val autoPicks: Int,
    val upgrades: Map<Upgrade, Int>,
) {
    val goldLeft get() = goldEarned - goldSpent
}

fun Game.toRecord(endedAt: Long) = RunRecord(
    endedAt = endedAt,
    level = level,
    weedsCleared = weedsCleared,
    goldEarned = goldEarned,
    goldSpent = goldSpent,
    refreshes = refreshes,
    autoPicks = autoPicks,
    upgrades = upgrades.filterValues { it > 0 },
)

const val HIGHSCORE_COUNT = 10

/** The best runs first: furthest level, then most weeds, then the earliest. */
fun highscores(runs: List<RunRecord>, count: Int = HIGHSCORE_COUNT): List<RunRecord> = runs
    .sortedWith(compareByDescending<RunRecord> { it.level }.thenByDescending { it.weedsCleared }.thenBy { it.endedAt })
    .take(count)

/** Where finished runs are kept between launches. */
interface RunStore {
    fun load(): List<RunRecord>
    fun add(run: RunRecord)
}

class MemoryRunStore(runs: List<RunRecord> = emptyList()) : RunStore {
    private val runs = runs.toMutableList()
    override fun load() = runs.toList()
    override fun add(run: RunRecord) {
        runs += run
    }
}

/**
 * One line per run, oldest first. Lines that can't be read are skipped. A file that can't be
 * read or written, such as on a full disk, loses the runs but never the game in progress.
 */
class FileRunStore(private val file: File) : RunStore {
    override fun load(): List<RunRecord> = try {
        if (file.exists()) file.readLines().mapNotNull(::decodeRun) else emptyList()
    } catch (e: IOException) {
        emptyList()
    }

    override fun add(run: RunRecord) {
        try {
            file.parentFile?.mkdirs()
            file.appendText(encodeRun(run) + "\n")
        } catch (e: IOException) {
            // The run stays in this session's list.
        }
    }
}

private const val FORMAT_VERSION = "1"

internal fun encodeRun(run: RunRecord): String = listOf(
    FORMAT_VERSION,
    run.endedAt,
    run.level,
    run.weedsCleared,
    run.goldEarned,
    run.goldSpent,
    run.refreshes,
    run.autoPicks,
    run.upgrades.entries.joinToString(",") { (upgrade, level) -> "${upgrade.name}=$level" },
).joinToString(";")

internal fun decodeRun(line: String): RunRecord? {
    val parts = line.split(";")
    if (parts.size != 9 || parts[0] != FORMAT_VERSION) return null
    // Upgrades that no longer exist are left out.
    val upgrades = parts[8].split(",").filter { it.isNotEmpty() }.mapNotNull { entry ->
        val (name, level) = entry.split("=").takeIf { it.size == 2 } ?: return null
        val upgrade = Upgrade.entries.find { it.name == name } ?: return@mapNotNull null
        upgrade to (level.toIntOrNull() ?: return null)
    }.toMap()
    return RunRecord(
        endedAt = parts[1].toLongOrNull() ?: return null,
        level = parts[2].toIntOrNull() ?: return null,
        weedsCleared = parts[3].toIntOrNull() ?: return null,
        goldEarned = parts[4].toDoubleOrNull() ?: return null,
        goldSpent = parts[5].toDoubleOrNull() ?: return null,
        refreshes = parts[6].toIntOrNull() ?: return null,
        autoPicks = parts[7].toIntOrNull() ?: return null,
        upgrades = upgrades,
    )
}
