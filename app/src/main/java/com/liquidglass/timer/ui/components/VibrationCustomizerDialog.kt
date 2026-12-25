package com.liquidglass.timer.ui.components

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.TouchApp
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.glassomui.GlassomButton
import dev.glassomui.GlassomButtonVariant
import dev.glassomui.GlassomSheet
import dev.glassomui.GlassomTokens
import dev.glassomui.LocalGlassomPalette
import dev.glassomui.glassomPane

private data class RecordedBeat(
    val gapBeforeMs: Long,
    val holdMs: Long
)

/**
 * Interactive touch-to-record vibration composer ("톡톡 톡 토옥") rendered inside
 * official GlassomUI 3.4.0 [GlassomSheet] (Role.DOCK translucent glass).
 */
@Composable
fun VibrationCustomizerSheet(
    visible: Boolean,
    initialTimings: List<Long>,
    intensityPercent: Int,
    scrimAlphaScale: Float = 1f,
    onLiveTouchStart: () -> Unit,
    onLiveTouchEnd: () -> Unit,
    onPlayCustom: (List<Long>) -> Unit,
    onSave: (List<Long>) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalGlassomPalette.current

    val initialBeats = remember(initialTimings, visible) {
        buildList {
            var i = 0
            while (i + 1 < initialTimings.size) {
                add(RecordedBeat(gapBeforeMs = initialTimings[i], holdMs = initialTimings[i + 1]))
                i += 2
            }
        }
    }

    val recordedBeats = remember(initialTimings, visible) {
        mutableStateListOf<RecordedBeat>().apply { addAll(initialBeats) }
    }
    var isHolding by remember(visible) { mutableStateOf(false) }
    var hasStartedFresh by remember(visible) { mutableStateOf(false) }
    var lastReleaseRealtime by remember(visible) { mutableLongStateOf(0L) }
    var touchX by remember(visible) { mutableFloatStateOf(0.5f) }
    var touchY by remember(visible) { mutableFloatStateOf(0.5f) }

    val rippleProgress by animateFloatAsState(
        targetValue = if (isHolding) 1f else 0f,
        animationSpec = tween(durationMillis = if (isHolding) 260 else 180),
        label = "touch_ripple"
    )

    DisposableEffect(visible) {
        onDispose { onLiveTouchEnd() }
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

    GlassomSheet(
        visible = visible,
        title = "진동 커스터마이저",
        maxHeightFraction = 0.62f,
        scrimAlphaScale = scrimAlphaScale,
        onDismiss = {
            onLiveTouchEnd()
            onDismiss()
        },
        closeIcon = {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = "닫기",
                modifier = Modifier.size(22.dp)
            )
        },
        footer = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlassomButton(
                    text = "지우기",
                    onClick = {
                        onLiveTouchEnd()
                        recordedBeats.clear()
                        hasStartedFresh = true
                        lastReleaseRealtime = 0L
                    },
                    variant = GlassomButtonVariant.Default,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "지우기",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )

                GlassomButton(
                    text = "듣기",
                    onClick = {
                        val timings = currentTimings()
                        if (timings.size >= 2) onPlayCustom(timings)
                    },
                    enabled = recordedBeats.isNotEmpty(),
                    variant = GlassomButtonVariant.Default,
                    modifier = Modifier.weight(1f),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.PlayArrow,
                            contentDescription = "미리듣기",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )

                GlassomButton(
                    text = "저장",
                    onClick = {
                        val timings = currentTimings()
                        if (timings.size >= 2) {
                            onLiveTouchEnd()
                            onSave(timings)
                        }
                    },
                    enabled = recordedBeats.isNotEmpty(),
                    variant = GlassomButtonVariant.Primary,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    ) {
        Text(
            text = "톡톡 짧게, 토옥 길게 눌러 나만의 리듬을 만드세요",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.muted
        )

        WaveformTimelineBar(
            beats = recordedBeats,
            isHolding = isHolding,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
        )

        val padShape = RoundedCornerShape(GlassomTokens.RadiusDp.CARD_COMPACT.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(186.dp)
                .clip(padShape)
                .glassomPane(
                    radiusDp = GlassomTokens.RadiusDp.CARD_COMPACT.dp,
                    tintColor = palette.progress,
                    tintAlpha = if (isHolding) 0.22f else 0f
                )
                .pointerInput(visible) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downTime = SystemClock.elapsedRealtime()
                        touchX = (down.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        touchY = (down.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)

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
                    val maxR = size.minDimension * 0.68f
                    val r = maxR * (0.22f + 0.78f * rippleProgress)
                    drawCircle(
                        color = palette.progress.copy(alpha = 0.20f * rippleProgress),
                        radius = r,
                        center = Offset(cx, cy)
                    )
                    drawCircle(
                        color = palette.progress.copy(alpha = 0.65f * rippleProgress),
                        radius = r * 0.58f,
                        center = Offset(cx, cy),
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Outlined.TouchApp,
                    contentDescription = null,
                    tint = if (isHolding) palette.progress else palette.muted,
                    modifier = Modifier.size(32.dp)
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
                    color = if (isHolding) palette.accent else palette.ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "현재 진동 세기 ${intensityPercent}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.muted
                )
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
    val palette = LocalGlassomPalette.current
    val shape = RoundedCornerShape(GlassomTokens.RadiusDp.CONTROL.dp)

    Box(
        modifier = modifier
            .clip(shape)
            .glassomPane(radiusDp = GlassomTokens.RadiusDp.CONTROL.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (beats.isEmpty() && !isHolding) {
            Text(
                text = "예: 톡 · 톡 ·· 톡 ·· 토옥",
                style = MaterialTheme.typography.labelMedium,
                color = palette.muted,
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

                drawLine(
                    color = palette.border,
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
                        color = palette.progress,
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
