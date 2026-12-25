package com.liquidglass.timer.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.liquidglass.timer.model.TimerStatus
import com.liquidglass.timer.model.TimerUiState
import com.liquidglass.timer.model.VibrationPattern
import com.liquidglass.timer.ui.components.LiquidDurationPicker
import com.liquidglass.timer.ui.components.LiquidTimerDial
import com.liquidglass.timer.ui.components.scrollEdgeBlurFade
import dev.glassomui.GlassomButton
import dev.glassomui.GlassomButtonVariant
import dev.glassomui.GlassomCard
import dev.glassomui.GlassomChoicePill
import dev.glassomui.GlassomIconButton
import dev.glassomui.GlassomSlider
import dev.glassomui.LocalGlassomPalette
import kotlin.math.roundToInt

private val QuickPresetMinutes = listOf(1, 3, 5, 10, 15, 30)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimerTabContent(
    uiState: TimerUiState,
    onHoursChange: (Int) -> Unit,
    onMinutesChange: (Int) -> Unit,
    onSecondsChange: (Int) -> Unit,
    onPresetSelect: (Int) -> Unit,
    onVibrationIntensityChange: (Int, Boolean) -> Unit,
    onSelectVibrationPattern: (VibrationPattern) -> Unit,
    onOpenVibrationCustomizer: () -> Unit,
    onTogglePreview: () -> Unit,
    onStartOrResume: () -> Unit,
    onPause: () -> Unit,
    onReset: () -> Unit,
    onStopAlarm: () -> Unit,
    onAddOneMinute: () -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val listState = rememberLazyListState()

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .scrollEdgeBlurFade(
                    lazyListState = listState,
                    topFadeHeight = 28.dp,
                    bottomFadeHeight = 32.dp,
                    maxBlur = 4.dp
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            item(key = "timer_hero") {
                AnimatedContent(
                    targetState = uiState.status == TimerStatus.IDLE,
                    transitionSpec = {
                        (fadeIn(tween(260)) + scaleIn(initialScale = 0.96f, animationSpec = tween(260)))
                            .togetherWith(fadeOut(tween(180)))
                    },
                    label = "hero_transition"
                ) { isIdle ->
                    if (isIdle) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            LiquidDurationPicker(
                                hours = uiState.selectedHours,
                                minutes = uiState.selectedMinutes,
                                seconds = uiState.selectedSeconds,
                                onHoursChange = onHoursChange,
                                onMinutesChange = onMinutesChange,
                                onSecondsChange = onSecondsChange
                            )

                            // Quick presets in a balanced 3×2 uniform grid (every pill >= 44dp, no orphan wrap)
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                QuickPresetMinutes.chunked(3).forEach { rowPresets ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        rowPresets.forEach { minutes ->
                                            val isSelected = uiState.selectedHours == 0 &&
                                                uiState.selectedMinutes == minutes &&
                                                uiState.selectedSeconds == 0
                                            GlassomChoicePill(
                                                text = "${minutes}분",
                                                selected = isSelected,
                                                onClick = {
                                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                    onPresetSelect(minutes)
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(CircleShape)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            LiquidTimerDial(
                                remainingMillis = uiState.remainingMillis,
                                progress = uiState.progress,
                                status = uiState.status,
                                expectedEndTimeMillis = uiState.expectedEndTimeMillis
                            )
                        }
                    }
                }
            }

            // Vibration Card built strictly with GlassomCard, GlassomChoicePill, GlassomButton & GlassomSlider
            item(key = "vibration_controls") {
                VibrationControlSection(
                    vibrationIntensity = uiState.vibrationIntensity,
                    vibrationPattern = uiState.vibrationPattern,
                    strengthLabel = uiState.vibrationStrengthLabel,
                    isTestingVibration = uiState.isTestingVibration,
                    isAlarmRinging = uiState.status == TimerStatus.FINISHED,
                    onSelectPattern = { pattern ->
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        if (pattern == VibrationPattern.CUSTOM && uiState.vibrationPattern == VibrationPattern.CUSTOM) {
                            onOpenVibrationCustomizer()
                        } else {
                            onSelectVibrationPattern(pattern)
                        }
                    },
                    onOpenCustomizer = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onOpenVibrationCustomizer()
                    },
                    onIntensityChange = onVibrationIntensityChange,
                    onTogglePreview = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onTogglePreview()
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Primary Timer Action Dock (solid palette.progress CTA, zero gradients)
        BottomActionDock(
            uiState = uiState,
            onStartOrResume = {
                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                onStartOrResume()
            },
            onPause = {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onPause()
            },
            onReset = {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onReset()
            },
            onStopAlarm = {
                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                onStopAlarm()
            },
            onAddOneMinute = {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onAddOneMinute()
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VibrationControlSection(
    vibrationIntensity: Int,
    vibrationPattern: VibrationPattern,
    strengthLabel: String,
    isTestingVibration: Boolean,
    isAlarmRinging: Boolean,
    onSelectPattern: (VibrationPattern) -> Unit,
    onOpenCustomizer: () -> Unit,
    onIntensityChange: (Int, Boolean) -> Unit,
    onTogglePreview: () -> Unit
) {
    val palette = LocalGlassomPalette.current
    var lastSampledStep by remember { mutableIntStateOf(vibrationIntensity / 10) }

    GlassomCard(
        compact = true,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "진동 알림",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.ink
                )
                Text(
                    text = "${vibrationPattern.displayName} · $strengthLabel",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.accent
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassomButton(
                    text = "만들기",
                    onClick = onOpenCustomizer,
                    enabled = !isAlarmRinging,
                    variant = GlassomButtonVariant.Default,
                    modifier = Modifier.clip(CircleShape),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = "진동 직접 만들기",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
                GlassomButton(
                    text = if (isTestingVibration) "중지" else "테스트",
                    onClick = onTogglePreview,
                    enabled = !isAlarmRinging,
                    variant = if (isTestingVibration) GlassomButtonVariant.Primary else GlassomButtonVariant.Default,
                    modifier = Modifier.clip(CircleShape),
                    leadingIcon = {
                        Icon(
                            imageVector = if (isTestingVibration) Icons.Outlined.Stop else Icons.Outlined.GraphicEq,
                            contentDescription = "진동 테스트",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
            }
        }

        // Single-line balanced 4-pattern row (all >= 44dp touch height, never wraps to 2 lines)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            VibrationPattern.entries.forEach { pattern ->
                val pillWeight = when (pattern) {
                    VibrationPattern.RHYTHM -> 0.85f
                    VibrationPattern.HEARTBEAT -> 1.05f
                    VibrationPattern.CONTINUOUS -> 1.15f
                    VibrationPattern.CUSTOM -> 0.95f
                }
                GlassomChoicePill(
                    text = pattern.displayName,
                    selected = pattern == vibrationPattern,
                    onClick = { onSelectPattern(pattern) },
                    compact = true,
                    modifier = Modifier
                        .weight(pillWeight)
                        .clip(CircleShape)
                )
            }
        }

        // Official v3.5.0 Prism analytical vector GlassomSlider (6.2dp thin rail + crystal lens)
        GlassomSlider(
            label = "진동 세기",
            value = vibrationIntensity.toFloat(),
            onValueChange = { rawValue ->
                val snapped = ((rawValue / 5f).roundToInt() * 5).coerceIn(10, 100)
                val stepBucket = snapped / 10
                val shouldSample = stepBucket != lastSampledStep
                if (shouldSample) lastSampledStep = stepBucket
                onIntensityChange(snapped, shouldSample)
            },
            valueRange = 10f..100f,
            valueLabel = "${vibrationIntensity}%",
            glassBarContainer = false
        )
    }
}

@Composable
private fun BottomActionDock(
    uiState: TimerUiState,
    onStartOrResume: () -> Unit,
    onPause: () -> Unit,
    onReset: () -> Unit,
    onStopAlarm: () -> Unit,
    onAddOneMinute: () -> Unit
) {
    when (uiState.status) {
        TimerStatus.IDLE -> {
            GlassomButton(
                text = "타이머 시작",
                onClick = onStartOrResume,
                enabled = uiState.canStart,
                variant = GlassomButtonVariant.Primary,
                fullWidth = true,
                modifier = Modifier
                    .height(54.dp)
                    .clip(CircleShape),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = "시작",
                        modifier = Modifier.size(22.dp)
                    )
                }
            )
        }

        TimerStatus.RUNNING, TimerStatus.PAUSED -> {
            val isRunning = uiState.status == TimerStatus.RUNNING
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassomIconButton(
                    contentDescription = "초기화",
                    onClick = onReset,
                    size = 54.dp
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "초기화",
                        modifier = Modifier.size(22.dp)
                    )
                }

                GlassomButton(
                    text = if (isRunning) "일시정지" else "다시 시작",
                    onClick = { if (isRunning) onPause() else onStartOrResume() },
                    variant = GlassomButtonVariant.Primary,
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .clip(CircleShape),
                    leadingIcon = {
                        Icon(
                            imageVector = if (isRunning) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            contentDescription = if (isRunning) "일시정지" else "재개",
                            modifier = Modifier.size(22.dp)
                        )
                    }
                )

                GlassomButton(
                    text = "+1분",
                    onClick = onAddOneMinute,
                    variant = GlassomButtonVariant.Default,
                    modifier = Modifier
                        .height(54.dp)
                        .clip(CircleShape)
                )
            }
        }

        TimerStatus.FINISHED -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassomButton(
                    text = "진동 끄기",
                    onClick = onStopAlarm,
                    variant = GlassomButtonVariant.Primary,
                    modifier = Modifier
                        .weight(1.3f)
                        .height(54.dp)
                        .clip(CircleShape),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Stop,
                            contentDescription = "진동 끄기",
                            modifier = Modifier.size(22.dp)
                        )
                    }
                )

                GlassomButton(
                    text = "1분 연장",
                    onClick = onAddOneMinute,
                    variant = GlassomButtonVariant.Default,
                    modifier = Modifier
                        .weight(0.8f)
                        .height(54.dp)
                        .clip(CircleShape),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = "1분 연장",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
            }
        }
    }
}
