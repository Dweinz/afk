package com.dweinz.afk

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.text.DateFormat
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlinx.coroutines.delay

/** What fills the screen besides the run itself. */
sealed interface Page {
    data object Run : Page
    data object Runs : Page
    data class RunDetail(val run: RunRecord) : Page
}

class GameViewModel(
    game: Game = Game(),
    private val store: RunStore = MemoryRunStore(),
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    var game by mutableStateOf(game)
        private set

    /** Finished runs, oldest first. */
    var runs by mutableStateOf(store.load())
        private set

    var page by mutableStateOf<Page>(Page.Run)
        private set

    fun step() {
        val wasOver = game.isOver
        game = game.step()
        if (!wasOver && game.isOver) {
            val run = game.toRecord(endedAt = clock())
            store.add(run)
            runs = runs + run
        }
    }

    fun show(page: Page) {
        this.page = page
    }

    /** Goes back one page; false if there is none to go back to. */
    fun back(): Boolean {
        page = when (page) {
            Page.Run -> return false
            Page.Runs -> Page.Run
            is Page.RunDetail -> Page.Runs
        }
        return true
    }

    fun pick(upgrade: Upgrade) {
        game = game.pick(upgrade)
    }

    fun refresh() {
        game = game.refresh()
    }

    fun startOver() {
        game = Game()
    }
}

@Composable
fun GameScreen(viewModel: GameViewModel) {
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(1000L / STEPS_PER_SECOND)
                viewModel.step()
            }
        }
    }

    val game = viewModel.game
    val page = viewModel.page
    BackHandler(enabled = page != Page.Run) { viewModel.back() }
    // A scroll state of its own makes each offer and page start at the top.
    val scrollState = key(game.offer != null, page) { rememberScrollState() }
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .safeDrawingPadding()
                .verticalScroll(scrollState)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (page) {
                Page.Runs -> RunsPage(viewModel.runs, viewModel::show, onBack = { viewModel.back() })
                is Page.RunDetail -> RunDetailPage(page.run, onBack = { viewModel.back() })
                Page.Run -> CurrentRun(viewModel)
            }
        }
    }
}

@Composable
private fun CurrentRun(viewModel: GameViewModel) {
    val game = viewModel.game
    if (game.isOver) {
        RunOver(viewModel)
    } else {
        val offer = game.offer
        if (offer != null) {
            OfferChoice(game, offer, viewModel::pick, viewModel::refresh)
        } else {
            Status(game)
            // Near the top, where it doesn't move the offer's cards and needs no scrolling to.
            RunsButton(viewModel)
            Garden(game)
        }
        Inventory(game)
        Stats(game)
    }
}

@Composable
private fun RunsButton(viewModel: GameViewModel) {
    OutlinedButton(onClick = { viewModel.show(Page.Runs) }) {
        Text(stringResource(R.string.highscores_and_history))
    }
}

@Composable
private fun RunOver(viewModel: GameViewModel) {
    val game = viewModel.game
    Heading(stringResource(R.string.run_over))
    Text(stringResource(R.string.level_reached, game.level), style = MaterialTheme.typography.bodyLarge)
    val runs = viewModel.runs
    // The run that just ended.
    val run = runs.lastOrNull()
    if (run != null && runs.size > 1 && highscores(runs, count = 1).single() === run) {
        Text(
            stringResource(R.string.new_best_run),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.titleMedium,
        )
    }
    Button(onClick = viewModel::startOver) { Text(stringResource(R.string.start_over)) }
    if (run != null) RunSummary(run)
    RunsButton(viewModel)
}

@Composable
private fun RunsPage(runs: List<RunRecord>, onShow: (Page) -> Unit, onBack: () -> Unit) {
    TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
    Heading(stringResource(R.string.highscores))
    if (runs.isEmpty()) {
        Text(stringResource(R.string.no_runs_yet))
        return
    }
    highscores(runs).forEachIndexed { i, run ->
        RunCard(stringResource(R.string.ranked_level, i + 1, run.level), run) { onShow(Page.RunDetail(run)) }
    }
    Heading(stringResource(R.string.history))
    Text(pluralStringResource(R.plurals.runs_played, runs.size, runs.size), style = MaterialTheme.typography.bodyMedium)
    runs.asReversed().forEach { run ->
        RunCard(stringResource(R.string.level, run.level), run) { onShow(Page.RunDetail(run)) }
    }
}

