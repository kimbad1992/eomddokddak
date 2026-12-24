package com.liquidglass.timer.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.liquidglass.timer.model.LiquidThemePalette
import com.liquidglass.timer.model.TimerStatus
import com.liquidglass.timer.ui.theme.LiquidAccentPalette
import com.liquidglass.timer.ui.theme.LiquidColors
import com.liquidglass.timer.ui.theme.LocalLiquidAccent
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Theme-specific AMOLED atmospheric backdrop where each palette renders a
 * distinct animated liquid-light effect behind every frosted glass surface.
 */
@Composable
fun LiquidAuroraBackground(
    status: TimerStatus,
    modifier: Modifier = Modifier
) {
    val accent = LocalLiquidAccent.current
    val transition = rememberInfiniteTransition(label = "theme_motion")

    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )

    val waveProgress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_progress"
    )

    val alarmPulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.90f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 720, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alarm_pulse"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(accent.canvasTop, accent.canvasBottom)
                )
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (status == TimerStatus.FINISHED) {
                drawFinishedAlarmAura(alarmPulse)
            } else {
                val intensity = when (status) {
                    TimerStatus.RUNNING -> 1.15f
                    TimerStatus.PAUSED -> 0.72f
                    else -> 1.0f
                }
                when (accent.palette) {
                    LiquidThemePalette.AURORA_CYAN -> drawAuroraRibbons(accent, phase, intensity)
                    LiquidThemePalette.HYPER_SUNSET -> drawSunsetHorizon(accent, phase, intensity)
                    LiquidThemePalette.EMERALD_MINT -> drawEmeraldRipples(accent, phase, waveProgress, intensity)
                    LiquidThemePalette.SAKURA_ROSE -> drawSakuraPrismMist(accent, phase, intensity)
                    LiquidThemePalette.SAPPHIRE_ICE -> drawSapphireLightBeams(accent, phase, intensity)
                    LiquidThemePalette.MINIMAL_DARK,
                    LiquidThemePalette.MINIMAL_LIGHT -> Unit // Pure solid monochrome minimalism
                }
            }
        }
    }
}

private fun DrawScope.drawFinishedAlarmAura(pulse: Float) {
    val w = size.width
    val h = size.height
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                LiquidColors.AlarmCoral.copy(alpha = 0.44f * pulse),
                LiquidColors.AlarmAmber.copy(alpha = 0.16f * pulse),
                Color.Transparent
            ),
            center = Offset(w * 0.5f, h * 0.42f),
            radius = w * 0.92f
        ),
        radius = w * 0.92f,
        center = Offset(w * 0.5f, h * 0.42f)
    )
}

/** 1. AURORA CYAN: Flowing diagonal northern-lights ribbons */
private fun DrawScope.drawAuroraRibbons(
    accent: LiquidAccentPalette,
    phase: Float,
    intensity: Float
) {
    val w = size.width
    val h = size.height

    val path1 = Path().apply {
        moveTo(-w * 0.2f, h * (0.30f + 0.05f * sin(phase)))
        cubicTo(
            w * 0.25f, h * (0.14f + 0.07f * cos(phase)),
            w * 0.65f, h * (0.48f - 0.06f * sin(phase)),
            w * 1.2f, h * (0.24f + 0.04f * cos(phase))
        )
    }
    drawPath(
        path = path1,
        brush = Brush.horizontalGradient(
            listOf(
                accent.primary.copy(alpha = 0.34f * intensity),
                accent.secondary.copy(alpha = 0.26f * intensity),
                accent.tertiary.copy(alpha = 0.32f * intensity)
            )
        ),
        style = Stroke(width = w * 0.32f, cap = StrokeCap.Round)
    )

    val path2 = Path().apply {
        moveTo(-w * 0.15f, h * (0.72f + 0.04f * cos(phase * 0.8f)))
        cubicTo(
            w * 0.35f, h * (0.58f + 0.06f * sin(phase * 1.1f)),
            w * 0.72f, h * (0.86f - 0.05f * cos(phase)),
            w * 1.18f, h * (0.68f + 0.04f * sin(phase))
        )
    }
    drawPath(
        path = path2,
        brush = Brush.horizontalGradient(
            listOf(
                accent.tertiary.copy(alpha = 0.26f * intensity),
                accent.primary.copy(alpha = 0.24f * intensity),
                accent.secondary.copy(alpha = 0.22f * intensity)
            )
        ),
        style = Stroke(width = w * 0.28f, cap = StrokeCap.Round)
    )

    // Soft glowing zenith orb
    val c1 = Offset(w * (0.25f + 0.12f * cos(phase)), h * 0.16f)
    drawCircle(
        brush = Brush.radialGradient(
            listOf(accent.primary.copy(alpha = 0.24f * intensity), Color.Transparent),
            center = c1,
            radius = w * 0.62f
        ),
        radius = w * 0.62f,
        center = c1
    )
}

