package com.yourtime.app.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val Ember = Color(0xFFFF9A4D)

private val Dark = darkColorScheme(
    primary = Ember, onPrimary = Color(0xFF1B1B1B),
    primaryContainer = Color(0xFF4A2E17), onPrimaryContainer = Color(0xFFFFD9BE),
    secondary = Color(0xFFD4D4D4), onSecondary = Color(0xFF1B1B1B),
    background = Color(0xFF121212), onBackground = Color(0xFFECECEC),
    surface = Color(0xFF1C1C1E), onSurface = Color(0xFFECECEC),
    surfaceVariant = Color(0xFF2A2A2D), onSurfaceVariant = Color(0xFFB5B5B5),
    surfaceContainer = Color(0xFF1C1C1E), surfaceContainerHigh = Color(0xFF252528),
    error = Color(0xFFFF6B6B), outline = Color(0xFF55555A),
)

private val Light = lightColorScheme(
    primary = Color(0xFFC25E12), onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE2CC), onPrimaryContainer = Color(0xFF3B1D05),
    secondary = Color(0xFF55555A), onSecondary = Color.White,
    background = Color(0xFFFAF7F4), onBackground = Color(0xFF1B1B1B),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF1B1B1B),
    surfaceVariant = Color(0xFFEFE9E3), onSurfaceVariant = Color(0xFF55555A),
    surfaceContainer = Color(0xFFFFFFFF), surfaceContainerHigh = Color(0xFFF3EEE8),
    error = Color(0xFFBA1A1A), outline = Color(0xFFB9B2AA),
)

@Composable
fun YourTimeTheme(dark: Boolean, content: @Composable () -> Unit) {
    val view = LocalView.current
    SideEffect {
        (view.context as? Activity)?.window?.let { w ->
            WindowCompat.getInsetsController(w, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
}
