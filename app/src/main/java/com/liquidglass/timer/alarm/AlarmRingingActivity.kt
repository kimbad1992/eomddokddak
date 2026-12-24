package com.liquidglass.timer.alarm

import android.graphics.Color
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.liquidglass.timer.data.TimerRepository
import com.liquidglass.timer.model.TimerStatus
import com.liquidglass.timer.rear.RearDisplayController
import com.liquidglass.timer.ui.components.EmergencyBypassHoldButton
import com.liquidglass.timer.ui.components.LiquidAuroraBackground
import com.liquidglass.timer.ui.components.LiquidGlassButton
import com.liquidglass.timer.ui.components.LiquidGlassSurface
import com.liquidglass.timer.ui.components.MathMissionPanel
import com.liquidglass.timer.ui.components.MemoryMissionPanel
import com.liquidglass.timer.ui.components.NfcMissionPanel
import com.liquidglass.timer.ui.components.ShakeMissionPanel
import com.liquidglass.timer.ui.components.WalkStepsMissionPanel
import com.liquidglass.timer.ui.theme.LiquidColors
import com.liquidglass.timer.ui.theme.LiquidGlassTimerTheme
import com.liquidglass.timer.ui.theme.LocalLiquidAccent
import kotlinx.coroutines.delay
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Full-screen lockscreen-capable ringing UI supporting:
 * - Pre-deadline simple snooze / slide dismiss
 * - Deadline-enforced or final-dismiss Wake-Up Missions (NFC / Walk / Shake / Math / Memory)
 * - 20-second quiet window while actively solving a mission
 * - 5-second long-press emergency bypass safety hatch
 */
class AlarmRingingActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TimerRepository.initialize(this)
        AlarmRepository.initialize(this)

        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // Reinforce Xiaomi Rear Display wake from foreground Activity context
        if (TimerRepository.state.value.rearDisplayEnabled && RearDisplayController.hasRearDisplay(this)) {
            RearDisplayController.launchOnRearDisplay(this)
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        setContent {
            val timerState by TimerRepository.state.collectAsStateWithLifecycle()
            val ringing by AlarmRepository.activeRinging.collectAsStateWithLifecycle()

            LaunchedEffect(ringing) {
                if (ringing == null) {
                    finish()
                }
            }

            LiquidGlassTimerTheme(palette = timerState.themePalette) {
                val active = ringing
                if (active != null) {
                    AlarmRingingScreen(
                        ringing = active,
                        onMissionUserActive = {
                            AlarmForegroundService.sendAction(
                                context = this,
                                action = AlarmForegroundService.ACTION_MISSION_ACTIVITY,
                                alarmId = active.alarm.id
                            )
                        },
                        onDismiss = {
                            AlarmForegroundService.sendAction(
                                context = this,
                                action = AlarmForegroundService.ACTION_DISMISS,
                                alarmId = active.alarm.id
                            )
                            finish()
                        },
                        onSnooze = {
                            AlarmForegroundService.sendAction(
                                context = this,
                                action = AlarmForegroundService.ACTION_SNOOZE,
                                alarmId = active.alarm.id
                            )
                            finish()
                        }
                    )
                }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            val active = AlarmRepository.activeRinging.value
            if (active != null) {
                if (active.canSnooze) {
                    AlarmForegroundService.sendAction(
                        this,
                        AlarmForegroundService.ACTION_SNOOZE,
                        active.alarm.id
                    )
                    finish()
                    return true
                } else if (!active.isMissionRequiredNow) {
                    AlarmForegroundService.sendAction(
                        this,
                        AlarmForegroundService.ACTION_DISMISS,
                        active.alarm.id
                    )
                    finish()
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}

@Composable
private fun AlarmRingingScreen(
    ringing: ActiveRingingAlarm,
    onMissionUserActive: () -> Unit,
    onDismiss: () -> Unit,
    onSnooze: () -> Unit
) {
    val accent = LocalLiquidAccent.current
    val view = LocalView.current
    val alarm = ringing.alarm

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(ringing.missionQuietUntilEpochMillis) {
        while (ringing.missionQuietUntilEpochMillis != null) {
            nowMs = System.currentTimeMillis()
            if (nowMs >= ringing.missionQuietUntilEpochMillis) break
            delay(500L)
        }
    }

    val quietSecondsLeft = ringing.missionQuietUntilEpochMillis?.let { until ->
        val left = until - nowMs
        if (left > 0L) ceil(left / 1000.0).toInt() else 0
    } ?: 0

    Box(modifier = Modifier.fillMaxSize()) {
        LiquidAuroraBackground(status = TimerStatus.FINISHED)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Header Badges
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LiquidGlassSurface(
                    cornerRadius = 50.dp,
                    accentColor = LiquidColors.AlarmCoral,
                    isActive = true,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 7.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Alarm,
                            contentDescription = null,
                            tint = LiquidColors.AlarmCoral,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        val badgeTitle = when {
                            ringing.isTestSimulation && ringing.isDeadlineReached -> "미션 체험 (데드라인 모드)"
                            ringing.isTestSimulation -> "알람 체험 모드"
                            ringing.isDeadlineReached -> "데드라인 도달 · 기상 미션 필수"
                            ringing.isFromSnooze -> "엄똑딱 · 다시 알림"
                            else -> "엄똑딱 알람"
                        }
                        Text(
                            text = badgeTitle,
                            style = MaterialTheme.typography.labelLarge,
                            color = accent.textPrimary
                        )
                    }
                }

                if (quietSecondsLeft > 0) {
                    LiquidGlassSurface(
                        cornerRadius = 50.dp,
                        accentColor = accent.primary,
                        isActive = true,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.VolumeOff,
                                contentDescription = null,
                                tint = accent.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "미션 수행 중 일시 음소거 (${quietSecondsLeft}초)",
                                style = MaterialTheme.typography.labelMedium,
                                color = accent.textPrimary
                            )
                        }
                    }
                }
            }

            // Center Area: Mission UI OR Classic Large Clock
            if (ringing.isMissionRequiredNow) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "${alarm.formattedPeriodKr} ${alarm.formattedTime12} · ${alarm.label.ifBlank { "기상 미션" }}",
                        style = MaterialTheme.typography.titleMedium,
                        color = accent.textSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    when (alarm.missionType) {
                        AlarmMissionType.NFC -> NfcMissionPanel(
                            alarm = alarm,
                            isTestSimulation = ringing.isTestSimulation,
                            onUserActive = onMissionUserActive,
                            onMissionCompleted = onDismiss
                        )
                        AlarmMissionType.WALK_STEPS -> WalkStepsMissionPanel(
                            targetSteps = alarm.missionTargetCount,
                            isTestSimulation = ringing.isTestSimulation,
                            onUserActive = onMissionUserActive,
                            onMissionCompleted = onDismiss
                        )
                        AlarmMissionType.SHAKE -> ShakeMissionPanel(
                            targetShakes = alarm.missionTargetCount,
                            isTestSimulation = ringing.isTestSimulation,
                            onUserActive = onMissionUserActive,
                            onMissionCompleted = onDismiss
                        )
                        AlarmMissionType.MATH -> MathMissionPanel(
                            alarm = alarm,
                            onUserActive = onMissionUserActive,
                            onMissionCompleted = onDismiss
                        )
                        AlarmMissionType.MEMORY -> MemoryMissionPanel(
                            alarm = alarm,
                            onUserActive = onMissionUserActive,
                            onMissionCompleted = onDismiss
                        )
                        AlarmMissionType.SLIDE -> Unit
                    }
                }
            } else {
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = alarm.formattedPeriodKr,
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp),
                        color = accent.textSecondary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = alarm.formattedTime12,
                        style = MaterialTheme.typography.displayLarge.copy(
                            fontSize = 82.sp,
                            lineHeight = 88.sp,
                            fontWeight = FontWeight.ExtraLight
                        ),
                        color = accent.textPrimary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = alarm.label.ifBlank { "알람 시간입니다" },
                        style = MaterialTheme.typography.headlineMedium,
                        color = accent.textPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LiquidGlassSurface(
                        cornerRadius = 50.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        val sub = if (alarm.deadlineEnabled && alarm.missionType.requiresMissionUi) {
                            "${alarm.formattedDeadlineClock} 데드라인 시 [${alarm.missionType.shortLabel}] 미션"
                        } else {
                            alarm.alertSummary
                        }
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.labelMedium,
                            color = accent.textSecondary
                        )
                    }
                }
            }

            // Bottom Action Area
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (ringing.canSnooze) {
                    val leftLabel = ringing.remainingSnoozes?.let { " (남은 ${it}회)" } ?: ""
                    LiquidGlassButton(
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                            onSnooze()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp),
                        cornerRadius = 27.dp,
                        accentColor = accent.primary,
                        isActive = true
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Snooze,
                                contentDescription = "스누즈",
                                tint = accent.textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${alarm.snoozeMinutes}분 뒤 다시 알림$leftLabel",
                                style = MaterialTheme.typography.titleMedium,
                                color = accent.textPrimary
                            )
                        }
                    }
                }

                if (ringing.isMissionRequiredNow) {
                    EmergencyBypassHoldButton(
                        onEmergencyDismiss = onDismiss
                    )
                } else {
                    SlideToDismissBar(
                        onDismiss = {
                            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SlideToDismissBar(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalLiquidAccent.current
    val thumbSize = 58.dp
    val trackPadding = 5.dp
    val density = LocalDensity.current

    var rawOffsetPx by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var dismissed by remember { mutableStateOf(false) }

    val animatedOffsetPx by animateFloatAsState(
        targetValue = rawOffsetPx,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "slide_dismiss_offset"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(68.dp)
    ) {
        val maxDragPx = with(density) {
            (maxWidth - thumbSize - trackPadding * 2).toPx().coerceAtLeast(1f)
        }
        val displayOffset = if (isDragging) rawOffsetPx else animatedOffsetPx
        val progress = (displayOffset / maxDragPx).coerceIn(0f, 1f)

        LiquidGlassSurface(
            modifier = Modifier.fillMaxSize(),
            cornerRadius = 34.dp,
            accentColor = LiquidColors.AlarmCoral,
            isActive = true,
            contentPadding = PaddingValues(trackPadding)
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "밀어서 알람 끄기",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = accent.textPrimary.copy(alpha = (1f - progress * 1.4f).coerceIn(0f, 1f))
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = accent.textSecondary.copy(alpha = (1f - progress * 1.4f).coerceIn(0f, 1f)),
                        modifier = Modifier.size(20.dp)
                    )
                }

                LiquidGlassButton(
                    onClick = {
                        if (!dismissed) {
                            dismissed = true
                            onDismiss()
                        }
                    },
                    modifier = Modifier
                        .offset { IntOffset(displayOffset.roundToInt(), 0) }
                        .size(thumbSize)
                        .pointerInput(maxDragPx) {
                            detectHorizontalDragGestures(
                                onDragStart = { isDragging = true },
                                onDragCancel = {
                                    isDragging = false
                                    if (!dismissed) rawOffsetPx = 0f
                                },
                                onDragEnd = {
                                    isDragging = false
                                    if (!dismissed && rawOffsetPx >= maxDragPx * 0.72f) {
                                        dismissed = true
                                        rawOffsetPx = maxDragPx
                                        onDismiss()
                                    } else if (!dismissed) {
                                        rawOffsetPx = 0f
                                    }
                                },
                                onHorizontalDrag = { _, dragAmount ->
                                    if (!dismissed) {
                                        rawOffsetPx = (rawOffsetPx + dragAmount).coerceIn(0f, maxDragPx)
                                    }
                                }
                            )
                        },
                    cornerRadius = 29.dp,
                    accentColor = LiquidColors.AlarmCoral,
                    isActive = true,
                    luminousFill = true,
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = "알람 끄기",
                        tint = ComposeColor.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
    }
}
