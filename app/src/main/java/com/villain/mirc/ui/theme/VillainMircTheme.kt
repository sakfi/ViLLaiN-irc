package com.villain.mirc.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.villain.mirc.core.storage.prefs.AppThemeMode

/**
 * Monochrome State (OLED Dark Default) — ported from mirc.ini [colors] n2=Monochrome State.
 */
private val MonochromeStateScheme = darkColorScheme(
    primary = Color(0xFF00E5FF),
    onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFF00363D),
    onPrimaryContainer = Color(0xFFB2F5FF),
    secondary = Color(0xFF4CAF50),
    onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFF132E15),
    onSecondaryContainer = Color(0xFFA5D6A7),
    tertiary = Color(0xFFF44336),
    background = Color(0xFF000000),
    onBackground = Color(0xFFD2D2D2),
    surface = Color(0xFF0B0B0D),
    onSurface = Color(0xFFE0E0E0),
    surfaceVariant = Color(0xFF16181D),
    onSurfaceVariant = Color(0xFFA0A6B0),
    outline = Color(0xFF2B2F38),
)

/**
 * mIRC Classic (Light Theme) — ported from mirc.ini [colors] n0=mIRC Classic.
 */
private val MircClassicScheme = lightColorScheme(
    primary = Color(0xFF00007F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE3FF),
    onPrimaryContainer = Color(0xFF001453),
    secondary = Color(0xFF009300),
    onSecondary = Color(0xFFFFFFFF),
    tertiary = Color(0xFF9C009C),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF000000),
    surface = Color(0xFFF6F7FA),
    onSurface = Color(0xFF111111),
    surfaceVariant = Color(0xFFE7E9F0),
    onSurfaceVariant = Color(0xFF44474F),
    outline = Color(0xFFB8BDC9),
)

@Composable
fun VillainMircTheme(
    themeMode: AppThemeMode = AppThemeMode.MONOCHROME_STATE,
    content: @Composable () -> Unit,
) {
    val colorScheme = when (themeMode) {
        AppThemeMode.MONOCHROME_STATE -> MonochromeStateScheme
        AppThemeMode.MIRC_CLASSIC -> MircClassicScheme
    }
    MaterialTheme(
        colorScheme = colorScheme,
        content = content,
    )
}
