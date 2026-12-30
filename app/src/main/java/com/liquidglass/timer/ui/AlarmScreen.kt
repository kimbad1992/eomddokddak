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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Snooze
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.liquidglass.timer.alarm.AlarmGroup
import com.liquidglass.timer.alarm.AlarmItem
import com.liquidglass.timer.alarm.AlarmPermissionStatus
import com.liquidglass.timer.alarm.AlarmScheduleCalculator
import com.liquidglass.timer.alarm.RestoredAlarmFocus
import com.liquidglass.timer.alarm.upcomingAlarms
import com.liquidglass.timer.alarm.AlarmSchedulePrecision
import com.liquidglass.timer.ui.components.pauseLabel
import com.liquidglass.timer.ui.components.CenteredText
import com.liquidglass.timer.ui.components.scrollEdgeBlurFade
import com.liquidglass.timer.ui.theme.ClockDigits
import dev.glassomui.GlassOptics
import dev.glassomui.GlassomBadge
import dev.glassomui.GlassomBadgeTone
import dev.glassomui.GlassomButton
import dev.glassomui.GlassomButtonVariant
import dev.glassomui.GlassomCard
import dev.glassomui.GlassomChoicePill
import dev.glassomui.GlassomIconButton
import dev.glassomui.GlassomSwitch
import dev.glassomui.GlassomTokens
import dev.glassomui.LocalGlassomBackdrop
import dev.glassomui.LocalGlassomPalette
import dev.glassomui.glassomPane
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AlarmScreen(
    alarms: List<AlarmItem>,
    permissionStatus: AlarmPermissionStatus,
    onOpenSettingsSheet: () -> Unit,
    onOpenAlarmEditor: (AlarmItem, Boolean) -> Unit,
    onCreateDraft: () -> AlarmItem,
    onToggleAlarm: (Long, Boolean) -> Unit,
    onToggleGroup: (Long, Boolean) -> Unit,
    onMore: (AlarmItem) -> Unit,
    onMoreGroup: (Long) -> Unit,
    activeId: Long?,
    externalFocus: RestoredAlarmFocus?,
    onCancelSnooze: (Long) -> Unit,
    modifier: Modifier = Modifier,
    restoredHighlightTokens: Map<Long, Long> = emptyMap(),
    latestRestoredFocus: RestoredAlarmFocus? = null,
    isSelectionMode: Boolean = false,
    selectedAlarmIds: Set<Long> = emptySet(),
    onEnterSelectionMode: (Long?) -> Unit = {},
    onToggleSelectAlarm: (Long) -> Unit = {},
    onToggleSelectGroup: (List<Long>) -> Unit = {},
    onToggleSelectAll: () -> Unit = {},
    onExitSelectionMode: () -> Unit = {},
    onDeleteSelected: () -> Unit = {}
) {
    val palette = LocalGlassomPalette.current
    val view = LocalView.current
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L - System.currentTimeMillis() % 60_000L)
            nowMillis = System.currentTimeMillis()
        }
    }

    val missing = remember(permissionStatus) { permissionStatus.missingAlarmPermissions }

    val upcoming = remember(alarms, nowMillis, activeId) {
        upcomingAlarms(alarms, System.currentTimeMillis(), activeId)
    }
    val next = upcoming.firstOrNull()

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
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

        LaunchedEffect(latestRestoredFocus, externalFocus, sections, missing, isSelectionMode) {
            val focus = externalFocus ?: latestRestoredFocus?.takeIf { restoredHighlightTokens[it.alarmId] == it.token }
                ?: return@LaunchedEffect
            var flatIndex = 1 + if (!isSelectionMode && missing.isNotEmpty()) 1 else 0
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
            if (isSelectionMode) {
                item(key = "selection-header") {
                    AlarmSelectionHeaderCard(
                        selectedCount = selectedAlarmIds.size,
                        totalCount = alarms.size,
                        onToggleSelectAll = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onToggleSelectAll()
                        },
                        onExit = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onExitSelectionMode()
                        }
                    )
                }
            } else {
                item(key = "next-alarm") {
                    NextAlarmSummaryCard(
                        nextAlarm = next?.alarm,
                        nextTriggerMillis = next?.at,
                        heading = next?.title.orEmpty(),
                        precision = next?.precision,
                        nowMillis = nowMillis,
                        canSelectMultiple = alarms.isNotEmpty(),
                        onStartSelection = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onEnterSelectionMode(null)
                        }
                    )
                }
                if (missing.isNotEmpty()) {
                    item(key = "alarm-permissions") {
                        GlassomCard(
                            modifier = Modifier.clip(RoundedCornerShape(GlassomTokens.RadiusDp.CARD_COMPACT.dp))
                                .clickable(role = Role.Button, onClickLabel = "권한 점검", onClick = onOpenSettingsSheet),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Outlined.Security, missing.joinToString(", "), tint = palette.warning, modifier = Modifier.size(20.dp))
                                Text("알람 권한 ${missing.size}개 확인", modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.labelLarge, color = palette.ink)
                                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = palette.muted)
                            }
                        }
                    }
                }
            }
            if (alarms.isEmpty()) {
                item(key = "empty") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Outlined.Alarm, null, tint = palette.muted, modifier = Modifier.size(44.dp))
                        Text("새 알람을 추가해 보세요", style = MaterialTheme.typography.bodyMedium, color = palette.muted)
                    }
                }
            }
            sections.forEach { (group, members) ->
                if (group != null) {
                    item(key = "group-${group.id}") {
                        AlarmGroupHeader(
                            group = group,
                            members = members,
                            isSelectionMode = isSelectionMode,
                            selectedCount = members.count { it.id in selectedAlarmIds },
                            onToggleGroup = onToggleGroup,
                            onMore = { onMoreGroup(group.id) },
                            onToggleSelectGroup = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                onToggleSelectGroup(members.map { it.id })
                            },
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
                    val isSelected = alarm.id in selectedAlarmIds
                    AlarmListCard(
                        alarm = alarm,
                        isSelectionMode = isSelectionMode,
                        isSelected = isSelected,
                        restoredHighlightToken = externalFocus?.takeIf { it.alarmId == alarm.id }?.token
                            ?: restoredHighlightTokens[alarm.id],
                        fromShortcut = externalFocus?.alarmId == alarm.id,
                        nextDay = upcoming.firstOrNull { it.alarm.id == alarm.id }?.let {
                            if (it.precision == AlarmSchedulePrecision.EXACT) "다음 울림 · " + it.day else it.title
                        },
                        today = java.time.Instant.ofEpochMilli(nowMillis).atZone(java.time.ZoneId.systemDefault()).toLocalDate(),
                        onClick = {
                            if (isSelectionMode) {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                onToggleSelectAlarm(alarm.id)
                            } else {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                onOpenAlarmEditor(alarm, false)
                            }
                        },
                        onLongClick = {
                            if (!isSelectionMode) {
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                onEnterSelectionMode(alarm.id)
                            }
                        },
                        onToggle = { enabled ->
                            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                            onToggleAlarm(alarm.id, enabled)
                        },
                        onMore = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onMore(alarm)
                        },
                        onCancelSnooze = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onCancelSnooze(alarm.id)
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

        if (isSelectionMode) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassomButton(
                    text = "취소",
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onExitSelectionMode()
                    },
                    variant = GlassomButtonVariant.Default,
                    modifier = Modifier
                        .height(54.dp)
                        .clip(CircleShape)
                )
                DangerGlassActionButton(
                    text = if (selectedAlarmIds.isNotEmpty()) {
                        "선택 삭제 (${selectedAlarmIds.size})"
                    } else {
                        "선택 삭제"
                    },
                    enabled = selectedAlarmIds.isNotEmpty(),
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        onDeleteSelected()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                )
            }
        } else {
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
}

