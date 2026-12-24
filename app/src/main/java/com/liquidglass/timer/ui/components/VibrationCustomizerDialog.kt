package com.liquidglass.timer.ui.components

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.liquidglass.timer.ui.theme.LocalLiquidAccent

private data class RecordedBeat(
    val gapBeforeMs: Long,
    val holdMs: Long
)

/**
 * Interactive touch-to-record vibration composer ("톡톡 톡 토옥").
 * Pressing down immediately fires real-time linear motor vibration; releasing stops it
 * and records exact millisecond tap/hold timings for playback and persistence.
 */
@Composable
fun VibrationCustomizerDialog(
    initialTimings: List<Long>,
    intensityPercent: Int,
    onLiveTouchStart: () -> Unit,
    onLiveTouchEnd: () -> Unit,
    onPlayCustom: (List<Long>) -> Unit,
    onSave: (List<Long>) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalLiquidAccent.current

    val initialBeats = remember(initialTimings) {
        buildList {
            var i = 0
            while (i + 1 < initialTimings.size) {
                add(RecordedBeat(gapBeforeMs = initialTimings[i], holdMs = initialTimings[i + 1]))
                i += 2
            }
        }
    }

    val recordedBeats = remember { mutableStateListOf<RecordedBeat>().apply { addAll(initialBeats) } }
    var isHolding by remember { mutableStateOf(false) }
    var hasStartedFresh by remember { mutableStateOf(false) }
    var lastReleaseRealtime by remember { mutableLongStateOf(0L) }
    var touchX by remember { mutableFloatStateOf(0.5f) }
    var touchY by remember { mutableFloatStateOf(0.5f) }

    val rippleProgress by animateFloatAsState(
        targetValue = if (isHolding) 1f else 0f,
        animationSpec = tween(durationMillis = if (isHolding) 260 else 180),
        label = "touch_ripple"
    )

    DisposableEffect(Unit) {
        onDispose {
            onLiveTouchEnd()
        }
    }

    fun currentTimings(): List<Long> {
        if (recordedBeats.isEmpty()) return emptyList()
        val list = ArrayList<Long>(recordedBeats.size * 2)
        recordedBeats.forEachIndexed { idx, beat ->
            list.add(if (idx == 0) 0L else beat.gapBeforeMs.coerceIn(45L, 2_000L))
            list.add(beat.holdMs.coerceIn(45L, 3_000L))
        }
        return list
    }

    Dialog(
        onDismissRequest = {
            onLiveTouchEnd()
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(30.dp))
                    .background(
                        if (accent.isLight) accent.cardGlassTop.copy(alpha = 0.97f)
                        else accent.canvasTop.copy(alpha = 0.95f)
                    )
            ) {
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 30.dp,
                    contentPadding = PaddingValues(20.dp)
                ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "진동 커스터마이저",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = accent.textPrimary
                            )
                            Text(
                                text = "톡톡 짧게, 토옥 길게 눌러 리듬을 만드세요",
                                style = MaterialTheme.typography.labelMedium,
                                color = accent.textSecondary
                            )
                        }

                        LiquidGlassButton(
                            onClick = {
                                onLiveTouchEnd()
                                onDismiss()
                            },
                            modifier = Modifier.size(36.dp),
                            cornerRadius = 18.dp,
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "닫기",
                                tint = accent.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Waveform Timeline Preview
                    WaveformTimelineBar(
                        beats = recordedBeats,
                        isHolding = isHolding,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Interactive Raw Touch Pad
                    val padShape = RoundedCornerShape(24.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(186.dp)
                            .clip(padShape)
                            .background(
                                if (accent.isMinimal) {
                                    if (accent.isLight) Color(0xFFECEEF2) else Color(0xFF19191E)
                                } else {
                                    accent.primary.copy(alpha = if (isHolding) 0.22f else 0.10f)
                                }
                            )
                            .border(
                                width = if (isHolding) 1.8.dp else 1.dp,
                                color = if (isHolding) accent.primary else accent.cardRimTint,
                                shape = padShape
                            )
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val downTime = SystemClock.elapsedRealtime()
                                    touchX = (down.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    touchY = (down.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)

                                    // First touch in this dialog clears the previous saved preset so user records fresh
                                    if (!hasStartedFresh) {
                                        hasStartedFresh = true
                                        recordedBeats.clear()
                                        lastReleaseRealtime = 0L
                                    }

                                    if (recordedBeats.size < 20) {
                                        isHolding = true
                                        onLiveTouchStart()
                                        waitForUpOrCancellation()
                                        val upTime = SystemClock.elapsedRealtime()
                                        onLiveTouchEnd()
                                        isHolding = false

                                        val holdMs = (upTime - downTime).coerceIn(50L, 2_500L)
                                        val gapMs = if (lastReleaseRealtime == 0L) {
                                            0L
                                        } else {
                                            (downTime - lastReleaseRealtime).coerceIn(50L, 1_800L)
                                        }
                                        recordedBeats.add(RecordedBeat(gapBeforeMs = gapMs, holdMs = holdMs))
                                        lastReleaseRealtime = upTime
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            if (rippleProgress > 0.01f) {
                                val cx = size.width * touchX
                                val cy = size.height * touchY
                                val maxR = size.minDimension * 0.72f
                                val r = maxR * (0.22f + 0.78f * rippleProgress)
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            accent.primary.copy(alpha = 0.34f * rippleProgress),
                                            Color.Transparent
                                        ),
                                        center = Offset(cx, cy),
                                        radius = r
                                    ),
                                    radius = r,
                                    center = Offset(cx, cy)
                                )
                                drawCircle(
                                    color = accent.primary.copy(alpha = 0.65f * rippleProgress),
                                    radius = r * 0.58f,
                                    center = Offset(cx, cy),
                                    style = Stroke(width = 2.dp.toPx())
                                )
                            }
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Rounded.TouchApp,
                                contentDescription = null,
                                tint = if (isHolding) accent.primary else accent.textSecondary,
                                modifier = Modifier.size(34.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = when {
                                    isHolding -> "진동 중... 떼면 멈춥니다"
                                    recordedBeats.isEmpty() -> "여기를 톡톡 눌러 리듬을 입력하세요"
                                    !hasStartedFresh -> "터치하면 새 리듬으로 녹음을 시작합니다"
                                    else -> "${recordedBeats.size}회 입력됨 · 이어서 탭하거나 재생해 보세요"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isHolding) accent.primary else accent.textSecondary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "현재 진동 세기 ${intensityPercent}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = accent.textMuted
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Bottom Action Buttons: Clear / Play / Save
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LiquidGlassButton(
                            onClick = {
                                onLiveTouchEnd()
                                recordedBeats.clear()
                                hasStartedFresh = true
                                lastReleaseRealtime = 0L
                            },
                            modifier = Modifier.height(48.dp),
                            cornerRadius = 24.dp,
                            contentPadding = PaddingValues(horizontal = 14.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "다시 찍기",
                                    tint = accent.textSecondary,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "지우기",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = accent.textSecondary
                                )
                            }
                        }

                        LiquidGlassButton(
                            onClick = {
                                val timings = currentTimings()
                                if (timings.size >= 2) {
                                    onPlayCustom(timings)
                                }
                            },
                            enabled = recordedBeats.isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            cornerRadius = 24.dp,
                            accentColor = accent.primary,
                            isActive = recordedBeats.isNotEmpty(),
                            contentPadding = PaddingValues(horizontal = 12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "재생",
                                    tint = accent.textPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "미리듣기",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = accent.textPrimary
                                )
                            }
                        }

                        LiquidGlassButton(
                            onClick = {
                                val timings = currentTimings()
                                if (timings.size >= 2) {
                                    onLiveTouchEnd()
                                    onSave(timings)
                                }
                            },
                            enabled = recordedBeats.isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            cornerRadius = 24.dp,
                            accentColor = accent.primary,
                            isActive = recordedBeats.isNotEmpty(),
                            luminousFill = recordedBeats.isNotEmpty(),
                            contentPadding = PaddingValues(horizontal = 12.dp)
                        ) {
                            Text(
                                text = "저장",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = if (recordedBeats.isNotEmpty()) accent.onPrimary else accent.textMuted
                            )
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun WaveformTimelineBar(
    beats: List<RecordedBeat>,
    isHolding: Boolean,
    modifier: Modifier = Modifier
) {
    val accent = LocalLiquidAccent.current
    val shape = RoundedCornerShape(16.dp)

    Box(
        modifier = modifier
            .clip(shape)
            .background(
                if (accent.isLight) Color(0xFFE7EAF0) else Color.White.copy(alpha = 0.06f)
            )
            .border(1.dp, accent.cardRimTint.copy(alpha = 0.5f), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (beats.isEmpty() && !isHolding) {
            Text(
                text = "예: 톡 · 톡 ·· 톡 ·· 토옥",
                style = MaterialTheme.typography.labelMedium,
                color = accent.textMuted,
                modifier = Modifier.align(Alignment.Center)
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val totalMs = beats.sumOf { it.gapBeforeMs + it.holdMs }
                    .coerceAtLeast(1_200L)
                    .toFloat()
                val usableW = size.width
                val barHeight = size.height * 0.56f
                val topY = (size.height - barHeight) / 2f

                // Baseline guide
                drawLine(
                    color = accent.textMuted.copy(alpha = 0.25f),
                    start = Offset(0f, size.height / 2f),
                    end = Offset(usableW, size.height / 2f),
                    strokeWidth = 1.dp.toPx()
                )

                var cursorMs = 0f
                beats.forEach { beat ->
                    cursorMs += beat.gapBeforeMs
                    val x = (cursorMs / totalMs) * usableW
                    val w = ((beat.holdMs / totalMs) * usableW).coerceAtLeast(7.dp.toPx())
                    val clampedW = w.coerceAtMost((usableW - x).coerceAtLeast(4.dp.toPx()))

                    drawRoundRect(
                        color = accent.primary,
                        topLeft = Offset(x, topY),
                        size = Size(clampedW, barHeight),
                        cornerRadius = CornerRadius(barHeight / 2f, barHeight / 2f)
                    )
                    cursorMs += beat.holdMs
                }
            }
        }
    }
}
