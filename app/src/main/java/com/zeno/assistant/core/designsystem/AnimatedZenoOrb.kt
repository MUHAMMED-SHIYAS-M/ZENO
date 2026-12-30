package com.zeno.assistant.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zeno.assistant.core.common.ZenoOrbState
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun AnimatedZenoOrb(
    state: ZenoOrbState,
    audioLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 220.dp,
    statusLabel: String? = null
) {
    val infinite = rememberInfiniteTransition(label = "zeno_orb")

    val breathe by infinite.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (state == ZenoOrbState.IDLE) 2600 else 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathe"
    )

    val rotation by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (state) {
                    ZenoOrbState.EXECUTING -> 1400
                    ZenoOrbState.THINKING -> 2200
                    ZenoOrbState.SPEAKING -> 3800
                    ZenoOrbState.LISTENING -> 5000
                    else -> 14000
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )

    val smoothedLevel by animateFloatAsState(
        targetValue = audioLevel.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 80),
        label = "audio_level"
    )

    val primaryColor by animateColorAsState(
        targetValue = when (state) {
            ZenoOrbState.IDLE -> ZenoColors.AccentCyan
            ZenoOrbState.LISTENING -> Color(0xFF00F5FF)
            ZenoOrbState.THINKING -> ZenoColors.StatusCloud
            ZenoOrbState.EXECUTING -> ZenoColors.AccentCyan
            ZenoOrbState.SPEAKING -> ZenoColors.StatusLocal
            ZenoOrbState.OFFLINE -> ZenoColors.AccentBlueMuted
            ZenoOrbState.ERROR -> ZenoColors.StatusDanger
        },
        animationSpec = tween(350),
        label = "orb_primary"
    )

    val secondaryColor by animateColorAsState(
        targetValue = when (state) {
            ZenoOrbState.SPEAKING -> ZenoColors.AccentCyan
            ZenoOrbState.ERROR -> Color(0xFF7A1D35)
            ZenoOrbState.OFFLINE -> Color(0xFF1F3858)
            else -> ZenoColors.AccentBlueMuted
        },
        animationSpec = tween(350),
        label = "orb_secondary"
    )

    val labelText = statusLabel ?: when (state) {
        ZenoOrbState.IDLE -> "Tap to speak"
        ZenoOrbState.LISTENING -> "Listening…"
        ZenoOrbState.THINKING -> "Thinking…"
        ZenoOrbState.EXECUTING -> "Executing…"
        ZenoOrbState.SPEAKING -> "Speaking…"
        ZenoOrbState.OFFLINE -> "Offline mode"
        ZenoOrbState.ERROR -> "Tap to retry"
    }

    Box(
        modifier = modifier
            .size(size)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val baseRadius = this.size.minDimension * 0.29f
            val voiceBoost = if (state == ZenoOrbState.LISTENING || state == ZenoOrbState.SPEAKING) {
                smoothedLevel * 22.dp.toPx()
            } else {
                0f
            }

            // Outer ambient halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.28f),
                        primaryColor.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = (baseRadius * 1.95f * breathe) + voiceBoost
                ),
                radius = (baseRadius * 1.95f * breathe) + voiceBoost,
                center = center
            )

            // Rotating orbital arcs
            rotate(degrees = rotation, pivot = center) {
                val arcRadius = baseRadius * 1.38f + voiceBoost * 0.4f
                val arcTopLeft = Offset(center.x - arcRadius, center.y - arcRadius)
                val arcSize = Size(arcRadius * 2, arcRadius * 2)
                drawArc(
                    color = primaryColor.copy(alpha = 0.72f),
                    startAngle = 0f,
                    sweepAngle = if (state == ZenoOrbState.EXECUTING) 120f else 85f,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
                drawArc(
                    color = secondaryColor.copy(alpha = 0.55f),
                    startAngle = 180f,
                    sweepAngle = 70f,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Counter-rotating outer hairline ring with orbital nodes
            rotate(degrees = -rotation * 0.6f, pivot = center) {
                val ringRadius = baseRadius * 1.56f + voiceBoost * 0.6f
                drawCircle(
                    color = primaryColor.copy(alpha = 0.22f),
                    radius = ringRadius,
                    center = center,
                    style = Stroke(width = 1.dp.toPx())
                )
                for (i in 0 until 3) {
                    val angle = Math.toRadians((i * 120).toDouble())
                    val dotCenter = Offset(
                        x = center.x + (ringRadius * cos(angle)).toFloat(),
                        y = center.y + (ringRadius * sin(angle)).toFloat()
                    )
                    drawCircle(
                        color = primaryColor.copy(alpha = 0.85f),
                        radius = 3.dp.toPx(),
                        center = dotCenter
                    )
                }
            }

            // Core glass sphere
            val coreRadius = baseRadius * (0.97f + (breathe - 1f) * 0.5f) + voiceBoost * 0.25f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.36f),
                        Color(0xFF0A1D3D),
                        Color(0xFF040B1A)
                    ),
                    center = Offset(center.x - coreRadius * 0.22f, center.y - coreRadius * 0.25f),
                    radius = coreRadius * 1.2f
                ),
                radius = coreRadius,
                center = center
            )

            // Crisp cyan inner rim
            drawCircle(
                color = primaryColor.copy(alpha = 0.82f),
                radius = coreRadius,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = when (state) {
                    ZenoOrbState.LISTENING -> Icons.Rounded.Stop
                    ZenoOrbState.SPEAKING, ZenoOrbState.THINKING, ZenoOrbState.EXECUTING -> Icons.Rounded.GraphicEq
                    else -> Icons.Rounded.Mic
                },
                contentDescription = labelText,
                tint = ZenoColors.TextPrimary,
                modifier = Modifier.size(34.dp)
            )
            Text(
                text = labelText,
                style = MaterialTheme.typography.labelSmall,
                color = ZenoColors.TextSecondary
            )
        }
    }
}