@Composable
private fun RunCard(title: String, run: RunRecord, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth().semantics { role = Role.Button }) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.run_card_details, formatDate(run.endedAt), run.weedsCleared),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun RunDetailPage(run: RunRecord, onBack: () -> Unit) {
    TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
    Heading(stringResource(R.string.run_from, formatDate(run.endedAt)))
    Text(stringResource(R.string.level_reached, run.level), style = MaterialTheme.typography.bodyLarge)
    RunSummary(run)
}

/** The numbers and upgrades of a finished run. */
@Composable
private fun RunSummary(run: RunRecord) {
    Text(stringResource(R.string.summary), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.weeds_cleared, run.weedsCleared))
        // Rounded down like the gold during the run.
        Text(stringResource(R.string.gold_earned, run.goldEarned.toLong()))
        Text(pluralStringResource(R.plurals.gold_spent, run.refreshes, run.goldSpent.toLong(), run.refreshes))
        Text(stringResource(R.string.gold_left, run.goldLeft.toLong()))
        Text(stringResource(R.string.auto_picks, run.autoPicks))
    }
    val (weapons, passives) = Upgrade.entries.filter { (run.upgrades[it] ?: 0) > 0 }.partition { it.isWeapon }
    InventoryGroup(stringResource(R.string.weapons), weapons, run.upgrades)
    InventoryGroup(stringResource(R.string.passive_upgrades), passives, run.upgrades)
}

private fun formatDate(millis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(millis))

@Composable
private fun Status(game: Game) {
    Heading(stringResource(R.string.level, game.level))
    // Round up, so nothing shows 0 while there is some left.
    val health = ceil(game.weeds.first()).toLong()
    val maxHealth = ceil(game.maxWeedHealth).toLong()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.time_left, secondsLeft(game.stepsLeft)))
        if (game.isLeafFall) Text(stringResource(R.string.leaf_fall), color = MaterialTheme.colorScheme.error)
        if (game.isRain) Text(stringResource(R.string.rain), color = MaterialTheme.colorScheme.error)
        Text(stringResource(R.string.weeds_left, game.weeds.size))
        Text(stringResource(R.string.weed_health, health, maxHealth))
        Gold(game)
    }
}

private fun secondsLeft(steps: Int) = ceil(steps.toDouble() / STEPS_PER_SECOND).toInt()

@Composable
private fun Gold(game: Game) {
    // toLong rounds down, so gold never looks like enough when it isn't.
    Text(stringResource(R.string.gold, game.gold.toLong()))
}

@Composable
private fun OfferChoice(game: Game, offer: Offer, onPick: (Upgrade) -> Unit, onRefresh: () -> Unit) {
    val title = stringResource(R.string.level_cleared, game.level)
    // The offer opens by itself and is timed, so the pane title makes screen readers announce it.
    Column(Modifier.semantics { paneTitle = title }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading(title)
        // Small enough for one line, so that the cards don't move as the digits change.
        Text(
            stringResource(R.string.choose_one, secondsLeft(offer.stepsLeft)),
            style = MaterialTheme.typography.bodyMedium,
        )
        offer.cards.forEach { upgrade ->
            val level = game.upgradeLevel(upgrade)
            Card(onClick = { onPick(upgrade) }, modifier = Modifier.semantics { role = Role.Button }) {
                UpgradeRow(
                    upgrade,
                    tag = if (level == 0) stringResource(R.string.new_upgrade) else levelTag(level),
                    modifier = Modifier.padding(12.dp),
                    change = stringResource(
                        R.string.stat_change,
                        stringResource(upgrade.statRes),
                        game.statText(upgrade),
                        game.raised(upgrade).statText(upgrade),
                    ),
                )
            }
        }
        Gold(game)
        Button(onClick = onRefresh, enabled = game.canRefresh) {
            Text(stringResource(R.string.refresh, game.refreshPrice.toLong()))
        }
    }
}

@Composable
private fun Inventory(game: Game) {
    Heading(stringResource(R.string.inventory))
    val (weapons, passives) = Upgrade.entries.filter { game.upgradeLevel(it) > 0 }.partition { it.isWeapon }
    InventoryGroup(stringResource(R.string.weapons), weapons, game.upgrades)
    InventoryGroup(stringResource(R.string.passive_upgrades), passives, game.upgrades)
}

