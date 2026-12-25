package com.liquidglass.timer.ui.components

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Snooze
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.liquidglass.timer.alarm.AlarmAudioUtils
import com.liquidglass.timer.alarm.AlarmConflictDetector
import com.liquidglass.timer.alarm.AlarmConflictKind
import com.liquidglass.timer.alarm.AlarmGroup
import com.liquidglass.timer.alarm.AlarmItem
import com.liquidglass.timer.alarm.AlarmMediaHelper
import com.liquidglass.timer.alarm.AlarmMissionType
import com.liquidglass.timer.alarm.AlarmPreviewConfig
import com.liquidglass.timer.alarm.AlarmScheduleCalculator
import com.liquidglass.timer.alarm.BuiltInAlarmSound
import com.liquidglass.timer.alarm.MissionDifficulty
import com.liquidglass.timer.model.VibrationPattern
import dev.glassomui.GlassomButton
import dev.glassomui.GlassomButtonVariant
import dev.glassomui.GlassomChoicePill
import dev.glassomui.GlassomInputPill
import dev.glassomui.GlassomRow
import dev.glassomui.GlassomSheet
import dev.glassomui.GlassomSlider
import dev.glassomui.GlassomSwitch
import dev.glassomui.GlassomTokens
import dev.glassomui.LocalGlassomPalette
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private enum class AlarmEditorSection(
    val shortLabel: String,
    val headerTitle: String,
    val icon: ImageVector
) {
    TIME("시각", "시각 설정", Icons.Outlined.Schedule),
    SCHEDULE("반복", "반복 · 이름 · 그룹", Icons.Outlined.EventRepeat),
    MISSION("미션", "알람 해제 미션", Icons.Outlined.Psychology),
    SNOOZE("스누즈", "다시 알림 (스누즈)", Icons.Outlined.Snooze),
    SOUND("소리", "알람 소리", Icons.AutoMirrored.Outlined.VolumeUp),
    VIBRATION("진동", "알람 진동", Icons.Outlined.Vibration)
}

