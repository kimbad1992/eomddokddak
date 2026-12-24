package com.liquidglass.timer

import android.Manifest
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.liquidglass.timer.model.TimerStatus
import com.liquidglass.timer.ui.TimerScreen
import com.liquidglass.timer.ui.theme.LiquidGlassTimerTheme
import com.liquidglass.timer.viewmodel.TimerViewModel

class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Permission result handled gracefully; timer continues either way */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        requestNotificationPermissionIfNeeded()

        setContent {
            val timerViewModel: TimerViewModel = viewModel()
            val uiState by timerViewModel.uiState.collectAsStateWithLifecycle()

            SideEffect {
                val isLight = uiState.themePalette.isLight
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

            LiquidGlassTimerTheme(palette = uiState.themePalette) {
                DisposableEffect(uiState.status) {
                    if (uiState.status == TimerStatus.FINISHED) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                    onDispose {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }

                TimerScreen(
                    uiState = uiState,
                    hasRearDisplay = timerViewModel.hasRearDisplay,
                    onHoursChange = timerViewModel::updateHours,
                    onMinutesChange = timerViewModel::updateMinutes,
                    onSecondsChange = timerViewModel::updateSeconds,
                    onPresetSelect = timerViewModel::applyPresetMinutes,
                    onVibrationIntensityChange = timerViewModel::updateVibrationIntensity,
                    onSelectVibrationPattern = timerViewModel::selectVibrationPattern,
                    onSaveCustomVibration = timerViewModel::saveCustomVibration,
                    onLiveTouchStart = timerViewModel::startLiveTouchHold,
                    onLiveTouchEnd = timerViewModel::stopLiveTouchHold,
                    onPlayCustomPreview = timerViewModel::playCustomTimingsPreview,
                    onTogglePreview = timerViewModel::togglePreviewVibration,
                    onSelectThemePalette = timerViewModel::selectThemePalette,
                    onToggleRearDisplay = timerViewModel::toggleRearDisplay,
                    onStartOrResume = timerViewModel::startOrResume,
                    onPause = timerViewModel::pause,
                    onReset = timerViewModel::reset,
                    onStopAlarm = timerViewModel::stopAlarm,
                    onAddOneMinute = timerViewModel::addOneMinute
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
