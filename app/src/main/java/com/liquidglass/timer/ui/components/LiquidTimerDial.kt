package com.liquidglass.timer.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.timer.model.TimerStatus
import com.liquidglass.timer.model.formatMillisToClock
import com.liquidglass.timer.ui.theme.ClockDigits
import dev.glassomui.GlassOptics
import dev.glassomui.GlassomBadge
import dev.glassomui.GlassomBadgeTone
import dev.glassomui.GlassomTokens
import dev.glassomui.LocalGlassomPalette
import dev.glassomui.glassomPane
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Circular Liquid Glass countdown dial built with GlassomUI optical disk pane
 * (`Role.PANE`, full-aperture spherical dome) and solid `palette.progress` / `palette.danger` arc.
 */
@Composable
fun LiquidTimerDial(
    remainingMillis: Long,
    progress: Float,
    status: TimerStatus,
    expectedEndTimeMillis: Long?,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassomPalette.current
    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(durationMillis = 120),
        label = "dial_progress"
    )

    val isUrgent = status == TimerStatus.FINISHED ||
        (status == TimerStatus.RUNNING && remainingMillis in 1L..10_000L)

    val endTimeText = remember(expectedEndTimeMillis) {
        expectedEndTimeMillis?.let {
            val formatter = SimpleDateFormat("a h:mm", Locale.KOREAN)
            "${formatter.format(Date(it))} 완료 예정"
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .size(292.dp)
            .glassomPane(radiusDp = GlassomTokens.RadiusDp.PILL.dp, role = GlassOptics.Role.PANE)
            .clip(CircleShape),
        contentAlignment = Alignment.Center
    ) {
        // Keep the full clock inside the progress ring, including at large font scales.
        val innerWidth = (minOf(maxWidth, maxHeight) - 72.dp).coerceAtLeast(1.dp)
        val density = LocalDensity.current
        val shortSize = with(density) { minOf(52f, (innerWidth / 2.4f).toSp().value).sp }
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 12.dp.toPx()
            val inset = strokeWidth / 2f + 16.dp.toPx()
            val diameter = size.minDimension - inset * 2f
            val arcSize = Size(diameter, diameter)
            val topLeft = Offset(inset, inset)
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = diameter / 2f

            // Subtle 60-second tick ring inside the glass dome
            val tickOuter = radius - strokeWidth * 0.9f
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
                    color = palette.ink.copy(alpha = if (isMajor) 0.28f else 0.12f),
                    start = start,
                    end = end,
                    strokeWidth = if (isMajor) 1.5.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Track ring
            drawArc(
                color = palette.border,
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
                val arcColor = if (isUrgent) palette.danger else palette.progress
                drawArc(
                    color = arcColor,
                    startAngle = -90f,
                    sweepAngle = sweepAngle,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    alpha = if (status == TimerStatus.PAUSED) 0.65f else 1f,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )

                if (status != TimerStatus.FINISHED) {
                    val tipAngleRad = ((sweepAngle - 90f) * PI / 180.0)
                    val tipCenter = Offset(
                        x = center.x + radius * cos(tipAngleRad).toFloat(),
                        y = center.y + radius * sin(tipAngleRad).toFloat()
                    )
                    drawCircle(
                        color = palette.paper,
                        radius = 5.dp.toPx(),
                        center = tipCenter
                    )
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (status == TimerStatus.FINISHED) {
                Icon(
                    imageVector = Icons.Outlined.NotificationsActive,
                    contentDescription = "타이머 완료",
                    tint = palette.danger,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "00:00",
                    style = ClockDigits.copy(fontSize = shortSize),
                    maxLines = 1,
                    color = palette.ink
                )
                Spacer(modifier = Modifier.height(8.dp))
                GlassomBadge(text = "타이머 완료!", tone = GlassomBadgeTone.Danger)
            } else {
                val clockText = formatMillisToClock(remainingMillis)
                val fontSize = if (clockText.length > 5) {
                    with(density) { minOf(40f, (innerWidth / 3.8f).toSp().value).sp }
                } else shortSize

                Text(
                    text = if (status == TimerStatus.PAUSED) "일시정지" else "남은 시간",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (status == TimerStatus.PAUSED) palette.warning else palette.accent
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = clockText,
                    style = ClockDigits.copy(fontSize = fontSize),
                    maxLines = 1,
                    color = palette.ink
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (endTimeText != null && status == TimerStatus.RUNNING) {
                    GlassomBadge(text = endTimeText, tone = GlassomBadgeTone.Neutral)
                } else {
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }
}
