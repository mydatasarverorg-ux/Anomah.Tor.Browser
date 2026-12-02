package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.data.prefs.AppThemeMode

private val AnomahLightScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = AnomahAccentViolet,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline
)

private val AnomahDarkScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = AnomahAccentTeal,
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline
)

private val AnomahAmoledScheme = AnomahDarkScheme.copy(
    background = AmoledBackground,
    surface = AmoledSurface,
    surfaceVariant = AmoledSurfaceVariant,
    surfaceContainer = AmoledSurface,
    surfaceContainerLow = AmoledBackground,
    surfaceContainerHigh = AmoledSurfaceVariant
)

private val AnomahCyberpunkScheme = darkColorScheme(
    primary = CyberPrimary,
    onPrimary = Color(0xFF00201C),
    primaryContainer = Color(0xFF003D35),
    onPrimaryContainer = Color(0xFF9DFCEB),
    secondary = CyberSecondary,
    onSecondary = Color(0xFF3E001A),
    secondaryContainer = Color(0xFF66002E),
    onSecondaryContainer = Color(0xFFFFD9E3),
    tertiary = CyberTertiary,
    background = CyberBackground,
    onBackground = Color(0xFFEAF7FF),
    surface = CyberSurface,
    onSurface = Color(0xFFEAF7FF),
    surfaceVariant = CyberSurfaceVariant,
    onSurfaceVariant = Color(0xFFA7B5DF),
    outline = Color(0xFF3A447A)
)

private val AnomahForestScheme = darkColorScheme(
    primary = ForestPrimary,
    onPrimary = Color(0xFF00291B),
    primaryContainer = Color(0xFF0A432F),
    onPrimaryContainer = Color(0xFFBFFCE2),
    secondary = ForestSecondary,
    onSecondary = Color(0xFF002418),
    secondaryContainer = Color(0xFF144B37),
    onSecondaryContainer = Color(0xFFA7F3D0),
    tertiary = ForestTertiary,
    background = ForestBackground,
    onBackground = Color(0xFFE6F4EE),
    surface = ForestSurface,
    onSurface = Color(0xFFE6F4EE),
    surfaceVariant = ForestSurfaceVariant,
    onSurfaceVariant = Color(0xFFA6C8B8),
    outline = Color(0xFF365E4E)
)

private val AnomahSunsetScheme = darkColorScheme(
    primary = SunsetPrimary,
    onPrimary = Color(0xFF3C0C00),
    primaryContainer = Color(0xFF5D2111),
    onPrimaryContainer = Color(0xFFFFDBD0),
    secondary = SunsetSecondary,
    onSecondary = Color(0xFF3A2100),
    secondaryContainer = Color(0xFF5A3706),
    onSecondaryContainer = Color(0xFFFFE4BE),
    tertiary = SunsetTertiary,
    background = SunsetBackground,
    onBackground = Color(0xFFFAECEF),
    surface = SunsetSurface,
    onSurface = Color(0xFFFAECEF),
    surfaceVariant = SunsetSurfaceVariant,
    onSurfaceVariant = Color(0xFFDABBC4),
    outline = Color(0xFF6B4250)
)

val AnomahShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun AnomahTorTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val colorScheme: ColorScheme = when (themeMode) {
        AppThemeMode.SYSTEM -> {
            if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val context = LocalContext.current
                if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (systemDark) AnomahDarkScheme else AnomahLightScheme
            }
        }
        AppThemeMode.LIGHT -> AnomahLightScheme
        AppThemeMode.DARK -> AnomahDarkScheme
        AppThemeMode.AMOLED -> AnomahAmoledScheme
        AppThemeMode.CYBERPUNK -> AnomahCyberpunkScheme
        AppThemeMode.FOREST -> AnomahForestScheme
        AppThemeMode.SUNSET -> AnomahSunsetScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = AnomahShapes,
        content = content
    )
}