/**
 * GlassomUI 3.5.1 Alarm Editor Sheet (`GlassomSheet`, Layer 2 top-most 9.5dp frosted glass):
 * - Automatically elevates opacity (+22%) and frosted blur (9.5dp) via official `GlassomSheet`
 * - Clearly separated section cards with icon headers, live status summaries, and a pinned
 *   quick-jump navigation bar so users can jump straight to any category with one tap.
 * - Fixed bottom footer keeping duplicate warnings, Test, and Save always reachable while scrolling.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlarmEditorSheet(
    visible: Boolean,
    initialAlarm: AlarmItem?,
    isNew: Boolean,
    isPreviewing: Boolean,
    existingAlarms: List<AlarmItem> = emptyList(),
    existingGroups: List<AlarmGroup> = emptyList(),
    externalCustomTimings: List<Long>? = null,
    externalNfcSelection: Pair<String?, String>? = null,
    onConsumeExternalUpdates: () -> Unit = {},
    onSwitchToExistingAlarm: (AlarmItem) -> Unit = {},
    onRequestVibrationCustomizer: (List<Long>, Int) -> Unit,
    onRequestNfcRegister: (String?, String) -> Unit,
    onTogglePreview: (AlarmPreviewConfig) -> Unit,
    onStopPreview: () -> Unit,
    onStrengthSample: (Int) -> Unit,
    onSave: (AlarmItem) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalGlassomPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    val coroutineScope = rememberCoroutineScope()

    // Retain the last non-null alarm during the exit transition so fields never flash defaults.
    var retainedAlarm by remember { mutableStateOf(initialAlarm) }
    var wasVisible by remember { mutableStateOf(false) }
    var openSession by remember { mutableIntStateOf(0) }
    val sheetVisible = visible && initialAlarm != null
    if (initialAlarm != null) {
        retainedAlarm = initialAlarm
    }
    if (sheetVisible && !wasVisible) {
        openSession += 1
    }
    wasVisible = sheetVisible

    val base = retainedAlarm ?: AlarmItem(id = -1L, hour = 7, minute = 0)

    var hour by remember(base.id, openSession) { mutableIntStateOf(base.hour) }
    var minute by remember(base.id, openSession) { mutableIntStateOf(base.minute) }
    var label by remember(base.id, openSession) { mutableStateOf(base.label) }
    var groupId by remember(base.id, openSession) { mutableLongStateOf(base.groupId) }
    var groupName by remember(base.id, openSession) { mutableStateOf(base.groupName) }
    var repeatDays by remember(base.id, openSession) { mutableStateOf(base.repeatDays) }
    var soundEnabled by remember(base.id, openSession) { mutableStateOf(base.soundEnabled) }
    var soundUri by remember(base.id, openSession) { mutableStateOf(base.soundUri) }
    var soundTitle by remember(base.id, openSession) { mutableStateOf(base.soundTitle) }
    var soundStartMs by remember(base.id, openSession) { mutableLongStateOf(base.soundStartMs) }
    var soundEndMs by remember(base.id, openSession) { mutableLongStateOf(base.soundEndMs) }
    var audioDurationMs by remember(base.id, openSession) { mutableLongStateOf(0L) }
    var isImportingAudio by remember { mutableStateOf(false) }
    var audioImportError by remember { mutableStateOf<String?>(null) }
    var vibrationEnabled by remember(base.id, openSession) { mutableStateOf(base.vibrationEnabled) }
    var vibrationIntensity by remember(base.id, openSession) { mutableIntStateOf(base.vibrationIntensity) }
    var vibrationPattern by remember(base.id, openSession) { mutableStateOf(base.vibrationPattern) }
    var customTimings by remember(base.id, openSession) { mutableStateOf(base.customVibrationTimings) }
    var snoozeMinutes by remember(base.id, openSession) { mutableIntStateOf(base.snoozeMinutes) }
    var maxSnoozeCount by remember(base.id, openSession) { mutableIntStateOf(base.maxSnoozeCount) }
    var missionType by remember(base.id, openSession) { mutableStateOf(base.missionType) }
    var missionTargetCount by remember(base.id, openSession) { mutableIntStateOf(base.missionTargetCount) }
    var missionDifficulty by remember(base.id, openSession) { mutableStateOf(base.missionDifficulty) }
    var nfcTagUid by remember(base.id, openSession) { mutableStateOf(base.nfcTagUid) }
    var nfcTagName by remember(base.id, openSession) { mutableStateOf(base.nfcTagName) }
    var deadlineEnabled by remember(base.id, openSession) { mutableStateOf(base.deadlineEnabled) }
    var deadlineOffsetMinutes by remember(base.id, openSession) { mutableIntStateOf(base.deadlineOffsetMinutes) }
    var lastSampledBucket by remember(base.id, openSession) { mutableIntStateOf(base.vibrationIntensity / 10) }

    LaunchedEffect(externalCustomTimings, externalNfcSelection) {
        var consumed = false
        if (externalCustomTimings != null) {
            customTimings = externalCustomTimings
            vibrationPattern = VibrationPattern.CUSTOM
            vibrationEnabled = true
            consumed = true
        }
        if (externalNfcSelection != null) {
            nfcTagUid = externalNfcSelection.first
            nfcTagName = externalNfcSelection.second
            consumed = true
        }
        if (consumed) onConsumeExternalUpdates()
    }

    val activityRecognitionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    val audioDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { pickedUri ->
        if (pickedUri != null) {
            onStopPreview()
            isImportingAudio = true
            audioImportError = null
            coroutineScope.launch {
                val result = AlarmMediaHelper.importAudioFromUri(context, pickedUri)
                isImportingAudio = false
                result.fold(
                    onSuccess = { imported ->
                        soundUri = imported.uriString
                        soundTitle = imported.displayTitle
                        soundEnabled = true
                        soundStartMs = 0L
                        soundEndMs = 0L
                        audioDurationMs = imported.durationMs
                    },
                    onFailure = { err ->
                        audioImportError = err.localizedMessage ?: "오디오 파일을 불러올 수 없습니다."
                    }
                )
            }
        }
    }

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            onStopPreview()
            val pickedUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            if (pickedUri != null) {
                soundUri = pickedUri.toString()
                soundEnabled = true
                soundStartMs = 0L
                soundEndMs = 0L
                audioImportError = null
                val resolvedTitle = runCatching {
                    RingtoneManager.getRingtone(context, pickedUri)?.getTitle(context)
                }.getOrNull()
                soundTitle = resolvedTitle?.takeIf { it.isNotBlank() } ?: AlarmItem.DEFAULT_SOUND_TITLE
            } else {
                soundEnabled = false
                soundUri = null
                soundTitle = "무음"
                soundStartMs = 0L
                soundEndMs = 0L
            }
        }
    }

    LaunchedEffect(visible, soundEnabled, soundUri) {
        if (visible && soundEnabled) {
            val dur = AlarmMediaHelper.resolveDurationMsAsync(context, soundUri)
            audioDurationMs = dur
            if (dur > 0L && (soundStartMs > 0L || soundEndMs > 0L)) {
                val (cs, ce) = AlarmAudioUtils.clampClipRange(soundStartMs, soundEndMs, dur)
                soundStartMs = cs
                soundEndMs = if (ce >= dur) 0L else ce
            }
        } else {
            audioDurationMs = 0L
        }
    }

    DisposableEffect(visible) {
        onDispose {
            if (visible) onStopPreview()
        }
    }

    val previewDeadlineClock = remember(hour, minute, deadlineOffsetMinutes) {
        base.copy(
            hour = hour,
            minute = minute,
            deadlineOffsetMinutes = deadlineOffsetMinutes
        ).formattedDeadlineClock
    }

    val timeConflict = remember(base.id, hour, minute, repeatDays, existingAlarms) {
        AlarmConflictDetector.findTimeConflict(
            candidate = base.copy(hour = hour, minute = minute, repeatDays = repeatDays),
            existingAlarms = existingAlarms
        )
    }
    val isExactDuplicate = timeConflict?.kind == AlarmConflictKind.EXACT_DUPLICATE

    val editorScrollState = rememberScrollState()
    val sectionOffsets = remember(openSession, base.id) { mutableStateMapOf<AlarmEditorSection, Int>() }
    var jumpingTarget by remember(openSession, base.id) { mutableStateOf<AlarmEditorSection?>(null) }
    var isTimeKeyboardMode by remember(openSession, base.id) { mutableStateOf(false) }
    val density = LocalDensity.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    val isCompactInputMode = isImeVisible
    val lookaheadPx = with(density) { 44.dp.roundToPx() }
    val topPaddingPx = with(density) { 10.dp.roundToPx() }

    LaunchedEffect(isTimeKeyboardMode) {
        if (isTimeKeyboardMode) {
            editorScrollState.animateScrollTo(0)
        }
    }

    val activeSection by remember(editorScrollState, sectionOffsets) {
        derivedStateOf {
            val forced = jumpingTarget
            if (forced != null) return@derivedStateOf forced
            val pos = editorScrollState.value
            val maxPos = editorScrollState.maxValue
            if (pos <= 8) return@derivedStateOf AlarmEditorSection.TIME
            if (maxPos in 1..Int.MAX_VALUE - 1 && pos >= maxPos - 12) {
                return@derivedStateOf AlarmEditorSection.VIBRATION
            }
            var current = AlarmEditorSection.TIME
            for (section in AlarmEditorSection.entries) {
                val y = sectionOffsets[section] ?: continue
                if (y - lookaheadPx <= pos) {
                    current = section
                }
            }
            current
        }
    }

    val draftSnapshot = remember(
        hour, minute, label, groupName, repeatDays, missionType,
        missionTargetCount, missionDifficulty, nfcTagUid, nfcTagName
    ) {
        base.copy(
            hour = hour,
            minute = minute,
            label = label.trim(),
            groupName = groupName.trim(),
            repeatDays = repeatDays,
            missionType = missionType,
            missionTargetCount = missionTargetCount,
            missionDifficulty = missionDifficulty,
            nfcTagUid = nfcTagUid,
            nfcTagName = nfcTagName
        )
    }

    val timeSummary = "${draftSnapshot.formattedPeriodKr} ${draftSnapshot.formattedTime12}"
    val scheduleSummary = buildString {
        append(AlarmScheduleCalculator.formatRepeatSummary(repeatDays))
        val trimmedGroup = groupName.trim()
        if (trimmedGroup.isNotBlank()) append(" · $trimmedGroup")
    }
    val missionSummary = if (missionType.requiresMissionUi) {
        if (deadlineEnabled) "${draftSnapshot.missionSummary} · 데드라인" else draftSnapshot.missionSummary
    } else {
        missionType.shortLabel
    }
    val snoozeSummary = if (snoozeMinutes <= 0) {
        "꺼짐"
    } else {
        val countText = if (maxSnoozeCount == 0) "무제한" else "${maxSnoozeCount}회"
        "${snoozeMinutes}분 · $countText"
    }

    GlassomSheet(
        visible = sheetVisible,
        title = if (isNew) "새 알람 추가" else "알람 편집",
        maxHeightFraction = if (isCompactInputMode) 0.96f else 0.64f,
        scrollState = editorScrollState,
        onDismiss = {
            onStopPreview()
            onDismiss()
        },
        closeIcon = {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = "닫기",
                modifier = Modifier.size(22.dp)
            )
        },
        headerSubContent = if (isCompactInputMode) {
            null
        } else {
            {
                AlarmEditorQuickJumpBar(
                    activeSection = activeSection,
                    onSelectSection = { target ->
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        val targetY = ((sectionOffsets[target] ?: 0) - topPaddingPx).coerceAtLeast(0)
                        coroutineScope.launch {
                            jumpingTarget = target
                            try {
                                editorScrollState.animateScrollTo(targetY)
                            } finally {
                                jumpingTarget = null
                            }
                        }
                    }
                )
            }
        },
        footer = {
            AnimatedVisibility(visible = timeConflict != null) {
                val conflict = timeConflict
                if (conflict != null) {
                    val isExact = conflict.kind == AlarmConflictKind.EXACT_DUPLICATE
                    val accentTone = if (isExact) palette.danger else palette.warning
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(GlassomTokens.RadiusDp.CONTROL.dp))
                            .background(accentTone.copy(alpha = 0.16f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = accentTone,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = AlarmConflictDetector.formatConflictSummary(conflict),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.ink,
                            modifier = Modifier.weight(1f)
                        )
                        if (isExact) {
                            GlassomButton(
                                text = "편집",
                                onClick = {
                                    onStopPreview()
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    onSwitchToExistingAlarm(conflict.existingAlarm)
                                },
                                variant = GlassomButtonVariant.Default,
                                modifier = Modifier.clip(CircleShape)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassomButton(
                    text = if (isPreviewing) "중지" else "테스트",
                    onClick = {
                        val (cs, ce) = if (audioDurationMs > 0L) {
                            AlarmAudioUtils.clampClipRange(soundStartMs, soundEndMs, audioDurationMs)
                        } else {
                            soundStartMs to soundEndMs
                        }
                        onTogglePreview(
                            AlarmPreviewConfig(
                                soundEnabled = soundEnabled,
                                soundUri = soundUri,
                                soundStartMs = cs,
                                soundEndMs = if (audioDurationMs > 0L && ce >= audioDurationMs) 0L else ce,
                                vibrationEnabled = vibrationEnabled,
                                vibrationIntensity = vibrationIntensity,
                                vibrationPattern = vibrationPattern,
                                customTimings = customTimings
                            )
                        )
                    },
                    enabled = soundEnabled || vibrationEnabled,
                    variant = GlassomButtonVariant.Default,
                    modifier = Modifier.clip(CircleShape),
                    leadingIcon = {
                        Icon(
                            imageVector = if (isPreviewing) Icons.Outlined.Stop else Icons.Outlined.GraphicEq,
                            contentDescription = "테스트",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )

                GlassomButton(
                    text = if (isExactDuplicate) "중복된 알람" else "알람 저장",
                    enabled = !isExactDuplicate,
                    onClick = {
                        onStopPreview()
                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        onSave(
                            base.copy(
                                hour = hour,
                                minute = minute,
                                label = label.trim(),
                                groupId = groupId,
                                groupName = groupName.trim(),
                                enabled = true,
                                repeatDays = repeatDays,
                                soundEnabled = soundEnabled,
                                soundUri = soundUri,
                                soundTitle = soundTitle,
                                soundStartMs = soundStartMs,
                                soundEndMs = soundEndMs,
                                vibrationEnabled = vibrationEnabled,
                                vibrationIntensity = vibrationIntensity,
                                vibrationPattern = vibrationPattern,
                                customVibrationTimings = customTimings,
                                snoozeMinutes = snoozeMinutes,
                                maxSnoozeCount = maxSnoozeCount,
                                snoozeUsedCount = 0,
                                snoozeUntilEpochMillis = null,
                                deadlineEnabled = deadlineEnabled && missionType.requiresMissionUi,
                                deadlineOffsetMinutes = deadlineOffsetMinutes,
                                activeDeadlineEpochMillis = null,
                                missionType = missionType,
                                missionTargetCount = missionTargetCount,
                                missionDifficulty = missionDifficulty,
                                nfcTagUid = nfcTagUid,
                                nfcTagName = nfcTagName,
                                firstTriggeredEpochMillis = null
                            )
                        )
                    },
                    variant = GlassomButtonVariant.Primary,
                    fullWidth = true,
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                )
            }
        }
    ) {
        // 1. Time Section
        AlarmSectionCard(
            section = AlarmEditorSection.TIME,
            summaryText = timeSummary,
            modifier = Modifier.onGloballyPositioned { coords ->
                sectionOffsets[AlarmEditorSection.TIME] = coords.positionInParent().y.roundToInt()
            }
        ) {
            LiquidHourMinutePicker(
                hour = hour,
                minute = minute,
                onHourChange = { hour = it },
                onMinuteChange = { minute = it },
                onKeyboardModeChange = { isTimeKeyboardMode = it }
            )
        }

        // 2. Repeat Days, Name & Group Section
        AlarmSectionCard(
            section = AlarmEditorSection.SCHEDULE,
            summaryText = scheduleSummary,
            modifier = Modifier.onGloballyPositioned { coords ->
                sectionOffsets[AlarmEditorSection.SCHEDULE] = coords.positionInParent().y.roundToInt()
            }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlassomChoicePill(
                    text = "평일",
                    selected = repeatDays == AlarmItem.WEEKDAYS,
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        repeatDays = if (repeatDays == AlarmItem.WEEKDAYS) emptySet() else AlarmItem.WEEKDAYS
                    },
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                )
                GlassomChoicePill(
                    text = "주말",
                    selected = repeatDays == AlarmItem.WEEKEND,
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        repeatDays = if (repeatDays == AlarmItem.WEEKEND) emptySet() else AlarmItem.WEEKEND
                    },
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                )
                GlassomChoicePill(
                    text = "매일",
                    selected = repeatDays == AlarmItem.EVERY_DAY,
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        repeatDays = if (repeatDays == AlarmItem.EVERY_DAY) emptySet() else AlarmItem.EVERY_DAY
                    },
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AlarmScheduleCalculator.allIsoDays().forEach { isoDay ->
                    val selected = isoDay in repeatDays
                    GlassomChoicePill(
                        text = AlarmScheduleCalculator.dayShortLabel(isoDay),
                        selected = selected,
                        circular = true,
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            repeatDays = if (selected) repeatDays - isoDay else repeatDays + isoDay
                        },
                        modifier = Modifier.clip(CircleShape)
                    )
                }
            }

            GlassomInputPill(
                value = label,
                onValueChange = { if (it.length <= 28) label = it },
                placeholder = "알람 이름 (예: 기상, 출근 준비)",
                onGlassSurface = false
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "알람 그룹",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.muted
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlassomChoicePill(
                        text = "없음",
                        selected = groupId == 0L && groupName.isBlank(),
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            groupId = 0L
                            groupName = ""
                        }
                    )
                    existingGroups.forEach { group ->
                        GlassomChoicePill(
                            text = group.name,
                            selected = groupId == group.id,
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                groupId = group.id
                                groupName = group.name
                            }
                        )
                    }
                }
                GlassomInputPill(
                    value = if (groupId == 0L) groupName else "",
                    onValueChange = {
                        if (it.length <= 20) {
                            groupId = 0L
                            groupName = it
                        }
                    },
                    placeholder = "새 그룹 이름 (예: 평일 기상)",
                    onGlassSurface = false
                )
            }
        }

        // 3. Wake-Up Mission & Deadline Mode Section
        AlarmSectionCard(
            section = AlarmEditorSection.MISSION,
            summaryText = missionSummary,
            modifier = Modifier.onGloballyPositioned { coords ->
                sectionOffsets[AlarmEditorSection.MISSION] = coords.positionInParent().y.roundToInt()
            }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AlarmMissionType.entries.chunked(3).forEach { rowMissions ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowMissions.forEach { mType ->
                            GlassomChoicePill(
                                text = mType.shortLabel,
                                selected = missionType == mType,
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    missionType = mType
                                    when (mType) {
                                        AlarmMissionType.WALK_STEPS -> {
                                            if (missionTargetCount !in AlarmItem.WALK_STEP_OPTIONS) missionTargetCount = 20
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                                val granted = ContextCompat.checkSelfPermission(
                                                    context,
                                                    Manifest.permission.ACTIVITY_RECOGNITION
                                                ) == PackageManager.PERMISSION_GRANTED
                                                if (!granted) {
                                                    activityRecognitionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                                                }
                                            }
                                        }
                                        AlarmMissionType.SHAKE -> {
                                            if (missionTargetCount !in AlarmItem.SHAKE_COUNT_OPTIONS) missionTargetCount = 30
                                        }
                                        else -> Unit
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(CircleShape)
                            )
                        }
                    }
                }
            }

            when (missionType) {
                AlarmMissionType.NFC -> {
                    GlassomButton(
                        text = if (nfcTagUid.isNullOrBlank()) {
                            "아무 NFC 태그 허용 (특정 태그 등록)"
                        } else {
                            "등록됨: ${nfcTagName.ifBlank { nfcTagUid }}"
                        },
                        onClick = { onRequestNfcRegister(nfcTagUid, nfcTagName) },
                        variant = GlassomButtonVariant.Default,
                        fullWidth = true,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Nfc,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    )
                }
                AlarmMissionType.WALK_STEPS -> {
                    Text("목표 걸음 수", style = MaterialTheme.typography.labelLarge, color = palette.muted)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AlarmItem.WALK_STEP_OPTIONS.forEach { steps ->
                            GlassomChoicePill(
                                text = "${steps}걸음",
                                selected = missionTargetCount == steps,
                                onClick = { missionTargetCount = steps },
                                modifier = Modifier.clip(CircleShape)
                            )
                        }
                    }
                }
                AlarmMissionType.SHAKE -> {
                    Text("목표 흔들기 횟수", style = MaterialTheme.typography.labelLarge, color = palette.muted)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AlarmItem.SHAKE_COUNT_OPTIONS.forEach { count ->
                            GlassomChoicePill(
                                text = "${count}회",
                                selected = missionTargetCount == count,
                                onClick = { missionTargetCount = count },
                                modifier = Modifier.clip(CircleShape)
                            )
                        }
                    }
                }
                AlarmMissionType.MATH, AlarmMissionType.MEMORY -> {
                    Text("난이도", style = MaterialTheme.typography.labelLarge, color = palette.muted)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MissionDifficulty.entries.forEach { diff ->
                            GlassomChoicePill(
                                text = diff.displayName,
                                selected = missionDifficulty == diff,
                                onClick = { missionDifficulty = diff },
                                modifier = Modifier.clip(CircleShape)
                            )
                        }
                    }
                }
                AlarmMissionType.SLIDE -> Unit
            }

            if (missionType.requiresMissionUi) {
                GlassomRow(
                    label = "데드라인에만 미션",
                    subtitle = if (deadlineEnabled) {
                        "$previewDeadlineClock [${missionType.shortLabel}] 강제 실행"
                    } else {
                        "최종 해제 시 [${missionType.shortLabel}] 실행"
                    },
                    showDivider = false,
                    trailing = {
                        GlassomSwitch(
                            checked = deadlineEnabled,
                            onCheckedChange = { deadlineEnabled = it }
                        )
                    }
                )
                if (deadlineEnabled) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AlarmItem.DEADLINE_OFFSET_OPTIONS.forEach { offsetMin ->
                            GlassomChoicePill(
                                text = "+${offsetMin}분",
                                selected = deadlineOffsetMinutes == offsetMin,
                                onClick = { deadlineOffsetMinutes = offsetMin },
                                modifier = Modifier.clip(CircleShape)
                            )
                        }
                    }
                }
            }
        }

        // 4. Snooze & Max Snooze Count Section
        AlarmSectionCard(
            section = AlarmEditorSection.SNOOZE,
            summaryText = snoozeSummary,
            modifier = Modifier.onGloballyPositioned { coords ->
                sectionOffsets[AlarmEditorSection.SNOOZE] = coords.positionInParent().y.roundToInt()
            }
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AlarmItem.SNOOZE_OPTIONS.forEach { min ->
                    GlassomChoicePill(
                        text = if (min == 0) "끄기" else "${min}분",
                        selected = snoozeMinutes == min,
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            snoozeMinutes = min
                        },
                        modifier = Modifier.clip(CircleShape)
                    )
                }
            }

            if (snoozeMinutes > 0) {
                Text(
                    text = "스누즈 횟수 제한",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.muted
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AlarmItem.MAX_SNOOZE_OPTIONS.forEach { limit ->
                        GlassomChoicePill(
                            text = if (limit == 0) "무제한" else "${limit}회",
                            selected = maxSnoozeCount == limit,
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                maxSnoozeCount = limit
                            },
                            modifier = Modifier.clip(CircleShape)
                        )
                    }
                }
            }
        }

        // 5. Alarm Sound + Built-in MP3 + Local Music + A–B Loop Range Slider Section
        AlarmSectionCard(
            section = AlarmEditorSection.SOUND,
            subtitleText = if (soundEnabled) soundTitle else "무음",
            showContentDivider = soundEnabled,
            modifier = Modifier.onGloballyPositioned { coords ->
                sectionOffsets[AlarmEditorSection.SOUND] = coords.positionInParent().y.roundToInt()
            },
            headerTrailing = {
                GlassomSwitch(
                    checked = soundEnabled,
                    onCheckedChange = {
                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        soundEnabled = it
                    }
                )
            }
        ) {
            if (soundEnabled) {
                val isSystemSelected = BuiltInAlarmSound.fromUri(soundUri) == null &&
                    !AlarmMediaHelper.isCustomLocalMedia(soundUri)

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BuiltInAlarmSound.entries.forEach { builtIn ->
                        GlassomChoicePill(
                            text = builtIn.displayName,
                            selected = soundUri == builtIn.uriString,
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                onStopPreview()
                                soundUri = builtIn.uriString
                                soundTitle = builtIn.displayName
                                soundStartMs = 0L
                                soundEndMs = 0L
                                audioImportError = null
                            },
                            modifier = Modifier.clip(CircleShape)
                        )
                    }

                    GlassomChoicePill(
                        text = "시스템음",
                        selected = isSystemSelected,
                        onClick = {
                            val existing = if (isSystemSelected) soundUri?.let(Uri::parse) else null
                            val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "시스템 알람 소리 선택")
                                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existing)
                            }
                            ringtonePickerLauncher.launch(intent)
                        },
                        modifier = Modifier.clip(CircleShape)
                    )

                    GlassomButton(
                        text = if (isImportingAudio) "불러오는 중..." else "내 음악",
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            audioDocumentLauncher.launch(arrayOf("audio/*"))
                        },
                        enabled = !isImportingAudio,
                        variant = if (AlarmMediaHelper.isCustomLocalMedia(soundUri)) {
                            GlassomButtonVariant.Primary
                        } else {
                            GlassomButtonVariant.Default
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.LibraryMusic,
                                contentDescription = "내 음악 선택",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    )
                }

                // Selected Track Tonal Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(GlassomTokens.RadiusDp.CONTROL.dp))
                        .background(palette.tonal)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MusicNote,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = soundTitle,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (audioDurationMs > 0L) {
                            val (cs, ce) = AlarmAudioUtils.clampClipRange(soundStartMs, soundEndMs, audioDurationMs)
                            val trimmed = AlarmAudioUtils.isClipTrimmed(soundStartMs, soundEndMs, audioDurationMs)
                            Text(
                                text = if (trimmed) {
                                    "선택 구간 ${AlarmAudioUtils.formatMediaTime(cs)}~${AlarmAudioUtils.formatMediaTime(ce)} 무한 반복"
                                } else {
                                    "전체 ${AlarmAudioUtils.formatMediaTime(audioDurationMs)} · 알람 끄기 전까지 반복"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (trimmed) palette.accent else palette.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                audioImportError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.danger
                    )
                }

                // A–B Segment Loop Trimmer with Dual GlassomUI Role.KNOB RangeSlider
                if (audioDurationMs >= 2_000L) {
                    val (clampedStart, clampedEnd) = AlarmAudioUtils.clampClipRange(
                        soundStartMs,
                        soundEndMs,
                        audioDurationMs
                    )
                    val isTrimmed = AlarmAudioUtils.isClipTrimmed(soundStartMs, soundEndMs, audioDurationMs)
                    val spanSec = ((clampedEnd - clampedStart).coerceAtLeast(1_000L) / 1_000L)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(GlassomTokens.RadiusDp.CONTROL.dp))
                            .background(palette.tonal)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "반복 구간 (${spanSec}초)",
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.ink
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (isTrimmed) {
                                    GlassomButton(
                                        text = "전체",
                                        onClick = {
                                            soundStartMs = 0L
                                            soundEndMs = 0L
                                        },
                                        variant = GlassomButtonVariant.Default
                                    )
                                }
                                GlassomButton(
                                    text = if (isPreviewing) "중지" else "구간 듣기",
                                    onClick = {
                                        onTogglePreview(
                                            AlarmPreviewConfig(
                                                soundEnabled = true,
                                                soundUri = soundUri,
                                                soundStartMs = clampedStart,
                                                soundEndMs = if (clampedEnd >= audioDurationMs) 0L else clampedEnd,
                                                vibrationEnabled = false,
                                                vibrationIntensity = vibrationIntensity,
                                                vibrationPattern = vibrationPattern,
                                                customTimings = customTimings
                                            )
                                        )
                                    },
                                    variant = if (isPreviewing) GlassomButtonVariant.Primary else GlassomButtonVariant.Default,
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (isPreviewing) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                                            contentDescription = "구간 듣기",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                )
                            }
                        }

                        GlassomRangeSlider(
                            startValue = clampedStart.toFloat(),
                            endValue = clampedEnd.toFloat(),
                            valueRange = 0f..audioDurationMs.toFloat(),
                            minSpan = AlarmAudioUtils.MIN_CLIP_DURATION_MS.toFloat(),
                            onRangeChange = { rawStartF, rawEndF ->
                                val (ns, ne) = AlarmAudioUtils.clampClipRange(
                                    rawStartF.roundToLong(),
                                    rawEndF.roundToLong(),
                                    audioDurationMs
                                )
                                soundStartMs = ns
                                soundEndMs = if (ne >= audioDurationMs - 200L) 0L else ne
                            }
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "시작 ${AlarmAudioUtils.formatMediaTime(clampedStart)}",
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                color = palette.accent
                            )
                            Text(
                                text = "종료 ${AlarmAudioUtils.formatMediaTime(clampedEnd)}",
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                color = palette.accent
                            )
                        }

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GlassomButton(
                                text = "시작 -1s",
                                onClick = { soundStartMs = (clampedStart - 1_000L).coerceAtLeast(0L) }
                            )
                            GlassomButton(
                                text = "시작 +1s",
                                onClick = { soundStartMs = (clampedStart + 1_000L).coerceAtMost((clampedEnd - 1_000L).coerceAtLeast(0L)) }
                            )
                            GlassomButton(
                                text = "종료 -1s",
                                onClick = {
                                    val next = (clampedEnd - 1_000L).coerceAtLeast((clampedStart + 1_000L).coerceAtMost(audioDurationMs))
                                    soundEndMs = if (next >= audioDurationMs - 200L) 0L else next
                                }
                            )
                            GlassomButton(
                                text = "종료 +1s",
                                onClick = {
                                    val next = (clampedEnd + 1_000L).coerceAtMost(audioDurationMs)
                                    soundEndMs = if (next >= audioDurationMs - 200L) 0L else next
                                }
                            )
                        }
                    }
                }
            }
        }

        // 6. Alarm Vibration + Official GlassomSlider (Role.KNOB) Section
        AlarmSectionCard(
            section = AlarmEditorSection.VIBRATION,
            subtitleText = if (vibrationEnabled) "${vibrationPattern.displayName} · ${vibrationIntensity}%" else "꺼짐",
            showContentDivider = vibrationEnabled,
            modifier = Modifier.onGloballyPositioned { coords ->
                sectionOffsets[AlarmEditorSection.VIBRATION] = coords.positionInParent().y.roundToInt()
            },
            headerTrailing = {
                GlassomSwitch(
                    checked = vibrationEnabled,
                    onCheckedChange = {
                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        vibrationEnabled = it
                    }
                )
            }
        ) {
            if (vibrationEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    VibrationPattern.entries.forEach { pattern ->
                        val pillWeight = when (pattern) {
                            VibrationPattern.RHYTHM -> 0.85f
                            VibrationPattern.HEARTBEAT -> 1.05f
                            VibrationPattern.CONTINUOUS -> 1.15f
                            VibrationPattern.CUSTOM -> 0.95f
                        }
                        GlassomChoicePill(
                            text = pattern.displayName,
                            selected = vibrationPattern == pattern,
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                if (pattern == VibrationPattern.CUSTOM && vibrationPattern == VibrationPattern.CUSTOM) {
                                    onRequestVibrationCustomizer(customTimings, vibrationIntensity)
                                } else {
                                    vibrationPattern = pattern
                                }
                            },
                            compact = true,
                            modifier = Modifier
                                .weight(pillWeight)
                                .clip(CircleShape)
                        )
                    }
                }

                GlassomButton(
                    text = "커스텀 진동 직접 만들기",
                    onClick = { onRequestVibrationCustomizer(customTimings, vibrationIntensity) },
                    fullWidth = true,
                    modifier = Modifier.clip(CircleShape),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = "커스텀 진동",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )

                GlassomSlider(
                    label = "진동 세기",
                    value = vibrationIntensity.toFloat(),
                    onValueChange = { raw ->
                        val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(10, 100)
                        vibrationIntensity = snapped
                        val bucket = snapped / 10
                        if (bucket != lastSampledBucket) {
                            lastSampledBucket = bucket
                            onStrengthSample(snapped)
                        }
                    },
                    valueRange = 10f..100f,
                    valueLabel = "${vibrationIntensity}%",
                    glassBarContainer = false
                )
            }
        }
    }
}

@Composable
private fun AlarmEditorQuickJumpBar(
    activeSection: AlarmEditorSection,
    onSelectSection: (AlarmEditorSection) -> Unit
) {
    val palette = LocalGlassomPalette.current
    val rowState = rememberLazyListState()
    val sections = AlarmEditorSection.entries

    LaunchedEffect(activeSection) {
        val idx = sections.indexOf(activeSection)
        if (idx >= 0) {
            rowState.animateScrollToItem(index = idx)
        }
    }

    LazyRow(
        state = rowState,
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScrollEdgeBlurFade(
                lazyListState = rowState,
                startFadeWidth = 30.dp,
                endFadeWidth = 34.dp,
                maxBlur = 3.5.dp
            ),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(vertical = 2.dp)
    ) {
        itemsIndexed(sections, key = { _, item -> item.name }) { _, section ->
            val selected = section == activeSection
            val bgColor = if (selected) palette.progress else palette.tonal
            val fgColor = if (selected) {
                if (palette.isDark) Color(0xFF041427) else Color.White
            } else {
                palette.ink
            }

            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 36.dp)
                    .clip(CircleShape)
                    .background(bgColor)
                    .border(
                        width = 1.dp,
                        color = if (selected) Color.Transparent else palette.border.copy(alpha = 0.4f),
                        shape = CircleShape
                    )
                    .clickable(role = Role.Tab) { onSelectSection(section) }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = section.icon,
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = section.shortLabel,
                    color = fgColor,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun AlarmSectionCard(
    section: AlarmEditorSection,
    modifier: Modifier = Modifier,
    summaryText: String? = null,
    subtitleText: String? = null,
    showContentDivider: Boolean = true,
    headerTrailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalGlassomPalette.current
    val cardShape = RoundedCornerShape(20.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(palette.tonal)
            .border(
                width = 1.dp,
                color = palette.border.copy(alpha = 0.50f),
                shape = cardShape
            )
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(palette.progress.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = section.icon,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(16.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = section.headerTitle,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = palette.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitleText.isNullOrBlank()) {
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (headerTrailing != null) {
                headerTrailing()
            } else if (!summaryText.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(palette.progress.copy(alpha = 0.15f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (showContentDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.border.copy(alpha = 0.35f))
            )
            content()
        }
    }
}
