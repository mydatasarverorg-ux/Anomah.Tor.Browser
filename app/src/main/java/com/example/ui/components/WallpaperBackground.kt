package com.example.ui.components

import androidx.compose.foundation.Canvas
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
            Color(0xFF0E071D),
            Color(0xFF190E36),
            Color(0xFF091A22)
        )
        WallpaperStyle.AURORA_VIOLET -> listOf(
            Color(0xFF16082E),
            Color(0xFF2B1259),
            Color(0xFF0E2C36)
        )
        WallpaperStyle.CYBER_GRID -> listOf(
            Color(0xFF060814),
            Color(0xFF0E1330),
            Color(0xFF1E0B2B)
        )
        WallpaperStyle.EMERALD_MIST -> listOf(
            Color(0xFF061610),
            Color(0xFF0C2A20),
            Color(0xFF0A1B26)
        )
        WallpaperStyle.SOLAR_DUSK -> listOf(
            Color(0xFF1D0B12),
            Color(0xFF33151B),
            Color(0xFF1C1029)
        )
        WallpaperStyle.MINIMAL_SLATE -> listOf(
            surfaceColor,
            surfaceColor.copy(alpha = 0.94f),
            primary.copy(alpha = 0.14f)
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.linearGradient(colors = gradientColors))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val topRightGlow = Offset(size.width * 0.85f, size.height * 0.15f)
            val bottomLeftGlow = Offset(size.width * 0.15f, size.height * 0.82f)

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(primary.copy(alpha = 0.16f), Color.Transparent),
                    center = topRightGlow,
                    radius = size.maxDimension * 0.48f
                ),
                radius = size.maxDimension * 0.48f,
                center = topRightGlow
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(secondary.copy(alpha = 0.12f), Color.Transparent),
                    center = bottomLeftGlow,
                    radius = size.maxDimension * 0.42f
                ),
                radius = size.maxDimension * 0.42f,
                center = bottomLeftGlow
            )

            if (wallpaperStyle == WallpaperStyle.CYBER_GRID || wallpaperStyle == WallpaperStyle.OBSIDIAN_MESH) {
                val step = 72f
                var x = 0f
                while (x < size.width) {
                    drawLine(
                        color = primary.copy(alpha = 0.045f),
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = 1f
                    )
                    x += step
                }
                var y = 0f
                while (y < size.height) {
                    drawLine(
                        color = secondary.copy(alpha = 0.04f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1f
                    )
                    y += step
                }
            }
        }
        content()
    }
}
