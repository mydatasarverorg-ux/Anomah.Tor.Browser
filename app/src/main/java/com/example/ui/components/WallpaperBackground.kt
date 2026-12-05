package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.data.prefs.WallpaperStyle

@Composable
fun WallpaperBackground(
    wallpaperStyle: WallpaperStyle,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val surfaceColor = MaterialTheme.colorScheme.background
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary

    val gradientColors = when (wallpaperStyle) {
        WallpaperStyle.OBSIDIAN_MESH -> listOf(
            surfaceColor,
            surfaceColor.copy(alpha = 0.96f),
            primary.copy(alpha = 0.07f)
        )
        WallpaperStyle.AURORA_VIOLET -> listOf(
            Color(0xFF171128),
            Color(0xFF211738),
            Color(0xFF121E28)
        )
        WallpaperStyle.CYBER_GRID -> listOf(
            Color(0xFF10131F),
            Color(0xFF161B2E),
            Color(0xFF1B1528)
        )
        WallpaperStyle.EMERALD_MIST -> listOf(
            Color(0xFF0B1714),
            Color(0xFF11241E),
            Color(0xFF0E1B22)
        )
        WallpaperStyle.SOLAR_DUSK -> listOf(
            Color(0xFF1C1116),
            Color(0xFF29181E),
            Color(0xFF1B1424)
        )
        WallpaperStyle.MINIMAL_SLATE -> listOf(
            surfaceColor,
            surfaceColor
        )
    }

    val ambientTint = Brush.radialGradient(
        colors = listOf(
            primary.copy(alpha = if (wallpaperStyle == WallpaperStyle.MINIMAL_SLATE) 0.02f else 0.045f),
            secondary.copy(alpha = 0.015f),
            Color.Transparent
        ),
        center = Offset(320f, 220f),
        radius = 850f
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(colors = gradientColors))
            .background(ambientTint)
    ) {
        content()
    }
}
