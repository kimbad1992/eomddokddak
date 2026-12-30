package com.liquidglass.timer

import android.Manifest
import android.content.Intent
import androidx.compose.runtime.LaunchedEffect
import com.liquidglass.timer.alarm.NextAlarmSurfaces
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.liquidglass.timer.alarm.AlarmPermissionHelper
import com.liquidglass.timer.alarm.AlarmViewModel
import com.liquidglass.timer.model.TimerStatus
import com.liquidglass.timer.ui.MainAppShell
import com.liquidglass.timer.ui.theme.LiquidGlassTimerTheme
import com.liquidglass.timer.update.AppUpdateViewModel
import com.liquidglass.timer.viewmodel.TimerViewModel

class MainActivity : ComponentActivity() {

    private var openAlarmId by mutableStateOf<Long?>(null)

    private fun routeAlarm(intent: Intent) {
        if (intent.action == NextAlarmSurfaces.ACTION_OPEN) {
            openAlarmId = intent.data?.lastPathSegment?.toLongOrNull()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        routeAlarm(intent)
    }

    private var onPermissionRefreshed: (() -> Unit)? = null

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { onPermissionRefreshed?.invoke() }

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { onPermissionRefreshed?.invoke() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) routeAlarm(intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )

        requestNotificationPermissionIfNeeded()

        setContent {
            val timerViewModel: TimerViewModel = viewModel()
            val alarmViewModel: AlarmViewModel = viewModel()
            val updateViewModel: AppUpdateViewModel = viewModel()

            val timerState by timerViewModel.uiState.collectAsStateWithLifecycle()
            val wearableTestState by timerViewModel.wearableTestState.collectAsStateWithLifecycle()
            val alarms by alarmViewModel.alarms.collectAsStateWithLifecycle()
            val alarmLogs by alarmViewModel.alarmLogs.collectAsStateWithLifecycle()
            val lastReadLogId by alarmViewModel.lastReadLogId.collectAsStateWithLifecycle()
            val savedAlarmSounds by alarmViewModel.savedSounds.collectAsStateWithLifecycle()
            val savedNfcTags by alarmViewModel.savedNfcTags.collectAsStateWithLifecycle()
            val activeRinging by alarmViewModel.activeRinging.collectAsStateWithLifecycle()
            val alarmBanner by alarmViewModel.statusBanner.collectAsStateWithLifecycle()
            val isAlarmPreviewing by alarmViewModel.isPreviewing.collectAsStateWithLifecycle()
            val undoToastState by alarmViewModel.undoToastState.collectAsStateWithLifecycle()
            val restoredHighlightTokens by alarmViewModel.restoredHighlightTokens.collectAsStateWithLifecycle()
            val latestRestoredFocus by alarmViewModel.latestRestoredFocus.collectAsStateWithLifecycle()
            val updateState by updateViewModel.uiState.collectAsStateWithLifecycle()

            var permissionStatus by remember {
                mutableStateOf(AlarmPermissionHelper.checkStatus(this))
            }

            LaunchedEffect(timerState.themePalette, permissionStatus) {
                NextAlarmSurfaces.refresh(this@MainActivity)
            }

            DisposableEffect(Unit) {
                onPermissionRefreshed = {
                    permissionStatus = AlarmPermissionHelper.checkStatus(this@MainActivity)
                }
                onDispose { onPermissionRefreshed = null }
            }

            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                permissionStatus = AlarmPermissionHelper.checkStatus(this@MainActivity)
            }

            SideEffect {
                val isLight = timerState.themePalette.isLight
                enableEdgeToEdge(
                    statusBarStyle = if (isLight) {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (isLight) {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    }
                )
            }

            LiquidGlassTimerTheme(palette = timerState.themePalette) {
                DisposableEffect(timerState.status, activeRinging) {
                    if (timerState.status == TimerStatus.FINISHED || activeRinging != null) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                    onDispose {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }

                MainAppShell(
                    timerState = timerState,
                    alarms = alarms,
                    alarmLogs = alarmLogs,
                    activeRingingAlarm = activeRinging,
                    alarmStatusBanner = alarmBanner,
                    isAlarmPreviewing = isAlarmPreviewing,
                    hasRearDisplay = timerViewModel.hasRearDisplay,
                    permissionStatus = permissionStatus,
                    updateState = updateState,
                    onHoursChange = timerViewModel::updateHours,
                    onMinutesChange = timerViewModel::updateMinutes,
                    onSecondsChange = timerViewModel::updateSeconds,
                    onPresetSelect = timerViewModel::applyPresetMinutes,
                    onVibrationIntensityChange = timerViewModel::updateVibrationIntensity,
                    onSelectVibrationPattern = timerViewModel::selectVibrationPattern,
                    onSaveCustomVibration = timerViewModel::saveCustomVibration,
                    onTimerLiveTouchStart = timerViewModel::startLiveTouchHold,
                    onTimerLiveTouchEnd = timerViewModel::stopLiveTouchHold,
                    onTimerPlayCustomPreview = timerViewModel::playCustomTimingsPreview,
                    onTimerTogglePreview = timerViewModel::togglePreviewVibration,
                    onSelectThemePalette = timerViewModel::selectThemePalette,
                    onSelectGlassStyle = timerViewModel::selectGlassStyle,
                    onGlassOpacityChange = timerViewModel::updateGlassOpacity,
                    onToggleRearDisplay = timerViewModel::toggleRearDisplay,
                    onToggleWearableBridge = timerViewModel::setWearableBridgeEnabled,
                    onSelectWearableRepeatInterval = timerViewModel::setWearableRepeatIntervalSeconds,
                    wearableTestState = wearableTestState,
                    onSendSingleWearableTest = timerViewModel::sendSingleWearableTest,
                    onToggleContinuousWearableTest = timerViewModel::toggleContinuousWearableTest,
                    onStopWearableTest = { timerViewModel.stopWearableTest(clearMessage = true) },
                    onStartOrResume = timerViewModel::startOrResume,
                    onPause = timerViewModel::pause,
                    onReset = timerViewModel::reset,
                    onStopTimerAlarm = timerViewModel::stopAlarm,
                    onAddOneMinute = timerViewModel::addOneMinute,
                    onCreateAlarmDraft = alarmViewModel::createNewDraft,
                    onEditPauses = alarmViewModel::editPauses,
                    openAlarmId = openAlarmId,
                    onAlarmOpened = { openAlarmId = null },
                    onSaveAlarm = alarmViewModel::saveAlarm,
                    onToggleAlarm = alarmViewModel::toggleAlarm,
                    onToggleAlarmGroup = alarmViewModel::setGroupEnabled,
                    onDeleteAlarm = alarmViewModel::deleteAlarm,
                    onDeleteAlarms = alarmViewModel::deleteAlarms,
                    undoToastState = undoToastState,
                    restoredHighlightTokens = restoredHighlightTokens,
                    latestRestoredFocus = latestRestoredFocus,
                    onRestoreDeletedAlarm = alarmViewModel::restoreDeleted,
                    onRestoreAllDeletedAlarms = alarmViewModel::restoreAllDeleted,
                    onDismissDeletedAlarm = alarmViewModel::dismissDeleted,
                    onCancelAlarmSnooze = alarmViewModel::cancelSnooze,
                    onTestRingAlarm = alarmViewModel::testRingAlarm,
                    onToggleAlarmPreview = alarmViewModel::toggleEditorPreview,
                    onUpdateAlarmPreviewVolume = alarmViewModel::updatePreviewVolume,
                    onStopAlarmPreview = alarmViewModel::stopPreview,
                    savedAlarmSounds = savedAlarmSounds,
                    onRecordSavedAlarmSound = alarmViewModel::recordSavedSound,
                    onRemoveSavedAlarmSound = alarmViewModel::removeSavedSound,
                    savedNfcTags = savedNfcTags,
                    onSaveNfcTag = { uid, name -> alarmViewModel.saveNfcTag(uid, name) },
                    onRenameNfcTag = { uid, name -> alarmViewModel.renameNfcTag(uid, name) },
                    onDeleteNfcTag = { uid -> alarmViewModel.deleteNfcTag(uid) },
                    onAlarmStrengthSample = alarmViewModel::playStrengthSample,
                    onAlarmLiveTouchStart = alarmViewModel::startLiveTouchHold,
                    onAlarmLiveTouchEnd = alarmViewModel::stopLiveTouchHold,
                    onAlarmPlayCustomPreview = alarmViewModel::playCustomTimingsPreview,
                    lastReadLogId = lastReadLogId,
                    onMarkAlarmLogsRead = alarmViewModel::markAllAlarmLogsRead,
                    onDeleteAlarmLog = alarmViewModel::deleteAlarmLog,
                    onClearAllAlarmLogs = alarmViewModel::clearAllAlarmLogs,
                    onRequestCameraPermission = {
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    },
                    onToggleAutoUpdate = updateViewModel::setAutoCheckEnabled,
                    onCheckUpdateNow = { updateViewModel.checkForUpdate(manual = true) },
                    onLoadReleaseHistory = updateViewModel::loadReleaseHistory,
                    onDownloadAndInstall = { updateViewModel.startDownloadAndInstall() },
                    onDownloadRelease = { rel -> updateViewModel.startDownloadAndInstall(rel) },
                    onInstallDownloaded = updateViewModel::triggerInstallDownloadedApk,
                    onDismissAutoUpdatePrompt = updateViewModel::dismissAutoPrompt
                )
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
