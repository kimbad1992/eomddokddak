package com.liquidglass.timer.rear

import android.graphics.Color
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Snooze
import androidx.compose.material.icons.outlined.Stop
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.liquidglass.timer.alarm.ActiveRingingAlarm
import com.liquidglass.timer.alarm.AlarmForegroundService
import com.liquidglass.timer.alarm.AlarmRepository
import com.liquidglass.timer.data.TimerRepository
import com.liquidglass.timer.model.LiquidThemePalette
import com.liquidglass.timer.model.TimerStatus
import com.liquidglass.timer.model.TimerUiState
import com.liquidglass.timer.model.formatMillisToClock
import com.liquidglass.timer.service.TimerForegroundService
import com.liquidglass.timer.ui.theme.LiquidGlassTimerTheme
import com.liquidglass.timer.ui.theme.rememberThemeWallpaper
import com.liquidglass.timer.ui.theme.toGlassomThemeSpec
import dev.glassomui.GlassStyle
import dev.glassomui.GlassomBackdrop
import dev.glassomui.GlassomButton
import dev.glassomui.GlassomButtonVariant
import dev.glassomui.LocalGlassomPalette

/**
 * Dedicated compact landscape UI rendered on the Xiaomi 18 Pro Max Rear Display
 * (976 x 596 OLED, displayId=1) powered by official GlassomUI 4.0.0 [GlassomBackdrop].
 */
class RearTimerActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TimerRepository.initialize(this)
        AlarmRepository.initialize(this)
        RearDisplayController.registerActivity(this)

        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        setContent {
            val uiState by TimerRepository.state.collectAsStateWithLifecycle()
            val ringingAlarm by AlarmRepository.activeRinging.collectAsStateWithLifecycle()

            LiquidGlassTimerTheme(palette = uiState.themePalette) {
                val activeAlarm = ringingAlarm
                if (activeAlarm != null) {
                    RearAlarmRingingScreen(
                        ringing = activeAlarm,
                        themePalette = uiState.themePalette,
                        glassStyle = uiState.glassStyle,
                        glassOpacity = uiState.glassOpacity,
                        onDismiss = {
                            AlarmForegroundService.sendAction(
                                context = this,
                                action = AlarmForegroundService.ACTION_DISMISS,
                                alarmId = activeAlarm.alarm.id
                            )
                        },
                        onSnooze = {
                            AlarmForegroundService.sendAction(
                                context = this,
                                action = AlarmForegroundService.ACTION_SNOOZE,
                                alarmId = activeAlarm.alarm.id
                            )
                        }
                    )
                } else {
                    RearTimerScreen(
                        uiState = uiState,
                        onToggleStartPause = { handleStartPause(uiState) },
                        onAddOneMinute = {
                            TimerForegroundService.sendAction(
                                context = this,
                                action = TimerForegroundService.ACTION_ADD_ONE_MINUTE,
                                useForegroundStart = uiState.status == TimerStatus.FINISHED
                            )
                        },
                        onStopAlarm = {
                            TimerForegroundService.sendAction(
                                context = this,
                                action = TimerForegroundService.ACTION_STOP_ALARM
                            )
                        }
                    )
                }
            }
        }
    }

    private fun handleStartPause(state: TimerUiState) {
        when (state.status) {
            TimerStatus.IDLE -> {
                val duration = state.configuredDurationMillis
                if (duration > 0L) {
                    TimerForegroundService.sendAction(
                        context = this,
                        action = TimerForegroundService.ACTION_START,
                        durationMillis = duration,
                        useForegroundStart = true
                    )
                }
            }
            TimerStatus.RUNNING -> {
                TimerForegroundService.sendAction(this, TimerForegroundService.ACTION_PAUSE)
            }
            TimerStatus.PAUSED -> {
                TimerForegroundService.sendAction(
                    context = this,
                    action = TimerForegroundService.ACTION_RESUME,
                    useForegroundStart = true
                )
            }
            TimerStatus.FINISHED -> {
                TimerForegroundService.sendAction(this, TimerForegroundService.ACTION_STOP_ALARM)
            }
        }
    }

    override fun onDestroy() {
        RearDisplayController.unregisterActivity(this)
        super.onDestroy()
    }
}

