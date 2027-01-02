package com.liquidglass.timer.alarm

import android.graphics.Color
import android.media.AudioManager
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Snooze
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.liquidglass.timer.alarm.AlarmRingingCoordinator.DismissInput
import com.liquidglass.timer.data.TimerRepository
import com.liquidglass.timer.model.LiquidThemePalette
import com.liquidglass.timer.rear.RearDisplayController
import com.liquidglass.timer.ui.components.EmergencyBypassHoldButton
import com.liquidglass.timer.ui.components.MathMissionPanel
import com.liquidglass.timer.ui.components.MemoryMissionPanel
import com.liquidglass.timer.ui.components.NfcMissionPanel
import com.liquidglass.timer.ui.components.ShakeMissionPanel
import com.liquidglass.timer.ui.components.WalkStepsMissionPanel
import com.liquidglass.timer.ui.theme.LiquidGlassTimerTheme
import com.liquidglass.timer.ui.theme.rememberThemeWallpaper
import com.liquidglass.timer.ui.theme.toGlassomThemeSpec
import dev.glassomui.GlassOptics
import dev.glassomui.GlassStyle
import dev.glassomui.GlassomBackdrop
import dev.glassomui.GlassomBadge
import dev.glassomui.GlassomBadgeTone
import dev.glassomui.GlassomButton
import dev.glassomui.GlassomButtonVariant
import dev.glassomui.GlassomTokens
import dev.glassomui.LocalGlassomPalette
import dev.glassomui.glassomPane
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Full-screen lockscreen-capable ringing UI built with GlassomUI 4.0.0 [GlassomBackdrop]:
 * - Mission required for every dismissal except the explicit emergency hold
 * - Wake-Up Missions (NFC / Walk / Shake / Math / Memory) + 20s quiet window
 * - Automatic front-camera wake-up verification capture on dismissal (saved to Alarm Wake Log)
 */
class AlarmRingingActivity : ComponentActivity() {

