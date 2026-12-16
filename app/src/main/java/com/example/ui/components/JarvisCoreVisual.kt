package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.model.AssistantState
import com.example.ui.theme.JarvisAmber
import com.example.ui.theme.JarvisCobalt
import com.example.ui.theme.JarvisCrimson
import com.example.ui.theme.JarvisCyan
import com.example.ui.theme.JarvisCyanSoft
import com.example.ui.theme.JarvisEmerald
import com.example.ui.theme.JarvisTextSecondary
import com.example.ui.theme.JarvisViolet
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun JarvisCoreVisual(
    assistantState: AssistantState,
    audioLevel: Float,
    modifier: Modifier = Modifier,
    coreDiameter: Dp = 216.dp
) {
    val primaryAccent by animateColorAsState(
        targetValue = when (assistantState) {
            AssistantState.IDLE -> JarvisCyan
            AssistantState.LISTENING -> JarvisCyanSoft
            AssistantState.PROCESSING -> JarvisCobalt
            AssistantState.SPEAKING -> JarvisCyan
            AssistantState.EXECUTING_TASK -> JarvisAmber
            AssistantState.WAITING_PERMISSION -> JarvisAmber
            AssistantState.TASK_COMPLETED -> JarvisEmerald
            AssistantState.ERROR -> JarvisCrimson
        },
        animationSpec = tween(durationMillis = 350),
        label = "corePrimaryAccent"
    )

    val secondaryAccent by animateColorAsState(
        targetValue = when (assistantState) {
            AssistantState.IDLE -> JarvisCobalt
            AssistantState.LISTENING -> JarvisCobalt
            AssistantState.PROCESSING -> JarvisViolet
            AssistantState.SPEAKING -> JarvisCobalt
            AssistantState.EXECUTING_TASK -> JarvisCyan
            AssistantState.WAITING_PERMISSION -> JarvisCrimson
            AssistantState.TASK_COMPLETED -> JarvisCyan
            AssistantState.ERROR -> JarvisAmber
        },
        animationSpec = tween(durationMillis = 350),
        label = "coreSecondaryAccent"
    )

    val smoothedAudio by animateFloatAsState(
        targetValue = audioLevel.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 420f),
        label = "smoothedAudioLevel"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "jarvisCoreInfinite")
    val outerRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (assistantState) {
                    AssistantState.PROCESSING, AssistantState.EXECUTING_TASK -> 3800
                    AssistantState.SPEAKING, AssistantState.LISTENING -> 7000
                    else -> 14000
                },
                easing = LinearEasing
            )
        ),
        label = "outerRingRotation"
    )

    val innerRotation by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (assistantState) {
                    AssistantState.PROCESSING, AssistantState.EXECUTING_TASK -> 2600
                    AssistantState.SPEAKING -> 5000
                    else -> 11000
                },
                easing = LinearEasing
            )
        ),
        label = "innerRingRotation"
    )

    val breathe by infiniteTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "coreBreathing"
    )

    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing)
        ),
        label = "waveformPhase"
    )

    Column(
        modifier = modifier.testTag("jarvis_ai_core"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier.size(coreDiameter),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxRadius = minOf(size.width, size.height) / 2f
                val reactiveBoost = when (assistantState) {
                    AssistantState.LISTENING, AssistantState.SPEAKING -> smoothedAudio * 0.14f
                    AssistantState.PROCESSING, AssistantState.EXECUTING_TASK -> 0.06f
                    else -> 0f
                }

                // Ambient radial energy halo
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primaryAccent.copy(alpha = 0.28f + smoothedAudio * 0.18f),
                            secondaryAccent.copy(alpha = 0.10f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = maxRadius * (0.98f + reactiveBoost * 0.2f)
                    ),
                    radius = maxRadius,
                    center = center
                )

                // Audio-reactive perimeter bars (36 radial ticks)
                val tickCount = 36
                val baseTickRadius = maxRadius * 0.84f
                for (i in 0 until tickCount) {
                    val angleRad = (i * (2.0 * PI / tickCount)).toFloat()
                    val harmonic = (sin(wavePhase + i * 0.55f) * 0.5f + 0.5f)
                    val activeAmplitude = when (assistantState) {
                        AssistantState.SPEAKING -> 4f + smoothedAudio * 22f * harmonic
                        AssistantState.LISTENING -> 3f + smoothedAudio * 18f * harmonic
                        AssistantState.PROCESSING, AssistantState.EXECUTING_TASK -> 4f + 8f * harmonic
                        else -> 2.5f + 2f * harmonic
                    }
                    val startR = baseTickRadius
                    val endR = (baseTickRadius + activeAmplitude).coerceAtMost(maxRadius * 0.99f)
                    val start = Offset(
                        x = center.x + cos(angleRad) * startR,
                        y = center.y + sin(angleRad) * startR
                    )
                    val end = Offset(
                        x = center.x + cos(angleRad) * endR,
                        y = center.y + sin(angleRad) * endR
                    )
                    drawLine(
                        color = primaryAccent.copy(alpha = 0.45f + 0.4f * harmonic),
                        start = start,
                        end = end,
                        strokeWidth = 2.6f,
                        cap = StrokeCap.Round
                    )
                }

                // Outer segmented arc-reactor ring
                val outerR = maxRadius * 0.75f
                rotate(degrees = outerRotation, pivot = center) {
                    val arcSize = Size(outerR * 2f, outerR * 2f)
                    val topLeft = Offset(center.x - outerR, center.y - outerR)
                    for (seg in 0 until 4) {
                        drawArc(
                            color = primaryAccent.copy(alpha = 0.88f),
                            startAngle = seg * 90f + 8f,
                            sweepAngle = 62f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = maxRadius * 0.045f, cap = StrokeCap.Round)
                        )
                    }
                }

                // Counter-rotating inner precision ring
                val middleR = maxRadius * 0.60f * (0.98f + reactiveBoost * 0.12f)
                rotate(degrees = innerRotation, pivot = center) {
                    val arcSize = Size(middleR * 2f, middleR * 2f)
                    val topLeft = Offset(center.x - middleR, center.y - middleR)
                    for (seg in 0 until 6) {
                        drawArc(
                            color = secondaryAccent.copy(alpha = 0.85f),
                            startAngle = seg * 60f + 10f,
                            sweepAngle = 36f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = maxRadius * 0.036f, cap = StrokeCap.Round)
                        )
                    }
                }

                // Thin harmonic inner border
                drawCircle(
                    color = primaryAccent.copy(alpha = 0.42f),
                    radius = maxRadius * 0.47f,
                    center = center,
                    style = Stroke(width = 2f)
                )

                // Central glowing core sphere
                val coreRadius = maxRadius * 0.34f * breathe * (1f + reactiveBoost)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.92f),
                            primaryAccent.copy(alpha = 0.95f),
                            secondaryAccent.copy(alpha = 0.65f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = coreRadius * 1.25f
                    ),
                    radius = coreRadius,
                    center = center
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "J.A.R.V.I.S",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = assistantState.label.uppercase(),
            style = MaterialTheme.typography.labelLarge,
            color = primaryAccent,
            modifier = Modifier.testTag("assistant_state_label")
        )
        Text(
            text = when (assistantState) {
                AssistantState.IDLE -> "Ready for voice or text • English / हिन्दी"
                AssistantState.LISTENING -> "Listening continuously — speak naturally"
                AssistantState.PROCESSING -> "Analyzing request..."
                AssistantState.SPEAKING -> "Speaking — speak or tap Stop to interrupt"
                AssistantState.EXECUTING_TASK -> "Running approved task..."
                AssistantState.WAITING_PERMISSION -> "Awaiting your confirmation"
                AssistantState.TASK_COMPLETED -> "Task completed safely"
                AssistantState.ERROR -> "Attention required"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = JarvisTextSecondary
        )
    }
}