@Composable
private fun InventoryGroup(name: String, owned: List<Upgrade>, levels: Map<Upgrade, Int>) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(name, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        if (owned.isEmpty()) Text(stringResource(R.string.none_yet))
        owned.forEach {
            UpgradeRow(
                it,
                tag = levelTag(levels[it] ?: 0),
                modifier = Modifier.semantics(mergeDescendants = true) {},
            )
        }
    }
}

@Composable
private fun levelTag(level: Int) = stringResource(R.string.upgrade_level, level)

@Composable
private fun UpgradeRow(upgrade: Upgrade, tag: String, modifier: Modifier, change: String? = null) {
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(upgrade.iconRes), contentDescription = null, Modifier.size(36.dp))
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(upgrade.nameRes), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(tag, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            }
            if (change != null) {
                // Balanced lines, because filling the first one can split a value after its slash.
                Text(change, style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading))
            }
        }
    }
}

@Composable
private fun Stats(game: Game) {
    Heading(stringResource(R.string.stats))
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Upgrade.entries.forEach {
            Text(stringResource(R.string.stat, stringResource(it.statRes), game.statText(it)))
        }
    }
}

@Composable
private fun Game.statText(upgrade: Upgrade) = stringResource(upgrade.unitRes, formatNumber(stat(upgrade)))

/** At most one decimal. */
internal fun formatNumber(value: Double): String =
    DecimalFormat("0.#", DecimalFormatSymbols(Locale.ROOT)).format(value)

@Composable
private fun Heading(text: String) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
}

@get:StringRes
private val Upgrade.nameRes
    get() = when (this) {
        Upgrade.Hoe -> R.string.hoe_name
        Upgrade.WeedKiller -> R.string.weed_killer_name
        Upgrade.Hose -> R.string.hose_name
        Upgrade.Rake -> R.string.rake_name
        Upgrade.Frida -> R.string.frida_name
        Upgrade.Plant -> R.string.plant_name
        Upgrade.Gloves -> R.string.gloves_name
        Upgrade.Clover -> R.string.clover_name
        Upgrade.Whetstone -> R.string.whetstone_name
        Upgrade.Stall -> R.string.stall_name
        Upgrade.Sundial -> R.string.sundial_name
        Upgrade.Boots -> R.string.boots_name
    }

@get:StringRes
private val Upgrade.statRes
    get() = when (this) {
        Upgrade.Hoe -> R.string.hoe_stat
        Upgrade.WeedKiller -> R.string.weed_killer_stat
        Upgrade.Hose -> R.string.hose_stat
        Upgrade.Rake -> R.string.rake_stat
        Upgrade.Frida -> R.string.frida_stat
        Upgrade.Plant -> R.string.plant_stat
        Upgrade.Gloves -> R.string.gloves_stat
        Upgrade.Clover -> R.string.clover_stat
        Upgrade.Whetstone -> R.string.whetstone_stat
        Upgrade.Stall -> R.string.stall_stat
        Upgrade.Sundial -> R.string.sundial_stat
        Upgrade.Boots -> R.string.boots_stat
    }

@get:StringRes
private val Upgrade.unitRes
    get() = when (this) {
        Upgrade.Hoe, Upgrade.WeedKiller, Upgrade.Hose, Upgrade.Plant -> R.string.per_second
        Upgrade.Rake -> R.string.per_sweep
        Upgrade.Frida -> R.string.weeds_per_visit
        Upgrade.Gloves, Upgrade.Clover, Upgrade.Whetstone, Upgrade.Stall -> R.string.percent
        Upgrade.Sundial, Upgrade.Boots -> R.string.seconds
    }

@get:DrawableRes
private val Upgrade.iconRes
    get() = when (this) {
        Upgrade.Hoe -> R.drawable.ic_upgrade_hoe
        Upgrade.WeedKiller -> R.drawable.ic_upgrade_weed_killer
        Upgrade.Hose -> R.drawable.ic_upgrade_hose
        Upgrade.Rake -> R.drawable.ic_upgrade_rake
        Upgrade.Frida -> R.drawable.ic_upgrade_frida
        Upgrade.Plant -> R.drawable.ic_upgrade_plant
        Upgrade.Gloves -> R.drawable.ic_upgrade_gloves
        Upgrade.Clover -> R.drawable.ic_upgrade_clover
        Upgrade.Whetstone -> R.drawable.ic_upgrade_whetstone
        Upgrade.Stall -> R.drawable.ic_upgrade_stall
        Upgrade.Sundial -> R.drawable.ic_upgrade_sundial
        Upgrade.Boots -> R.drawable.ic_upgrade_boots
    }
