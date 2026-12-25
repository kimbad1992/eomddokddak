package com.liquidglass.timer.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Snooze
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.timer.alarm.AlarmGroup
import com.liquidglass.timer.alarm.AlarmItem
import com.liquidglass.timer.alarm.AlarmPermissionStatus
import com.liquidglass.timer.alarm.AlarmScheduleCalculator
import com.liquidglass.timer.ui.components.ScrollEdgeFade
import dev.glassomui.GlassomBadge
import dev.glassomui.GlassomBadgeTone
import dev.glassomui.GlassomButton
import dev.glassomui.GlassomButtonVariant
import dev.glassomui.GlassomCard
import dev.glassomui.GlassomIconButton
import dev.glassomui.GlassomSwitch
import dev.glassomui.LocalGlassomPalette
import kotlinx.coroutines.delay

@Composable
fun AlarmScreen(
    alarms: List<AlarmItem>,
    wakeLogCount: Int,
    permissionStatus: AlarmPermissionStatus,
    statusBanner: String?,
    onOpenSettingsSheet: () -> Unit,
    onOpenWakeLogSheet: () -> Unit,
    onOpenAlarmEditor: (AlarmItem, Boolean) -> Unit,
    onCreateDraft: () -> AlarmItem,
    onToggleAlarm: (Long, Boolean) -> Unit,
    onToggleGroup: (Long, Boolean) -> Unit,
    onDeleteAlarm: (Long) -> Unit,
    onCancelSnooze: (Long) -> Unit,
    onTestRingAlarm: (AlarmItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassomPalette.current
    val view = LocalView.current
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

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
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Permission Diagnostics Banner (GlassomCard + 44dp GlassomButton)
        AnimatedVisibility(visible = !permissionStatus.allCoreAlarmPermissionsGranted) {
            GlassomCard(
                compact = true,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Security,
                        contentDescription = null,
                        tint = palette.warning,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "알람 권한 점검 (${permissionStatus.coreAlarmGrantedCount}/${permissionStatus.coreAlarmTotalCount})",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (missingPermissionHints.isNotBlank()) {
                            Text(
                                text = "$missingPermissionHints 필요",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    GlassomButton(
                        text = "점검",
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onOpenSettingsSheet()
                        },
                        variant = GlassomButtonVariant.Default,
                        modifier = Modifier.clip(CircleShape)
                    )
                }
            }
        }

        // Next Alarm Summary Card + Wake Log Quick Entry
        NextAlarmSummaryCard(
            nextAlarm = nextScheduledPair?.first,
            nextTriggerMillis = nextScheduledPair?.second,
            nowMillis = nowMillis,
            wakeLogCount = wakeLogCount,
            onOpenWakeLogSheet = {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onOpenWakeLogSheet()
            }
        )

        // Feedback Banner
        AnimatedVisibility(visible = statusBanner != null) {
            if (statusBanner != null) {
                GlassomBadge(text = statusBanner, tone = GlassomBadgeTone.Accent)
            }
        }

        // Alarm List
        if (alarms.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Alarm,
                        contentDescription = null,
                        tint = palette.muted,
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = "등록된 알람이 없습니다",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.ink
                    )
                    Text(
                        text = "아래 버튼으로 소리·진동·미션 알람을 추가해 보세요",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.muted
                    )
                }
            }
        } else {
            // Grouped alarms render under a group header with a bulk switch;
            // ungrouped alarms (or a fully ungrouped list) render flat.
            val sections: List<Pair<AlarmGroup?, List<AlarmItem>>> = remember(alarms) {
                if (alarms.none { it.isGrouped }) {
                    listOf(null to alarms)
                } else {
                    val grouped = LinkedHashMap<Long, MutableList<AlarmItem>>()
                    val ungrouped = mutableListOf<AlarmItem>()
                    for (alarm in alarms) {
                        if (alarm.isGrouped) {
                            grouped.getOrPut(alarm.groupId) { mutableListOf() }.add(alarm)
                        } else {
                            ungrouped.add(alarm)
                        }
                    }
                    val result = mutableListOf<Pair<AlarmGroup?, List<AlarmItem>>>()
                    for ((groupId, members) in grouped) {
                        result.add(AlarmGroup(groupId, members.first().groupName) to members)
                    }
                    if (ungrouped.isNotEmpty()) result.add(null to ungrouped)
                    result
                }
            }
            // Mist fades dissolve cards into the backdrop at both scroll edges
            // instead of a hard cut under the fixed header / add CTA.
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 8.dp)
            ) {
                sections.forEachIndexed { sectionIndex, (group, members) ->
                    if (group != null) {
                        item(key = "group-${group.id}") {
                            AlarmGroupHeader(
                                group = group,
                                members = members,
                                onToggleGroup = onToggleGroup
                            )
                        }
                    }
                    items(members, key = { it.id }) { alarm ->
                        AlarmListCard(
                            alarm = alarm,
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                onOpenAlarmEditor(alarm, false)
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
            ScrollEdgeFade(modifier = Modifier.align(Alignment.TopCenter).offset(y = (-16).dp), atTop = true)
            ScrollEdgeFade(modifier = Modifier.align(Alignment.BottomCenter).offset(y = 16.dp), atTop = false)
            }
        }

        // Primary Add Alarm CTA (solid palette.progress, >= 44dp)
        GlassomButton(
            text = "새 알람 추가",
            onClick = {
                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                onOpenAlarmEditor(onCreateDraft(), true)
            },
            variant = GlassomButtonVariant.Primary,
            fullWidth = true,
            modifier = Modifier
                .height(54.dp)
                .clip(CircleShape),
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = "알람 추가",
                    modifier = Modifier.size(22.dp)
                )
            }
        )
    }
}