@Composable
private fun AlarmSelectionHeaderCard(
    selectedCount: Int,
    totalCount: Int,
    onToggleSelectAll: () -> Unit,
    onExit: () -> Unit
) {
    val palette = LocalGlassomPalette.current
    val allSelected = totalCount > 0 && selectedCount == totalCount
    GlassomCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (selectedCount > 0) "${selectedCount}개 선택됨" else "삭제할 알람 선택",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = palette.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "삭제 후 되돌리기로 복원 가능",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            GlassomChoicePill(
                text = if (allSelected) "전체 해제" else "전체 선택",
                selected = allSelected,
                compact = true,
                onClick = onToggleSelectAll,
                modifier = Modifier.clip(CircleShape)
            )
            GlassomIconButton(
                contentDescription = "선택 모드 닫기",
                onClick = onExit
            ) {
                Icon(Icons.Outlined.Close, contentDescription = "닫기", modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun DangerGlassActionButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassomPalette.current
    val backdrop = LocalGlassomBackdrop.current
    val opticalReady = backdrop != null && !backdrop.reduceTransparency && enabled
    val fgColor = if (enabled) Color.White else palette.muted
    val bgModifier = when {
        opticalReady -> Modifier.glassomPane(
            radiusDp = GlassomTokens.RadiusDp.PILL.dp,
            role = GlassOptics.Role.PANE,
            opacityOverride = 22,
            includeDarkTint = false,
            frostLevel = 0.24f,
            tintColor = palette.danger,
            tintAlpha = 0.78f
        )
        enabled -> Modifier.background(palette.danger, CircleShape)
        else -> Modifier.background(palette.tonal, CircleShape)
    }
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = GlassomTokens.SpacingDp.TOUCH_MIN.dp)
            .then(bgModifier)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CompositionLocalProvider(LocalContentColor provides fgColor) {
            Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = text,
                color = fgColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun NextAlarmSummaryCard(
    nextAlarm: AlarmItem?,
    nextTriggerMillis: Long?,
    heading: String,
    precision: AlarmSchedulePrecision?,
    nowMillis: Long,
    canSelectMultiple: Boolean,
    onStartSelection: () -> Unit
) {
    val palette = LocalGlassomPalette.current
    GlassomCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (nextAlarm == null || nextTriggerMillis == null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("예약된 알람 없음", style = MaterialTheme.typography.titleMedium, color = palette.ink)
                    if (canSelectMultiple) {
                        SelectModeEntryPill(onClick = onStartSelection)
                    }
                }
                return@Column
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.Alarm, null, tint = palette.accent, modifier = Modifier.size(17.dp))
                    Text(
                        heading,
                        style = MaterialTheme.typography.labelLarge, color = palette.accent
                    )
                }
                if (canSelectMultiple) {
                    SelectModeEntryPill(onClick = onStartSelection)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (precision == AlarmSchedulePrecision.EXACT) RemainingAlarmTime(nextTriggerMillis, nowMillis)
                    else Text("정확한 알람 권한 확인 후 다시 저장하세요", color = palette.danger,
                        style = MaterialTheme.typography.labelMedium)
                    if (nextAlarm.label.isNotBlank()) {
                        Text(
                            text = nextAlarm.label,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                            color = palette.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        text = AlarmScheduleCalculator.formatDateFromEpoch(nextTriggerMillis, nowMillis),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFeatureSettings = "tnum",
                            fontWeight = FontWeight.Medium
                        ),
                        color = palette.muted,
                        maxLines = 1
                    )
                    Text(
                        text = AlarmScheduleCalculator.formatClockFromEpoch(nextTriggerMillis),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFeatureSettings = "tnum",
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = palette.ink.copy(alpha = 0.88f),
                        maxLines = 1
                    )
                }
            }
            if (nextAlarm.hasMemo) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.StickyNote2,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = nextAlarm.memoSingleLine,
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.ink.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectModeEntryPill(onClick: () -> Unit) {
    val palette = LocalGlassomPalette.current
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(palette.tonal)
            .clickable(role = Role.Button, onClickLabel = "알람 여러 개 선택", onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = Icons.Outlined.Checklist,
            contentDescription = null,
            tint = palette.ink,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = "선택",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = palette.ink
        )
    }
}

