package com.liquidglass.timer.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.timer.alarm.AlarmGroup
import com.liquidglass.timer.alarm.AlarmItem
import com.liquidglass.timer.alarm.AlarmPermissionStatus
import com.liquidglass.timer.alarm.AlarmScheduleCalculator
import com.liquidglass.timer.alarm.RestoredAlarmFocus
import com.liquidglass.timer.ui.components.horizontalScrollEdgeBlurFade
import com.liquidglass.timer.ui.components.scrollEdgeBlurFade
import dev.glassomui.GlassomBadge
import dev.glassomui.GlassomBadgeTone
import dev.glassomui.GlassomButton
import dev.glassomui.GlassomButtonVariant
import dev.glassomui.GlassomCard
import dev.glassomui.GlassomIconButton
import dev.glassomui.GlassomSwitch
import dev.glassomui.GlassomTokens
import dev.glassomui.LocalGlassomPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AlarmScreen(
    alarms: List<AlarmItem>,
    wakeLogCount: Int,
    permissionStatus: AlarmPermissionStatus,
    restoredHighlightTokens: Map<Long, Long> = emptyMap(),
    latestRestoredFocus: RestoredAlarmFocus? = null,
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
            val listState = rememberLazyListState()

            LaunchedEffect(latestRestoredFocus, sections) {
                val focus = latestRestoredFocus ?: return@LaunchedEffect
                var flatIndex = 0
                var targetIndex: Int? = null
                for ((group, members) in sections) {
                    if (group != null) flatIndex++
                    val memberIdx = members.indexOfFirst { it.id == focus.alarmId }
                    if (memberIdx >= 0) {
                        targetIndex = flatIndex + memberIdx
                        break
                    }
                    flatIndex += members.size
                }
                val idx = targetIndex ?: return@LaunchedEffect
                val visible = listState.layoutInfo.visibleItemsInfo
                val isFullyVisible = visible.any { item ->
                    item.index == idx &&
                        item.offset >= listState.layoutInfo.viewportStartOffset &&
                        item.offset + item.size <= listState.layoutInfo.viewportEndOffset
                }
                if (!isFullyVisible) {
                    listState.animateScrollToItem(index = idx)
                }
            }

            // Progressive optical blur + alpha fade dissolves cards cleanly at both scroll edges
            // without any hard horizontal clip line or flat backdrop-colored overlay box.
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .scrollEdgeBlurFade(
                        lazyListState = listState,
                        topFadeHeight = 36.dp,
                        bottomFadeHeight = 40.dp,
                        maxBlur = 4.5.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(top = 4.dp, bottom = 10.dp)
            ) {
                sections.forEach { (group, members) ->
                    if (group != null) {
                        item(key = "group-${group.id}") {
                            AlarmGroupHeader(
                                group = group,
                                members = members,
                                onToggleGroup = onToggleGroup,
                                modifier = Modifier.animateItem(
                                    fadeInSpec = tween(280, easing = FastOutSlowInEasing),
                                    placementSpec = spring(
                                        dampingRatio = 0.80f,
                                        stiffness = Spring.StiffnessMediumLow
                                    ),
                                    fadeOutSpec = tween(200, easing = FastOutSlowInEasing)
                                )
                            )
                        }
                    }
                    items(members, key = { it.id }) { alarm ->
                        AlarmListCard(
                            alarm = alarm,
                            restoredHighlightToken = restoredHighlightTokens[alarm.id],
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
                            },
                            modifier = Modifier.animateItem(
                                fadeInSpec = tween(320, easing = FastOutSlowInEasing),
                                placementSpec = spring(
                                    dampingRatio = 0.78f,
                                    stiffness = Spring.StiffnessMediumLow
                                ),
                                fadeOutSpec = tween(220, easing = FastOutSlowInEasing)
                            )
                        )
                    }
                }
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
                        color = palette.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "알람을 켜면 정시에 알림을 울려드려요",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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
    onToggleGroup: (Long, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassomPalette.current
    val view = LocalView.current
    val enabledCount = members.count { it.enabled }
    val allEnabled = members.isNotEmpty() && enabledCount == members.size

    GlassomCard(
        modifier = modifier,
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

@Composable
private fun AlarmListCard(
    alarm: AlarmItem,
    restoredHighlightToken: Long? = null,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onCancelSnooze: () -> Unit,
    onTestRing: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassomPalette.current
    val contentAlpha = if (alarm.enabled) 1f else 0.55f
    val isRestoredHighlighted = restoredHighlightToken != null

    val arrivalScale = remember(alarm.id) { Animatable(1f) }
    val glowAlpha = remember(alarm.id) { Animatable(0f) }

    LaunchedEffect(restoredHighlightToken) {
        if (restoredHighlightToken != null) {
            arrivalScale.snapTo(0.92f)
            launch {
                arrivalScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.62f,
                        stiffness = 260f
                    )
                )
            }
            glowAlpha.snapTo(0f)
            glowAlpha.animateTo(1f, tween(240, easing = FastOutSlowInEasing))
            glowAlpha.animateTo(0.45f, tween(380, easing = FastOutSlowInEasing))
            glowAlpha.animateTo(0.95f, tween(380, easing = FastOutSlowInEasing))
            glowAlpha.animateTo(0f, tween(1_250, easing = FastOutSlowInEasing))
        } else {
            arrivalScale.snapTo(1f)
            glowAlpha.snapTo(0f)
        }
    }

    val cardRadiusDp = GlassomTokens.RadiusDp.CARD_COMPACT.dp

    GlassomCard(
        modifier = modifier
            .graphicsLayer {
                val s = arrivalScale.value
                scaleX = s
                scaleY = s
            }
            .drawWithContent {
                drawContent()
                val glow = glowAlpha.value
                if (glow > 0.01f) {
                    val cornerPx = cardRadiusDp.toPx()
                    val cr = CornerRadius(cornerPx, cornerPx)
                    drawRoundRect(
                        color = palette.progress.copy(alpha = 0.16f * glow),
                        cornerRadius = cr
                    )
                    drawRoundRect(
                        color = palette.progress.copy(alpha = 0.30f * glow),
                        cornerRadius = cr,
                        style = Stroke(width = 5.dp.toPx())
                    )
                    drawRoundRect(
                        color = palette.progress.copy(alpha = 0.92f * glow),
                        cornerRadius = cr,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        compact = true,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) {
        AnimatedVisibility(
            visible = isRestoredHighlighted,
            enter = fadeIn(tween(200)) + expandVertically(tween(240, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(280)) + shrinkVertically(tween(260, easing = FastOutSlowInEasing))
        ) {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(palette.progress.copy(alpha = 0.22f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.Undo,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "방금 복원된 알람",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = palette.accent
                )
            }
        }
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
            val badgeScroll = rememberScrollState()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScrollEdgeBlurFade(
                        scrollState = badgeScroll,
                        startFadeWidth = 18.dp,
                        endFadeWidth = 24.dp,
                        maxBlur = 2.5.dp
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(badgeScroll),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassomBadge(text = alarm.missionSummary, tone = GlassomBadgeTone.Accent)
                    if (alarm.deadlineEnabled) {
                        GlassomBadge(text = "데드라인 ${alarm.formattedDeadlineClock}", tone = GlassomBadgeTone.Danger)
                    }
                }
            }
        }

        val metaScroll = rememberScrollState()
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScrollEdgeBlurFade(
                        scrollState = metaScroll,
                        startFadeWidth = 18.dp,
                        endFadeWidth = 26.dp,
                        maxBlur = 2.5.dp
                    )
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.horizontalScroll(metaScroll)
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
                                maxLines = 1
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
                                color = palette.muted.copy(alpha = contentAlpha),
                                maxLines = 1
                            )
                        }
                    }

                    if (!alarm.soundEnabled && !alarm.vibrationEnabled) {
                        Text(
                            text = "무음 화면 알림",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.muted,
                            maxLines = 1
                        )
                    }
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
