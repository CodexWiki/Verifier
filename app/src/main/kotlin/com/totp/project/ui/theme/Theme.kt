package com.totp.project.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val Blue = Color(0xFF2563EB)
private val BlueDark = Color(0xFF93B4FF)
private val Teal = Color(0xFF0F766E)
private val TealDark = Color(0xFF5DD8CB)

private val LightScheme = lightColorScheme(
    primary = Blue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE6FF),
    onPrimaryContainer = Color(0xFF001849),
    secondary = Teal,
    background = Color(0xFFF7F8FC),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE7E9F2),
    onSurface = Color(0xFF11151C),
    onSurfaceVariant = Color(0xFF454B58)
)

private val DarkScheme = darkColorScheme(
    primary = BlueDark,
    onPrimary = Color(0xFF0A2A6B),
    primaryContainer = Color(0xFF143A8C),
    onPrimaryContainer = Color(0xFFDDE6FF),
    secondary = TealDark,
    background = Color(0xFF0D1117),
    surface = Color(0xFF141922),
    surfaceVariant = Color(0xFF232936),
    onSurface = Color(0xFFEDF0F6),
    onSurfaceVariant = Color(0xFFB3BAC8)
)

@Composable
fun VerifierTheme(
    themeMode: Int = 0,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val scheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkScheme
        else -> LightScheme
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
