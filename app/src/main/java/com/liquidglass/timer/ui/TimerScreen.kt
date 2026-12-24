package com.liquidglass.timer.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.timer.model.LiquidThemePalette
import com.liquidglass.timer.model.TimerStatus
import com.liquidglass.timer.model.TimerUiState
import com.liquidglass.timer.model.VibrationPattern
import com.liquidglass.timer.ui.components.LiquidAuroraBackground
import com.liquidglass.timer.ui.components.LiquidDurationPicker
import com.liquidglass.timer.ui.components.LiquidGlassButton
import com.liquidglass.timer.ui.components.LiquidGlassSurface
import com.liquidglass.timer.ui.components.LiquidTimerDial
import com.liquidglass.timer.ui.components.VibrationCustomizerDialog
import com.liquidglass.timer.ui.theme.LiquidColors
import com.liquidglass.timer.ui.theme.LiquidGlassTimerTheme
import com.liquidglass.timer.ui.theme.LocalLiquidAccent
import com.liquidglass.timer.ui.theme.toAccentPalette
import kotlin.math.roundToInt

private val QuickPresetMinutes = listOf(1, 3, 5, 10, 15, 30)

@Composable
fun TimerScreen(
    uiState: TimerUiState,
    hasRearDisplay: Boolean,
    onHoursChange: (Int) -> Unit,
    onMinutesChange: (Int) -> Unit,
    onSecondsChange: (Int) -> Unit,
    onPresetSelect: (Int) -> Unit,
    onVibrationIntensityChange: (Int, Boolean) -> Unit,
    onSelectVibrationPattern: (VibrationPattern) -> Unit,
    onSaveCustomVibration: (List<Long>) -> Unit,
    onLiveTouchStart: () -> Unit,
    onLiveTouchEnd: () -> Unit,
    onPlayCustomPreview: (List<Long>) -> Unit,
    onTogglePreview: () -> Unit,
    onSelectThemePalette: (LiquidThemePalette) -> Unit,
    onToggleRearDisplay: () -> Unit,
    onStartOrResume: () -> Unit,
    onPause: () -> Unit,
    onReset: () -> Unit,
    onStopAlarm: () -> Unit,
    onAddOneMinute: () -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    var showThemePicker by remember { mutableStateOf(false) }
    var showVibrationCustomizer by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        LiquidAuroraBackground(status = uiState.status)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Header: 엄똑딱 + Rear Display Toggle + Theme Color Selector
            TopGlassHeader(
                selectedPalette = uiState.themePalette,
                showThemePicker = showThemePicker,
                hasRearDisplay = hasRearDisplay,
                rearDisplayEnabled = uiState.rearDisplayEnabled,
                onToggleRearDisplay = {
                    view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    onToggleRearDisplay()
                },
                onToggleThemePicker = {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    showThemePicker = !showThemePicker
                }
            )

            // Expandable Theme Selector (5 Liquid Glass + 2 Minimalist Monochrome)
            AnimatedVisibility(
                visible = showThemePicker,
                enter = expandVertically(tween(260)) + fadeIn(tween(240)),
                exit = shrinkVertically(tween(220)) + fadeOut(tween(180))
            ) {
                ThemeColorPaletteBar(
                    selectedPalette = uiState.themePalette,
                    onSelectPalette = { palette ->
                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        onSelectThemePalette(palette)
                    },
                    modifier = Modifier.padding(top = 12.dp)
                )
            }

            // Center Hero: Duration Picker (IDLE) <-> Liquid Dial (ACTIVE / FINISHED)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = uiState.status == TimerStatus.IDLE,
                    transitionSpec = {
                        (fadeIn(tween(280)) + scaleIn(initialScale = 0.94f, animationSpec = tween(280)))
                            .togetherWith(fadeOut(tween(200)))
                    },
                    label = "hero_transition"
                ) { isIdle ->
                    if (isIdle) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            LiquidDurationPicker(
                                hours = uiState.selectedHours,
                                minutes = uiState.selectedMinutes,
                                seconds = uiState.selectedSeconds,
                                onHoursChange = onHoursChange,
                                onMinutesChange = onMinutesChange,
                                onSecondsChange = onSecondsChange
                            )

                            Spacer(modifier = Modifier.height(16.dp))

                            PresetChipsRow(
                                selectedHours = uiState.selectedHours,
                                selectedMinutes = uiState.selectedMinutes,
                                selectedSeconds = uiState.selectedSeconds,
                                onSelectPreset = { presetMin ->
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    onPresetSelect(presetMin)
                                }
                            )
                        }
                    } else {
                        LiquidTimerDial(
                            remainingMillis = uiState.remainingMillis,
                            progress = uiState.progress,
                            status = uiState.status,
                            expectedEndTimeMillis = uiState.expectedEndTimeMillis
                        )
                    }
                }
            }

            // Vibration Card (4 Patterns including Customizer + Intensity Slider + Test)
            VibrationControlSection(
                vibrationIntensity = uiState.vibrationIntensity,
                vibrationPattern = uiState.vibrationPattern,
                strengthLabel = uiState.vibrationStrengthLabel,
                isTestingVibration = uiState.isTestingVibration,
                isAlarmRinging = uiState.status == TimerStatus.FINISHED,
                onSelectPattern = { pattern ->
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    if (pattern == VibrationPattern.CUSTOM && uiState.vibrationPattern == VibrationPattern.CUSTOM) {
                        showVibrationCustomizer = true
                    } else {
                        onSelectVibrationPattern(pattern)
                    }
                },
                onOpenCustomizer = {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    showVibrationCustomizer = true
                },
                onIntensityChange = onVibrationIntensityChange,
                onTogglePreview = {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onTogglePreview()
                }
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Primary Bottom Action Dock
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

            Spacer(modifier = Modifier.height(6.dp))
        }
    }

    if (showVibrationCustomizer) {
        VibrationCustomizerDialog(
            initialTimings = uiState.customVibrationTimings,
            intensityPercent = uiState.vibrationIntensity,
            onLiveTouchStart = onLiveTouchStart,
            onLiveTouchEnd = onLiveTouchEnd,
            onPlayCustom = onPlayCustomPreview,
            onSave = { timings ->
                onSaveCustomVibration(timings)
                showVibrationCustomizer = false
            },
            onDismiss = { showVibrationCustomizer = false }
        )
    }
}