private fun alarmHeadline(value: String) = buildAnnotatedString {
    val digits = ClockDigits.toSpanStyle().copy(fontSize = 1.16.em)
    value.forEach { character ->
        if (character.isDigit()) withStyle(digits) { append(character) } else append(character)
    }
}

@Composable
private fun RemainingAlarmTime(triggerMillis: Long, nowMillis: Long) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.headlineMedium.copy(lineHeight = 1.4.em)
    val density = LocalDensity.current
    val hasDays = ((triggerMillis - nowMillis).coerceAtLeast(0L) + 59_999L) / 60_000L >= 24 * 60
    val worstSample = if (hasDays) "6일 23시간 59분 후" else "23시간 59분 후"
    // Choose a layout for the longest countdown with the same unit structure, never for the changing minute.
    val widest = remember(measurer, style, worstSample) {
        measurer.measure(alarmHeadline(worstSample), style, softWrap = false).size.width
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val split = density.fontScale >= 1.3f || widest > constraints.maxWidth
        val label = AlarmScheduleCalculator.remainingTimeLabel(triggerMillis, nowMillis, split)
        Text(
            text = alarmHeadline(label),
            style = style,
            minLines = if (split) 2 else 1,
            color = LocalGlassomPalette.current.ink
        )
    }
}

