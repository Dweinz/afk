package com.dweinz.afk

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.io.File

class MainActivity : ComponentActivity() {
    private val viewModel: GameViewModel by viewModels {
        viewModelFactory {
            initializer { GameViewModel(store = FileRunStore(File(applicationContext.filesDir, "runs.txt"))) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AfkTheme { GameScreen(viewModel) } }
    }
}

// Only the roles the screen uses. Card is surfaceContainerHighest with onSurface text.
internal val LightColors = lightColorScheme(
    primary = Color(0xFF2E6B2A),
    onPrimary = Color.White,
    background = Color(0xFFF7F9EC),
    onBackground = Color(0xFF1D2A17),
    surface = Color(0xFFF7F9EC),
    onSurface = Color(0xFF1D2A17),
    surfaceContainerHighest = Color(0xFFE0EACB),
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFFA3D977),
    onPrimary = Color(0xFF12350E),
    background = Color(0xFF141B10),
    onBackground = Color(0xFFE3ECD6),
    surface = Color(0xFF141B10),
    onSurface = Color(0xFFE3ECD6),
    surfaceContainerHighest = Color(0xFF2F3D27),
)

@Composable
fun AfkTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}
