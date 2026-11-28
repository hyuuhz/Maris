package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AppTheme

@Composable
fun GlowingOrb(
    modifier: Modifier = Modifier,
    isActive: Boolean = false,
    audioLevel: Float = 0f
) {
    val palette = AppTheme.palette
    val orbPrimary = palette.orbPrimary
    val orbSecondary = palette.orbSecondary
    val orbGlow = palette.orbGlow
    val orbRing = palette.orbRing

    val infiniteTransition = rememberInfiniteTransition(label = "orb_pulse")
    val breath by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breath"
    )
    val drift by infiniteTransition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "drift"
    )

    val clampedLevel = audioLevel.coerceIn(0f, 1f)

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val minDim = size.minDimension.coerceAtLeast(1f)
                    val primaryCenter = Offset(center.x - minDim * 0.10f, center.y - minDim * 0.11f)
                    val secondaryCenter = Offset(center.x + minDim * 0.11f, center.y + minDim * 0.09f)

                    val primaryBrush = Brush.radialGradient(
                        colors = listOf(
                            orbPrimary.copy(alpha = if (isActive) 0.56f else 0.42f),
                            orbPrimary.copy(alpha = 0.16f),
                            Color.Transparent
                        ),
                        center = primaryCenter,
                        radius = minDim * 0.48f
                    )
                    val secondaryBrush = Brush.radialGradient(
                        colors = listOf(
                            orbSecondary.copy(alpha = if (isActive) 0.62f else 0.46f),
                            orbSecondary.copy(alpha = 0.18f),
                            Color.Transparent
                        ),
                        center = secondaryCenter,
                        radius = minDim * 0.50f
                    )
                    val coreBrush = Brush.radialGradient(
                        colors = listOf(
                            orbGlow.copy(alpha = if (isActive) 0.30f else 0.20f),
                            orbSecondary.copy(alpha = 0.10f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = minDim * 0.40f
                    )

                    val ringStrokes = listOf(
                        Triple(0.96f, Stroke(width = 1.4.dp.toPx()), 0.78f),
                        Triple(1.01f, Stroke(width = 1.0.dp.toPx()), 0.46f),
                        Triple(1.06f, Stroke(width = 0.9.dp.toPx()), 0.28f),
                        Triple(1.13f, Stroke(width = 0.8.dp.toPx()), 0.15f)
                    )
                    val driftX = 3.dp.toPx()
                    val driftY = 2.dp.toPx()

                    onDrawBehind {
                        drawCircle(
                            brush = primaryBrush,
                            radius = minDim * 0.48f,
                            center = primaryCenter
                        )
                        drawCircle(
                            brush = secondaryBrush,
                            radius = minDim * 0.50f,
                            center = secondaryCenter
                        )
                        drawCircle(
                            brush = coreBrush,
                            radius = minDim * 0.40f,
                            center = center
                        )

                        val dynamicBoost = if (isActive) (0.04f + clampedLevel * 0.12f) else 0f
                        val baseRadius = minDim * 0.27f * (1f + breath * 0.03f + dynamicBoost)

                        ringStrokes.forEachIndexed { index, (scale, strokeStyle, alpha) ->
                            val offsetX = if (index % 2 == 0) drift * driftX else -drift * driftX * 0.8f
                            val offsetY = if (index % 2 == 0) -drift * driftY else drift * driftY * 1.2f
                            val ringCenter = Offset(center.x + offsetX, center.y + offsetY)
                            val ringRadius = baseRadius * scale * (1f + index * 0.012f * breath)

                            drawCircle(
                                color = orbRing.copy(alpha = (alpha + dynamicBoost * 0.35f).coerceAtMost(0.95f)),
                                radius = ringRadius,
                                center = ringCenter,
                                style = strokeStyle
                            )
                        }
                    }
                }
        )
    }
}
