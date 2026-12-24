package com.liquidglass.timer.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsActive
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.timer.model.TimerStatus
import com.liquidglass.timer.model.formatMillisToClock
import com.liquidglass.timer.ui.theme.LiquidColors
import com.liquidglass.timer.ui.theme.LocalLiquidAccent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun LiquidTimerDial(
    remainingMillis: Long,
    progress: Float,
    status: TimerStatus,
    expectedEndTimeMillis: Long?,
    modifier: Modifier = Modifier
) {
    val accent = LocalLiquidAccent.current
    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(durationMillis = 120),
        label = "dial_progress"
    )

    val pulseTransition = rememberInfiniteTransition(label = "dial_pulse")
    val finishPulse by pulseTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 680, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "finish_pulse"
    )

    val isUrgent = status == TimerStatus.FINISHED ||
        (status == TimerStatus.RUNNING && remainingMillis in 1L..10_000L)

    val endTimeText = remember(expectedEndTimeMillis) {
        expectedEndTimeMillis?.let {
            val formatter = SimpleDateFormat("a h:mm", Locale.KOREAN)
            "${formatter.format(Date(it))} 완료 예정"
        }
    }

    Box(
        modifier = modifier.size(300.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 14.dp.toPx()
            val inset = strokeWidth / 2f + 12.dp.toPx()
            val diameter = size.minDimension - inset * 2f
            val arcSize = Size(diameter, diameter)
            val topLeft = Offset(inset, inset)
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = diameter / 2f

            // Translucent inner dial body
            if (accent.isMinimal) {
                drawCircle(
                    color = accent.cardGlassTop,
                    radius = radius - strokeWidth * 0.55f,
                    center = center
                )
            } else {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (status == TimerStatus.FINISHED) 0.14f * finishPulse else 0.09f),
                            Color(0x18141E38),
                            Color(0x0A050812)
                        ),
                        center = Offset(center.x - radius * 0.25f, center.y - radius * 0.30f),
                        radius = radius * 1.25f
                    ),
                    radius = radius - strokeWidth * 0.55f,
                    center = center
                )
            }

            // Outer bezel rim highlight
            drawCircle(
                brush = Brush.linearGradient(
                    colors = if (accent.isMinimal) {
                        listOf(accent.cardRimTint, accent.cardRimTint)
                    } else {
                        listOf(
                            Color.White.copy(alpha = 0.42f),
                            Color.White.copy(alpha = 0.08f),
                            Color.White.copy(alpha = 0.20f)
                        )
                    },
                    start = Offset(topLeft.x, topLeft.y),
                    end = Offset(topLeft.x + diameter, topLeft.y + diameter)
                ),
                radius = radius + strokeWidth * 0.65f,
                center = center,
                style = Stroke(width = 1.2.dp.toPx())
            )

            // Subtle 60-second tick ring inside the dial
            val tickColorBase = if (accent.isLight) Color.Black else Color.White
            val tickOuter = radius - strokeWidth * 0.95f
            for (i in 0 until 60) {
                val angleRad = (i * 6.0 - 90.0) * PI / 180.0
                val isMajor = i % 5 == 0
                val tickLength = if (isMajor) 8.dp.toPx() else 4.dp.toPx()
                val start = Offset(
                    x = center.x + (tickOuter - tickLength) * cos(angleRad).toFloat(),
                    y = center.y + (tickOuter - tickLength) * sin(angleRad).toFloat()
                )
                val end = Offset(
                    x = center.x + tickOuter * cos(angleRad).toFloat(),
                    y = center.y + tickOuter * sin(angleRad).toFloat()
                )
                drawLine(
                    color = tickColorBase.copy(alpha = if (isMajor) 0.26f else 0.10f),
                    start = start,
                    end = end,
                    strokeWidth = if (isMajor) 1.5.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Track ring
            drawArc(
                color = tickColorBase.copy(alpha = 0.10f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )

            val sweepAngle = if (status == TimerStatus.FINISHED) {
                360f
            } else {
                360f * animatedProgress.coerceIn(0f, 1f)
            }

            if (sweepAngle > 0.5f) {
                val arcBrush = if (isUrgent) {
                    Brush.sweepGradient(
                        0.0f to LiquidColors.AlarmCoral,
                        0.5f to LiquidColors.AlarmAmber,
                        1.0f to LiquidColors.AlarmCoral,
                        center = center
                    )
                } else {
                    Brush.sweepGradient(
                        0.0f to accent.primary,
                        0.45f to accent.secondary,
                        0.82f to accent.tertiary,
                        1.0f to accent.primary,
                        center = center
                    )
                }

                // Soft outer bloom glow (disabled in minimalist mode)
                if (!accent.isMinimal) {
                    drawArc(
                        brush = arcBrush,
                        startAngle = -90f,
                        sweepAngle = sweepAngle,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        alpha = if (status == TimerStatus.FINISHED) 0.42f * finishPulse else 0.22f,
                        style = Stroke(width = strokeWidth + 8.dp.toPx(), cap = StrokeCap.Round)
                    )
                }

                // Crisp main progress arc
                drawArc(
                    brush = arcBrush,
                    startAngle = -90f,
                    sweepAngle = sweepAngle,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    alpha = if (status == TimerStatus.PAUSED) 0.65f else 1f,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )

                // Luminous liquid highlight orb at the active arc tip
                if (status != TimerStatus.FINISHED) {
                    val tipAngleRad = ((sweepAngle - 90f) * PI / 180.0)
                    val tipCenter = Offset(
                        x = center.x + radius * cos(tipAngleRad).toFloat(),
                        y = center.y + radius * sin(tipAngleRad).toFloat()
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.85f),
                                accent.primary.copy(alpha = 0.35f),
                                Color.Transparent
                            ),
                            center = tipCenter,
                            radius = 16.dp.toPx()
                        ),
                        radius = 16.dp.toPx(),
                        center = tipCenter
                    )
                    drawCircle(
                        color = Color.White,
                        radius = 6.dp.toPx(),
                        center = tipCenter
                    )
                }
            }
        }

        // Center readout
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (status == TimerStatus.FINISHED) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = "타이머 완료",
                    tint = LiquidColors.AlarmCoral,
                    modifier = Modifier.size(30.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "00:00",
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontSize = 52.sp,
                        fontWeight = FontWeight.Light
                    ),
                    color = accent.textPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                LiquidGlassSurface(
                    cornerRadius = 50.dp,
                    accentColor = LiquidColors.AlarmCoral,
                    isActive = true,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "타이머 완료!",
                        style = MaterialTheme.typography.labelLarge,
                        color = accent.textPrimary
                    )
                }
            } else {
                val clockText = formatMillisToClock(remainingMillis)
                val fontSize = if (clockText.length > 5) 42.sp else 54.sp

                Text(
                    text = if (status == TimerStatus.PAUSED) "일시정지" else "남은 시간",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (status == TimerStatus.PAUSED) {
                        LiquidColors.AlarmAmber
                    } else {
                        accent.primary
                    }
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = clockText,
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontSize = fontSize,
                        fontWeight = FontWeight.Light
                    ),
                    color = accent.textPrimary
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (endTimeText != null && status == TimerStatus.RUNNING) {
                    LiquidGlassSurface(
                        cornerRadius = 50.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = endTimeText,
                                style = MaterialTheme.typography.labelMedium,
                                color = accent.textSecondary
                            )
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }
}
