package com.liquidglass.timer.ui.components

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Psychology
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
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
import com.liquidglass.timer.alarm.AlarmRandomSound
import com.liquidglass.timer.alarm.AlarmScheduleCalculator
import com.liquidglass.timer.alarm.BuiltInAlarmSound
import com.liquidglass.timer.alarm.MissionDifficulty
import com.liquidglass.timer.alarm.SavedAlarmSound
import com.liquidglass.timer.alarm.SavedNfcTag
import com.liquidglass.timer.alarm.SavedNfcTagLibrary
import com.liquidglass.timer.model.VibrationPattern
import com.liquidglass.timer.ui.theme.ClockDigits
import dev.glassomui.GlassomButton
import dev.glassomui.GlassomButtonVariant
import dev.glassomui.GlassomCard
import dev.glassomui.GlassomChoicePill
import dev.glassomui.GlassomIconButton
import dev.glassomui.GlassomInputPill
import dev.glassomui.GlassomRow
import dev.glassomui.GlassomSheet
import dev.glassomui.GlassomSlider
import dev.glassomui.GlassomSwitch
import dev.glassomui.GlassomTokens
import dev.glassomui.LocalGlassomPalette
import dev.glassomui.glassomPane
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.launch

private enum class AlarmEditorSection {
    TIME, KEYBOARD, REPEAT, GROUP, MEMO, MISSION, SNOOZE, SOUND, VIBRATION
}

