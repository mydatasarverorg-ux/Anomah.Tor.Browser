package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Custom architectural brand emblem for Anomah Tor:
 * A clean faceted privacy shield enclosing a unique layered "A"-crest onion mark
 * topped with a dual privacy sprout — distinct from the stock Tor Project icon
 * and styled using the active MaterialTheme color tokens so all themes adapt naturally.
 */
@Composable
fun AnomahBrandEmblem(
    modifier: Modifier = Modifier,
    size: Dp = 76.dp,
    accentOverride: Color? = null
) {
    val primary = accentOverride ?: MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val surfaceElevated = MaterialTheme.colorScheme.surfaceVariant
    val baseSurface = MaterialTheme.colorScheme.surface
    val outline = MaterialTheme.colorScheme.outline

    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = "Anomah Tor brand emblem" }
    ) {
        val w = this.size.width
        val h = this.size.height

        // 1. Matte rounded squircle backdrop for balanced app-mark framing
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    surfaceElevated.copy(alpha = 0.92f),
                    baseSurface.copy(alpha = 0.98f)
                )
            ),
            topLeft = Offset.Zero,
            size = Size(w, h),
            cornerRadius = CornerRadius(w * 0.26f, h * 0.26f)
        )
        drawRoundRect(
            color = outline.copy(alpha = 0.28f),
            topLeft = Offset(0.5.dp.toPx(), 0.5.dp.toPx()),
            size = Size(w - 1.dp.toPx(), h - 1.dp.toPx()),
            cornerRadius = CornerRadius(w * 0.26f, h * 0.26f),
            style = Stroke(width = 1.dp.toPx())
        )

        // 2. Architectural Privacy Shield Silhouette
        val shieldPath = Path().apply {
            moveTo(w * 0.50f, h * 0.16f)
            lineTo(w * 0.78f, h * 0.25f)
            cubicTo(
                w * 0.78f, h * 0.52f,
                w * 0.70f, h * 0.72f,
                w * 0.50f, h * 0.84f
            )
            cubicTo(
                w * 0.30f, h * 0.72f,
                w * 0.22f, h * 0.52f,
                w * 0.22f, h * 0.25f
            )
            close()
        }

        drawPath(
            path = shieldPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    primary.copy(alpha = 0.20f),
                    primary.copy(alpha = 0.06f)
                )
            )
        )
        drawPath(
            path = shieldPath,
            brush = Brush.linearGradient(
                colors = listOf(
                    primary.copy(alpha = 0.88f),
                    secondary.copy(alpha = 0.65f)
                ),
                start = Offset(w * 0.2f, h * 0.2f),
                end = Offset(w * 0.8f, h * 0.85f)
            ),
            style = Stroke(
                width = (w * 0.032f).coerceAtLeast(1.8f),
                join = StrokeJoin.Round
            )
        )

        // 3. Unique Layered "A"-Crest Onion Mark inside the shield
        // Outer onion shell
        val outerOnion = Path().apply {
            moveTo(w * 0.50f, h * 0.34f)
            cubicTo(
                w * 0.65f, h * 0.43f,
                w * 0.66f, h * 0.63f,
                w * 0.50f, h * 0.71f
            )
            cubicTo(
                w * 0.34f, h * 0.63f,
                w * 0.35f, h * 0.43f,
                w * 0.50f, h * 0.34f
            )
            close()
        }
        drawPath(
            path = outerOnion,
            brush = Brush.verticalGradient(
                colors = listOf(
                    primary.copy(alpha = 0.92f),
                    primary.copy(alpha = 0.55f)
                )
            )
        )

        // Inner geometric A-facet cut (differentiates Anomah brand from standard Tor half-onion)
        val innerFacet = Path().apply {
            moveTo(w * 0.50f, h * 0.41f)
            lineTo(w * 0.585f, h * 0.60f)
            cubicTo(
                w * 0.56f, h * 0.64f,
                w * 0.44f, h * 0.64f,
                w * 0.415f, h * 0.60f
            )
            close()
        }
        drawPath(
            path = innerFacet,
            color = baseSurface.copy(alpha = 0.88f)
        )

        // Subtle A-crossbar / routing core dot inside the inner facet
        drawLine(
            color = secondary.copy(alpha = 0.92f),
            start = Offset(w * 0.455f, h * 0.555f),
            end = Offset(w * 0.545f, h * 0.555f),
            strokeWidth = (w * 0.028f).coerceAtLeast(1.6f),
            cap = StrokeCap.Round
        )

        // Minimal dual-leaf sprout at crown of the onion
        val leftLeaf = Path().apply {
            moveTo(w * 0.50f, h * 0.34f)
            quadraticTo(w * 0.45f, h * 0.27f, w * 0.42f, h * 0.28f)
            quadraticTo(w * 0.45f, h * 0.33f, w * 0.50f, h * 0.34f)
        }
        val rightLeaf = Path().apply {
            moveTo(w * 0.50f, h * 0.34f)
            quadraticTo(w * 0.54f, h * 0.255f, w * 0.575f, h * 0.275f)
            quadraticTo(w * 0.55f, h * 0.325f, w * 0.50f, h * 0.34f)
        }
        drawPath(path = leftLeaf, color = secondary)
        drawPath(path = rightLeaf, color = secondary)
    }
}
