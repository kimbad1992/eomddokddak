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
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.liquidglass.timer.alarm.AlarmAudioUtils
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
import dev.glassomui.GlassomCard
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

/**
 * GlassomUI 3.5.0 Alarm Editor Sheet (`GlassomSheet`, Layer 2 top-most 9.5dp frosted glass):
 * - Automatically elevates opacity (+22%) and frosted blur (9.5dp) via official `GlassomSheet`
 * - Single-level sheet separated strictly by 1dp `palette.border` dividers & subtle `palette.tonal` fills
 * - Every interactive control strictly >= 44×44dp via `GlassomButton`, `GlassomChoicePill`,
 *   `GlassomSwitch` (Prism Eclipse), `GlassomSlider` (Prism analytical vector), `GlassomRangeSlider`, and `GlassomInputPill`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlarmEditorSheet(
    visible: Boolean,
    initialAlarm: AlarmItem?,
    isNew: Boolean,
    isPreviewing: Boolean,
    existingGroups: List<AlarmGroup> = emptyList(),
    externalCustomTimings: List<Long>? = null,
    externalNfcSelection: Pair<String?, String>? = null,
    onConsumeExternalUpdates: () -> Unit = {},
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

    val base = initialAlarm ?: AlarmItem(id = -1L, hour = 7, minute = 0)

    var hour by remember(base.id, visible) { mutableIntStateOf(base.hour) }
    var minute by remember(base.id, visible) { mutableIntStateOf(base.minute) }
    var label by remember(base.id, visible) { mutableStateOf(base.label) }
    var groupId by remember(base.id, visible) { mutableLongStateOf(base.groupId) }
    var groupName by remember(base.id, visible) { mutableStateOf(base.groupName) }
    var repeatDays by remember(base.id, visible) { mutableStateOf(base.repeatDays) }
    var soundEnabled by remember(base.id, visible) { mutableStateOf(base.soundEnabled) }
    var soundUri by remember(base.id, visible) { mutableStateOf(base.soundUri) }
    var soundTitle by remember(base.id, visible) { mutableStateOf(base.soundTitle) }
    var soundStartMs by remember(base.id, visible) { mutableLongStateOf(base.soundStartMs) }
    var soundEndMs by remember(base.id, visible) { mutableLongStateOf(base.soundEndMs) }
    var audioDurationMs by remember(base.id, visible) { mutableLongStateOf(0L) }
    var isImportingAudio by remember { mutableStateOf(false) }
    var audioImportError by remember { mutableStateOf<String?>(null) }
    var vibrationEnabled by remember(base.id, visible) { mutableStateOf(base.vibrationEnabled) }
    var vibrationIntensity by remember(base.id, visible) { mutableIntStateOf(base.vibrationIntensity) }
    var vibrationPattern by remember(base.id, visible) { mutableStateOf(base.vibrationPattern) }
    var customTimings by remember(base.id, visible) { mutableStateOf(base.customVibrationTimings) }
    var snoozeMinutes by remember(base.id, visible) { mutableIntStateOf(base.snoozeMinutes) }
    var maxSnoozeCount by remember(base.id, visible) { mutableIntStateOf(base.maxSnoozeCount) }
    var missionType by remember(base.id, visible) { mutableStateOf(base.missionType) }
    var missionTargetCount by remember(base.id, visible) { mutableIntStateOf(base.missionTargetCount) }
    var missionDifficulty by remember(base.id, visible) { mutableStateOf(base.missionDifficulty) }
    var nfcTagUid by remember(base.id, visible) { mutableStateOf(base.nfcTagUid) }
    var nfcTagName by remember(base.id, visible) { mutableStateOf(base.nfcTagName) }
    var deadlineEnabled by remember(base.id, visible) { mutableStateOf(base.deadlineEnabled) }
    var deadlineOffsetMinutes by remember(base.id, visible) { mutableIntStateOf(base.deadlineOffsetMinutes) }
    var lastSampledBucket by remember(base.id, visible) { mutableIntStateOf(base.vibrationIntensity / 10) }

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

    Box(modifier = Modifier.fillMaxSize()) {
    GlassomSheet(
        visible = visible && initialAlarm != null,
        title = if (isNew) "새 알람 추가" else "알람 편집",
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
        }
    ) {
        // Cap the scrollable content so the sheet stays theme-window sized;
        // the fixed bottom action bar overlay adds its own height.
        Box(modifier = Modifier.heightIn(max = 520.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                    // 1. Borderless Hour : Minute Wheel + Tap-to-Type Input
                    LiquidHourMinutePicker(
                        hour = hour,
                        minute = minute,
                        onHourChange = { hour = it },
                        onMinuteChange = { minute = it }
                    )

                    SheetDivider()

                    // 2. Repeat Days: 7 circular 44dp pills in a single clean Row(SpaceBetween)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "요일 반복 · ${AlarmScheduleCalculator.formatRepeatSummary(repeatDays)}",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.ink
                        )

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
                    }

                    // 3. Official Pill Text Input (.xg-input-pill)
                    GlassomInputPill(
                        value = label,
                        onValueChange = { if (it.length <= 28) label = it },
                        placeholder = "알람 이름 (예: 기상, 출근 준비)",
                        onGlassSurface = false
                    )

                    // 3b. Alarm Group (none / existing group / new group by name)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "알람 그룹",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.ink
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

                    SheetDivider()

                    // 4. Wake-Up Mission (3×2 uniform grid, zero orphan wraps) & Deadline Mode
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "알람 해제 미션",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.ink
                        )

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
                    label = "데드라인 시각에만 미션",
                    subtitle = if (deadlineEnabled) {
                        "스누즈 후 $previewDeadlineClock 에 [${missionType.shortLabel}] 강제 실행"
                    } else {
                        "스누즈는 미션 없이 가능 · 최종 해제 시 [${missionType.shortLabel}] 실행"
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

        SheetDivider()

        // 5. Snooze & Max Snooze Count
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "다시 알림 (스누즈)",
                style = MaterialTheme.typography.titleMedium,
                color = palette.ink
            )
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

        SheetDivider()

        // 6. Alarm Sound + Built-in MP3 + Local Music + A–B Loop Range Slider
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassomRow(
                label = "알람 소리",
                subtitle = if (soundEnabled) soundTitle else "무음",
                trailing = {
                    GlassomSwitch(
                        checked = soundEnabled,
                        onCheckedChange = {
                            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                            soundEnabled = it
                        }
                    )
                }
            )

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

        SheetDivider()

        // 7. Alarm Vibration + Official GlassomSlider (Role.KNOB)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassomRow(
                label = "알람 진동",
                subtitle = if (vibrationEnabled) "${vibrationPattern.displayName} · ${vibrationIntensity}%" else "꺼짐",
                trailing = {
                    GlassomSwitch(
                        checked = vibrationEnabled,
                        onCheckedChange = {
                            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                            vibrationEnabled = it
                        }
                    )
                }
            )

            if (vibrationEnabled) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VibrationPattern.entries.forEach { pattern ->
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
                            modifier = Modifier.clip(CircleShape)
                        )
                    }
                    GlassomButton(
                        text = "직접 만들기",
                        onClick = { onRequestVibrationCustomizer(customTimings, vibrationIntensity) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = "커스텀 진동",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    )
                }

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

        SheetDivider()

                Spacer(modifier = Modifier.height(104.dp))
            }
        }
        }
        // Fixed bottom action bar: stays at the screen bottom while the sheet
        // content scrolls, so Test / Save are always tappable.
        AnimatedVisibility(
            visible = visible && initialAlarm != null,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(150)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .navigationBarsPadding()
                    .padding(bottom = 20.dp)
            ) {
                ScrollEdgeFade(height = 56.dp, atTop = false)
                Spacer(modifier = Modifier.height(10.dp))
                GlassomCard(
                    compact = true,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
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
                        text = "알람 저장",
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
        }
        }
    }
}

@Composable
private fun SheetDivider() {
    val palette = LocalGlassomPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(palette.border)
    )
}
