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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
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
import com.liquidglass.timer.model.TimerStatus
import com.liquidglass.timer.model.TimerUiState
import com.liquidglass.timer.model.formatMillisToClock
import com.liquidglass.timer.service.TimerForegroundService
import com.liquidglass.timer.ui.components.LiquidAuroraBackground
import com.liquidglass.timer.ui.components.LiquidGlassButton
import com.liquidglass.timer.ui.theme.LiquidColors
import com.liquidglass.timer.ui.theme.LiquidGlassTimerTheme
import com.liquidglass.timer.ui.theme.LocalLiquidAccent

/**
 * Dedicated compact landscape UI rendered on the Xiaomi 18 Pro Max Rear Display
 * (976 x 596 OLED, displayId=1). Prioritizes an actively ringing Alarm with
 * Dismiss/Snooze touch controls, and otherwise displays the live Timer UI.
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
    onDismiss: () -> Unit,
    onSnooze: () -> Unit
) {
    val accent = LocalLiquidAccent.current
    val view = LocalView.current
    val alarm = ringing.alarm

    Box(modifier = Modifier.fillMaxSize()) {
        LiquidAuroraBackground(status = TimerStatus.FINISHED)

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Left: Pulsing Coral Alarm Ring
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
                    val center = Offset(size.width / 2f, size.height / 2f)

                    drawArc(
                        brush = Brush.sweepGradient(
                            0f to LiquidColors.AlarmCoral,
                            0.5f to LiquidColors.AlarmAmber,
                            1f to LiquidColors.AlarmCoral,
                            center = center
                        ),
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Rounded.Alarm,
                        contentDescription = "알람",
                        tint = LiquidColors.AlarmCoral,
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
                        color = accent.textPrimary
                    )
                }
            }

            // Right: Alarm Title + Rear Touch Dismiss / Snooze Controls
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = when {
                        ringing.isDeadlineReached -> "데드라인 · 미션 필수"
                        ringing.isFromSnooze -> "엄똑딱 · 다시 알림"
                        else -> "엄똑딱 알람"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = LiquidColors.AlarmCoral
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = alarm.label.ifBlank { "${alarm.formattedPeriodKr} ${alarm.formattedTime12} 알람" },
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
                    color = accent.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(12.dp))

                if (ringing.isMissionRequiredNow) {
                    Text(
                        text = "메인 화면에서 [${alarm.missionSummary}] 완료 후 해제",
                        style = MaterialTheme.typography.labelMedium,
                        color = accent.textSecondary,
                        maxLines = 2
                    )
                    if (ringing.canSnooze) {
                        Spacer(modifier = Modifier.height(8.dp))
                        LiquidGlassButton(
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                onSnooze()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp),
                            cornerRadius = 21.dp,
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Snooze,
                                    contentDescription = "스누즈",
                                    tint = accent.textPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "${alarm.snoozeMinutes}분 뒤 다시 알림",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = accent.textPrimary
                                )
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LiquidGlassButton(
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                onDismiss()
                            },
                            modifier = Modifier
                                .weight(1.25f)
                                .height(48.dp),
                            cornerRadius = 24.dp,
                            accentColor = LiquidColors.AlarmCoral,
                            isActive = true,
                            luminousFill = true,
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Stop,
                                    contentDescription = "알람 끄기",
                                    tint = androidx.compose.ui.graphics.Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "알람 끄기",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = androidx.compose.ui.graphics.Color.White
                                )
                            }
                        }

                        if (ringing.canSnooze) {
                            LiquidGlassButton(
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    onSnooze()
                                },
                                modifier = Modifier
                                    .weight(0.85f)
                                    .height(48.dp),
                                cornerRadius = 24.dp,
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.Snooze,
                                        contentDescription = "스누즈",
                                        tint = accent.textPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "${alarm.snoozeMinutes}분 뒤",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = accent.textPrimary
                                    )
                                }
                            }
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
    val accent = LocalLiquidAccent.current
    val view = LocalView.current

    val displayMillis = if (uiState.status == TimerStatus.IDLE) {
        uiState.configuredDurationMillis
    } else {
        uiState.remainingMillis
    }
    val clockText = formatMillisToClock(displayMillis)
    val isUrgent = uiState.status == TimerStatus.FINISHED ||
        (uiState.status == TimerStatus.RUNNING && uiState.remainingMillis in 1L..10_000L)

    Box(modifier = Modifier.fillMaxSize()) {
        LiquidAuroraBackground(status = uiState.status)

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
                    val center = Offset(size.width / 2f, size.height / 2f)

                    drawArc(
                        color = (if (accent.isLight) androidx.compose.ui.graphics.Color.Black else androidx.compose.ui.graphics.Color.White).copy(alpha = 0.12f),
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )

                    val sweep = when (uiState.status) {
                        TimerStatus.FINISHED -> 360f
                        TimerStatus.IDLE -> 360f
                        else -> 360f * uiState.progress.coerceIn(0f, 1f)
                    }

                    val brush = if (isUrgent) {
                        Brush.sweepGradient(
                            0f to LiquidColors.AlarmCoral,
                            0.5f to LiquidColors.AlarmAmber,
                            1f to LiquidColors.AlarmCoral,
                            center = center
                        )
                    } else {
                        Brush.sweepGradient(
                            0f to accent.primary,
                            0.5f to accent.secondary,
                            1f to accent.tertiary,
                            center = center
                        )
                    }

                    drawArc(
                        brush = brush,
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
                        color = if (isUrgent) LiquidColors.AlarmCoral else accent.primary
                    )
                    Text(
                        text = clockText,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = if (clockText.length > 5) 22.sp else 28.sp,
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "tnum"
                        ),
                        color = accent.textPrimary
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
                    style = MaterialTheme.typography.labelMedium,
                    color = accent.primary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (uiState.status == TimerStatus.FINISHED) {
                        "타이머가 완료되었습니다"
                    } else {
                        uiState.headerBadgeLabel
                    },
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                    color = accent.textPrimary
                )

                Spacer(modifier = Modifier.height(14.dp))

                if (uiState.status == TimerStatus.FINISHED) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LiquidGlassButton(
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                onStopAlarm()
                            },
                            modifier = Modifier
                                .weight(1.3f)
                                .height(46.dp),
                            cornerRadius = 23.dp,
                            accentColor = LiquidColors.AlarmCoral,
                            isActive = true,
                            luminousFill = true,
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Stop,
                                    contentDescription = "진동 끄기",
                                    tint = androidx.compose.ui.graphics.Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "진동 끄기",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = androidx.compose.ui.graphics.Color.White
                                )
                            }
                        }

                        LiquidGlassButton(
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                onAddOneMinute()
                            },
                            modifier = Modifier
                                .weight(0.7f)
                                .height(46.dp),
                            cornerRadius = 23.dp,
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Text(
                                text = "+1분",
                                style = MaterialTheme.typography.labelLarge,
                                color = accent.textPrimary
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val isRunning = uiState.status == TimerStatus.RUNNING
                        LiquidGlassButton(
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                onToggleStartPause()
                            },
                            modifier = Modifier
                                .weight(1.3f)
                                .height(46.dp),
                            cornerRadius = 23.dp,
                            accentColor = accent.primary,
                            isActive = true,
                            luminousFill = true,
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isRunning) "일시정지" else "시작",
                                    tint = accent.onPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = when (uiState.status) {
                                        TimerStatus.RUNNING -> "일시정지"
                                        TimerStatus.PAUSED -> "재개"
                                        else -> "시작"
                                    },
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = accent.onPrimary
                                )
                            }
                        }

                        if (uiState.status != TimerStatus.IDLE) {
                            LiquidGlassButton(
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    onAddOneMinute()
                                },
                                modifier = Modifier
                                    .weight(0.7f)
                                    .height(46.dp),
                                cornerRadius = 23.dp,
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = "1분 추가",
                                        tint = accent.textPrimary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "1분",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = accent.textPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
