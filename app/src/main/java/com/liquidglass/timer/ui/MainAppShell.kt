package com.liquidglass.timer.ui

import android.content.Intent
import android.util.Log
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import com.liquidglass.timer.alarm.PauseEdit
import com.liquidglass.timer.alarm.outsideQueue
import com.liquidglass.timer.alarm.PauseTarget
import com.liquidglass.timer.alarm.duplicateDraft
import com.liquidglass.timer.ui.components.PauseMenu
import com.liquidglass.timer.ui.components.PauseCalendarSheet
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.timer.alarm.ActiveRingingAlarm
import com.liquidglass.timer.alarm.AlarmItem
import com.liquidglass.timer.alarm.AlarmLogCalculator
import com.liquidglass.timer.alarm.AlarmLogEntry
import com.liquidglass.timer.alarm.AlarmPermissionStatus
import com.liquidglass.timer.alarm.AlarmPreviewConfig
import com.liquidglass.timer.alarm.AlarmRingingActivity
import com.liquidglass.timer.alarm.AlarmUndoToastState
import com.liquidglass.timer.alarm.RestoredAlarmFocus
import com.liquidglass.timer.alarm.SavedAlarmSound
import com.liquidglass.timer.alarm.SavedNfcTag
import com.liquidglass.timer.model.LiquidThemePalette
import com.liquidglass.timer.model.TimerUiState
import com.liquidglass.timer.model.VibrationPattern
import com.liquidglass.timer.ui.components.AlarmEditorSheet
import com.liquidglass.timer.ui.components.AlarmWakeLogSheet
import com.liquidglass.timer.ui.components.AppSettingsAndUpdateSheet
import com.liquidglass.timer.ui.components.GlassomStatusToast
import com.liquidglass.timer.ui.components.GlassomUndoDeleteToast
import com.liquidglass.timer.ui.components.NfcTagManagerSheet
import com.liquidglass.timer.ui.components.NfcTagRegisterSheet
import com.liquidglass.timer.ui.components.SummaryRow
import com.liquidglass.timer.ui.components.ThemeChoices
import com.liquidglass.timer.ui.components.VibrationCustomizerSheet
import com.liquidglass.timer.ui.theme.rememberThemeWallpaper
import com.liquidglass.timer.ui.theme.toGlassomThemeSpec
import com.liquidglass.timer.update.GitHubReleaseInfo
import com.liquidglass.timer.update.UpdatePhase
import com.liquidglass.timer.update.UpdateUiState
import com.liquidglass.timer.viewmodel.WearableTestUiState
import dev.glassomui.GlassStyle
import dev.glassomui.GlassomBackdrop
import dev.glassomui.GlassomButton
import dev.glassomui.GlassomButtonVariant
import dev.glassomui.GlassomChoicePill
import dev.glassomui.GlassomIconButton
import dev.glassomui.GlassomPillNav
import dev.glassomui.GlassomSegment
import dev.glassomui.GlassomSheet
import dev.glassomui.GlassomSlider
import dev.glassomui.GlassomTokens
import dev.glassomui.GlassomTopBar
import dev.glassomui.LocalGlassomBackdrop
import dev.glassomui.LocalGlassomPalette
import kotlin.math.roundToInt

enum class AppTab(val label: String) {
    TIMER("타이머"),
    ALARM("알람")
}