    private var isCapturingWakePhoto by mutableStateOf(false)
    private var capturingAlarmId by mutableLongStateOf(-1L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TimerRepository.initialize(this)
        AlarmRepository.initialize(this)

        setShowWhenLocked(true)
        setTurnScreenOn(true)
        volumeControlStream = AudioManager.STREAM_ALARM
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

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

            // Prevent accidentally dismissing the ringing screen via system Back gesture/button
            BackHandler(enabled = true) { }

            // Reset capture flag immediately if service switched to the next queued alarm
            LaunchedEffect(ringing?.alarm?.id, ringing?.triggeredAtMillis) {
                val activeId = ringing?.alarm?.id
                if (activeId != null && capturingAlarmId != -1L && activeId != capturingAlarmId) {
                    isCapturingWakePhoto = false
                    capturingAlarmId = -1L
                }
            }

            // Close only when the service clears activeRinging (never prematurely when another alarm is queued)
            LaunchedEffect(ringing, isCapturingWakePhoto) {
                if (ringing == null && !isCapturingWakePhoto) {
                    finish()
                }
            }

            LiquidGlassTimerTheme(palette = timerState.themePalette) {
                val active = ringing
                if (active != null) {
                    key(active.alarm.id, active.triggeredAtMillis) {
                        AlarmRingingScreen(
                            ringing = active,
                            themePalette = timerState.themePalette,
                            glassStyle = timerState.glassStyle,
                            glassOpacity = timerState.glassOpacity,
                            isCapturingWakePhoto = isCapturingWakePhoto && capturingAlarmId == active.alarm.id,
                            onMissionUserActive = {
                                val current = AlarmRepository.activeRinging.value
                                if (current?.alarm?.id == active.alarm.id &&
                                    current.triggeredAtMillis == active.triggeredAtMillis) {
                                    AlarmForegroundService.sendAction(
                                        context = this,
                                        action = AlarmForegroundService.ACTION_MISSION_ACTIVITY,
                                        alarmId = active.alarm.id
                                    )
                                }
                            },
                            onDismiss = { input -> dismissWithWakePhoto(active, input) },
                            onSnooze = {
                                AlarmForegroundService.sendAction(
                                    context = this,
                                    action = AlarmForegroundService.ACTION_SNOOZE,
                                    alarmId = active.alarm.id
                                )
                            }
                        )
                    }
                }
            }
        }
    }

    private fun dismissWithWakePhoto(active: ActiveRingingAlarm, input: DismissInput): Boolean {
        val alarmId = active.alarm.id
        val current = AlarmRepository.activeRinging.value ?: return false
        if (current.alarm.id != alarmId || current.triggeredAtMillis != active.triggeredAtMillis) return false
        if (isCapturingWakePhoto && capturingAlarmId == alarmId) return false
        isCapturingWakePhoto = true
        capturingAlarmId = alarmId

        val appContext = applicationContext
        // Immediately mute sound & stop vibration while capturing the foreground wake-up photo
        val started = AlarmForegroundService.sendAction(
            context = appContext,
            action = AlarmForegroundService.ACTION_SILENCE_FOR_CAPTURE,
            alarmId = alarmId,
            input = input,
            ringStartedAt = active.triggeredAtMillis
        )
        if (!started) {
            isCapturingWakePhoto = false
            capturingAlarmId = -1L
            return false
        }

        // Use an activity-independent scope so dismissal ALWAYS completes even if this activity is destroyed mid-capture
        captureDismissScope.launch {
            var photoPath: String? = null
            var logId = -1L
            try {
                if (AlarmRepository.isUserUnlocked(appContext)) {
                    logId = AlarmRepository.nextLogId(appContext)
                    val outputFile = AlarmRepository.photoFileForLog(appContext, logId)
                    photoPath = FrontCameraWakeCapture.captureWakePhoto(appContext, outputFile)
                }
            } catch (_: Exception) {
            } finally {
                AlarmForegroundService.sendAction(
                    context = appContext,
                    action = AlarmForegroundService.ACTION_DISMISS,
                    alarmId = alarmId,
                    photoPath = photoPath,
                    ringStartedAt = active.triggeredAtMillis,
                    logId = logId
                )
                if (capturingAlarmId == alarmId) {
                    isCapturingWakePhoto = false
                    capturingAlarmId = -1L
                }
            }
        }
        return true
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            val active = AlarmRepository.activeRinging.value
            if (active != null) {
                if (!isCapturingWakePhoto && active.canSnooze) {
                    AlarmForegroundService.sendAction(this, AlarmForegroundService.ACTION_SNOOZE, active.alarm.id)
                } else if (!isCapturingWakePhoto && !active.isMissionRequiredNow) {
                    dismissWithWakePhoto(active, DismissInput.SLIDE)
                }
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    companion object {
        private val captureDismissScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }
}

@Composable
private fun AlarmRingingScreen(
    ringing: ActiveRingingAlarm,
    themePalette: LiquidThemePalette,
    glassStyle: GlassStyle,
    glassOpacity: Int,
    isCapturingWakePhoto: Boolean,
    onMissionUserActive: () -> Unit,
    onDismiss: (DismissInput) -> Boolean,
    onSnooze: () -> Unit
) {
    val spec = remember(themePalette) { themePalette.toGlassomThemeSpec() }
    val themeWallpaper = rememberThemeWallpaper(themePalette)
    val view = LocalView.current
    val alarm = ringing.alarm

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(ringing.triggeredAtMillis, ringing.missionQuietUntilEpochMillis, ringing.canSnooze) {
        val clampAt = alarm.activeDeadlineEpochMillis?.minus(alarm.snoozeMinutes * 60_000L)
        while (true) {
            nowMs = System.currentTimeMillis()
            when {
                (ringing.missionQuietUntilEpochMillis ?: 0L) > nowMs -> delay(500L)
                ringing.canSnooze && clampAt != null && clampAt > nowMs -> delay(clampAt - nowMs)
                else -> break
            }
        }
    }

    val quietSecondsLeft = ringing.missionQuietUntilEpochMillis?.let { until ->
        val left = until - nowMs
        if (left > 0L) ceil(left / 1000.0).toInt() else 0
    } ?: 0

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

        // Render ringing controls on Frame 1 without blocking on async AGSL wallpaper pyramid build
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Status Badges
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val badgeTitle = when {
                    isCapturingWakePhoto -> "기상 기록 · 전면 카메라 촬영 중..."
                    ringing.isTestSimulation && ringing.isDeadlineReached -> "기상 마감 체험"
                    ringing.isTestSimulation -> "알람 체험 모드"
                    ringing.isDeadlineReached -> "기상 마감 도달 · 미션 필수"
                    alarm.deadlineEnabled -> "기상 마감 ${alarm.formattedDeadlineClock}"
                    ringing.isFromSnooze -> "엄똑딱 · 다시 알림 (스누즈 ${alarm.snoozeUsedCount}회)"
                    else -> "엄똑딱 알람"
                }
                GlassomBadge(
                    text = badgeTitle,
                    tone = if (isCapturingWakePhoto) GlassomBadgeTone.Success else GlassomBadgeTone.Danger
                )

                if (ringing.queuedCount > 0 && !isCapturingWakePhoto) {
                    GlassomBadge(
                        text = "+${ringing.queuedCount}개 알람 대기 중",
                        tone = GlassomBadgeTone.Warning
                    )
                }

                if (quietSecondsLeft > 0 && !isCapturingWakePhoto) {
                    GlassomBadge(
                        text = "미션 수행 중 일시 음소거 (${quietSecondsLeft}초)",
                        tone = GlassomBadgeTone.Accent
                    )
                }
            }

            // Center Area
            if (isCapturingWakePhoto) {
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CameraAlt,
                        contentDescription = "기상 인증 촬영 중",
                        tint = palette.progress,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "기상 인증 촬영 및 로그 저장 중...",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.ink
                    )
                }
            } else if (ringing.isMissionRequiredNow) {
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
                        color = palette.muted,
                        textAlign = TextAlign.Center
                    )
                    if (alarm.hasMemo) {
                        Spacer(modifier = Modifier.height(8.dp))
                        AlarmRingingMemoCard(
                            memo = alarm.trimmedMemo,
                            compact = true
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))

                    when (alarm.missionType) {
                        AlarmMissionType.NFC -> NfcMissionPanel(
                            alarm = alarm,
                            isTestSimulation = ringing.isTestSimulation,
                            onUserActive = onMissionUserActive,
                            onObservation = { AlarmRepository.observeNfc(ringing, it) },
                            onMissionCompleted = { onDismiss(DismissInput.MISSION) }
                        )
                        AlarmMissionType.WALK_STEPS -> WalkStepsMissionPanel(
                            targetSteps = alarm.missionTargetCount,
                            isTestSimulation = ringing.isTestSimulation,
                            onUserActive = onMissionUserActive,
                            onMissionCompleted = { onDismiss(DismissInput.MISSION) }
                        )
                        AlarmMissionType.SHAKE -> ShakeMissionPanel(
                            targetShakes = alarm.missionTargetCount,
                            isTestSimulation = ringing.isTestSimulation,
                            onUserActive = onMissionUserActive,
                            onMissionCompleted = { onDismiss(DismissInput.MISSION) }
                        )
                        AlarmMissionType.MATH -> MathMissionPanel(
                            alarm = alarm,
                            onUserActive = onMissionUserActive,
                            onMissionCompleted = { onDismiss(DismissInput.MISSION) }
                        )
                        AlarmMissionType.MEMORY -> MemoryMissionPanel(
                            alarm = alarm,
                            onUserActive = onMissionUserActive,
                            onMissionCompleted = { onDismiss(DismissInput.MISSION) }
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
                        color = palette.muted
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = alarm.formattedTime12,
                        style = MaterialTheme.typography.displayLarge.copy(
                            fontSize = if (alarm.hasMemo) 68.sp else 82.sp,
                            lineHeight = if (alarm.hasMemo) 74.sp else 88.sp,
                            fontWeight = FontWeight.ExtraLight
                        ),
                        color = palette.ink
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = alarm.label.ifBlank { "알람 시간입니다" },
                        style = MaterialTheme.typography.headlineMedium,
                        color = palette.ink,
                        textAlign = TextAlign.Center
                    )
                    if (alarm.hasMemo) {
                        Spacer(modifier = Modifier.height(14.dp))
                        AlarmRingingMemoCard(
                            memo = alarm.trimmedMemo,
                            compact = false
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    GlassomBadge(text = alarm.alertSummary, tone = GlassomBadgeTone.Neutral)
                }
            }

            // Bottom Action Area
            if (!isCapturingWakePhoto) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (ringing.canSnooze) {
                        val leftLabel = ringing.remainingSnoozes?.let { " (남은 ${it}회)" } ?: ""
                        GlassomButton(
                            text = "${ringing.snoozeActionLabel(nowMs)}$leftLabel",
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                onSnooze()
                            },
                            variant = GlassomButtonVariant.Default,
                            fullWidth = true,
                            modifier = Modifier
                                .height(54.dp)
                                .clip(CircleShape),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Snooze,
                                    contentDescription = "스누즈",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        )
                    }

                    if (ringing.isMissionRequiredNow) {
                        EmergencyBypassHoldButton(
                            onEmergencyDismiss = { onDismiss(DismissInput.EMERGENCY) }
                        )
                    } else {
                        SlideToDismissBar(
                            onDismiss = {
                                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                onDismiss(DismissInput.SLIDE)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AlarmRingingMemoCard(
    memo: String,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassomPalette.current
    val radius = GlassomTokens.RadiusDp.CARD_COMPACT.dp
    val scrollState = rememberScrollState()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .glassomPane(radiusDp = radius, role = GlassOptics.Role.PANE)
            .clip(RoundedCornerShape(radius))
            .padding(
                horizontal = if (compact) 14.dp else 18.dp,
                vertical = if (compact) 10.dp else 14.dp
            ),
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.StickyNote2,
                contentDescription = "알람 메모",
                tint = palette.accent,
                modifier = Modifier.size(if (compact) 15.dp else 17.dp)
            )
            Text(
                text = "알람 메모",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = palette.accent
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = if (compact) 76.dp else 176.dp)
                .verticalScroll(scrollState)
        ) {
            Text(
                text = memo,
                style = if (compact) {
                    MaterialTheme.typography.bodyMedium
                } else {
                    MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Medium,
                        lineHeight = 24.sp
                    )
                },
                color = palette.ink
            )
        }
    }
}

