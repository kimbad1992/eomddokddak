package com.liquidglass.timer.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.timer.model.TimerStatus
import com.liquidglass.timer.model.TimerUiState
import com.liquidglass.timer.model.VibrationPattern
import com.liquidglass.timer.ui.components.CenteredText
import com.liquidglass.timer.ui.components.ExpandArrow
import com.liquidglass.timer.ui.components.InlineOptions
import com.liquidglass.timer.ui.components.LiquidDurationPicker
import com.liquidglass.timer.ui.components.LiquidTimerDial
import com.liquidglass.timer.ui.components.VibrationPatternChoices
import com.liquidglass.timer.ui.components.scrollEdgeBlurFade
import dev.glassomui.GlassomButton
import dev.glassomui.GlassomButtonVariant
import dev.glassomui.GlassomCard
import dev.glassomui.GlassomChoicePill
import dev.glassomui.GlassomIconButton
import dev.glassomui.GlassomSlider
import dev.glassomui.GlassomTokens
import dev.glassomui.LocalGlassomPalette
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val QuickPresetMinutes = listOf(1, 3, 5, 10, 15, 30)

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

                            QuickPresets(
                                selectedMinutes = uiState.selectedMinutes.takeIf {
                                    uiState.selectedHours == 0 && uiState.selectedSeconds == 0
                                },
                                onSelect = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    onPresetSelect(it)
                                }
                            )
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

@Composable
private fun QuickPresets(selectedMinutes: Int?, onSelect: (Int) -> Unit) {
    val scroll = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val measurer = rememberTextMeasurer()
    val labelWidth = remember(measurer) {
        val style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold)
        QuickPresetMinutes.maxOf { measurer.measure("${it}분", style, softWrap = false).size.width }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 8.dp
        val minWidth = 36.dp + with(LocalDensity.current) { labelWidth.toDp() }
        val count = QuickPresetMinutes.size
        val showArrow = maxWidth < minWidth * count + gap * (count - 1)
        val available = if (showArrow) maxWidth - GlassomTokens.SpacingDp.TOUCH_MIN.dp - 6.dp else maxWidth
        val slots = ((available + gap) / (minWidth + gap)).toInt().coerceIn(1, count)
        val width = (available - gap * (slots - 1)) / slots

        // Reveal off-screen presets without moving a selection that is already visible.
        LaunchedEffect(selectedMinutes, slots) {
            val index = QuickPresetMinutes.indexOf(selectedMinutes)
            val first = scroll.firstVisibleItemIndex
            if (index >= 0 && index !in first until first + slots) {
                scroll.animateScrollToItem(index.coerceAtMost(count - slots))
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LazyRow(
                state = scroll,
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(gap),
                flingBehavior = rememberSnapFlingBehavior(scroll, snapPosition = SnapPosition.Start)
            ) {
                items(count) { index ->
                    val minutes = QuickPresetMinutes[index]
                    GlassomChoicePill(
                        text = "${minutes}분",
                        selected = minutes == selectedMinutes,
                        onClick = { onSelect(minutes) },
                        modifier = Modifier.width(width)
                    )
                }
            }
            if (showArrow) {
                // Rounding each cell can leave a pixel of scroll after the last full page.
                val forward by remember(scroll, slots) {
                    derivedStateOf { scroll.canScrollForward && scroll.firstVisibleItemIndex < count - slots }
                }
                GlassomIconButton(
                    contentDescription = if (forward) "다음 시간 보기" else "처음 시간 보기",
                    onClick = {
                        val next = (scroll.firstVisibleItemIndex + slots).coerceAtMost(count - slots)
                        scope.launch { scroll.animateScrollToItem(if (forward) next else 0) }
                    }
                ) {
                    Icon(if (forward) Icons.Outlined.ChevronRight else Icons.Outlined.ChevronLeft, null)
                }
            }
        }
    }
}

