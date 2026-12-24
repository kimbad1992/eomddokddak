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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.liquidglass.timer.alarm.AlarmAudioUtils
import com.liquidglass.timer.alarm.AlarmItem
import com.liquidglass.timer.alarm.AlarmMediaHelper
import com.liquidglass.timer.alarm.AlarmMissionType
import com.liquidglass.timer.alarm.AlarmPreviewConfig
import com.liquidglass.timer.alarm.AlarmScheduleCalculator
import com.liquidglass.timer.alarm.BuiltInAlarmSound
import com.liquidglass.timer.alarm.MissionDifficulty
import com.liquidglass.timer.model.VibrationPattern
import com.liquidglass.timer.ui.theme.LiquidColors
import com.liquidglass.timer.ui.theme.LocalLiquidAccent
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@Composable
fun AlarmEditorDialog(
    initialAlarm: AlarmItem,
    isNew: Boolean,
    isPreviewing: Boolean,
    onTogglePreview: (AlarmPreviewConfig) -> Unit,
    onStopPreview: () -> Unit,
    onStrengthSample: (Int) -> Unit,
    onLiveTouchStart: (Int) -> Unit,
    onLiveTouchEnd: () -> Unit,
    onPlayCustomPreview: (List<Long>, Int) -> Unit,
    onSave: (AlarmItem) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalLiquidAccent.current
    val context = LocalContext.current
    val view = LocalView.current

    var hour by remember(initialAlarm.id) { mutableIntStateOf(initialAlarm.hour) }
    var minute by remember(initialAlarm.id) { mutableIntStateOf(initialAlarm.minute) }
    var label by remember(initialAlarm.id) { mutableStateOf(initialAlarm.label) }
    var repeatDays by remember(initialAlarm.id) { mutableStateOf(initialAlarm.repeatDays) }
    var soundEnabled by remember(initialAlarm.id) { mutableStateOf(initialAlarm.soundEnabled) }
    var soundUri by remember(initialAlarm.id) { mutableStateOf(initialAlarm.soundUri) }
    var soundTitle by remember(initialAlarm.id) { mutableStateOf(initialAlarm.soundTitle) }
    var soundStartMs by remember(initialAlarm.id) { mutableLongStateOf(initialAlarm.soundStartMs) }
    var soundEndMs by remember(initialAlarm.id) { mutableLongStateOf(initialAlarm.soundEndMs) }
    var audioDurationMs by remember(initialAlarm.id) { mutableLongStateOf(0L) }
    var isImportingAudio by remember { mutableStateOf(false) }
    var audioImportError by remember { mutableStateOf<String?>(null) }
    var vibrationEnabled by remember(initialAlarm.id) { mutableStateOf(initialAlarm.vibrationEnabled) }
    var vibrationIntensity by remember(initialAlarm.id) { mutableIntStateOf(initialAlarm.vibrationIntensity) }
    var vibrationPattern by remember(initialAlarm.id) { mutableStateOf(initialAlarm.vibrationPattern) }
    var customTimings by remember(initialAlarm.id) { mutableStateOf(initialAlarm.customVibrationTimings) }
    var snoozeMinutes by remember(initialAlarm.id) { mutableIntStateOf(initialAlarm.snoozeMinutes) }
    var maxSnoozeCount by remember(initialAlarm.id) { mutableIntStateOf(initialAlarm.maxSnoozeCount) }

    // Mission & Deadline state
    var missionType by remember(initialAlarm.id) { mutableStateOf(initialAlarm.missionType) }
    var missionTargetCount by remember(initialAlarm.id) { mutableIntStateOf(initialAlarm.missionTargetCount) }
    var missionDifficulty by remember(initialAlarm.id) { mutableStateOf(initialAlarm.missionDifficulty) }
    var nfcTagUid by remember(initialAlarm.id) { mutableStateOf(initialAlarm.nfcTagUid) }
    var nfcTagName by remember(initialAlarm.id) { mutableStateOf(initialAlarm.nfcTagName) }
    var deadlineEnabled by remember(initialAlarm.id) { mutableStateOf(initialAlarm.deadlineEnabled) }
    var deadlineOffsetMinutes by remember(initialAlarm.id) { mutableIntStateOf(initialAlarm.deadlineOffsetMinutes) }

    var showCustomVibDialog by remember { mutableStateOf(false) }
    var showNfcRegisterDialog by remember { mutableStateOf(false) }
    var lastSampledBucket by remember { mutableIntStateOf(initialAlarm.vibrationIntensity / 10) }

    val coroutineScope = rememberCoroutineScope()

    val activityRecognitionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* Accelerometer fallback handles denied state gracefully */ }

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

    LaunchedEffect(soundEnabled, soundUri) {
        if (soundEnabled) {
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

    DisposableEffect(Unit) {
        onDispose {
            onStopPreview()
        }
    }

    val previewDeadlineClock = remember(hour, minute, deadlineOffsetMinutes) {
        initialAlarm.copy(
            hour = hour,
            minute = minute,
            deadlineOffsetMinutes = deadlineOffsetMinutes
        ).formattedDeadlineClock
    }

    Dialog(
        onDismissRequest = {
            onStopPreview()
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 780.dp)
                    .clip(RoundedCornerShape(30.dp))
                    .background(
                        if (accent.isLight) accent.cardGlassTop.copy(alpha = 0.97f)
                        else accent.canvasTop.copy(alpha = 0.96f)
                    )
            ) {
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 30.dp,
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Header
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isNew) "새 알람 추가" else "알람 편집",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = accent.textPrimary
                            )

                            LiquidGlassButton(
                                onClick = {
                                    onStopPreview()
                                    onDismiss()
                                },
                                modifier = Modifier.size(36.dp),
                                cornerRadius = 18.dp,
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "닫기",
                                    tint = accent.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Scrollable Form Body
                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // Hour : Minute Circular Wheel Picker
                            LiquidHourMinutePicker(
                                hour = hour,
                                minute = minute,
                                onHourChange = { hour = it },
                                onMinuteChange = { minute = it }
                            )

                            // Repeat Days Section
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "요일 반복 · ${AlarmScheduleCalculator.formatRepeatSummary(repeatDays)}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = accent.textPrimary
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        QuickRepeatChip("평일", repeatDays == AlarmItem.WEEKDAYS) {
                                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                            repeatDays = if (repeatDays == AlarmItem.WEEKDAYS) emptySet() else AlarmItem.WEEKDAYS
                                        }
                                        QuickRepeatChip("주말", repeatDays == AlarmItem.WEEKEND) {
                                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                            repeatDays = if (repeatDays == AlarmItem.WEEKEND) emptySet() else AlarmItem.WEEKEND
                                        }
                                        QuickRepeatChip("매일", repeatDays == AlarmItem.EVERY_DAY) {
                                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                            repeatDays = if (repeatDays == AlarmItem.EVERY_DAY) emptySet() else AlarmItem.EVERY_DAY
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    AlarmScheduleCalculator.allIsoDays().forEach { isoDay ->
                                        val selected = isoDay in repeatDays
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CircleShape)
                                                .background(if (selected) accent.primary else accent.cardGlassTop)
                                                .border(
                                                    width = 1.dp,
                                                    color = if (selected) accent.primary else accent.cardRimTint,
                                                    shape = CircleShape
                                                )
                                                .clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null
                                                ) {
                                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                    repeatDays = if (selected) repeatDays - isoDay else repeatDays + isoDay
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = AlarmScheduleCalculator.dayShortLabel(isoDay),
                                                style = MaterialTheme.typography.labelLarge.copy(
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                ),
                                                color = if (selected) accent.onPrimary else accent.textSecondary
                                            )
                                        }
                                    }
                                }
                            }

                            // Label Input
                            OutlinedTextField(
                                value = label,
                                onValueChange = { if (it.length <= 28) label = it },
                                singleLine = true,
                                placeholder = {
                                    Text(
                                        text = "알람 이름 (예: 기상, 출근 준비)",
                                        color = accent.textMuted,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                },
                                shape = RoundedCornerShape(18.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = accent.textPrimary,
                                    unfocusedTextColor = accent.textPrimary,
                                    focusedBorderColor = accent.primary,
                                    unfocusedBorderColor = accent.cardRimTint,
                                    cursorColor = accent.primary,
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )

                            // Wake-Up Mission & Deadline Card
                            LiquidGlassSurface(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 20.dp,
                                contentPadding = PaddingValues(14.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Rounded.Flag,
                                            contentDescription = "기상 미션",
                                            tint = accent.primary,
                                            modifier = Modifier.size(19.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "알람 해제 미션",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = accent.textPrimary
                                        )
                                    }

                                    // 2 rows x 3 cols Mission Type Picker
                                    val missionRows = AlarmMissionType.entries.chunked(3)
                                    missionRows.forEach { rowTypes ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            rowTypes.forEach { type ->
                                                val selected = missionType == type
                                                LiquidGlassButton(
                                                    onClick = {
                                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                        missionType = type
                                                        if (type == AlarmMissionType.WALK_STEPS) {
                                                            if (missionTargetCount !in AlarmItem.WALK_STEP_OPTIONS) {
                                                                missionTargetCount = 20
                                                            }
                                                            val granted = ContextCompat.checkSelfPermission(
                                                                context,
                                                                Manifest.permission.ACTIVITY_RECOGNITION
                                                            ) == PackageManager.PERMISSION_GRANTED
                                                            if (!granted) {
                                                                activityRecognitionLauncher.launch(
                                                                    Manifest.permission.ACTIVITY_RECOGNITION
                                                                )
                                                            }
                                                        } else if (type == AlarmMissionType.SHAKE) {
                                                            if (missionTargetCount !in AlarmItem.SHAKE_COUNT_OPTIONS) {
                                                                missionTargetCount = 30
                                                            }
                                                        }
                                                    },
                                                    modifier = Modifier.weight(1f),
                                                    cornerRadius = 13.dp,
                                                    accentColor = accent.primary,
                                                    isActive = selected,
                                                    luminousFill = selected,
                                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                                                ) {
                                                    Text(
                                                        text = type.shortLabel,
                                                        style = MaterialTheme.typography.labelMedium.copy(
                                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                        ),
                                                        color = if (selected) accent.onPrimary else accent.textSecondary,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Contextual Mission Sub-Options
                                    when (missionType) {
                                        AlarmMissionType.NFC -> {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(accent.primary.copy(alpha = 0.10f))
                                                    .clickable { showNfcRegisterDialog = true }
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Nfc,
                                                        contentDescription = null,
                                                        tint = accent.primary,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Text(
                                                        text = if (nfcTagUid.isNullOrBlank()) {
                                                            "아무 NFC 태그 허용 (탭해 특정 태그 등록)"
                                                        } else {
                                                            "등록 태그: ${nfcTagName.ifBlank { nfcTagUid }}"
                                                        },
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = accent.textPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Icon(
                                                    imageVector = Icons.Rounded.ChevronRight,
                                                    contentDescription = "태그 등록",
                                                    tint = accent.textSecondary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }

                                        AlarmMissionType.WALK_STEPS -> {
                                            Text(
                                                text = "목표 걸음 수",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = accent.textSecondary
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                AlarmItem.WALK_STEP_OPTIONS.forEach { count ->
                                                    val selected = missionTargetCount == count
                                                    LiquidGlassButton(
                                                        onClick = { missionTargetCount = count },
                                                        modifier = Modifier.weight(1f),
                                                        cornerRadius = 12.dp,
                                                        accentColor = accent.primary,
                                                        isActive = selected,
                                                        luminousFill = selected,
                                                        contentPadding = PaddingValues(vertical = 7.dp)
                                                    ) {
                                                        Text(
                                                            text = "${count}걸음",
                                                            style = MaterialTheme.typography.labelMedium.copy(
                                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                            ),
                                                            color = if (selected) accent.onPrimary else accent.textSecondary
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        AlarmMissionType.SHAKE -> {
                                            Text(
                                                text = "목표 흔들기 횟수",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = accent.textSecondary
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                AlarmItem.SHAKE_COUNT_OPTIONS.forEach { count ->
                                                    val selected = missionTargetCount == count
                                                    LiquidGlassButton(
                                                        onClick = { missionTargetCount = count },
                                                        modifier = Modifier.weight(1f),
                                                        cornerRadius = 12.dp,
                                                        accentColor = accent.primary,
                                                        isActive = selected,
                                                        luminousFill = selected,
                                                        contentPadding = PaddingValues(vertical = 7.dp)
                                                    ) {
                                                        Text(
                                                            text = "${count}회",
                                                            style = MaterialTheme.typography.labelMedium.copy(
                                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                            ),
                                                            color = if (selected) accent.onPrimary else accent.textSecondary
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        AlarmMissionType.MATH, AlarmMissionType.MEMORY -> {
                                            Text(
                                                text = "난이도",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = accent.textSecondary
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                MissionDifficulty.entries.forEach { diff ->
                                                    val selected = missionDifficulty == diff
                                                    LiquidGlassButton(
                                                        onClick = { missionDifficulty = diff },
                                                        modifier = Modifier.weight(1f),
                                                        cornerRadius = 12.dp,
                                                        accentColor = accent.primary,
                                                        isActive = selected,
                                                        luminousFill = selected,
                                                        contentPadding = PaddingValues(vertical = 7.dp)
                                                    ) {
                                                        Text(
                                                            text = diff.displayName,
                                                            style = MaterialTheme.typography.labelMedium.copy(
                                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                            ),
                                                            color = if (selected) accent.onPrimary else accent.textSecondary
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        AlarmMissionType.SLIDE -> Unit
                                    }

                                    // Deadline Trigger Toggle (when any mission != SLIDE is selected)
                                    if (missionType.requiresMissionUi) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Timer,
                                                    contentDescription = "데드라인",
                                                    tint = if (deadlineEnabled) accent.primary else accent.textMuted,
                                                    modifier = Modifier.size(17.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "데드라인 시각에만 미션",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = accent.textPrimary
                                                )
                                            }
                                            LiquidGlassButton(
                                                onClick = {
                                                    view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                                    deadlineEnabled = !deadlineEnabled
                                                },
                                                cornerRadius = 50.dp,
                                                accentColor = accent.primary,
                                                isActive = deadlineEnabled,
                                                luminousFill = deadlineEnabled,
                                                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 5.dp)
                                            ) {
                                                Text(
                                                    text = if (deadlineEnabled) "켜짐" else "꺼짐",
                                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                    color = if (deadlineEnabled) accent.onPrimary else accent.textMuted
                                                )
                                            }
                                        }

                                        if (deadlineEnabled) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                AlarmItem.DEADLINE_OFFSET_OPTIONS.forEach { offset ->
                                                    val selected = deadlineOffsetMinutes == offset
                                                    LiquidGlassButton(
                                                        onClick = { deadlineOffsetMinutes = offset },
                                                        modifier = Modifier.weight(1f),
                                                        cornerRadius = 12.dp,
                                                        accentColor = accent.primary,
                                                        isActive = selected,
                                                        luminousFill = selected,
                                                        contentPadding = PaddingValues(vertical = 7.dp)
                                                    ) {
                                                        Text(
                                                            text = "+${offset}분",
                                                            style = MaterialTheme.typography.labelMedium.copy(
                                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                            ),
                                                            color = if (selected) accent.onPrimary else accent.textSecondary
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                text = "스누즈 중에는 미션 없음 · $previewDeadlineClock 데드라인 도달 시 [${missionType.shortLabel}] 미션 강제 실행 (스누즈 불가)",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = accent.primary
                                            )
                                        } else {
                                            Text(
                                                text = "스누즈는 미션 없이 가능 · 최종 알람 해제 시 [${missionType.shortLabel}] 미션 실행",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = accent.textMuted
                                            )
                                        }
                                    }
                                }
                            }

                            // Snooze Interval & Snooze Count Limit
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "다시 알림 (스누즈)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = accent.textPrimary
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    AlarmItem.SNOOZE_OPTIONS.forEach { mins ->
                                        val selected = snoozeMinutes == mins
                                        LiquidGlassButton(
                                            onClick = {
                                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                snoozeMinutes = mins
                                            },
                                            modifier = Modifier.weight(1f),
                                            cornerRadius = 14.dp,
                                            accentColor = accent.primary,
                                            isActive = selected,
                                            luminousFill = selected,
                                            contentPadding = PaddingValues(vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = if (mins == 0) "끄기" else "${mins}분",
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                ),
                                                color = if (selected) accent.onPrimary else accent.textSecondary
                                            )
                                        }
                                    }
                                }

                                if (snoozeMinutes > 0) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "횟수 제한",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = accent.textSecondary,
                                            modifier = Modifier.padding(end = 4.dp)
                                        )
                                        AlarmItem.MAX_SNOOZE_OPTIONS.forEach { limit ->
                                            val selected = maxSnoozeCount == limit
                                            LiquidGlassButton(
                                                onClick = {
                                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                    maxSnoozeCount = limit
                                                },
                                                modifier = Modifier.weight(1f),
                                                cornerRadius = 12.dp,
                                                accentColor = accent.primary,
                                                isActive = selected,
                                                luminousFill = selected,
                                                contentPadding = PaddingValues(vertical = 6.dp)
                                            ) {
                                                Text(
                                                    text = if (limit == 0) "무제한" else "${limit}회",
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                    ),
                                                    color = if (selected) accent.onPrimary else accent.textSecondary
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Sound Configuration Card
                            LiquidGlassSurface(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 20.dp,
                                contentPadding = PaddingValues(14.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = if (soundEnabled) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                                                contentDescription = "알람 소리",
                                                tint = if (soundEnabled) accent.primary else accent.textMuted,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "알람 소리",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = accent.textPrimary
                                            )
                                        }

                                        LiquidGlassButton(
                                            onClick = {
                                                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                                soundEnabled = !soundEnabled
                                                if (soundEnabled && soundTitle == "무음") {
                                                    soundTitle = AlarmItem.DEFAULT_SOUND_TITLE
                                                }
                                            },
                                            cornerRadius = 50.dp,
                                            accentColor = accent.primary,
                                            isActive = soundEnabled,
                                            luminousFill = soundEnabled,
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = if (soundEnabled) "켜짐" else "꺼짐",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                color = if (soundEnabled) accent.onPrimary else accent.textMuted
                                            )
                                        }
                                    }

                                    if (soundEnabled) {
                                        val selectedBuiltIn = BuiltInAlarmSound.fromUri(soundUri)
                                        val isSystemRingtoneSelected = selectedBuiltIn == null &&
                                            !AlarmMediaHelper.isCustomLocalMedia(soundUri)

                                        // Built-in default sounds + System ringtone quick picker
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            BuiltInAlarmSound.entries.forEach { preset ->
                                                val selected = selectedBuiltIn == preset
                                                LiquidGlassButton(
                                                    onClick = {
                                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                        onStopPreview()
                                                        soundUri = preset.uriString
                                                        soundTitle = preset.displayName
                                                        soundStartMs = 0L
                                                        soundEndMs = 0L
                                                        audioImportError = null
                                                    },
                                                    modifier = Modifier.weight(1f),
                                                    cornerRadius = 12.dp,
                                                    accentColor = accent.primary,
                                                    isActive = selected,
                                                    luminousFill = selected,
                                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 7.dp)
                                                ) {
                                                    Text(
                                                        text = preset.displayName,
                                                        style = MaterialTheme.typography.labelMedium.copy(
                                                            fontSize = 11.5.sp,
                                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                        ),
                                                        color = if (selected) accent.onPrimary else accent.textSecondary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }

                                            LiquidGlassButton(
                                                onClick = {
                                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                    val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                                                        putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                                                        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                                        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                                        putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "시스템 알람음 선택")
                                                        val currentUri = if (isSystemRingtoneSelected && !soundUri.isNullOrBlank()) {
                                                            runCatching { Uri.parse(soundUri) }.getOrNull()
                                                        } else {
                                                            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                                                        }
                                                        putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, currentUri)
                                                    }
                                                    ringtonePickerLauncher.launch(intent)
                                                },
                                                modifier = Modifier.weight(1f),
                                                cornerRadius = 12.dp,
                                                accentColor = accent.primary,
                                                isActive = isSystemRingtoneSelected,
                                                luminousFill = isSystemRingtoneSelected,
                                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 7.dp)
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.NotificationsActive,
                                                        contentDescription = null,
                                                        tint = if (isSystemRingtoneSelected) accent.onPrimary else accent.textSecondary,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(3.dp))
                                                    Text(
                                                        text = "시스템음",
                                                        style = MaterialTheme.typography.labelMedium.copy(
                                                            fontSize = 11.5.sp,
                                                            fontWeight = if (isSystemRingtoneSelected) FontWeight.Bold else FontWeight.Medium
                                                        ),
                                                        color = if (isSystemRingtoneSelected) accent.onPrimary else accent.textSecondary,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }

                                        // Selected Track Banner + Local Media ("내 음악") Picker
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(accent.primary.copy(alpha = 0.08f))
                                                .padding(horizontal = 11.dp, vertical = 9.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.MusicNote,
                                                    contentDescription = null,
                                                    tint = accent.primary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(7.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = if (isImportingAudio) "음악 불러오는 중..." else soundTitle,
                                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                        color = accent.textPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    if (audioDurationMs > 0L) {
                                                        val (cs, ce) = AlarmAudioUtils.clampClipRange(
                                                            soundStartMs,
                                                            soundEndMs,
                                                            audioDurationMs
                                                        )
                                                        val trimmed = AlarmAudioUtils.isClipTrimmed(
                                                            soundStartMs,
                                                            soundEndMs,
                                                            audioDurationMs
                                                        )
                                                        Text(
                                                            text = if (trimmed) {
                                                                "선택 구간 ${AlarmAudioUtils.formatMediaTime(cs)}~${AlarmAudioUtils.formatMediaTime(ce)} 무한 반복"
                                                            } else {
                                                                "전체 ${AlarmAudioUtils.formatMediaTime(audioDurationMs)} · 알람 끄기 전까지 반복"
                                                            },
                                                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                                                            color = if (trimmed) accent.primary else accent.textSecondary,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }

                                            Spacer(modifier = Modifier.width(8.dp))

                                            LiquidGlassButton(
                                                onClick = {
                                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                    audioDocumentLauncher.launch(arrayOf("audio/*"))
                                                },
                                                enabled = !isImportingAudio,
                                                cornerRadius = 50.dp,
                                                accentColor = accent.primary,
                                                isActive = AlarmMediaHelper.isCustomLocalMedia(soundUri),
                                                luminousFill = AlarmMediaHelper.isCustomLocalMedia(soundUri),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.LibraryMusic,
                                                        contentDescription = "내 음악 선택",
                                                        tint = if (AlarmMediaHelper.isCustomLocalMedia(soundUri)) accent.onPrimary else accent.textPrimary,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(
                                                        text = "내 음악",
                                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                        color = if (AlarmMediaHelper.isCustomLocalMedia(soundUri)) accent.onPrimary else accent.textPrimary,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            }
                                        }

                                        audioImportError?.let { err ->
                                            Text(
                                                text = err,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = LiquidColors.AlarmCoral
                                            )
                                        }

                                        // A-B Segment Loop Trimmer (for local music & multi-second tracks)
                                        if (audioDurationMs >= 2_000L) {
                                            val (clampedStart, clampedEnd) = AlarmAudioUtils.clampClipRange(
                                                soundStartMs,
                                                soundEndMs,
                                                audioDurationMs
                                            )
                                            val isTrimmed = AlarmAudioUtils.isClipTrimmed(
                                                soundStartMs,
                                                soundEndMs,
                                                audioDurationMs
                                            )
                                            val spanSec = ((clampedEnd - clampedStart).coerceAtLeast(1_000L) / 1_000L)

                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(accent.cardGlassTop.copy(alpha = 0.55f))
                                                    .padding(horizontal = 11.dp, vertical = 9.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = "반복 구간 선택 (${spanSec}초 반복)",
                                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                        color = accent.textPrimary
                                                    )
                                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        if (isTrimmed) {
                                                            LiquidGlassButton(
                                                                onClick = {
                                                                    soundStartMs = 0L
                                                                    soundEndMs = 0L
                                                                },
                                                                cornerRadius = 50.dp,
                                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 3.dp)
                                                            ) {
                                                                Text(
                                                                    text = "전체",
                                                                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                                                                    color = accent.textSecondary
                                                                )
                                                            }
                                                        }
                                                        LiquidGlassButton(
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
                                                            cornerRadius = 50.dp,
                                                            accentColor = accent.primary,
                                                            isActive = isPreviewing,
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 3.dp)
                                                        ) {
                                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                                Icon(
                                                                    imageVector = if (isPreviewing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                                                    contentDescription = "구간 미리듣기",
                                                                    tint = if (isPreviewing) accent.primary else accent.textPrimary,
                                                                    modifier = Modifier.size(13.dp)
                                                                )
                                                                Spacer(modifier = Modifier.width(2.dp))
                                                                Text(
                                                                    text = if (isPreviewing) "중지" else "구간 듣기",
                                                                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                                                                    color = accent.textPrimary
                                                                )
                                                            }
                                                        }
                                                    }
                                                }

                                                RangeSlider(
                                                    value = clampedStart.toFloat()..clampedEnd.toFloat(),
                                                    onValueChange = { range ->
                                                        val rawStart = range.start.roundToLong()
                                                        val rawEnd = range.endInclusive.roundToLong()
                                                        val (ns, ne) = AlarmAudioUtils.clampClipRange(
                                                            rawStart,
                                                            rawEnd,
                                                            audioDurationMs
                                                        )
                                                        soundStartMs = ns
                                                        soundEndMs = if (ne >= audioDurationMs - 200L) 0L else ne
                                                    },
                                                    valueRange = 0f..audioDurationMs.toFloat(),
                                                    colors = SliderDefaults.colors(
                                                        thumbColor = if (accent.isLight) accent.primary else Color.White,
                                                        activeTrackColor = accent.primary,
                                                        inactiveTrackColor = (if (accent.isLight) Color.Black else Color.White).copy(alpha = 0.14f)
                                                    ),
                                                    modifier = Modifier.fillMaxWidth()
                                                )

                                                // Fine ±1s controls for exact chorus start/end beat
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        ClipStepChip("-1s") {
                                                            val next = (clampedStart - 1_000L).coerceAtLeast(0L)
                                                            soundStartMs = next
                                                        }
                                                        Text(
                                                            text = AlarmAudioUtils.formatMediaTime(clampedStart),
                                                            style = MaterialTheme.typography.labelMedium.copy(
                                                                fontFeatureSettings = "tnum",
                                                                fontWeight = FontWeight.SemiBold
                                                            ),
                                                            color = accent.primary
                                                        )
                                                        ClipStepChip("+1s") {
                                                            val maxS = (clampedEnd - 1_000L).coerceAtLeast(0L)
                                                            soundStartMs = (clampedStart + 1_000L).coerceAtMost(maxS)
                                                        }
                                                    }

                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        ClipStepChip("-1s") {
                                                            val minE = (clampedStart + 1_000L).coerceAtMost(audioDurationMs)
                                                            val next = (clampedEnd - 1_000L).coerceAtLeast(minE)
                                                            soundEndMs = if (next >= audioDurationMs - 200L) 0L else next
                                                        }
                                                        Text(
                                                            text = AlarmAudioUtils.formatMediaTime(clampedEnd),
                                                            style = MaterialTheme.typography.labelMedium.copy(
                                                                fontFeatureSettings = "tnum",
                                                                fontWeight = FontWeight.SemiBold
                                                            ),
                                                            color = accent.primary
                                                        )
                                                        ClipStepChip("+1s") {
                                                            val next = (clampedEnd + 1_000L).coerceAtMost(audioDurationMs)
                                                            soundEndMs = if (next >= audioDurationMs - 200L) 0L else next
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Vibration Configuration Card
                            LiquidGlassSurface(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 20.dp,
                                contentPadding = PaddingValues(14.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = if (vibrationEnabled) Icons.Rounded.Vibration else Icons.Rounded.NotificationsOff,
                                                contentDescription = "알람 진동",
                                                tint = if (vibrationEnabled) accent.primary else accent.textMuted,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "알람 진동",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = accent.textPrimary
                                            )
                                        }

                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            if (vibrationEnabled) {
                                                LiquidGlassButton(
                                                    onClick = { showCustomVibDialog = true },
                                                    cornerRadius = 50.dp,
                                                    accentColor = accent.primary,
                                                    isActive = vibrationPattern == VibrationPattern.CUSTOM,
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                                ) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Edit,
                                                            contentDescription = "커스텀 진동",
                                                            tint = accent.textPrimary,
                                                            modifier = Modifier.size(13.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text(
                                                            text = "만들기",
                                                            style = MaterialTheme.typography.labelMedium,
                                                            color = accent.textPrimary
                                                        )
                                                    }
                                                }
                                            }

                                            LiquidGlassButton(
                                                onClick = {
                                                    view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                                    vibrationEnabled = !vibrationEnabled
                                                },
                                                cornerRadius = 50.dp,
                                                accentColor = accent.primary,
                                                isActive = vibrationEnabled,
                                                luminousFill = vibrationEnabled,
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                            ) {
                                                Text(
                                                    text = if (vibrationEnabled) "켜짐" else "꺼짐",
                                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                    color = if (vibrationEnabled) accent.onPrimary else accent.textMuted
                                                )
                                            }
                                        }
                                    }

                                    if (vibrationEnabled) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            VibrationPattern.entries.forEach { pattern ->
                                                val selected = vibrationPattern == pattern
                                                LiquidGlassButton(
                                                    onClick = {
                                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                        if (pattern == VibrationPattern.CUSTOM && vibrationPattern == VibrationPattern.CUSTOM) {
                                                            showCustomVibDialog = true
                                                        } else {
                                                            vibrationPattern = pattern
                                                        }
                                                    },
                                                    modifier = Modifier.weight(1f),
                                                    cornerRadius = 12.dp,
                                                    accentColor = accent.primary,
                                                    isActive = selected,
                                                    luminousFill = selected,
                                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 7.dp)
                                                ) {
                                                    Text(
                                                        text = pattern.displayName,
                                                        style = MaterialTheme.typography.labelMedium.copy(
                                                            fontSize = 11.sp,
                                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                        ),
                                                        color = if (selected) accent.onPrimary else accent.textSecondary,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "진동 세기",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = accent.textSecondary
                                            )
                                            Text(
                                                text = "${vibrationIntensity}%",
                                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                                color = accent.primary
                                            )
                                        }

                                        Slider(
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
                                            onValueChangeFinished = {
                                                onStrengthSample(vibrationIntensity)
                                            },
                                            valueRange = 10f..100f,
                                            steps = 17,
                                            colors = SliderDefaults.colors(
                                                thumbColor = if (accent.isLight) accent.primary else Color.White,
                                                activeTrackColor = accent.primary,
                                                inactiveTrackColor = (if (accent.isLight) Color.Black else Color.White).copy(alpha = 0.14f),
                                                activeTickColor = Color.Transparent,
                                                inactiveTickColor = (if (accent.isLight) Color.Black else Color.White).copy(alpha = 0.14f)
                                            ),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Bottom Action Bar: Preview + Save
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LiquidGlassButton(
                                onClick = {
                                    val trimmed = AlarmAudioUtils.isClipTrimmed(soundStartMs, soundEndMs, audioDurationMs)
                                    val (cs, ce) = if (trimmed) {
                                        AlarmAudioUtils.clampClipRange(soundStartMs, soundEndMs, audioDurationMs)
                                    } else {
                                        0L to 0L
                                    }
                                    onTogglePreview(
                                        AlarmPreviewConfig(
                                            soundEnabled = soundEnabled,
                                            soundUri = soundUri,
                                            soundStartMs = cs,
                                            soundEndMs = if (ce >= audioDurationMs) 0L else ce,
                                            vibrationEnabled = vibrationEnabled,
                                            vibrationIntensity = vibrationIntensity,
                                            vibrationPattern = vibrationPattern,
                                            customTimings = customTimings
                                        )
                                    )
                                },
                                enabled = soundEnabled || vibrationEnabled,
                                modifier = Modifier
                                    .weight(0.9f)
                                    .height(50.dp),
                                cornerRadius = 25.dp,
                                accentColor = accent.primary,
                                isActive = isPreviewing,
                                contentPadding = PaddingValues(horizontal = 12.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = if (isPreviewing) Icons.Rounded.Stop else Icons.Rounded.GraphicEq,
                                        contentDescription = "미리듣기",
                                        tint = if (isPreviewing) accent.primary else accent.textPrimary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isPreviewing) "중지" else "테스트",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = accent.textPrimary
                                    )
                                }
                            }

                            LiquidGlassButton(
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                    onStopPreview()
                                    val trimmed = AlarmAudioUtils.isClipTrimmed(soundStartMs, soundEndMs, audioDurationMs)
                                    val (saveStart, saveEnd) = if (trimmed) {
                                        val (cs, ce) = AlarmAudioUtils.clampClipRange(soundStartMs, soundEndMs, audioDurationMs)
                                        cs to (if (ce >= audioDurationMs - 200L) 0L else ce)
                                    } else {
                                        0L to 0L
                                    }
                                    onSave(
                                        initialAlarm.copy(
                                            hour = hour,
                                            minute = minute,
                                            label = label.trim(),
                                            enabled = true,
                                            repeatDays = repeatDays,
                                            soundEnabled = soundEnabled,
                                            soundUri = soundUri,
                                            soundTitle = soundTitle,
                                            soundStartMs = saveStart,
                                            soundEndMs = saveEnd,
                                            vibrationEnabled = vibrationEnabled,
                                            vibrationIntensity = vibrationIntensity,
                                            vibrationPattern = vibrationPattern,
                                            customVibrationTimings = customTimings,
                                            snoozeMinutes = snoozeMinutes,
                                            maxSnoozeCount = maxSnoozeCount,
                                            deadlineEnabled = deadlineEnabled && missionType.requiresMissionUi,
                                            deadlineOffsetMinutes = deadlineOffsetMinutes,
                                            missionType = missionType,
                                            missionTargetCount = missionTargetCount,
                                            missionDifficulty = missionDifficulty,
                                            nfcTagUid = nfcTagUid,
                                            nfcTagName = nfcTagName
                                        )
                                    )
                                },
                                modifier = Modifier
                                    .weight(1.3f)
                                    .height(50.dp),
                                cornerRadius = 25.dp,
                                accentColor = accent.primary,
                                isActive = true,
                                luminousFill = true
                            ) {
                                Text(
                                    text = "알람 저장",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = accent.onPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCustomVibDialog) {
        VibrationCustomizerDialog(
            initialTimings = customTimings,
            intensityPercent = vibrationIntensity,
            onLiveTouchStart = { onLiveTouchStart(vibrationIntensity) },
            onLiveTouchEnd = onLiveTouchEnd,
            onPlayCustom = { recorded -> onPlayCustomPreview(recorded, vibrationIntensity) },
            onSave = { recorded ->
                customTimings = recorded
                vibrationPattern = VibrationPattern.CUSTOM
                vibrationEnabled = true
                showCustomVibDialog = false
            },
            onDismiss = { showCustomVibDialog = false }
        )
    }

    if (showNfcRegisterDialog) {
        NfcTagRegisterDialog(
            initialUid = nfcTagUid,
            initialName = nfcTagName,
            onSave = { uid, name ->
                nfcTagUid = uid
                nfcTagName = name
                showNfcRegisterDialog = false
            },
            onDismiss = { showNfcRegisterDialog = false }
        )
    }
}

@Composable
private fun ClipStepChip(
    label: String,
    onClick: () -> Unit
) {
    val accent = LocalLiquidAccent.current
    LiquidGlassButton(
        onClick = onClick,
        cornerRadius = 10.dp,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.5.sp),
            color = accent.textSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun QuickRepeatChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val accent = LocalLiquidAccent.current
    LiquidGlassButton(
        onClick = onClick,
        cornerRadius = 50.dp,
        accentColor = accent.primary,
        isActive = selected,
        luminousFill = selected,
        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            ),
            color = if (selected) accent.onPrimary else accent.textSecondary
        )
    }
}