@Composable
private fun RearAlarmRingingScreen(
    ringing: ActiveRingingAlarm,
    themePalette: LiquidThemePalette,
    glassStyle: GlassStyle,
    glassOpacity: Int,
    onDismiss: () -> Unit,
    onSnooze: () -> Unit
) {
    val spec = remember(themePalette) { themePalette.toGlassomThemeSpec() }
    val themeWallpaper = rememberThemeWallpaper(themePalette)
    val view = LocalView.current
    val alarm = ringing.alarm

    GlassomBackdrop(
        modifier = Modifier.fillMaxSize(),
        darkTheme = spec.darkTheme,
        glassStyle = glassStyle,
        opacityPercent = glassOpacity,
        wallpaper = themeWallpaper,
        preset = spec.preset,
        brand = spec.brand,
        reduceTransparency = spec.reduceTransparency
    ) {
        val palette = LocalGlassomPalette.current

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier.size(146.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = 10.dp.toPx()
                    val inset = stroke / 2f + 4.dp.toPx()
                    val d = size.minDimension - inset * 2f
                    drawArc(
                        color = palette.danger,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = Size(d, d),
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Outlined.Alarm,
                        contentDescription = "알람",
                        tint = palette.danger,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = alarm.formattedTime24,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 28.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = palette.ink
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = when {
                        ringing.isDeadlineReached -> "기상 마감 도달 · 미션 필수"
                        ringing.isFromSnooze -> "엄똑딱 · 다시 알림"
                        else -> "엄똑딱 알람"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.danger
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = alarm.label.ifBlank { "${alarm.formattedPeriodKr} ${alarm.formattedTime12} 알람" },
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (alarm.hasMemo) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = alarm.memoSingleLine,
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.ink.copy(alpha = 0.82f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(if (alarm.hasMemo) 8.dp else 12.dp))

                if (ringing.isMissionRequiredNow) {
                    Text(
                        text = "메인 화면에서 [${alarm.missionSummary}] 완료 후 해제",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.muted,
                        maxLines = 2
                    )
                    if (ringing.canSnooze) {
                        Spacer(modifier = Modifier.height(8.dp))
                        GlassomButton(
                            text = ringing.snoozeActionLabel(System.currentTimeMillis()),
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                onSnooze()
                            },
                            variant = GlassomButtonVariant.Default,
                            fullWidth = true,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Snooze,
                                    contentDescription = "스누즈",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassomButton(
                            text = "알람 끄기",
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                onDismiss()
                            },
                            variant = GlassomButtonVariant.Primary,
                            modifier = Modifier.weight(1.25f),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Stop,
                                    contentDescription = "알람 끄기",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        )

                        if (ringing.canSnooze) {
                            GlassomButton(
                                text = "${alarm.snoozeMinutes}분 뒤",
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    onSnooze()
                                },
                                variant = GlassomButtonVariant.Default,
                                modifier = Modifier.weight(0.85f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RearTimerScreen(
    uiState: TimerUiState,
    onToggleStartPause: () -> Unit,
    onAddOneMinute: () -> Unit,
    onStopAlarm: () -> Unit
) {
    val spec = remember(uiState.themePalette) { uiState.themePalette.toGlassomThemeSpec() }
    val themeWallpaper = rememberThemeWallpaper(uiState.themePalette)
    val view = LocalView.current

    val displayMillis = if (uiState.status == TimerStatus.IDLE) {
        uiState.configuredDurationMillis
    } else {
        uiState.remainingMillis
    }
    val clockText = formatMillisToClock(displayMillis)
    val isUrgent = uiState.status == TimerStatus.FINISHED ||
        (uiState.status == TimerStatus.RUNNING && uiState.remainingMillis in 1L..10_000L)

    GlassomBackdrop(
        modifier = Modifier.fillMaxSize(),
        darkTheme = spec.darkTheme,
        glassStyle = uiState.glassStyle,
        opacityPercent = uiState.glassOpacity,
        wallpaper = themeWallpaper,
        preset = spec.preset,
        brand = spec.brand,
        reduceTransparency = spec.reduceTransparency
    ) {
        val palette = LocalGlassomPalette.current

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier.size(146.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = 10.dp.toPx()
                    val inset = stroke / 2f + 4.dp.toPx()
                    val d = size.minDimension - inset * 2f
                    val arcSize = Size(d, d)
                    val topLeft = Offset(inset, inset)

                    drawArc(
                        color = palette.border,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )

                    val sweep = when (uiState.status) {
                        TimerStatus.FINISHED, TimerStatus.IDLE -> 360f
                        else -> 360f * uiState.progress.coerceIn(0f, 1f)
                    }

                    drawArc(
                        color = if (isUrgent) palette.danger else palette.progress,
                        startAngle = -90f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = when (uiState.status) {
                            TimerStatus.IDLE -> "대기"
                            TimerStatus.RUNNING -> "진행 중"
                            TimerStatus.PAUSED -> "일시정지"
                            TimerStatus.FINISHED -> "완료!"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isUrgent) palette.danger else palette.accent
                    )
                    Text(
                        text = clockText,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = if (clockText.length > 5) 22.sp else 28.sp,
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "tnum"
                        ),
                        color = palette.ink
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "엄똑딱",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.accent
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (uiState.status == TimerStatus.FINISHED) {
                        "타이머가 완료되었습니다"
                    } else {
                        uiState.headerBadgeLabel
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.ink
                )

                Spacer(modifier = Modifier.height(14.dp))

                if (uiState.status == TimerStatus.FINISHED) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassomButton(
                            text = "진동 끄기",
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                onStopAlarm()
                            },
                            variant = GlassomButtonVariant.Primary,
                            modifier = Modifier.weight(1.3f),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Stop,
                                    contentDescription = "진동 끄기",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        )

                        GlassomButton(
                            text = "+1분",
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                onAddOneMinute()
                            },
                            variant = GlassomButtonVariant.Default,
                            modifier = Modifier.weight(0.7f)
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val isRunning = uiState.status == TimerStatus.RUNNING
                        GlassomButton(
                            text = when (uiState.status) {
                                TimerStatus.RUNNING -> "일시정지"
                                TimerStatus.PAUSED -> "재개"
                                else -> "시작"
                            },
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                onToggleStartPause()
                            },
                            variant = GlassomButtonVariant.Primary,
                            modifier = Modifier.weight(1.3f),
                            leadingIcon = {
                                Icon(
                                    imageVector = if (isRunning) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                    contentDescription = if (isRunning) "일시정지" else "시작",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        )

                        if (uiState.status != TimerStatus.IDLE) {
                            GlassomButton(
                                text = "1분",
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    onAddOneMinute()
                                },
                                variant = GlassomButtonVariant.Default,
                                modifier = Modifier.weight(0.7f),
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Add,
                                        contentDescription = "1분 추가",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