@Composable
private fun TopGlassHeader(
    selectedPalette: LiquidThemePalette,
    showThemePicker: Boolean,
    hasRearDisplay: Boolean,
    rearDisplayEnabled: Boolean,
    onToggleRearDisplay: () -> Unit,
    onToggleThemePicker: () -> Unit
) {
    val accent = LocalLiquidAccent.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LiquidGlassSurface(
                modifier = Modifier.size(36.dp),
                cornerRadius = 13.dp,
                accentColor = accent.primary,
                isActive = true
            ) {
                Icon(
                    imageVector = Icons.Rounded.Timer,
                    contentDescription = null,
                    tint = accent.primary,
                    modifier = Modifier.size(19.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "엄똑딱",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = accent.textPrimary
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (hasRearDisplay) {
                LiquidGlassButton(
                    onClick = onToggleRearDisplay,
                    cornerRadius = 50.dp,
                    accentColor = accent.primary,
                    isActive = rearDisplayEnabled,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Smartphone,
                            contentDescription = "후면 화면",
                            tint = if (rearDisplayEnabled) accent.primary else accent.textMuted,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "후면",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (rearDisplayEnabled) accent.textPrimary else accent.textSecondary
                        )
                    }
                }
            }

            LiquidGlassButton(
                onClick = onToggleThemePicker,
                cornerRadius = 50.dp,
                accentColor = accent.primary,
                isActive = showThemePicker,
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 7.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(13.dp)
                            .clip(CircleShape)
                            .background(
                                if (accent.isMinimal) {
                                    Brush.linearGradient(listOf(accent.canvasTop, accent.primary))
                                } else {
                                    Brush.linearGradient(listOf(accent.primary, accent.secondary, accent.tertiary))
                                }
                            )
                            .border(1.dp, accent.textPrimary.copy(alpha = 0.55f), CircleShape)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = selectedPalette.displayName,
                        style = MaterialTheme.typography.labelMedium,
                        color = accent.textPrimary
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = "테마 색상",
                        tint = if (showThemePicker) accent.primary else accent.textSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemeColorPaletteBar(
    selectedPalette: LiquidThemePalette,
    onSelectPalette: (LiquidThemePalette) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalLiquidAccent.current

    LiquidGlassSurface(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 24.dp,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)
    ) {
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(LiquidThemePalette.entries) { palette ->
                val colors = palette.toAccentPalette()
                val isSelected = palette == selectedPalette

                Column(
                    modifier = Modifier
                        .width(56.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelectPalette(palette) },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(
                                if (palette.isMinimal) {
                                    Brush.linearGradient(
                                        if (palette.isLight) {
                                            listOf(Color(0xFFFFFFFF), Color(0xFFE2E5EC))
                                        } else {
                                            listOf(Color(0xFF0A0A0C), Color(0xFF2B2B32))
                                        }
                                    )
                                } else {
                                    Brush.linearGradient(
                                        listOf(colors.primary, colors.secondary, colors.tertiary)
                                    )
                                }
                            )
                            .border(
                                width = if (isSelected) 2.2.dp else 1.dp,
                                color = if (isSelected) accent.primary else accent.cardRimTint,
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = palette.displayName,
                                tint = if (palette == LiquidThemePalette.MINIMAL_DARK) Color.White else colors.onPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = palette.displayName,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 10.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (isSelected) accent.textPrimary else accent.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Clip
                    )
                }
            }
        }
    }
}

@Composable
private fun PresetChipsRow(
    selectedHours: Int,
    selectedMinutes: Int,
    selectedSeconds: Int,
    onSelectPreset: (Int) -> Unit
) {
    val accent = LocalLiquidAccent.current

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        QuickPresetMinutes.forEach { minutes ->
            val isSelected = selectedHours == 0 && selectedMinutes == minutes && selectedSeconds == 0
            LiquidGlassButton(
                onClick = { onSelectPreset(minutes) },
                modifier = Modifier.weight(1f),
                cornerRadius = 18.dp,
                accentColor = accent.primary,
                isActive = isSelected,
                luminousFill = isSelected,
                showAmbientGlow = isSelected,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp)
            ) {
                Text(
                    text = "${minutes}분",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (isSelected) accent.onPrimary else accent.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Clip
                )
            }
        }
    }
}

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
    val accent = LocalLiquidAccent.current
    var lastSampledStep by remember { mutableIntStateOf(vibrationIntensity / 10) }

    LiquidGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 26.dp,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Top Row: Title + Current Strength + Customizer & Test Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(accent.primary.copy(alpha = if (accent.isMinimal) 0.12f else 0.20f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Vibration,
                            contentDescription = "진동 설정",
                            tint = accent.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Column {
                        Text(
                            text = "진동 알림",
                            style = MaterialTheme.typography.titleMedium,
                            color = accent.textPrimary
                        )
                        Text(
                            text = "${vibrationPattern.displayName} · $strengthLabel",
                            style = MaterialTheme.typography.labelMedium,
                            color = accent.primary
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LiquidGlassButton(
                        onClick = onOpenCustomizer,
                        enabled = !isAlarmRinging,
                        cornerRadius = 50.dp,
                        accentColor = accent.primary,
                        isActive = vibrationPattern == VibrationPattern.CUSTOM,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "진동 직접 만들기",
                                tint = accent.textPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "만들기",
                                style = MaterialTheme.typography.labelMedium,
                                color = accent.textPrimary
                            )
                        }
                    }

                    LiquidGlassButton(
                        onClick = onTogglePreview,
                        enabled = !isAlarmRinging,
                        cornerRadius = 50.dp,
                        accentColor = accent.primary,
                        isActive = isTestingVibration,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (isTestingVibration) Icons.Rounded.Stop else Icons.Rounded.GraphicEq,
                                contentDescription = "진동 테스트",
                                tint = if (isTestingVibration) accent.primary else accent.textPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isTestingVibration) "중지" else "테스트",
                                style = MaterialTheme.typography.labelMedium,
                                color = accent.textPrimary
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 4 Vibration Pattern Pills (Rhythm / Heartbeat / Continuous / Custom)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                VibrationPattern.entries.forEach { pattern ->
                    val isSelected = pattern == vibrationPattern
                    LiquidGlassButton(
                        onClick = { onSelectPattern(pattern) },
                        modifier = Modifier.weight(1f),
                        cornerRadius = 14.dp,
                        accentColor = accent.primary,
                        isActive = isSelected,
                        luminousFill = isSelected,
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = pattern.displayName,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 11.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (isSelected) accent.onPrimary else accent.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Clip
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Vibration Intensity Slider (10% .. 100%)
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "진동 세기",
                        style = MaterialTheme.typography.labelMedium,
                        color = accent.textSecondary
                    )
                    Text(
                        text = "${vibrationIntensity}%",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        color = accent.primary
                    )
                }

                Slider(
                    value = vibrationIntensity.toFloat(),
                    onValueChange = { rawValue ->
                        val snapped = (rawValue / 5f).roundToInt() * 5
                        val clamped = snapped.coerceIn(10, 100)
                        val stepBucket = clamped / 10
                        val shouldSample = stepBucket != lastSampledStep
                        if (shouldSample) {
                            lastSampledStep = stepBucket
                        }
                        onIntensityChange(clamped, shouldSample)
                    },
                    onValueChangeFinished = {
                        onIntensityChange(vibrationIntensity, true)
                    },
                    valueRange = 10f..100f,
                    steps = 17,
                    colors = SliderDefaults.colors(
                        thumbColor = if (accent.isLight) accent.primary else Color.White,
                        activeTrackColor = accent.primary,
                        inactiveTrackColor = (if (accent.isLight) Color.Black else Color.White).copy(alpha = 0.14f),
                        activeTickColor = Color.Transparent,
                        inactiveTickColor = (if (accent.isLight) Color.Black else Color.White).copy(alpha = 0.14f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "약하게",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                        color = accent.textMuted
                    )
                    Text(
                        text = "보통",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                        color = accent.textMuted
                    )
                    Text(
                        text = "최대",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                        color = accent.textMuted
                    )
                }
            }
        }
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
    val accent = LocalLiquidAccent.current

    when (uiState.status) {
        TimerStatus.IDLE -> {
            LiquidGlassButton(
                onClick = onStartOrResume,
                enabled = uiState.canStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp),
                cornerRadius = 30.dp,
                accentColor = accent.primary,
                isActive = uiState.canStart,
                luminousFill = uiState.canStart,
                showAmbientGlow = uiState.canStart
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "시작",
                        tint = if (uiState.canStart) accent.onPrimary else accent.textMuted,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "타이머 시작",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = if (uiState.canStart) accent.onPrimary else accent.textMuted
                    )
                }
            }
        }

        TimerStatus.RUNNING, TimerStatus.PAUSED -> {
            val isRunning = uiState.status == TimerStatus.RUNNING
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LiquidGlassButton(
                    onClick = onReset,
                    modifier = Modifier.size(60.dp),
                    cornerRadius = 30.dp,
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "초기화",
                        tint = accent.textPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }

                LiquidGlassButton(
                    onClick = { if (isRunning) onPause() else onStartOrResume() },
                    modifier = Modifier
                        .weight(1f)
                        .height(60.dp),
                    cornerRadius = 30.dp,
                    accentColor = accent.primary,
                    isActive = true,
                    luminousFill = true,
                    showAmbientGlow = true
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isRunning) "일시정지" else "재개",
                            tint = accent.onPrimary,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isRunning) "일시정지" else "다시 시작",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = accent.onPrimary
                        )
                    }
                }

                LiquidGlassButton(
                    onClick = onAddOneMinute,
                    modifier = Modifier.size(60.dp),
                    cornerRadius = 30.dp,
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Text(
                        text = "+1분",
                        style = MaterialTheme.typography.labelLarge,
                        color = accent.textPrimary
                    )
                }
            }
        }

        TimerStatus.FINISHED -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LiquidGlassButton(
                    onClick = onStopAlarm,
                    modifier = Modifier
                        .weight(1.4f)
                        .height(62.dp),
                    cornerRadius = 31.dp,
                    accentColor = LiquidColors.AlarmCoral,
                    isActive = true,
                    luminousFill = true,
                    showAmbientGlow = true
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = "진동 끄기",
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "진동 끄기",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = Color.White
                        )
                    }
                }

                LiquidGlassButton(
                    onClick = onAddOneMinute,
                    modifier = Modifier
                        .weight(0.8f)
                        .height(62.dp),
                    cornerRadius = 31.dp
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "1분 연장",
                            tint = accent.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = "1분 연장",
                            style = MaterialTheme.typography.labelLarge,
                            color = accent.textPrimary
                        )
                    }
                }
            }
        }
    }
}

