package com.liquidglass.timer.ui

import android.content.Intent
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.liquidglass.timer.alarm.ActiveRingingAlarm
import com.liquidglass.timer.alarm.AlarmItem
import com.liquidglass.timer.alarm.AlarmPermissionStatus
import com.liquidglass.timer.alarm.AlarmPreviewConfig
import com.liquidglass.timer.alarm.AlarmRingingActivity
import com.liquidglass.timer.model.LiquidThemePalette
import com.liquidglass.timer.model.TimerStatus
import com.liquidglass.timer.model.TimerUiState
import com.liquidglass.timer.model.VibrationPattern
import com.liquidglass.timer.ui.components.AppSettingsAndUpdateDialog
import com.liquidglass.timer.ui.components.LiquidAuroraBackground
import com.liquidglass.timer.ui.components.LiquidGlassButton
import com.liquidglass.timer.ui.components.LiquidGlassSurface
import com.liquidglass.timer.ui.theme.LiquidColors
import com.liquidglass.timer.ui.theme.LocalLiquidAccent
import com.liquidglass.timer.update.UpdatePhase
import com.liquidglass.timer.update.UpdateUiState

enum class AppTab(val label: String) {
    TIMER("타이머"),
    ALARM("알람")
}

@Composable
fun MainAppShell(
    timerState: TimerUiState,
    alarms: List<AlarmItem>,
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
    onToggleRearDisplay: () -> Unit,
    onStartOrResume: () -> Unit,
    onPause: () -> Unit,
    onReset: () -> Unit,
    onStopTimerAlarm: () -> Unit,
    onAddOneMinute: () -> Unit,
    // Alarm callbacks
    onCreateAlarmDraft: () -> AlarmItem,
    onSaveAlarm: (AlarmItem) -> Unit,
    onToggleAlarm: (Long, Boolean) -> Unit,
    onDeleteAlarm: (Long) -> Unit,
    onCancelAlarmSnooze: (Long) -> Unit,
    onTestRingAlarm: (AlarmItem) -> Unit,
    onToggleAlarmPreview: (AlarmPreviewConfig) -> Unit,
    onStopAlarmPreview: () -> Unit,
    onAlarmStrengthSample: (Int) -> Unit,
    onAlarmLiveTouchStart: (Int) -> Unit,
    onAlarmLiveTouchEnd: () -> Unit,
    onAlarmPlayCustomPreview: (List<Long>, Int) -> Unit,
    // Update & settings callbacks
    onToggleAutoUpdate: (Boolean) -> Unit,
    onCheckUpdateNow: () -> Unit,
    onDownloadAndInstall: () -> Unit,
    onInstallDownloaded: () -> Unit,
    onDismissAutoUpdatePrompt: () -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableStateOf(AppTab.TIMER) }
    var showThemePicker by rememberSaveable { mutableStateOf(false) }
    var showSettingsDialog by rememberSaveable { mutableStateOf(false) }

    val hasUpdateAvailable = updateState.phase == UpdatePhase.UPDATE_AVAILABLE ||
        updateState.phase == UpdatePhase.READY_TO_INSTALL
    val showSettingsBadge = !permissionStatus.allCoreAlarmPermissionsGranted || hasUpdateAvailable
    val isSettingsVisible = showSettingsDialog || updateState.showAutoPromptDialog

    val backdropStatus = if (activeRingingAlarm != null) TimerStatus.FINISHED else timerState.status

    Box(modifier = modifier.fillMaxSize()) {
        LiquidAuroraBackground(status = backdropStatus)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Shared Header (엄똑딱 + Rear Display + 7-Theme Picker + Settings/Update)
            TopGlassHeader(
                selectedPalette = timerState.themePalette,
                showThemePicker = showThemePicker,
                hasRearDisplay = hasRearDisplay,
                rearDisplayEnabled = timerState.rearDisplayEnabled,
                showSettingsBadge = showSettingsBadge,
                hasUpdateAvailable = hasUpdateAvailable,
                onToggleRearDisplay = {
                    view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    onToggleRearDisplay()
                },
                onToggleThemePicker = {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    showThemePicker = !showThemePicker
                },
                onOpenSettings = {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    showSettingsDialog = true
                }
            )

            AnimatedVisibility(
                visible = showThemePicker,
                enter = expandVertically(tween(240)) + fadeIn(tween(220)),
                exit = shrinkVertically(tween(200)) + fadeOut(tween(160))
            ) {
                ThemeColorPaletteBar(
                    selectedPalette = timerState.themePalette,
                    onSelectPalette = { palette ->
                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        onSelectThemePalette(palette)
                    },
                    modifier = Modifier.padding(top = 10.dp)
                )
            }

            // Active Ringing Alarm Quick Return Banner
            AnimatedVisibility(visible = activeRingingAlarm != null) {
                val ringing = activeRingingAlarm
                if (ringing != null) {
                    LiquidGlassButton(
                        onClick = {
                            val intent = Intent(context, AlarmRingingActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            }
                            context.startActivity(intent)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        cornerRadius = 18.dp,
                        accentColor = LiquidColors.AlarmCoral,
                        isActive = true,
                        luminousFill = true,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsActive,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "알람 울림 중 (${ringing.alarm.formattedTime24})",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                            }
                            Text(
                                text = "열기",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                        }
                    }
                }
            }

            // Tab Body
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = { fadeIn(tween(200)).togetherWith(fadeOut(tween(150))) },
                    label = "app_tab_switch"
                ) { tab ->
                    when (tab) {
                        AppTab.TIMER -> TimerTabContent(
                            uiState = timerState,
                            onHoursChange = onHoursChange,
                            onMinutesChange = onMinutesChange,
                            onSecondsChange = onSecondsChange,
                            onPresetSelect = onPresetSelect,
                            onVibrationIntensityChange = onVibrationIntensityChange,
                            onSelectVibrationPattern = onSelectVibrationPattern,
                            onSaveCustomVibration = onSaveCustomVibration,
                            onLiveTouchStart = onTimerLiveTouchStart,
                            onLiveTouchEnd = onTimerLiveTouchEnd,
                            onPlayCustomPreview = onTimerPlayCustomPreview,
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
                            statusBanner = alarmStatusBanner,
                            isPreviewing = isAlarmPreviewing,
                            onOpenSettingsDialog = { showSettingsDialog = true },
                            onCreateDraft = onCreateAlarmDraft,
                            onSaveAlarm = onSaveAlarm,
                            onToggleAlarm = onToggleAlarm,
                            onDeleteAlarm = onDeleteAlarm,
                            onCancelSnooze = onCancelAlarmSnooze,
                            onTestRingAlarm = onTestRingAlarm,
                            onTogglePreview = onToggleAlarmPreview,
                            onStopPreview = onStopAlarmPreview,
                            onStrengthSample = onAlarmStrengthSample,
                            onLiveTouchStart = onAlarmLiveTouchStart,
                            onLiveTouchEnd = onAlarmLiveTouchEnd,
                            onPlayCustomPreview = onAlarmPlayCustomPreview
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Floating Bottom Tab Dock (GlassomUI v3.1.0 ready container)
            BottomTabDock(
                selectedTab = selectedTab,
                enabledAlarmCount = alarms.count { it.enabled },
                onSelectTab = { tab ->
                    if (tab != selectedTab) {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        selectedTab = tab
                    }
                }
            )
        }
    }

    if (isSettingsVisible) {
        AppSettingsAndUpdateDialog(
            permissionStatus = permissionStatus,
            updateState = updateState,
            onToggleAutoUpdate = onToggleAutoUpdate,
            onCheckUpdateNow = onCheckUpdateNow,
            onDownloadAndInstall = onDownloadAndInstall,
            onInstallDownloaded = onInstallDownloaded,
            onDismiss = {
                showSettingsDialog = false
                onDismissAutoUpdatePrompt()
            }
        )
    }
}

@Composable
private fun BottomTabDock(
    selectedTab: AppTab,
    enabledAlarmCount: Int,
    onSelectTab: (AppTab) -> Unit
) {
    val accent = LocalLiquidAccent.current

    LiquidGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp),
        cornerRadius = 29.dp,
        contentPadding = PaddingValues(5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppTab.entries.forEach { tab ->
                val selected = tab == selectedTab
                val icon = if (tab == AppTab.TIMER) Icons.Rounded.Timer else Icons.Rounded.Alarm
                val labelText = if (tab == AppTab.ALARM && enabledAlarmCount > 0) {
                    "${tab.label} ($enabledAlarmCount)"
                } else {
                    tab.label
                }

                LiquidGlassButton(
                    onClick = { onSelectTab(tab) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    cornerRadius = 24.dp,
                    accentColor = accent.primary,
                    isActive = selected,
                    luminousFill = selected,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = tab.label,
                            tint = if (selected) accent.onPrimary else accent.textSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = labelText,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (selected) accent.onPrimary else accent.textSecondary
                        )
                    }
                }
            }
        }
    }
}