private enum class CustomizerTarget { TIMER, ALARM }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainAppShell(
    timerState: TimerUiState,
    alarms: List<AlarmItem>,
    alarmLogs: List<AlarmLogEntry>,
    activeRingingAlarm: ActiveRingingAlarm?,
    alarmStatusBanner: String?,
    isAlarmPreviewing: Boolean,
    hasRearDisplay: Boolean,
    permissionStatus: AlarmPermissionStatus,
    updateState: UpdateUiState,
    // Timer callbacks
    onHoursChange: (Int) -> Unit,
    onMinutesChange: (Int) -> Unit,
    onSecondsChange: (Int) -> Unit,
    onPresetSelect: (Int) -> Unit,
    onVibrationIntensityChange: (Int, Boolean) -> Unit,
    onSelectVibrationPattern: (VibrationPattern) -> Unit,
    onSaveCustomVibration: (List<Long>) -> Unit,
    onTimerLiveTouchStart: () -> Unit,
    onTimerLiveTouchEnd: () -> Unit,
    onTimerPlayCustomPreview: (List<Long>) -> Unit,
    onTimerTogglePreview: () -> Unit,
    onSelectThemePalette: (LiquidThemePalette) -> Unit,
    onSelectGlassStyle: (GlassStyle) -> Unit,
    onGlassOpacityChange: (Int) -> Unit,
    onToggleRearDisplay: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleWearableBridge: (Boolean) -> Unit = {},
    onSelectWearableRepeatInterval: (Int) -> Unit = {},
    wearableTestState: WearableTestUiState = WearableTestUiState(),
    onSendSingleWearableTest: () -> Unit = {},
    onToggleContinuousWearableTest: (Int) -> Unit = {},
    onStopWearableTest: () -> Unit = {},
    onStartOrResume: () -> Unit,
    onPause: () -> Unit,
    onReset: () -> Unit,
    onStopTimerAlarm: () -> Unit,
    onAddOneMinute: () -> Unit,
    // Alarm callbacks
    onCreateAlarmDraft: () -> AlarmItem,
    onEditPauses: (PauseEdit) -> Unit,
    openAlarmId: Long?,
    onAlarmOpened: () -> Unit,
    onSaveAlarm: (AlarmItem) -> Unit,
    onToggleAlarm: (Long, Boolean) -> Unit,
    onToggleAlarmGroup: (Long, Boolean) -> Unit,
    onDeleteAlarm: (Long) -> Unit,
    onDeleteAlarms: (Set<Long>) -> Unit = { ids -> ids.forEach(onDeleteAlarm) },
    undoToastState: AlarmUndoToastState = AlarmUndoToastState(),
    restoredHighlightTokens: Map<Long, Long> = emptyMap(),
    latestRestoredFocus: RestoredAlarmFocus? = null,
    onRestoreDeletedAlarm: () -> Unit = {},
    onRestoreAllDeletedAlarms: () -> Unit = {},
    onDismissDeletedAlarm: () -> Unit = {},
    onCancelAlarmSnooze: (Long) -> Unit,
    onTestRingAlarm: (AlarmItem) -> Unit,
    onToggleAlarmPreview: (AlarmPreviewConfig) -> Unit,
    onUpdateAlarmPreviewVolume: (Int) -> Unit = {},
    onStopAlarmPreview: () -> Unit,
    savedAlarmSounds: List<SavedAlarmSound> = emptyList(),
    onRecordSavedAlarmSound: (String?, String) -> Unit = { _, _ -> },
    onRemoveSavedAlarmSound: (String) -> Unit = {},
    savedNfcTags: List<SavedNfcTag> = emptyList(),
    onSaveNfcTag: (String?, String?) -> Unit = { _, _ -> },
    onRenameNfcTag: (String?, String?) -> Unit = { _, _ -> },
    onDeleteNfcTag: (String?) -> Unit = {},
    onAlarmStrengthSample: (Int) -> Unit,
    onAlarmLiveTouchStart: (Int) -> Unit,
    onAlarmLiveTouchEnd: () -> Unit,
    onAlarmPlayCustomPreview: (List<Long>, Int) -> Unit,
    // Alarm wake log & permissions
    lastReadLogId: Long = 0L,
    onMarkAlarmLogsRead: () -> Unit = {},
    onDeleteAlarmLog: (Long) -> Unit,
    onClearAllAlarmLogs: () -> Unit,
    onRequestCameraPermission: () -> Unit,
    // Update & settings callbacks
    onToggleAutoUpdate: (Boolean) -> Unit,
    onCheckUpdateNow: () -> Unit,
    onLoadReleaseHistory: (Boolean) -> Unit = {},
    onDownloadAndInstall: () -> Unit,
    onDownloadRelease: (GitHubReleaseInfo) -> Unit = { onDownloadAndInstall() },
    onInstallDownloaded: () -> Unit,
    onDismissAutoUpdatePrompt: () -> Unit
) {
    val view = LocalView.current
    val context = LocalContext.current
    val themeSpec = remember(timerState.themePalette) { timerState.themePalette.toGlassomThemeSpec() }
    val themeWallpaper = rememberThemeWallpaper(timerState.themePalette)

    var selectedTab by rememberSaveable { mutableStateOf(AppTab.TIMER) }
    var showThemeSheet by rememberSaveable { mutableStateOf(false) }
    var showSettingsSheet by rememberSaveable { mutableStateOf(false) }
    var permissionsInitially by rememberSaveable { mutableStateOf(false) }
    var showWakeLogSheet by rememberSaveable { mutableStateOf(false) }
    var showNfcManagerSheet by rememberSaveable { mutableStateOf(false) }
    var sessionUnreadLogIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var moreAlarmId by remember { mutableStateOf<Long?>(null) }
    var moreGroupId by remember { mutableStateOf<Long?>(null) }
    var calendarTarget by remember { mutableStateOf<PauseTarget?>(null) }
    var externalFocus by remember { mutableStateOf<RestoredAlarmFocus?>(null) }
    val moreAlarm = alarms.firstOrNull { it.id == moreAlarmId }
    var editingAlarm by remember { mutableStateOf<Pair<AlarmItem, Boolean>?>(null) }
    var alarmSelectionMode by rememberSaveable { mutableStateOf(false) }
    var selectedAlarmIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

    LaunchedEffect(openAlarmId, editingAlarm == null) {
        val id = openAlarmId ?: return@LaunchedEffect
        // Keep an unfinished edit intact until it is saved or closed.
        if (editingAlarm != null) return@LaunchedEffect
        selectedTab = AppTab.ALARM
        alarmSelectionMode = false
        selectedAlarmIds = emptySet()
        moreAlarmId = null
        moreGroupId = null
        calendarTarget = null
        showThemeSheet = false
        showSettingsSheet = false
        showWakeLogSheet = false
        showNfcManagerSheet = false
        externalFocus = RestoredAlarmFocus(id, android.os.SystemClock.elapsedRealtimeNanos())
        onAlarmOpened()
    }
    LaunchedEffect(externalFocus) {
        if (externalFocus != null) {
            kotlinx.coroutines.delay(3500)
            externalFocus = null
        }
    }

    LaunchedEffect(selectedTab) {
        if (selectedTab != AppTab.ALARM && alarmSelectionMode) {
            alarmSelectionMode = false
            selectedAlarmIds = emptySet()
        }
    }

    LaunchedEffect(alarms) {
        if (alarmSelectionMode) {
            val validIds = alarms.map { it.id }.toSet()
            if (validIds.isEmpty()) {
                alarmSelectionMode = false
                selectedAlarmIds = emptySet()
            } else {
                val pruned = selectedAlarmIds.intersect(validIds)
                if (pruned.size != selectedAlarmIds.size) {
                    selectedAlarmIds = pruned
                }
            }
        }
    }

    // Sub-sheets hosted at top z-order inside GlassomBackdrop
    var customizerRequest by remember { mutableStateOf<Triple<CustomizerTarget, List<Long>, Int>?>(null) }
    var nfcRegisterRequest by remember { mutableStateOf<Pair<String?, String>?>(null) }
    var pendingAlarmCustomTimings by remember { mutableStateOf<List<Long>?>(null) }
    var pendingAlarmNfcSelection by remember { mutableStateOf<Pair<String?, String>?>(null) }

    val hasUpdateAvailable = updateState.phase == UpdatePhase.UPDATE_AVAILABLE ||
        updateState.phase == UpdatePhase.READY_TO_INSTALL
    val isSettingsVisible = showSettingsSheet || updateState.showAutoPromptDialog

    val anyOverlayOpen = nfcRegisterRequest != null ||
        showNfcManagerSheet ||
        customizerRequest != null ||
        isSettingsVisible ||
        showWakeLogSheet ||
        moreAlarm != null || moreGroupId != null || calendarTarget != null ||
        showThemeSheet ||
        editingAlarm != null ||
        alarmSelectionMode

    BackHandler(enabled = anyOverlayOpen) {
        when {
            showNfcManagerSheet -> showNfcManagerSheet = false
            nfcRegisterRequest != null -> nfcRegisterRequest = null
            customizerRequest != null -> customizerRequest = null
            isSettingsVisible -> {
                showSettingsSheet = false
                onDismissAutoUpdatePrompt()
            }
            showWakeLogSheet -> showWakeLogSheet = false
            calendarTarget != null -> calendarTarget = null
            moreGroupId != null -> moreGroupId = null
            moreAlarm != null -> moreAlarmId = null
            showThemeSheet -> showThemeSheet = false
            editingAlarm != null -> {
                onStopAlarmPreview()
                editingAlarm = null
            }
            alarmSelectionMode -> {
                alarmSelectionMode = false
                selectedAlarmIds = emptySet()
            }
        }
    }

    GlassomBackdrop(
        modifier = modifier.fillMaxSize(),
        darkTheme = themeSpec.darkTheme,
        glassStyle = timerState.glassStyle,
        opacityPercent = timerState.glassOpacity,
        wallpaper = themeWallpaper,
        preset = themeSpec.preset,
        brand = themeSpec.brand,
        reduceTransparency = themeSpec.reduceTransparency
    ) {
        val backdrop = LocalGlassomBackdrop.current
        val palette = LocalGlassomPalette.current
        val isBackdropReady = (backdrop?.sceneRevision ?: 0) > 0

        // Runtime AGSL health log (verified in Gate 2)
        LaunchedEffect(backdrop?.sceneRevision) {
            val optics = backdrop?.optics
            if (optics != null && backdrop.scene.isReady) {
                Log.i(
                    "EomddokddakGlass",
                    "GlassomUI v${GlassomTokens.VERSION} AGSL status: supportsRefraction=${optics.supportsRefraction()} lastError=${optics.lastError} sceneReady=${backdrop.scene.isReady} size=${backdrop.scene.width}x${backdrop.scene.height}"
                )
            }
        }

        // Wait one layout frame until GlassomScene finishes building sharp/mist/illumination shaders
        // so every GlassomCard registers a snapshot dependency on sceneRevision on its first draw pass.
        if (isBackdropReady) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
            // Official GlassomTopBar + 44dp circular GlassomIconButton actions (24dp linear icons)
            GlassomTopBar(
                title = "엄똑딱",
                actions = {
                    if (hasRearDisplay) {
                        Box {
                            GlassomIconButton(
                                contentDescription = "후면 화면 표시 전환",
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                    onToggleRearDisplay()
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Smartphone,
                                    contentDescription = "후면 화면",
                                    tint = palette.ink,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            if (timerState.rearDisplayEnabled) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 4.dp, end = 4.dp)
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(palette.accent)
                                )
                            }
                        }
                    }

                    Box {
                        val unreadCount = remember(alarmLogs, lastReadLogId) {
                            AlarmLogCalculator.countUnread(alarmLogs, lastReadLogId)
                        }
                        val count = unreadCount.takeIf { it > 0 }
                        GlassomIconButton(
                            contentDescription = if (count == null) "알람 기상 로그" else "읽지 않은 기상 로그 ${count}건",
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                sessionUnreadLogIds = alarmLogs
                                    .filter { it.id > lastReadLogId }
                                    .map { it.id }
                                    .toSet()
                                onMarkAlarmLogsRead()
                                showWakeLogSheet = true
                            }
                        ) {
                            Icon(Icons.Outlined.History, null, tint = palette.ink, modifier = Modifier.size(22.dp))
                        }
                        if (count != null) {
                            Text(
                                text = if (count > 99) "99+" else count.toString(),
                                modifier = Modifier.align(Alignment.TopEnd)
                                    .background(palette.progress, CircleShape)
                                    .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                                    .padding(horizontal = 3.dp),
                                textAlign = TextAlign.Center,
                                color = if (palette.isDark) Color(GlassomTokens.Light.INK) else Color.White,
                                fontSize = 10.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }

                    GlassomIconButton(
                        contentDescription = "테마 및 유리 스타일",
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            showThemeSheet = true
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Palette,
                            contentDescription = "테마 색상",
                            tint = palette.ink,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // Unified palette.ink icon tone across all header actions + subtle top-right status dot
                    Box {
                        GlassomIconButton(
                            contentDescription = "권한 및 업데이트 설정",
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                permissionsInitially = false
                                showSettingsSheet = true
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = "권한 및 업데이트 설정",
                                tint = palette.ink,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        if (hasUpdateAvailable || !permissionStatus.allCoreAlarmPermissionsGranted) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 4.dp, end = 4.dp)
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (hasUpdateAvailable) palette.danger else palette.warning)
                            )
                        }
                    }
                }
            )

            // Active Ringing Alarm Quick Return Banner
            AnimatedVisibility(visible = activeRingingAlarm != null) {
                val ringing = activeRingingAlarm
                if (ringing != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = GlassomTokens.SpacingDp.PAGE_PAD.dp, vertical = 4.dp)
                    ) {
                        GlassomButton(
                            text = "알람 울림 중 (${ringing.alarm.formattedTime24}) · 열기",
                            onClick = {
                                val intent = Intent(context, AlarmRingingActivity::class.java).apply {
                                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                                }
                                context.startActivity(intent)
                            },
                            variant = GlassomButtonVariant.Primary,
                            fullWidth = true,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.NotificationsActive,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        )
                    }
                }
            }

            // Tab Body (directional horizontal slide + fade matching GlassomPillNav lens motion)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds()
            ) {
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        val direction = if (targetState.ordinal > initialState.ordinal) 1 else -1
                        val enter = slideInHorizontally(
                            animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                            initialOffsetX = { fullWidth -> (fullWidth * 0.24f * direction).roundToInt() }
                        ) + fadeIn(
                            animationSpec = tween(durationMillis = 280, delayMillis = 40, easing = FastOutSlowInEasing)
                        )
                        val exit = slideOutHorizontally(
                            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                            targetOffsetX = { fullWidth -> (-fullWidth * 0.18f * direction).roundToInt() }
                        ) + fadeOut(
                            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
                        )
                        (enter togetherWith exit).using(SizeTransform(clip = false))
                    },
                    label = "app_tab_switch"
                ) { tab ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = GlassomTokens.SpacingDp.PAGE_PAD.dp)
                    ) {
                        when (tab) {
                            AppTab.TIMER -> TimerTabContent(
                                uiState = timerState,
                                onHoursChange = onHoursChange,
                                onMinutesChange = onMinutesChange,
                                onSecondsChange = onSecondsChange,
                                onPresetSelect = onPresetSelect,
                                onVibrationIntensityChange = onVibrationIntensityChange,
                                onSelectVibrationPattern = onSelectVibrationPattern,
                                onOpenVibrationCustomizer = {
                                    customizerRequest = Triple(
                                        CustomizerTarget.TIMER,
                                        timerState.customVibrationTimings,
                                        timerState.vibrationIntensity
                                    )
                                },
                                onTogglePreview = onTimerTogglePreview,
                                onStartOrResume = onStartOrResume,
                                onPause = onPause,
                                onReset = onReset,
                                onStopAlarm = onStopTimerAlarm,
                                onAddOneMinute = onAddOneMinute
                            )

                            AppTab.ALARM -> AlarmScreen(
                                alarms = alarms,
                                permissionStatus = permissionStatus,
                                restoredHighlightTokens = restoredHighlightTokens,
                                latestRestoredFocus = latestRestoredFocus,
                                externalFocus = externalFocus,
                                activeId = activeRingingAlarm?.alarm?.id,
                                onMoreGroup = { moreGroupId = it },
                                isSelectionMode = alarmSelectionMode,
                                selectedAlarmIds = selectedAlarmIds,
                                onEnterSelectionMode = { initialId ->
                                    if (alarms.isNotEmpty()) {
                                        alarmSelectionMode = true
                                        selectedAlarmIds = if (initialId != null) setOf(initialId) else emptySet()
                                    }
                                },
                                onToggleSelectAlarm = { id ->
                                    selectedAlarmIds = if (id in selectedAlarmIds) {
                                        selectedAlarmIds - id
                                    } else {
                                        selectedAlarmIds + id
                                    }
                                },
                                onToggleSelectGroup = { memberIds ->
                                    val groupSet = memberIds.toSet()
                                    val allSelected = groupSet.isNotEmpty() && groupSet.all { it in selectedAlarmIds }
                                    selectedAlarmIds = if (allSelected) {
                                        selectedAlarmIds - groupSet
                                    } else {
                                        selectedAlarmIds + groupSet
                                    }
                                },
                                onToggleSelectAll = {
                                    val allIds = alarms.map { it.id }.toSet()
                                    selectedAlarmIds = if (selectedAlarmIds.size == allIds.size) emptySet() else allIds
                                },
                                onExitSelectionMode = {
                                    alarmSelectionMode = false
                                    selectedAlarmIds = emptySet()
                                },
                                onDeleteSelected = {
                                    val targets = selectedAlarmIds
                                    alarmSelectionMode = false
                                    selectedAlarmIds = emptySet()
                                    if (targets.isNotEmpty()) {
                                        onDeleteAlarms(targets)
                                    }
                                },
                                onOpenSettingsSheet = {
                                    permissionsInitially = true
                                    showSettingsSheet = true
                                },
                                onOpenAlarmEditor = { alarm, isNew ->
                                    if (alarm.hasMissionInProgress) onCancelAlarmSnooze(alarm.id)
                                    else editingAlarm = alarm to isNew
                                },
                                onCreateDraft = onCreateAlarmDraft,
                                onToggleAlarm = onToggleAlarm,
                                onToggleGroup = onToggleAlarmGroup,
                                onMore = {
                                    if (it.hasMissionInProgress) onCancelAlarmSnooze(it.id)
                                    else moreAlarmId = it.id
                                },
                                onCancelSnooze = onCancelAlarmSnooze,
                            )
                        }
                    }
                }
            }

            // Official v3.5.0 GlassomPillNav (Layer 1 Role.DOCK 64dp + Prism Role.SELECTION crystal lens)
            val enabledAlarmCount = alarms.count { it.enabled }
            val alarmTabLabel = if (enabledAlarmCount > 0) "알람 ($enabledAlarmCount)" else "알람"
            GlassomPillNav(
                items = listOf(
                    AppTab.TIMER.label to {
                        Icon(
                            imageVector = Icons.Outlined.Timer,
                            contentDescription = "타이머",
                            modifier = Modifier.size(22.dp)
                        )
                    },
                    alarmTabLabel to {
                        Icon(
                            imageVector = Icons.Outlined.Alarm,
                            contentDescription = "알람",
                            modifier = Modifier.size(22.dp)
                        )
                    }
                ),
                selectedIndex = AppTab.entries.indexOf(selectedTab).coerceAtLeast(0),
                onSelect = { idx ->
                    val nextTab = AppTab.entries.getOrElse(idx) { AppTab.TIMER }
                    if (nextTab != selectedTab) {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        selectedTab = nextTab
                    }
                }
            )
        }

        // Dedicated GlassomUI floating toasts (above GlassomPillNav, zero layout shift)
        val toastModifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 92.dp)

        GlassomStatusToast(
            message = if (undoToastState.isVisible) null else alarmStatusBanner,
            modifier = toastModifier
        )

        GlassomUndoDeleteToast(
            state = undoToastState,
            onUndoLatest = {
                selectedTab = AppTab.ALARM
                onRestoreDeletedAlarm()
            },
            onUndoAll = {
                selectedTab = AppTab.ALARM
                onRestoreAllDeletedAlarms()
            },
            onDismiss = onDismissDeletedAlarm,
            modifier = toastModifier.fillMaxWidth()
        )

        // ---- Translucent GlassomSheet Overlays (all inside GlassomBackdrop for real Role.DOCK refraction) ----

        val pauseAlarms = alarms.outsideQueue(activeRingingAlarm)
        val pauseTarget = moreGroupId?.let { PauseTarget(it, true) }
        val dismissMore = { moreAlarmId = null; moreGroupId = null }
        val pauseMenu: @Composable (PauseTarget) -> Unit = { target ->
            PauseMenu(target, pauseAlarms, activeRingingAlarm?.alarm?.id,
                onApply = { dismissMore(); onEditPauses(it) },
                onCalendar = { dismissMore(); calendarTarget = target })
        }
        if (pauseTarget != null) {
            GlassomSheet(visible = true, title = alarms.firstOrNull(pauseTarget::matches)?.groupName ?: "그룹 알람",
                maxHeightFraction = 0.86f, onDismiss = dismissMore) {
                Column { pauseMenu(pauseTarget) }
            }
        }
        calendarTarget?.let { target ->
            PauseCalendarSheet(target, pauseAlarms, activeRingingAlarm?.alarm?.id,
                onApply = { calendarTarget = null; onEditPauses(it) },
                onDismiss = { calendarTarget = null })
        }
        if (moreAlarm != null) {
            GlassomSheet(
                visible = true,
                title = "${moreAlarm.formattedPeriodKr} ${moreAlarm.formattedTime12} 알람",
                maxHeightFraction = 0.86f,
                onDismiss = dismissMore
            ) {
                Column {
                    if (moreAlarm.isRepeating) pauseMenu(PauseTarget(moreAlarm.id))
                    SummaryRow("알람 편집", Icons.Outlined.Edit, showDivider = moreAlarm.isRepeating) {
                        moreAlarmId = null
                        if (moreAlarm.hasMissionInProgress) onCancelAlarmSnooze(moreAlarm.id)
                        else editingAlarm = moreAlarm to false
                    }
                    SummaryRow("알람 복제", Icons.Outlined.ContentCopy, showDivider = true) {
                        moreAlarmId = null
                        editingAlarm = moreAlarm.duplicateDraft(onCreateAlarmDraft().id) to true
                    }
                    SummaryRow("알람 체험", Icons.Outlined.PlayArrow, showDivider = true) {
                        moreAlarmId = null
                        onTestRingAlarm(moreAlarm)
                    }
                    SummaryRow("여러 개 선택", Icons.Outlined.Checklist, showDivider = true) {
                        val targetId = moreAlarm.id
                        moreAlarmId = null
                        alarmSelectionMode = true
                        selectedAlarmIds = setOf(targetId)
                    }
                    SummaryRow("알람 삭제", Icons.Outlined.DeleteOutline, showDivider = true) {
                        moreAlarmId = null
                        onDeleteAlarm(moreAlarm.id)
                    }
                }
            }
        }

        // 1. Theme & Glass Opacity Sheet
        GlassomSheet(
            visible = showThemeSheet,
            title = "테마 · 유리 스타일",
            maxHeightFraction = 0.84f,
            onDismiss = { showThemeSheet = false },
            closeIcon = {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "닫기",
                    modifier = Modifier.size(22.dp)
                )
            }
        ) {
            ThemeChoices(timerState.themePalette) { theme ->
                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                onSelectThemePalette(theme)
            }

            GlassomSegment(
                options = GlassStyle.entries.map { it.name },
                selectedIndex = timerState.glassStyle.ordinal,
                onSelect = { onSelectGlassStyle(GlassStyle.entries[it]) },
                onGlassSurface = true,
                modifier = Modifier.fillMaxWidth()
            )
            GlassomSlider(
                label = "불투명도",
                value = timerState.glassOpacity.toFloat(),
                onValueChange = { raw ->
                    onGlassOpacityChange(raw.roundToInt().coerceIn(0, 100))
                },
                valueRange = 0f..100f,
                valueLabel = "${timerState.glassOpacity}%",
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlassomChoicePill(
                    text = "맑음 ${GlassomTokens.Optics.APP_OPACITY}%",
                    selected = timerState.glassOpacity == GlassomTokens.Optics.APP_OPACITY,
                    onClick = { onGlassOpacityChange(GlassomTokens.Optics.APP_OPACITY) },
                    modifier = Modifier.clip(CircleShape)
                )
                GlassomChoicePill(
                    text = "기본 ${GlassomTokens.Optics.DEFAULT_OPACITY}%",
                    selected = timerState.glassOpacity == GlassomTokens.Optics.DEFAULT_OPACITY,
                    onClick = { onGlassOpacityChange(GlassomTokens.Optics.DEFAULT_OPACITY) },
                    modifier = Modifier.clip(CircleShape)
                )
            }
        }

        // 2. Alarm Editor Sheet ("새 알람 추가" / "알람 편집")
        AlarmEditorSheet(
            visible = editingAlarm != null,
            initialAlarm = editingAlarm?.first,
            isNew = editingAlarm?.second ?: true,
            isPreviewing = isAlarmPreviewing,
            externalSheetVisible = nfcRegisterRequest != null || customizerRequest != null,
            existingAlarms = alarms,
            existingGroups = remember(alarms) {
                alarms.filter { it.isGrouped }
                    .distinctBy { it.groupId }
                    .map { com.liquidglass.timer.alarm.AlarmGroup(it.groupId, it.groupName) }
            },
            savedSounds = savedAlarmSounds,
            savedNfcTags = savedNfcTags,
            externalCustomTimings = pendingAlarmCustomTimings,
            externalNfcSelection = pendingAlarmNfcSelection,
            onConsumeExternalUpdates = {
                pendingAlarmCustomTimings = null
                pendingAlarmNfcSelection = null
            },
            onSwitchToExistingAlarm = { existing ->
                onStopAlarmPreview()
                if (existing.hasMissionInProgress) onCancelAlarmSnooze(existing.id)
                else editingAlarm = existing to false
            },
            onRecordSavedSound = onRecordSavedAlarmSound,
            onRemoveSavedSound = onRemoveSavedAlarmSound,
            onRequestVibrationCustomizer = { timings, intensity ->
                customizerRequest = Triple(CustomizerTarget.ALARM, timings, intensity)
            },
            onRequestNfcRegister = { uid, name ->
                nfcRegisterRequest = uid to name
            },
            onTogglePreview = onToggleAlarmPreview,
            onUpdatePreviewVolume = onUpdateAlarmPreviewVolume,
            onStopPreview = onStopAlarmPreview,
            onStrengthSample = onAlarmStrengthSample,
            onSave = { saved ->
                onSaveAlarm(saved)
                editingAlarm = null
            },
            onDismiss = {
                onStopAlarmPreview()
                editingAlarm = null
            }
        )

        // 3. Alarm Wake-Up Log Sheet (Snooze count, delay minutes, exact wake time, front-camera photo)
        LaunchedEffect(showWakeLogSheet, alarmLogs) {
            if (showWakeLogSheet && AlarmLogCalculator.countUnread(alarmLogs, lastReadLogId) > 0) {
                onMarkAlarmLogsRead()
            }
        }
        AlarmWakeLogSheet(
            visible = showWakeLogSheet,
            logs = alarmLogs,
            unreadLogIds = sessionUnreadLogIds,
            cameraGranted = permissionStatus.cameraGranted,
            onRequestCameraPermission = onRequestCameraPermission,
            onDeleteLog = onDeleteAlarmLog,
            onClearAllLogs = onClearAllAlarmLogs,
            onDismiss = {
                showWakeLogSheet = false
                sessionUnreadLogIds = emptySet()
            }
        )

        // 4. Settings & Auto-Update Sheet
        AppSettingsAndUpdateSheet(
            visible = isSettingsVisible,
            openPermissionsInitially = permissionsInitially && showSettingsSheet,
            permissionStatus = permissionStatus,
            updateState = updateState,
            themeSummary = "${timerState.themePalette.displayName} · ${timerState.glassStyle.name}",
            onOpenTheme = {
                showSettingsSheet = false
                onDismissAutoUpdatePrompt()
                showThemeSheet = true
            },
            wearableBridgeEnabled = timerState.wearableBridgeEnabled,
            onToggleWearableBridge = onToggleWearableBridge,
            wearableRepeatIntervalSeconds = timerState.wearableRepeatIntervalSeconds,
            onSelectWearableRepeatInterval = onSelectWearableRepeatInterval,
            wearableTestState = wearableTestState,
            onSendSingleWearableTest = onSendSingleWearableTest,
            onToggleContinuousWearableTest = onToggleContinuousWearableTest,
            onStopWearableTest = onStopWearableTest,
            onRequestCameraPermission = onRequestCameraPermission,
            savedNfcTags = savedNfcTags,
            onOpenNfcManager = {
                showSettingsSheet = false
                onDismissAutoUpdatePrompt()
                showNfcManagerSheet = true
            },
            onToggleAutoUpdate = onToggleAutoUpdate,
            onCheckUpdateNow = onCheckUpdateNow,
            onLoadReleaseHistory = onLoadReleaseHistory,
            onDownloadAndInstall = onDownloadAndInstall,
            onDownloadRelease = onDownloadRelease,
            onInstallDownloaded = onInstallDownloaded,
            onDismiss = {
                showSettingsSheet = false
                onDismissAutoUpdatePrompt()
            }
        )

        // 5. Vibration Customizer Sheet (for both Timer & Alarm)
        val vibReq = customizerRequest
        VibrationCustomizerSheet(
            visible = vibReq != null,
            initialTimings = vibReq?.second ?: timerState.customVibrationTimings,
            intensityPercent = vibReq?.third ?: timerState.vibrationIntensity,
            scrimAlphaScale = if (editingAlarm != null) 0.42f else 1f,
            onLiveTouchStart = {
                when (vibReq?.first) {
                    CustomizerTarget.ALARM -> onAlarmLiveTouchStart(vibReq.third)
                    else -> onTimerLiveTouchStart()
                }
            },
            onLiveTouchEnd = {
                when (vibReq?.first) {
                    CustomizerTarget.ALARM -> onAlarmLiveTouchEnd()
                    else -> onTimerLiveTouchEnd()
                }
            },
            onPlayCustom = { recorded ->
                when (vibReq?.first) {
                    CustomizerTarget.ALARM -> onAlarmPlayCustomPreview(recorded, vibReq.third)
                    else -> onTimerPlayCustomPreview(recorded)
                }
            },
            onSave = { recorded ->
                when (vibReq?.first) {
                    CustomizerTarget.ALARM -> pendingAlarmCustomTimings = recorded
                    else -> onSaveCustomVibration(recorded)
                }
                customizerRequest = null
            },
            onDismiss = { customizerRequest = null }
        )

        // 6. NFC Tag Registration Sheet
        val nfcReq = nfcRegisterRequest
        NfcTagRegisterSheet(
            visible = nfcReq != null,
            initialUid = nfcReq?.first,
            initialName = nfcReq?.second.orEmpty(),
            scrimAlphaScale = if (editingAlarm != null) 0.42f else 1f,
            onSave = { uid, name ->
                if (uid != null) onSaveNfcTag(uid, name)
                pendingAlarmNfcSelection = uid to name
                nfcRegisterRequest = null
            },
            onDismiss = { nfcRegisterRequest = null }
        )

        NfcTagManagerSheet(
            visible = showNfcManagerSheet,
            tags = savedNfcTags,
            onSaveTag = { uid, name -> onSaveNfcTag(uid, name) },
            onRenameTag = { uid, name -> onRenameNfcTag(uid, name) },
            onDeleteTag = { uid -> onDeleteNfcTag(uid) },
            onDismiss = { showNfcManagerSheet = false }
        )
        }
    }
}
