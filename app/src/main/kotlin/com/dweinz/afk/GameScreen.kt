package com.dweinz.afk

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.ceil
import kotlinx.coroutines.delay

class GameViewModel : ViewModel() {
    var game by mutableStateOf(Game())
        private set

    fun step() {
        game = game.step()
    }

    fun buy(upgrade: Upgrade) {
        game = game.buy(upgrade)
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
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (game.isOver) {
                RunOver(game.level, viewModel::startOver)
            } else {
                Status(game)
                Garden(game)
                Shop(game, viewModel::buy)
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
    val secondsLeft = ceil(game.stepsLeft.toDouble() / STEPS_PER_SECOND).toInt()
    val health = ceil(game.weeds.first()).toLong()
    val maxHealth = ceil(game.maxWeedHealth).toLong()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.time_left, secondsLeft))
        Text(stringResource(R.string.weeds_left, game.weeds.size))
        Text(stringResource(R.string.weed_health, health, maxHealth))
        // toLong rounds down, so gold never looks like enough when it isn't.
        Text(stringResource(R.string.gold, game.gold.toLong()))
    }
}

@Composable
private fun Shop(game: Game, onBuy: (Upgrade) -> Unit) {
    Heading(stringResource(R.string.shop))
    Upgrade.entries.forEach { upgrade ->
        val name = stringResource(upgrade.nameRes)
        val buyLabel = stringResource(R.string.buy_upgrade, name)
        Card {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(upgrade.effectRes), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        stringResource(
                            R.string.upgrade_level_and_price,
                            game.upgradeLevel(upgrade),
                            game.price(upgrade).toLong(),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Button(
                    onClick = { onBuy(upgrade) },
                    modifier = Modifier.semantics { contentDescription = buyLabel },
                    enabled = game.canBuy(upgrade),
                ) {
                    Text(stringResource(R.string.buy))
                }
            }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
}

@get:StringRes
private val Upgrade.nameRes
    get() = when (this) {
        Upgrade.Tool -> R.string.tool_name
        Upgrade.Treatment -> R.string.treatment_name
        Upgrade.Plant -> R.string.plant_name
    }

@get:StringRes
private val Upgrade.effectRes
    get() = when (this) {
        Upgrade.Tool -> R.string.tool_effect
        Upgrade.Treatment -> R.string.treatment_effect
        Upgrade.Plant -> R.string.plant_effect
    }