/** 2. HYPER SUNSET: Radiant molten solar-horizon bloom + drifting embers */
private fun DrawScope.drawSunsetHorizon(
    accent: LiquidAccentPalette,
    phase: Float,
    intensity: Float
) {
    val w = size.width
    val h = size.height

    // Warm horizon glow rising from lower-mid screen
    val horizonCenter = Offset(w * (0.52f + 0.08f * sin(phase * 0.7f)), h * 0.78f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                accent.secondary.copy(alpha = 0.42f * intensity),
                accent.primary.copy(alpha = 0.26f * intensity),
                accent.tertiary.copy(alpha = 0.12f * intensity),
                Color.Transparent
            ),
            center = horizonCenter,
            radius = w * 1.05f
        ),
        radius = w * 1.05f,
        center = horizonCenter
    )

    // Upper crimson-magenta dusk flare
    val topFlare = Offset(w * (0.80f + 0.10f * cos(phase)), h * 0.20f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(accent.tertiary.copy(alpha = 0.34f * intensity), Color.Transparent),
            center = topFlare,
            radius = w * 0.75f
        ),
        radius = w * 0.75f,
        center = topFlare
    )

    // Subtle rising amber bokeh droplets
    for (i in 0 until 5) {
        val offsetPhase = phase + i * 1.25f
        val bx = w * (0.15f + 0.18f * i + 0.05f * sin(offsetPhase))
        val by = h * (0.22f + ((i * 0.17f + (phase / (2 * PI).toFloat())) % 0.68f))
        val r = (18.dp + (i * 5).dp).toPx()
        drawCircle(
            brush = Brush.radialGradient(
                listOf(accent.secondary.copy(alpha = 0.26f * intensity), Color.Transparent),
                center = Offset(bx, h - by),
                radius = r
            ),
            radius = r,
            center = Offset(bx, h - by)
        )
    }
}

/** 3. EMERALD MINT: Bioluminescent liquid caustic rings */
private fun DrawScope.drawEmeraldRipples(
    accent: LiquidAccentPalette,
    phase: Float,
    waveProgress: Float,
    intensity: Float
) {
    val w = size.width
    val h = size.height
    val origin = Offset(w * (0.5f + 0.06f * sin(phase)), h * (0.42f + 0.04f * cos(phase)))

    // Ambient jade pool
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                accent.primary.copy(alpha = 0.30f * intensity),
                accent.secondary.copy(alpha = 0.18f * intensity),
                Color.Transparent
            ),
            center = origin,
            radius = w * 0.90f
        ),
        radius = w * 0.90f,
        center = origin
    )

    // Expanding concentric liquid ripple rings
    for (i in 0 until 4) {
        val p = (waveProgress + i * 0.25f) % 1f
        val radius = w * (0.14f + p * 0.78f)
        val alpha = (1f - p) * 0.24f * intensity
        drawCircle(
            color = if (i % 2 == 0) accent.primary.copy(alpha = alpha) else accent.tertiary.copy(alpha = alpha),
            radius = radius,
            center = origin,
            style = Stroke(width = 2.5.dp.toPx())
        )
    }
}

/** 4. SAKURA ROSE: Velvet twilight prism mist & soft drifting rose bokeh */
private fun DrawScope.drawSakuraPrismMist(
    accent: LiquidAccentPalette,
    phase: Float,
    intensity: Float
) {
    val w = size.width
    val h = size.height

    val p1 = Offset(w * (0.24f + 0.12f * sin(phase)), h * (0.24f + 0.08f * cos(phase)))
    drawCircle(
        brush = Brush.radialGradient(
            listOf(accent.primary.copy(alpha = 0.38f * intensity), Color.Transparent),
            center = p1,
            radius = w * 0.78f
        ),
        radius = w * 0.78f,
        center = p1
    )

    val p2 = Offset(w * (0.78f + 0.10f * cos(phase * 0.9f)), h * (0.56f + 0.09f * sin(phase)))
    drawCircle(
        brush = Brush.radialGradient(
            listOf(accent.secondary.copy(alpha = 0.36f * intensity), Color.Transparent),
            center = p2,
            radius = w * 0.80f
        ),
        radius = w * 0.80f,
        center = p2
    )

    // Soft glass bokeh circles
    for (i in 0 until 6) {
        val a = phase * 0.7f + i * 1.05f
        val cx = w * (0.12f + 0.15f * i + 0.06f * cos(a))
        val cy = h * (0.18f + 0.12f * ((i * 2) % 5) + 0.05f * sin(a * 1.2f))
        val rad = (24.dp + (i % 3 * 12).dp).toPx()
        drawCircle(
            color = (if (i % 2 == 0) accent.primary else accent.secondary).copy(alpha = 0.11f * intensity),
            radius = rad,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.12f * intensity),
            radius = rad,
            center = Offset(cx, cy),
            style = Stroke(width = 1.dp.toPx())
        )
    }
}

/** 5. SAPPHIRE ICE: Glacial crystal diagonal prism light shafts */
private fun DrawScope.drawSapphireLightBeams(
    accent: LiquidAccentPalette,
    phase: Float,
    intensity: Float
) {
    val w = size.width
    val h = size.height

    // Arctic overhead glow
    val topCenter = Offset(w * 0.5f, h * 0.08f)
    drawCircle(
        brush = Brush.radialGradient(
            listOf(accent.secondary.copy(alpha = 0.30f * intensity), Color.Transparent),
            center = topCenter,
            radius = w * 0.95f
        ),
        radius = w * 0.95f,
        center = topCenter
    )

    // Sweeping diagonal crystal prism shafts
    for (i in 0 until 3) {
        val shift = w * 0.14f * sin(phase * 0.8f + i * 1.4f)
        val startX = w * (0.12f + i * 0.36f) + shift
        val beamWidth = w * (0.14f + i * 0.03f)
        val beamPath = Path().apply {
            moveTo(startX, -h * 0.05f)
            lineTo(startX + beamWidth, -h * 0.05f)
            lineTo(startX - w * 0.32f + beamWidth, h * 1.05f)
            lineTo(startX - w * 0.32f, h * 1.05f)
            close()
        }
        drawPath(
            path = beamPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    accent.secondary.copy(alpha = 0.18f * intensity),
                    accent.primary.copy(alpha = 0.10f * intensity),
                    accent.tertiary.copy(alpha = 0.05f * intensity),
                    Color.Transparent
                )
            )
        )
    }
}
