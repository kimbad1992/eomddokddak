package com.liquidglass.timer.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.timer.alarm.AlarmItem
import com.liquidglass.timer.alarm.AlarmPermissionStatus
import com.liquidglass.timer.alarm.AlarmPreviewConfig
import com.liquidglass.timer.alarm.AlarmScheduleCalculator
import com.liquidglass.timer.ui.components.AlarmEditorDialog
import com.liquidglass.timer.ui.components.LiquidGlassButton
import com.liquidglass.timer.ui.components.LiquidGlassSurface
import com.liquidglass.timer.ui.theme.LiquidColors
import com.liquidglass.timer.ui.theme.LocalLiquidAccent
import kotlinx.coroutines.delay

@Composable
fun AlarmScreen(
    alarms: List<AlarmItem>,
    permissionStatus: AlarmPermissionStatus,
    statusBanner: String?,
    isPreviewing: Boolean,
    onOpenSettingsDialog: () -> Unit,
    onCreateDraft: () -> AlarmItem,
    onSaveAlarm: (AlarmItem) -> Unit,
    onToggleAlarm: (Long, Boolean) -> Unit,
    onDeleteAlarm: (Long) -> Unit,
    onCancelSnooze: (Long) -> Unit,
    onTestRingAlarm: (AlarmItem) -> Unit,
    onTogglePreview: (AlarmPreviewConfig) -> Unit,
    onStopPreview: () -> Unit,
    onStrengthSample: (Int) -> Unit,
    onLiveTouchStart: (Int) -> Unit,
    onLiveTouchEnd: () -> Unit,
    onPlayCustomPreview: (List<Long>, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalLiquidAccent.current
    val view = LocalView.current

    var editingAlarm by remember { mutableStateOf<Pair<AlarmItem, Boolean>?>(null) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Refresh relative countdown label ("7시간 12분 후 울림") once every 30s
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            nowMillis = System.currentTimeMillis()
        }
    }

    val missingPermissionHints = remember(permissionStatus) {
        buildList {
            if (!permissionStatus.fullScreenIntentGranted) add("잠금화면 알람")
            if (!permissionStatus.overlayGranted) add("다른 앱 위에 표시")
            if (!permissionStatus.batteryOptimizationIgnored) add("배터리 최적화 제외")
        }.joinToString(" · ")
    }

    val nextScheduledPair = remember(alarms, nowMillis) {
        alarms
            .filter { it.enabled }
            .map { alarm -> alarm to AlarmScheduleCalculator.computeNextTriggerMillis(alarm) }
            .minByOrNull { it.second }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(10.dp))

        // Unified Alarm & Background Wake Permission Diagnostics Banner
        AnimatedVisibility(visible = !permissionStatus.allCoreAlarmPermissionsGranted) {
            LiquidGlassButton(
                onClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onOpenSettingsDialog()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                cornerRadius = 20.dp,
                accentColor = LiquidColors.AlarmAmber,
                isActive = true,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Security,
                            contentDescription = null,
                            tint = LiquidColors.AlarmAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "알람·백그라운드 권한 점검 (${permissionStatus.coreAlarmGrantedCount}/${permissionStatus.coreAlarmTotalCount})",
                                style = MaterialTheme.typography.labelLarge,
                                color = accent.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (missingPermissionHints.isNotBlank()) {
                                Text(
                                    text = "$missingPermissionHints 필요",
                                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                                    color = accent.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "점검",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = LiquidColors.AlarmAmber
                    )
                }
            }
        }

        // Next Alarm Hero Card
        NextAlarmSummaryCard(
            nextAlarm = nextScheduledPair?.first,
            nextTriggerMillis = nextScheduledPair?.second,
            nowMillis = nowMillis
        )

        // Feedback Banner (e.g. "오전 7:30 · 7시간 20분 후 울림")
        AnimatedVisibility(visible = statusBanner != null) {
            if (statusBanner != null) {
                LiquidGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    cornerRadius = 16.dp,
                    accentColor = accent.primary,
                    isActive = true,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = statusBanner,
                        style = MaterialTheme.typography.labelLarge,
                        color = accent.textPrimary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Alarm List
        if (alarms.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Rounded.Alarm,
                        contentDescription = null,
                        tint = accent.textMuted,
                        modifier = Modifier.size(46.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "등록된 알람이 없습니다",
                        style = MaterialTheme.typography.titleMedium,
                        color = accent.textSecondary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "아래 버튼으로 소리·커스텀 진동 알람을 추가해 보세요",
                        style = MaterialTheme.typography.bodyMedium,
                        color = accent.textMuted
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                items(alarms, key = { it.id }) { alarm ->
                    AlarmListCard(
                        alarm = alarm,
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            editingAlarm = alarm to false
                        },
                        onToggle = { enabled ->
                            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                            onToggleAlarm(alarm.id, enabled)
                        },
                        onDelete = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onDeleteAlarm(alarm.id)
                        },
                        onCancelSnooze = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onCancelSnooze(alarm.id)
                        },
                        onTestRing = {
                            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                            onTestRingAlarm(alarm)
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Add Alarm Primary CTA
        LiquidGlassButton(
            onClick = {
                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                editingAlarm = onCreateDraft() to true
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            cornerRadius = 28.dp,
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
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "알람 추가",
                    tint = accent.onPrimary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "새 알람 추가",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = accent.onPrimary
                )
            }
        }
    }

    editingAlarm?.let { (alarm, isNew) ->
        AlarmEditorDialog(
            initialAlarm = alarm,
            isNew = isNew,
            isPreviewing = isPreviewing,
            onTogglePreview = onTogglePreview,
            onStopPreview = onStopPreview,
            onStrengthSample = onStrengthSample,
            onLiveTouchStart = onLiveTouchStart,
            onLiveTouchEnd = onLiveTouchEnd,
            onPlayCustomPreview = onPlayCustomPreview,
            onSave = { saved ->
                onSaveAlarm(saved)
                editingAlarm = null
            },
            onDismiss = { editingAlarm = null }
        )
    }
}

@Composable
private fun NextAlarmSummaryCard(
    nextAlarm: AlarmItem?,
    nextTriggerMillis: Long?,
    nowMillis: Long
) {
    val accent = LocalLiquidAccent.current

    LiquidGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 24.dp,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)
    ) {
        if (nextAlarm != null && nextTriggerMillis != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (nextAlarm.isSnoozed) "다시 알림 예약됨" else "다음 알람",
                        style = MaterialTheme.typography.labelMedium,
                        color = accent.primary
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = AlarmScheduleCalculator.formatRemainingUntil(nextTriggerMillis, nowMillis),
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 21.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = accent.textPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val targetClock = AlarmScheduleCalculator.formatClockFromEpoch(nextTriggerMillis)
                    val labelPart = if (nextAlarm.label.isNotBlank()) " · ${nextAlarm.label}" else ""
                    Text(
                        text = "$targetClock$labelPart",
                        style = MaterialTheme.typography.bodyMedium,
                        color = accent.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Icon(
                    imageVector = Icons.Rounded.Alarm,
                    contentDescription = null,
                    tint = accent.primary,
                    modifier = Modifier.size(32.dp)
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "예약된 알람 없음",
                        style = MaterialTheme.typography.titleMedium,
                        color = accent.textPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "알람을 켜면 정시에 잠금화면·하이퍼 아일랜드로 알려드려요",
                        style = MaterialTheme.typography.labelMedium,
                        color = accent.textSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun AlarmListCard(
    alarm: AlarmItem,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onCancelSnooze: () -> Unit,
    onTestRing: () -> Unit
) {
    val accent = LocalLiquidAccent.current
    val contentAlpha = if (alarm.enabled) 1f else 0.52f

    LiquidGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        cornerRadius = 24.dp,
        accentColor = if (alarm.enabled) accent.primary else Color.Transparent,
        isActive = alarm.enabled,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = alarm.formattedPeriodKr,
                            style = MaterialTheme.typography.labelLarge,
                            color = accent.textSecondary.copy(alpha = contentAlpha),
                            modifier = Modifier.padding(bottom = 5.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = alarm.formattedTime12,
                            style = MaterialTheme.typography.displayLarge.copy(
                                fontSize = 36.sp,
                                lineHeight = 40.sp,
                                fontWeight = FontWeight.Light
                            ),
                            color = accent.textPrimary.copy(alpha = contentAlpha)
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    val repeatText = AlarmScheduleCalculator.formatRepeatSummary(alarm.repeatDays)
                    val subtitle = if (alarm.label.isNotBlank()) {
                        "${alarm.label} · $repeatText"
                    } else {
                        repeatText
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = accent.textSecondary.copy(alpha = contentAlpha),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    LiquidGlassButton(
                        onClick = onTestRing,
                        modifier = Modifier.size(34.dp),
                        cornerRadius = 17.dp,
                        accentColor = accent.primary,
                        isActive = alarm.missionType.requiresMissionUi,
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "알람/미션 체험",
                            tint = accent.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Switch(
                        checked = alarm.enabled,
                        onCheckedChange = onToggle,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = accent.onPrimary,
                            checkedTrackColor = accent.primary,
                            uncheckedThumbColor = accent.textSecondary,
                            uncheckedTrackColor = accent.cardGlassBottom,
                            uncheckedBorderColor = accent.cardRimTint
                        )
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    LiquidGlassButton(
                        onClick = onDelete,
                        modifier = Modifier.size(34.dp),
                        cornerRadius = 17.dp,
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "알람 삭제",
                            tint = accent.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Mission & Deadline Badges
            if (alarm.missionType.requiresMissionUi) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidGlassSurface(
                        cornerRadius = 50.dp,
                        accentColor = accent.primary,
                        isActive = alarm.enabled,
                        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 3.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Flag,
                                contentDescription = null,
                                tint = accent.primary.copy(alpha = contentAlpha),
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = alarm.missionSummary,
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                                color = accent.textPrimary.copy(alpha = contentAlpha)
                            )
                        }
                    }

                    if (alarm.deadlineEnabled) {
                        LiquidGlassSurface(
                            cornerRadius = 50.dp,
                            accentColor = LiquidColors.AlarmCoral,
                            isActive = alarm.enabled,
                            contentPadding = PaddingValues(horizontal = 9.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "데드라인 ${alarm.formattedDeadlineClock}",
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                                color = accent.textPrimary.copy(alpha = contentAlpha)
                            )
                        }
                    }
                }
            }

            // Alert Mode Chips + Active Snooze Chip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (alarm.soundEnabled) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = null,
                                tint = accent.primary.copy(alpha = contentAlpha),
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            val soundText = alarm.soundClipLabel?.let { clip ->
                                "${alarm.soundTitle} ($clip)"
                            } ?: alarm.soundTitle
                            Text(
                                text = soundText,
                                style = MaterialTheme.typography.labelMedium,
                                color = accent.textSecondary.copy(alpha = contentAlpha),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (alarm.vibrationEnabled) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Vibration,
                                contentDescription = null,
                                tint = accent.primary.copy(alpha = contentAlpha),
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "${alarm.vibrationPattern.displayName} ${alarm.vibrationIntensity}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = accent.textSecondary.copy(alpha = contentAlpha)
                            )
                        }
                    }

                    if (!alarm.soundEnabled && !alarm.vibrationEnabled) {
                        Text(
                            text = "무음 화면 알림",
                            style = MaterialTheme.typography.labelMedium,
                            color = accent.textMuted
                        )
                    }
                }

                val snoozeUntil = alarm.snoozeUntilEpochMillis
                if (snoozeUntil != null && snoozeUntil > System.currentTimeMillis()) {
                    LiquidGlassButton(
                        onClick = onCancelSnooze,
                        cornerRadius = 50.dp,
                        accentColor = LiquidColors.AlarmAmber,
                        isActive = true,
                        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Snooze,
                                contentDescription = "스누즈 해제",
                                tint = LiquidColors.AlarmAmber,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "${AlarmScheduleCalculator.formatClockFromEpoch(snoozeUntil)} 해제",
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                                color = accent.textPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}