@Composable
private fun SlideToDismissBar(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassomPalette.current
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
            .glassomPane(radiusDp = GlassomTokens.RadiusDp.PILL.dp, role = GlassOptics.Role.DOCK)
            .clip(CircleShape)
            .padding(trackPadding)
    ) {
        val maxDragPx = with(density) {
            (maxWidth - thumbSize).toPx().coerceAtLeast(1f)
        }
        val displayOffset = if (isDragging) rawOffsetPx else animatedOffsetPx
        val progress = (displayOffset / maxDragPx).coerceIn(0f, 1f)

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.CenterStart
        ) {
            // Center label inside the open slide track to the right of the resting thumb
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = thumbSize),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "밀어서 알람 끄기",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            platformStyle = PlatformTextStyle(includeFontPadding = false)
                        ),
                        color = palette.ink.copy(alpha = (1f - progress * 1.4f).coerceIn(0f, 1f))
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = palette.muted.copy(alpha = (1f - progress * 1.4f).coerceIn(0f, 1f)),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .offset { IntOffset(displayOffset.roundToInt(), 0) }
                    .size(thumbSize)
                    .clip(CircleShape)
                    .background(palette.danger)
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
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Stop,
                    contentDescription = "알람 끄기",
                    tint = androidx.compose.ui.graphics.Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}