@Composable
private fun VibrationControlSection(
    vibrationIntensity: Int,
    vibrationPattern: VibrationPattern,
    isTestingVibration: Boolean,
    isAlarmRinging: Boolean,
    onSelectPattern: (VibrationPattern) -> Unit,
    onOpenCustomizer: () -> Unit,
    onIntensityChange: (Int, Boolean) -> Unit,
    onTogglePreview: () -> Unit
) {
    val palette = LocalGlassomPalette.current
    var lastSampledStep by remember { mutableIntStateOf(vibrationIntensity / 10) }
    var expanded by rememberSaveable { mutableStateOf(false) }

    GlassomCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // Reserve room for 100% so dragging the slider never changes the header layout.
            val measure = rememberTextMeasurer()
            val titleWidth = measure.measure("진동 알림", MaterialTheme.typography.titleMedium).size.width
            val percentWidth = measure.measure("100%", MaterialTheme.typography.labelLarge).size.width
            val buttonStyle = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold)
            val buttonTextWidth = maxOf(
                measure.measure("만들기", buttonStyle).size.width,
                measure.measure("테스트", buttonStyle).size.width
            )
            val density = LocalDensity.current
            // GlassomButton padding, icon and gap. The header also includes a caret and two row gaps.
            val actionWidth = buttonTextWidth + with(density) { (40 + 18 + 8).dp.roundToPx() }
            val headerWidth = titleWidth + with(density) { (12 + 18 + 10 + 12).dp.roundToPx() }
            val narrow = headerWidth + actionWidth * 2 > constraints.maxWidth
            val stackPercent = headerWidth + percentWidth + actionWidth > constraints.maxWidth
            val percent: @Composable () -> Unit = {
                CenteredText("${vibrationIntensity}%", MaterialTheme.typography.labelLarge, palette.muted, sample = "80%")
            }
            val makeButton: @Composable () -> Unit = {
                GlassomButton(
                    text = "만들기",
                    onClick = onOpenCustomizer,
                    enabled = !isAlarmRinging,
                    leadingIcon = { Icon(Icons.Outlined.Edit, null, modifier = Modifier.size(18.dp)) }
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { expanded = !expanded }
                            .semantics { stateDescription = if (expanded) "펼쳐짐" else "접힘" }
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Column(Modifier.weight(1f, fill = false)) {
                            CenteredText("진동 알림", MaterialTheme.typography.titleMedium, palette.ink)
                            if (stackPercent) {
                                AnimatedVisibility(visible = !expanded) { percent() }
                            }
                        }
                        if (!stackPercent) {
                            AnimatedVisibility(
                                visible = !expanded,
                                enter = expandHorizontally(tween(210)) + fadeIn(tween(140)),
                                exit = shrinkHorizontally(tween(170)) + fadeOut(tween(100))
                            ) { percent() }
                        }
                        ExpandArrow(expanded, size = 18.dp)
                    }
                    AnimatedVisibility(
                        visible = expanded && !narrow,
                        modifier = Modifier.clip(CircleShape),
                        enter = expandHorizontally(tween(210)) + fadeIn(tween(140, delayMillis = 55)),
                        exit = shrinkHorizontally(tween(170)) + fadeOut(tween(100))
                    ) { makeButton() }
                    GlassomButton(
                        text = if (isTestingVibration) "중지" else "테스트",
                        onClick = onTogglePreview,
                        enabled = !isAlarmRinging,
                        variant = if (isTestingVibration) GlassomButtonVariant.Primary else GlassomButtonVariant.Default,
                        modifier = Modifier.clip(CircleShape),
                        leadingIcon = {
                            Icon(
                                imageVector = if (isTestingVibration) Icons.Outlined.Stop else Icons.Outlined.GraphicEq,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    )
                }
                AnimatedVisibility(visible = expanded && narrow, modifier = Modifier.clip(CircleShape)) { makeButton() }
            }
        }

        Column {
            VibrationPatternChoices(vibrationPattern, onSelectPattern)
            InlineOptions(expanded, top = 12.dp, bottom = 0.dp) {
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
                )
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