@Composable
private fun AlarmGroupHeader(
    group: AlarmGroup,
    members: List<AlarmItem>,
    isSelectionMode: Boolean,
    selectedCount: Int,
    onToggleGroup: (Long, Boolean) -> Unit,
    onToggleSelectGroup: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassomPalette.current
    val view = LocalView.current
    val enabledCount = members.count { it.enabled }
    val allEnabled = members.isNotEmpty() && enabledCount == members.size
    val allSelected = members.isNotEmpty() && selectedCount == members.size

    GlassomCard(
        modifier = modifier.then(
            if (isSelectionMode) {
                Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onToggleSelectGroup
                )
            } else {
                Modifier
            }
        ),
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
                    text = if (isSelectionMode) {
                        "${selectedCount}/${members.size}개 선택됨 · 탭하여 그룹 ${if (allSelected) "해제" else "선택"}"
                    } else {
                        "${enabledCount}/${members.size}개 켜짐 · 그룹 ${if (allEnabled) "끄기" else "켜기"}"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSelectionMode && allSelected) palette.accent else palette.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isSelectionMode) {
                Icon(
                    imageVector = if (allSelected) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                    contentDescription = if (allSelected) "그룹 선택 해제" else "그룹 전체 선택",
                    tint = if (allSelected) palette.progress else palette.muted,
                    modifier = Modifier.size(26.dp)
                )
            } else {
                GlassomIconButton(contentDescription = "그룹 더보기", onClick = onMore) {
                    Icon(Icons.Outlined.MoreHoriz, null, modifier = Modifier.size(22.dp))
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
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun AlarmListCard(
    alarm: AlarmItem,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onMore: () -> Unit,
    onCancelSnooze: () -> Unit,
    modifier: Modifier = Modifier,
    fromShortcut: Boolean,
    nextDay: String?,
    today: java.time.LocalDate,
    restoredHighlightToken: Long? = null
) {
    val palette = LocalGlassomPalette.current
    val contentAlpha = if (alarm.enabled || isSelected) 1f else 0.55f
    val isRestoredHighlighted = restoredHighlightToken != null && !isSelectionMode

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
                val cornerPx = cardRadiusDp.toPx()
                val cr = CornerRadius(cornerPx, cornerPx)
                if (isSelectionMode && isSelected) {
                    drawRoundRect(
                        color = palette.progress.copy(alpha = 0.14f),
                        cornerRadius = cr
                    )
                    drawRoundRect(
                        color = palette.progress.copy(alpha = 0.85f),
                        cornerRadius = cr,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
                val glow = glowAlpha.value
                if (glow > 0.01f) {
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
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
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
                    imageVector = if (fromShortcut) Icons.Outlined.Alarm else Icons.AutoMirrored.Outlined.Undo,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = if (fromShortcut) "선택한 알람" else "방금 복원된 알람",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = palette.accent
                )
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stacked = !isSelectionMode && maxWidth < 275.dp * LocalDensity.current.fontScale
            val actions: @Composable () -> Unit = {
                if (isSelectionMode) {
                    Box(
                        modifier = Modifier.size(44.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isSelected) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                            contentDescription = if (isSelected) "선택됨" else "선택 안 됨",
                            tint = if (isSelected) palette.progress else palette.muted,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        GlassomSwitch(checked = alarm.enabled, onCheckedChange = onToggle)
                        GlassomIconButton(contentDescription = "알람 더보기", onClick = onMore) {
                            Icon(Icons.Outlined.MoreHoriz, null, modifier = Modifier.size(22.dp))
                        }
                    }
                }
            }
            Column {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        CenteredText(
                            alarm.formattedPeriodKr, style = MaterialTheme.typography.titleMedium,
                            color = palette.muted.copy(alpha = contentAlpha), sample = "오전 오후"
                        )
                        Spacer(Modifier.width(6.dp))
                        CenteredText(
                            alarm.formattedTime12, style = ClockDigits.copy(fontSize = 43.sp),
                            color = palette.ink.copy(alpha = contentAlpha), sample = "0"
                        )
                    }
                    if (!stacked) actions()
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        val repeatBase = AlarmScheduleCalculator.formatRepeatSummary(alarm.repeatDays)
                        val repeat = if (alarm.shouldDeleteAfterRing) "$repeatBase · 울린 후 삭제" else repeatBase
                        Text(
                            text = buildAnnotatedString {
                                if (alarm.label.isNotBlank()) {
                                    withStyle(MaterialTheme.typography.titleMedium.toSpanStyle().copy(
                                        color = palette.ink.copy(alpha = contentAlpha)
                                    )) { append(alarm.label) }
                                    append(" · ")
                                }
                                append(repeat)
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.muted.copy(alpha = contentAlpha),
                            maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                        if (alarm.hasMemo) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.StickyNote2,
                                    contentDescription = null,
                                    tint = palette.accent.copy(alpha = contentAlpha),
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = alarm.memoSingleLine,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.muted.copy(alpha = contentAlpha),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (stacked) actions()
                }
            }
        }

        if (alarm.missionType.requiresMissionUi || (!alarm.soundEnabled && !alarm.vibrationEnabled)) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (alarm.missionType.requiresMissionUi) {
                    GlassomBadge(text = alarm.missionType.shortLabel, tone = GlassomBadgeTone.Accent)
                    if (alarm.deadlineEnabled) {
                        GlassomBadge(text = "기상 마감 ${alarm.formattedDeadlineClock}", tone = GlassomBadgeTone.Danger)
                    }
                }
                if (!alarm.soundEnabled && !alarm.vibrationEnabled) {
                    GlassomBadge(text = "무음 화면 알림", tone = GlassomBadgeTone.Warning)
                }
            }
        }

        val pauses = alarm.pauses.filter { it.end >= today }.sortedBy { it.start }
        if (pauses.isNotEmpty()) {
            val rest = if (pauses.size > 1) " 외 ${pauses.size - 1}건" else ""
            Row(Modifier.fillMaxWidth().clickable(enabled = !isSelectionMode, onClick = onMore).heightIn(min = 44.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(pauses.first().pauseLabel() + rest, color = palette.accent, style = MaterialTheme.typography.labelLarge)
                    if (nextDay != null) Text(nextDay, color = palette.muted,
                        style = MaterialTheme.typography.labelMedium)
                }
                if (!isSelectionMode) Text("관리", color = palette.accent, style = MaterialTheme.typography.labelLarge)
            }
        }

        val snoozeUntil = alarm.snoozeUntilEpochMillis
        if (!isSelectionMode && snoozeUntil != null && snoozeUntil > System.currentTimeMillis()) {
            GlassomButton(
                text = if (alarm.hasMissionInProgress) "지금 미션 수행"
                    else "${AlarmScheduleCalculator.formatClockFromEpoch(snoozeUntil)} 해제",
                onClick = onCancelSnooze,
                variant = GlassomButtonVariant.Default,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Snooze,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            )
        }
    }
}