/** One expanded section at a time edits the draft without leaving the alarm sheet. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlarmEditorSheet(
    visible: Boolean,
    initialAlarm: AlarmItem?,
    isNew: Boolean,
    isPreviewing: Boolean,
    existingAlarms: List<AlarmItem> = emptyList(),
    existingGroups: List<AlarmGroup> = emptyList(),
    savedSounds: List<SavedAlarmSound> = emptyList(),
    savedNfcTags: List<SavedNfcTag> = emptyList(),
    externalCustomTimings: List<Long>? = null,
    externalSheetVisible: Boolean = false,
    externalNfcSelection: Pair<String?, String>? = null,
    onConsumeExternalUpdates: () -> Unit = {},
    onSwitchToExistingAlarm: (AlarmItem) -> Unit = {},
    onRecordSavedSound: (String?, String) -> Unit = { _, _ -> },
    onRemoveSavedSound: (String) -> Unit = {},
    onRequestVibrationCustomizer: (List<Long>, Int) -> Unit,
    onRequestNfcRegister: (String?, String) -> Unit,
    onTogglePreview: (AlarmPreviewConfig) -> Unit,
    onUpdatePreviewVolume: (Int) -> Unit = {},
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
    var deleteAfterRing by remember(base.id, openSession) { mutableStateOf(base.deleteAfterRing) }
    var memo by remember(base.id, openSession) { mutableStateOf(base.memo) }
    var soundEnabled by remember(base.id, openSession) { mutableStateOf(base.soundEnabled) }
    var soundUri by remember(base.id, openSession) { mutableStateOf(base.soundUri) }
    var soundTitle by remember(base.id, openSession) { mutableStateOf(base.soundTitle) }
    var soundStartMs by remember(base.id, openSession) { mutableLongStateOf(base.soundStartMs) }
    var soundEndMs by remember(base.id, openSession) { mutableLongStateOf(base.soundEndMs) }
    var soundVolumePercent by remember(base.id, openSession) {
        mutableIntStateOf(AlarmAudioUtils.clampSoundVolumePercent(base.soundVolumePercent))
    }
    var editingSavedSounds by remember(base.id, openSession) { mutableStateOf(false) }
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
    var deadlineMinute by remember(base.id, openSession) { mutableStateOf(base.deadlineMinuteOfDay) }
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
                        onRecordSavedSound(imported.uriString, imported.displayTitle)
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
                val finalTitle = resolvedTitle?.takeIf { it.isNotBlank() } ?: AlarmItem.DEFAULT_SOUND_TITLE
                soundTitle = finalTitle
                onRecordSavedSound(pickedUri.toString(), finalTitle)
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
        if (visible && soundEnabled && !AlarmRandomSound.isRandomUri(soundUri)) {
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

    DisposableEffect(sheetVisible) {
        val hostActivity = context as? Activity
        if (sheetVisible) {
            hostActivity?.volumeControlStream = AudioManager.STREAM_ALARM
        }
        onDispose {
            if (sheetVisible) {
                onStopPreview()
                hostActivity?.volumeControlStream = AudioManager.USE_DEFAULT_STREAM_TYPE
            }
        }
    }

    val chosenDeadline = deadlineMinute ?: (hour * 60 + minute + AlarmItem.DEFAULT_DEADLINE_DELAY_MINUTES) % 1440
    val previewDeadlineClock = base.copy(
        hour = hour, minute = minute, deadlineMinuteOfDay = chosenDeadline
    ).formattedDeadlineClock

    val timeConflict = remember(base.id, hour, minute, repeatDays, existingAlarms) {
        AlarmConflictDetector.findTimeConflict(
            candidate = base.copy(hour = hour, minute = minute, repeatDays = repeatDays),
            existingAlarms = existingAlarms
        )
    }
    val isExactDuplicate = timeConflict?.kind == AlarmConflictKind.EXACT_DUPLICATE

    var section by remember(openSession, base.id) { mutableStateOf<AlarmEditorSection?>(null) }
    val focusManager = LocalFocusManager.current
    fun toggleDetail(target: AlarmEditorSection) {
        focusManager.clearFocus()
        onStopPreview()
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        section = if (section == target) null else target
    }
    fun closeDetail() {
        focusManager.clearFocus()
        onStopPreview()
        section = null
    }
    BackHandler(enabled = sheetVisible && section != null && !externalSheetVisible) { closeDetail() }

    val draftSnapshot = remember(
        base, hour, minute, label, groupName, repeatDays, missionType,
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

    val missionSummary = if (missionType.requiresMissionUi) {
        if (deadlineEnabled) "${draftSnapshot.missionSummary} · 기상 마감 $previewDeadlineClock" else draftSnapshot.missionSummary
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
        title = if (isNew) "새 알람" else "알람 편집",
        maxHeightFraction = 0.92f,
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
                            .glassomPane(
                                radiusDp = GlassomTokens.RadiusDp.CONTROL.dp,
                                tintColor = accentTone,
                                tintAlpha = 0.16f
                            )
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
            if (timeConflict == null && !soundEnabled && !vibrationEnabled) {
                Text("소리와 진동 없이 화면으로만 알려요.", style = MaterialTheme.typography.labelMedium, color = palette.muted)
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val labelSize = with(LocalDensity.current) { 15.sp.toDp() }
                val shortLabels = maxWidth < 116.dp + labelSize * 8
                val showIcon = maxWidth >= 116.dp + labelSize * 5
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
                                    soundVolumePercent = soundVolumePercent,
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
                            if (showIcon) Icon(
                                imageVector = if (isPreviewing) Icons.Outlined.Stop else Icons.Outlined.GraphicEq,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    )

                    GlassomButton(
                        text = when {
                            isExactDuplicate -> if (shortLabels) "중복" else "중복된 알람"
                            shortLabels -> "저장"
                            else -> "알람 저장"
                        },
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
                                    deleteAfterRing = deleteAfterRing && repeatDays.isEmpty(),
                                    memo = memo.trim().take(AlarmItem.MAX_MEMO_LENGTH),
                                    soundEnabled = soundEnabled,
                                    soundUri = soundUri,
                                    soundTitle = soundTitle,
                                    soundStartMs = soundStartMs,
                                    soundEndMs = soundEndMs,
                                    soundVolumePercent = soundVolumePercent,
                                    vibrationEnabled = vibrationEnabled,
                                    vibrationIntensity = vibrationIntensity,
                                    vibrationPattern = vibrationPattern,
                                    customVibrationTimings = customTimings,
                                    snoozeMinutes = snoozeMinutes,
                                    maxSnoozeCount = maxSnoozeCount,
                                    snoozeUsedCount = 0,
                                    snoozeUntilEpochMillis = null,
                                    deadlineMinuteOfDay = chosenDeadline.takeIf { deadlineEnabled && missionType.requiresMissionUi },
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
        }
    ) {
        val timeOpen = section == AlarmEditorSection.TIME || section == AlarmEditorSection.KEYBOARD
        GlassomCard(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
            Column {
                BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val buttonWidth = GlassomTokens.SpacingDp.TOUCH_MIN.dp
                    val clockSize = with(LocalDensity.current) {
                        val room = maxWidth - buttonWidth * 2 - 7.dp - 36.sp.toDp()
                        minOf(40f, (room / 2.35f).toSp().value).coerceAtLeast(20f).sp
                    }
                    Box(
                        modifier = Modifier.fillMaxWidth().heightIn(min = buttonWidth)
                            .clip(RoundedCornerShape(GlassomTokens.RadiusDp.CONTROL.dp))
                            .clickable(role = Role.Button, onClickLabel = if (timeOpen) "시각 접기" else "시각 조정") {
                                if (timeOpen) closeDetail() else toggleDetail(AlarmEditorSection.TIME)
                            }
                            .semantics { stateDescription = if (timeOpen) "펼쳐짐" else "접힘" },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(Modifier.align(Alignment.CenterStart).size(buttonWidth), contentAlignment = Alignment.Center) {
                            ExpandArrow(timeOpen)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            CenteredText(draftSnapshot.formattedPeriodKr, MaterialTheme.typography.titleMedium,
                                palette.muted, sample = "오전 오후")
                            CenteredText(draftSnapshot.formattedTime12, ClockDigits.copy(fontSize = clockSize),
                                palette.ink, sample = "0")
                        }
                    }
                    GlassomIconButton(
                        contentDescription = if (timeOpen) "시각 입력 완료" else "시각 직접 입력",
                        onClick = { if (timeOpen) closeDetail() else toggleDetail(AlarmEditorSection.KEYBOARD) },
                        modifier = Modifier.align(Alignment.CenterEnd)
                    ) {
                        Icon(if (timeOpen) Icons.Outlined.Check else Icons.Outlined.Keyboard, null,
                            modifier = Modifier.size(20.dp))
                    }
                }
                InlineOptions(timeOpen, bottom = 0.dp) {
                    LiquidHourMinutePicker(
                        hour = hour,
                        minute = minute,
                        onHourChange = { hour = it },
                        onMinuteChange = { minute = it },
                        startWithKeyboard = section == AlarmEditorSection.KEYBOARD,
                        onDone = { closeDetail() }
                    )
                }
            }
        }
        Column {
            Row(
                Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlassomInputPill(
                    value = label,
                    onValueChange = { if (it.length <= 28) label = it },
                    placeholder = "알람 이름",
                    modifier = Modifier.weight(1f)
                )
                GlassomButton(
                    text = groupName.ifBlank { "그룹" },
                    modifier = Modifier.widthIn(max = 132.dp),
                    onClick = { toggleDetail(AlarmEditorSection.GROUP) },
                    leadingIcon = { ExpandArrow(section == AlarmEditorSection.GROUP, 16.dp) }
                )
            }
            InlineOptions(section == AlarmEditorSection.GROUP, top = 10.dp, bottom = 0.dp) {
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
                    placeholder = "새 그룹 이름",
                )
            }
        }
        Column {
            SummaryRow(
                "반복", Icons.Outlined.EventRepeat, AlarmScheduleCalculator.formatRepeatSummary(repeatDays),
                expanded = section == AlarmEditorSection.REPEAT
            ) { toggleDetail(AlarmEditorSection.REPEAT) }
            InlineOptions(section == AlarmEditorSection.REPEAT) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("평일" to AlarmItem.WEEKDAYS, "주말" to AlarmItem.WEEKEND,
                        "매일" to AlarmItem.EVERY_DAY, "한 번" to emptySet()).forEach { (name, days) ->
                        GlassomChoicePill(name, repeatDays == days, { repeatDays = days })
                    }
                }
            }
            RepeatDays(repeatDays) { repeatDays = it }
            AnimatedVisibility(visible = repeatDays.isEmpty()) {
                GlassomCard(
                    modifier = Modifier.padding(top = 10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp)
                ) {
                    GlassomRow(
                        label = "울린 후 자동 삭제",
                        subtitle = "한 번 울리고 해제하면 목록에서 자동 삭제",
                        subtitleMaxLines = 2
                    ) {
                        GlassomSwitch(
                            checked = deleteAfterRing,
                            onCheckedChange = {
                                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                deleteAfterRing = it
                            }
                        )
                    }
                }
            }
        }
        GlassomCard(contentPadding = PaddingValues(horizontal = 14.dp)) {
            Column {
                val memoSummary = memo.trim().lineSequence().firstOrNull().orEmpty().ifBlank { "없음" }
                SummaryRow(
                    "메모", Icons.AutoMirrored.Outlined.StickyNote2, memoSummary,
                    expanded = section == AlarmEditorSection.MEMO
                ) { toggleDetail(AlarmEditorSection.MEMO) }
                InlineOptions(section == AlarmEditorSection.MEMO) {
                    val memoRadius = GlassomTokens.RadiusDp.CONTROL.dp
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassomPane(radiusDp = memoRadius)
                            .clip(RoundedCornerShape(memoRadius))
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        if (memo.isEmpty()) {
                            Text(
                                text = "알람이 울릴 때 화면에 표시할 메모\n(예: 약 먹기, 충전기·지갑 챙기기)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.muted.copy(alpha = 0.78f)
                            )
                        }
                        BasicTextField(
                            value = memo,
                            onValueChange = { next ->
                                if (next.length <= AlarmItem.MAX_MEMO_LENGTH) memo = next
                            },
                            minLines = 3,
                            maxLines = 5,
                            textStyle = TextStyle(
                                color = palette.ink,
                                fontSize = 15.sp,
                                lineHeight = 22.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            cursorBrush = SolidColor(palette.progress),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${memo.length} / ${AlarmItem.MAX_MEMO_LENGTH}자",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.muted
                        )
                        if (memo.isNotEmpty()) {
                            GlassomButton(
                                text = "지우기",
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    memo = ""
                                },
                                variant = GlassomButtonVariant.Default
                            )
                        }
                    }
                }
                SummaryRow(
                    "미션", Icons.Outlined.Psychology, missionSummary,
                    showDivider = true, expanded = section == AlarmEditorSection.MISSION
                ) { toggleDetail(AlarmEditorSection.MISSION) }
                InlineOptions(section == AlarmEditorSection.MISSION) {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val minChoice = 32.dp + with(LocalDensity.current) { 14.sp.toDp() * 3 }
                        val columns = if (maxWidth >= minChoice * 3 + 16.dp) 3 else 2
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AlarmMissionType.entries.chunked(columns).forEach { rowMissions ->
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
                                                        val granted = ContextCompat.checkSelfPermission(
                                                            context,
                                                            Manifest.permission.ACTIVITY_RECOGNITION
                                                        ) == PackageManager.PERMISSION_GRANTED
                                                        if (!granted) {
                                                            activityRecognitionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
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
                    }

                    when (missionType) {
                        AlarmMissionType.NFC -> {
                            Text(
                                text = "저장된 NFC 태그",
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.muted
                            )
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                GlassomChoicePill(
                                    text = "아무 태그",
                                    selected = nfcTagUid.isNullOrBlank(),
                                    onClick = {
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        nfcTagUid = null
                                        nfcTagName = ""
                                    },
                                    modifier = Modifier.clip(CircleShape)
                                )
                                savedNfcTags.forEach { tag ->
                                    val selected = !nfcTagUid.isNullOrBlank() &&
                                        SavedNfcTagLibrary.normalizeUid(nfcTagUid) == tag.uid
                                    GlassomChoicePill(
                                        text = tag.displayName,
                                        selected = selected,
                                        onClick = {
                                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                            nfcTagUid = tag.uid
                                            nfcTagName = tag.name
                                        },
                                        modifier = Modifier
                                            .widthIn(max = 220.dp)
                                            .clip(CircleShape)
                                    )
                                }
                            }
                            val currentUid = nfcTagUid
                            if (!currentUid.isNullOrBlank() &&
                                savedNfcTags.none { it.uid == SavedNfcTagLibrary.normalizeUid(currentUid) }
                            ) {
                                Text(
                                    text = "현재 등록된 태그: ${nfcTagName.ifBlank { currentUid.take(8) }}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.accent
                                )
                            }
                            if (savedNfcTags.isEmpty()) {
                                Text(
                                    text = "저장된 태그가 없습니다. 아래에서 태그를 스캔해 이름을 붙여 등록하세요.",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.muted
                                )
                            }
                            GlassomButton(
                                text = if (nfcTagUid.isNullOrBlank()) {
                                    "NFC 태그 스캔·추가"
                                } else {
                                    "다른 NFC 태그 스캔·추가"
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
                        var pickerOpen by remember { mutableStateOf(false) }
                        GlassomRow(
                            label = "기상 마감",
                            subtitle = when {
                                !deadlineEnabled -> "첫 울림부터 미션을 완료해야 꺼져요."
                                chosenDeadline == hour * 60 + minute -> "첫 울림부터 스누즈할 수 없어요."
                                else -> "이 시각부터 스누즈 없이 미션을 마칠 때까지 다시 울려요."
                            },
                            showDivider = false,
                            trailing = {
                                GlassomSwitch(
                                    checked = deadlineEnabled,
                                    onCheckedChange = { enabled ->
                                        focusManager.clearFocus()
                                        if (enabled) deadlineMinute = chosenDeadline
                                        deadlineEnabled = enabled
                                        pickerOpen = enabled
                                    }
                                )
                            }
                        )
                        InlineOptions(deadlineEnabled, top = 0.dp, bottom = 0.dp) {
                            GlassomButton(
                                text = previewDeadlineClock,
                                fullWidth = true,
                                leadingIcon = { ExpandArrow(pickerOpen) },
                                onClick = {
                                    focusManager.clearFocus()
                                    pickerOpen = !pickerOpen
                                }
                            )
                            InlineOptions(pickerOpen, bottom = 0.dp) {
                                LiquidHourMinutePicker(
                                    hour = chosenDeadline / 60,
                                    minute = chosenDeadline % 60,
                                    onHourChange = { deadlineMinute = it * 60 + (deadlineMinute ?: chosenDeadline) % 60 },
                                    onMinuteChange = { deadlineMinute = (deadlineMinute ?: chosenDeadline) / 60 * 60 + it },
                                    onDone = {
                                        focusManager.clearFocus()
                                        pickerOpen = false
                                    }
                                )
                            }
                        }
                    }
                }
                SummaryRow(
                    "스누즈", Icons.Outlined.Snooze, snoozeSummary,
                    showDivider = true, expanded = section == AlarmEditorSection.SNOOZE
                ) { toggleDetail(AlarmEditorSection.SNOOZE) }
                InlineOptions(section == AlarmEditorSection.SNOOZE) {
                    Text("간격", style = MaterialTheme.typography.labelLarge, color = palette.muted)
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
                val effectiveSoundTitle = if (AlarmRandomSound.isRandomUri(soundUri)) {
                    AlarmRandomSound.RANDOM_TITLE
                } else {
                    soundTitle
                }
                val soundSummary = if (!soundEnabled) {
                    "꺼짐"
                } else {
                    when {
                        soundVolumePercent > AlarmItem.DEFAULT_SOUND_VOLUME_PERCENT ->
                            "$effectiveSoundTitle · ${soundVolumePercent}% 증폭"
                        soundVolumePercent != AlarmItem.DEFAULT_SOUND_VOLUME_PERCENT ->
                            "$effectiveSoundTitle · ${soundVolumePercent}%"
                        else -> effectiveSoundTitle
                    }
                }
                SummaryRow(
                    "소리", Icons.AutoMirrored.Outlined.VolumeUp, soundSummary,
                    showDivider = true, expanded = section == AlarmEditorSection.SOUND
                ) { toggleDetail(AlarmEditorSection.SOUND) }
                InlineOptions(section == AlarmEditorSection.SOUND) {
                    GlassomRow("알람 소리") {
                        GlassomSwitch(checked = soundEnabled, onCheckedChange = {
                            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                            onStopPreview()
                            soundEnabled = it
                        })
                    }
                    if (soundEnabled) {
                        val isSavedSelected = savedSounds.any { it.uriString == soundUri }
                        val isRandomSelected = AlarmRandomSound.isRandomUri(soundUri)
                        val isSystemSelected = BuiltInAlarmSound.fromUri(soundUri) == null &&
                            !AlarmMediaHelper.isCustomLocalMedia(soundUri) &&
                            !isSavedSelected &&
                            !isRandomSelected

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GlassomChoicePill(
                                text = "랜덤",
                                selected = isRandomSelected,
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    onStopPreview()
                                    soundUri = AlarmRandomSound.RANDOM_URI
                                    soundTitle = AlarmRandomSound.RANDOM_TITLE
                                    soundEnabled = true
                                    soundStartMs = 0L
                                    soundEndMs = 0L
                                    audioImportError = null
                                },
                                modifier = Modifier.clip(CircleShape)
                            )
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
                                    val existing = if (BuiltInAlarmSound.fromUri(soundUri) == null &&
                                        !AlarmMediaHelper.isCustomLocalMedia(soundUri)
                                    ) {
                                        soundUri?.let(Uri::parse)
                                    } else {
                                        null
                                    }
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
                                variant = if (AlarmMediaHelper.isCustomLocalMedia(soundUri) && !isSavedSelected) {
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

                        if (savedSounds.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "내가 선택한 알람음",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = palette.muted
                                    )
                                    Text(
                                        text = if (editingSavedSounds) "완료" else "목록 편집",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (editingSavedSounds) palette.accent else palette.muted,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable(role = Role.Button) {
                                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                editingSavedSounds = !editingSavedSounds
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    savedSounds.forEach { saved ->
                                        val isSelected = soundUri == saved.uriString
                                        GlassomChoicePill(
                                            text = if (editingSavedSounds) "× ${saved.title}" else saved.title,
                                            selected = !editingSavedSounds && isSelected,
                                            onClick = {
                                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                if (editingSavedSounds) {
                                                    onRemoveSavedSound(saved.uriString)
                                                    if (savedSounds.size <= 1) {
                                                        editingSavedSounds = false
                                                    }
                                                } else {
                                                    onStopPreview()
                                                    soundUri = saved.uriString
                                                    soundTitle = saved.title
                                                    soundEnabled = true
                                                    soundStartMs = 0L
                                                    soundEndMs = 0L
                                                    audioImportError = null
                                                }
                                            },
                                            modifier = Modifier
                                                .widthIn(max = 220.dp)
                                                .clip(CircleShape)
                                        )
                                    }
                                }
                            }
                        }

                        // Selected Track Tonal Strip
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(GlassomTokens.RadiusDp.CONTROL.dp))
                                .glassomPane(radiusDp = GlassomTokens.RadiusDp.CONTROL.dp)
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
                                    text = if (isRandomSelected) AlarmRandomSound.RANDOM_TITLE else soundTitle,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = palette.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (isRandomSelected) {
                                    Text(
                                        text = "울릴 때마다 내장곡과 저장한 소리 중 무작위로 1곡 재생",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = palette.muted,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                } else if (audioDurationMs > 0L) {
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

                        // Per-alarm Sound Volume & Loudness Boost (10%..200%, >100% applies LoudnessEnhancer)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val isBoosted = AlarmAudioUtils.isVolumeBoosted(soundVolumePercent)
                            GlassomSlider(
                                label = "소리 크기",
                                value = soundVolumePercent.toFloat(),
                                onValueChange = { raw ->
                                    val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(
                                        AlarmItem.MIN_SOUND_VOLUME_PERCENT,
                                        AlarmItem.MAX_SOUND_VOLUME_PERCENT
                                    )
                                    if (snapped != soundVolumePercent) {
                                        if (snapped == AlarmItem.DEFAULT_SOUND_VOLUME_PERCENT) {
                                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        }
                                        soundVolumePercent = snapped
                                        onUpdatePreviewVolume(snapped)
                                    }
                                },
                                valueRange = AlarmItem.MIN_SOUND_VOLUME_PERCENT.toFloat()..AlarmItem.MAX_SOUND_VOLUME_PERCENT.toFloat(),
                                valueLabel = "${soundVolumePercent}%",
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AlarmItem.SOUND_VOLUME_PRESETS.forEach { preset ->
                                    val presetLabel = when {
                                        preset >= AlarmItem.MAX_SOUND_VOLUME_PERCENT -> "200% 최대"
                                        preset > AlarmItem.DEFAULT_SOUND_VOLUME_PERCENT -> "${preset}% 증폭"
                                        else -> "${preset}%"
                                    }
                                    GlassomChoicePill(
                                        text = presetLabel,
                                        selected = soundVolumePercent == preset,
                                        compact = true,
                                        onClick = {
                                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                            soundVolumePercent = preset
                                            onUpdatePreviewVolume(preset)
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(CircleShape)
                                    )
                                }
                            }

                            Text(
                                text = if (isBoosted) {
                                    "오디오 증폭 ${AlarmAudioUtils.formatBoostDecibels(soundVolumePercent)} 적용 · 작은 음원을 크게 재생해요"
                                } else {
                                    "100% 초과로 올리면 작은 음원을 최대 +15 dB까지 증폭해요"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isBoosted) palette.accent else palette.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        audioImportError?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.danger
                            )
                        }

                        // A–B Segment Loop Trimmer with stationary fixed-height layout (no wrap jump on drag)
                        if (!isRandomSelected && audioDurationMs >= 2_000L) {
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
                                    .glassomPane(radiusDp = GlassomTokens.RadiusDp.CONTROL.dp)
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "반복 구간",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = palette.ink
                                    )
                                    Text(
                                        text = if (isTrimmed) "${spanSec}초 선택" else "전체 (${spanSec}초)",
                                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                        color = if (isTrimmed) palette.accent else palette.muted,
                                        maxLines = 1
                                    )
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

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    GlassomButton(
                                        text = "전체",
                                        enabled = isTrimmed,
                                        onClick = {
                                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                            soundStartMs = 0L
                                            soundEndMs = 0L
                                        },
                                        variant = GlassomButtonVariant.Default,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(CircleShape)
                                    )
                                    GlassomButton(
                                        text = if (isPreviewing) "중지" else "구간 듣기",
                                        onClick = {
                                            onTogglePreview(
                                                AlarmPreviewConfig(
                                                    soundEnabled = true,
                                                    soundUri = soundUri,
                                                    soundStartMs = clampedStart,
                                                    soundEndMs = if (clampedEnd >= audioDurationMs) 0L else clampedEnd,
                                                    soundVolumePercent = soundVolumePercent,
                                                    vibrationEnabled = false,
                                                    vibrationIntensity = vibrationIntensity,
                                                    vibrationPattern = vibrationPattern,
                                                    customTimings = customTimings
                                                )
                                            )
                                        },
                                        variant = if (isPreviewing) GlassomButtonVariant.Primary else GlassomButtonVariant.Default,
                                        modifier = Modifier
                                            .weight(1.45f)
                                            .clip(CircleShape),
                                        leadingIcon = {
                                            Icon(
                                                imageVector = if (isPreviewing) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                                                contentDescription = "구간 듣기",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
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
                SummaryRow(
                    "진동", Icons.Outlined.Vibration,
                    if (vibrationEnabled) "${vibrationPattern.displayName} · ${vibrationIntensity}%" else "꺼짐",
                    showDivider = true, expanded = section == AlarmEditorSection.VIBRATION
                ) { toggleDetail(AlarmEditorSection.VIBRATION) }
                InlineOptions(section == AlarmEditorSection.VIBRATION) {
                    GlassomRow("진동 사용") {
                        GlassomSwitch(checked = vibrationEnabled, onCheckedChange = {
                            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                            vibrationEnabled = it
                        })
                    }
                    if (vibrationEnabled) {
                        VibrationPatternChoices(vibrationPattern) { pattern ->
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            if (pattern == VibrationPattern.CUSTOM && vibrationPattern == pattern) {
                                onRequestVibrationCustomizer(customTimings, vibrationIntensity)
                            } else {
                                vibrationPattern = pattern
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
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RepeatDays(selected: Set<Int>, onChange: (Set<Int>) -> Unit) {
    val view = LocalView.current
    val days = AlarmScheduleCalculator.allIsoDays()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val touch = GlassomTokens.SpacingDp.TOUCH_MIN.dp
        val columns = if (maxWidth >= touch * days.size) days.size else 4
        val gap = ((maxWidth - touch * columns) / (columns - 1)).coerceIn(0.dp, 4.dp)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            days.chunked(columns).forEach { week ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    week.forEach { day ->
                        GlassomChoicePill(
                            text = AlarmScheduleCalculator.dayShortLabel(day),
                            selected = day in selected,
                            circular = true,
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                onChange(if (day in selected) selected - day else selected + day)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