@Composable
private fun NextAlarmSummaryCard(
    nextAlarm: AlarmItem?,
    nextTriggerMillis: Long?,
    nowMillis: Long,
    wakeLogCount: Int,
    onOpenWakeLogSheet: () -> Unit
) {
    val palette = LocalGlassomPalette.current

    GlassomCard(
        compact = true,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                if (nextAlarm != null && nextTriggerMillis != null) {
                    Text(
                        text = if (nextAlarm.isSnoozed) "다시 알림 예약됨" else "다음 알람",
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.accent
                    )
                    Text(
                        text = AlarmScheduleCalculator.formatRemainingUntil(nextTriggerMillis, nowMillis),
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = palette.ink
                    )
                    val targetClock = AlarmScheduleCalculator.formatClockFromEpoch(nextTriggerMillis)
                    val labelPart = if (nextAlarm.label.isNotBlank()) " · ${nextAlarm.label}" else ""
                    Text(
                        text = "$targetClock$labelPart",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Text(
                        text = "예약된 알람 없음",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.ink
                    )
                    Text(
                        text = "알람을 켜면 정시에 잠금화면·하이퍼 아일랜드로 알려드려요",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.muted
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            GlassomButton(
                text = if (wakeLogCount > 0) "로그 ($wakeLogCount)" else "기상 로그",
                onClick = onOpenWakeLogSheet,
                variant = GlassomButtonVariant.Default,
                modifier = Modifier.clip(CircleShape),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = "알람 기상 로그",
                        modifier = Modifier.size(18.dp)
                    )
                }
            )
        }
    }
}

@Composable
private fun AlarmGroupHeader(
    group: AlarmGroup,
    members: List<AlarmItem>,
    onToggleGroup: (Long, Boolean) -> Unit
) {
    val palette = LocalGlassomPalette.current
    val view = LocalView.current
    val enabledCount = members.count { it.enabled }
    val allEnabled = members.isNotEmpty() && enabledCount == members.size

    GlassomCard(
        compact = true,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = group.name,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = palette.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${enabledCount}/${members.size}개 켜짐 · 그룹 ${if (allEnabled) "끄기" else "켜기"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            GlassomSwitch(
                checked = allEnabled,
                onCheckedChange = { enabled ->
                    view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    onToggleGroup(group.id, enabled)
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlarmListCard(
    alarm: AlarmItem,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onCancelSnooze: () -> Unit,
    onTestRing: () -> Unit
) {
    val palette = LocalGlassomPalette.current
    val contentAlpha = if (alarm.enabled) 1f else 0.55f

    GlassomCard(
        modifier = Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick
        ),
        compact = true,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) {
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
                        color = palette.muted.copy(alpha = contentAlpha),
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
                        color = palette.ink.copy(alpha = contentAlpha)
                    )
                }

                val repeatText = AlarmScheduleCalculator.formatRepeatSummary(alarm.repeatDays)
                val subtitle = if (alarm.label.isNotBlank()) "${alarm.label} · $repeatText" else repeatText
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.muted.copy(alpha = contentAlpha),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                GlassomIconButton(
                    contentDescription = "알람/미션 체험",
                    onClick = onTestRing,
                    glassSurface = true
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = "알람/미션 체험",
                        tint = palette.accent,
                        modifier = Modifier.size(20.dp)
                    )
                }

                GlassomSwitch(
                    checked = alarm.enabled,
                    onCheckedChange = onToggle
                )

                GlassomIconButton(
                    contentDescription = "알람 삭제",
                    onClick = onDelete,
                    glassSurface = true
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "알람 삭제",
                        tint = palette.muted,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        if (alarm.missionType.requiresMissionUi) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                GlassomBadge(text = alarm.missionSummary, tone = GlassomBadgeTone.Accent)
                if (alarm.deadlineEnabled) {
                    GlassomBadge(text = "데드라인 ${alarm.formattedDeadlineClock}", tone = GlassomBadgeTone.Danger)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (alarm.soundEnabled) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.VolumeUp,
                            contentDescription = null,
                            tint = palette.accent.copy(alpha = contentAlpha),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        val soundText = alarm.soundClipLabel?.let { "${alarm.soundTitle} ($it)" } ?: alarm.soundTitle
                        Text(
                            text = soundText,
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.muted.copy(alpha = contentAlpha),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (alarm.vibrationEnabled) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Vibration,
                            contentDescription = null,
                            tint = palette.accent.copy(alpha = contentAlpha),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "${alarm.vibrationPattern.displayName} ${alarm.vibrationIntensity}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.muted.copy(alpha = contentAlpha)
                        )
                    }
                }

                if (!alarm.soundEnabled && !alarm.vibrationEnabled) {
                    Text(
                        text = "무음 화면 알림",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.muted
                    )
                }
            }

            val snoozeUntil = alarm.snoozeUntilEpochMillis
            if (snoozeUntil != null && snoozeUntil > System.currentTimeMillis()) {
                GlassomButton(
                    text = "${AlarmScheduleCalculator.formatClockFromEpoch(snoozeUntil)} 해제",
                    onClick = onCancelSnooze,
                    variant = GlassomButtonVariant.Default,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Snooze,
                            contentDescription = "스누즈 해제",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }
        }
    }
}