@Preview(name = "엄똑딱 - 모노 화이트", widthDp = 412, heightDp = 915, showBackground = true)
@Composable
private fun PreviewMinimalLight() {
    LiquidGlassTimerTheme(palette = LiquidThemePalette.MINIMAL_LIGHT) {
        TimerScreen(
            uiState = TimerUiState(
                selectedHours = 0,
                selectedMinutes = 5,
                selectedSeconds = 0,
                status = TimerStatus.IDLE,
                vibrationIntensity = 80,
                vibrationPattern = VibrationPattern.CUSTOM,
                themePalette = LiquidThemePalette.MINIMAL_LIGHT
            ),
            hasRearDisplay = true,
            onHoursChange = {},
            onMinutesChange = {},
            onSecondsChange = {},
            onPresetSelect = {},
            onVibrationIntensityChange = { _, _ -> },
            onSelectVibrationPattern = {},
            onSaveCustomVibration = {},
            onLiveTouchStart = {},
            onLiveTouchEnd = {},
            onPlayCustomPreview = {},
            onTogglePreview = {},
            onSelectThemePalette = {},
            onToggleRearDisplay = {},
            onStartOrResume = {},
            onPause = {},
            onReset = {},
            onStopAlarm = {},
            onAddOneMinute = {}
        )
    }
}
