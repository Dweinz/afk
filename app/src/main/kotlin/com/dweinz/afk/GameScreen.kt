package com.dweinz.afk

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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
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
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.ceil
import kotlinx.coroutines.delay

class GameViewModel(game: Game = Game()) : ViewModel() {
    var game by mutableStateOf(game)
        private set

    fun step() {
        game = game.step()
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
    // A scroll state of its own makes each offer start at the top.
    val scrollState = key(game.offer != null) { rememberScrollState() }
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .safeDrawingPadding()
                .verticalScroll(scrollState)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (game.isOver) {
                RunOver(game.level, viewModel::startOver)
            } else {
                val offer = game.offer
                if (offer != null) {
                    OfferChoice(game, offer, viewModel::pick, viewModel::refresh)
                } else {
                    Status(game)
                    Garden(game)
                }
                Inventory(game)
                Stats(game)
            }
        }
    }
}

@Composable
private fun RunOver(level: Int, onStartOver: () -> Unit) {
    Heading(stringResource(R.string.run_over))
    Text(stringResource(R.string.level_reached, level), style = MaterialTheme.typography.bodyLarge)
    Button(onClick = onStartOver) { Text(stringResource(R.string.start_over)) }
}

@Composable
private fun Status(game: Game) {
    Heading(stringResource(R.string.level, game.level))
    // Round up, so nothing shows 0 while there is some left.
    val health = ceil(game.weeds.first()).toLong()
    val maxHealth = ceil(game.maxWeedHealth).toLong()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.time_left, secondsLeft(game.stepsLeft)))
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
    InventoryGroup(stringResource(R.string.weapons), weapons, game)
    InventoryGroup(stringResource(R.string.passive_upgrades), passives, game)
}

@Composable
private fun InventoryGroup(name: String, owned: List<Upgrade>, game: Game) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(name, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        if (owned.isEmpty()) Text(stringResource(R.string.none_yet))
        owned.forEach {
            UpgradeRow(
                it,
                tag = levelTag(game.upgradeLevel(it)),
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
        Upgrade.Plant -> R.drawable.ic_upgrade_plant
        Upgrade.Gloves -> R.drawable.ic_upgrade_gloves
        Upgrade.Clover -> R.drawable.ic_upgrade_clover
        Upgrade.Whetstone -> R.drawable.ic_upgrade_whetstone
        Upgrade.Stall -> R.drawable.ic_upgrade_stall
        Upgrade.Sundial -> R.drawable.ic_upgrade_sundial
        Upgrade.Boots -> R.drawable.ic_upgrade_boots
    }
