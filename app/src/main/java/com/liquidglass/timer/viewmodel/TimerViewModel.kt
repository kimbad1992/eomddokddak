package com.liquidglass.timer.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.liquidglass.timer.alarm.AlarmRepository
import com.liquidglass.timer.alert.AlertController
import com.liquidglass.timer.data.TimerRepository
import com.liquidglass.timer.model.LiquidThemePalette
import com.liquidglass.timer.model.TimerStatus
import com.liquidglass.timer.model.TimerUiState
import com.liquidglass.timer.model.VibrationPattern
import com.liquidglass.timer.rear.RearDisplayController
import com.liquidglass.timer.service.TimerForegroundService
import com.liquidglass.timer.service.WearableNotificationBridge
import dev.glassomui.GlassStyle
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class TimerViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val previewController = AlertController(appContext)
    private var previewJob: Job? = null

    val uiState: StateFlow<TimerUiState> = TimerRepository.state
    val hasRearDisplay: Boolean = RearDisplayController.hasRearDisplay(appContext)

    init {
        TimerRepository.initialize(appContext)
    }

    fun updateHours(hours: Int) {
        val current = uiState.value
        TimerRepository.updateDuration(hours, current.selectedMinutes, current.selectedSeconds)
    }

    fun updateMinutes(minutes: Int) {
        val current = uiState.value
        TimerRepository.updateDuration(current.selectedHours, minutes, current.selectedSeconds)
    }

    fun updateSeconds(seconds: Int) {
        val current = uiState.value
        TimerRepository.updateDuration(current.selectedHours, current.selectedMinutes, seconds)
    }

    fun applyPresetMinutes(minutes: Int) {
        val h = minutes / 60
        val m = minutes % 60
        TimerRepository.updateDuration(h, m, 0)
    }

    fun updateVibrationIntensity(intensityPercent: Int, sampleHaptic: Boolean = false) {
        val clamped = intensityPercent.coerceIn(10, 100)
        TimerRepository.setVibrationIntensity(clamped)
        if (sampleHaptic && uiState.value.status != TimerStatus.FINISHED) {
            previewController.playStrengthSample(clamped)
        }
        if (uiState.value.status == TimerStatus.FINISHED) {
            TimerForegroundService.sendAction(appContext, TimerForegroundService.ACTION_REFRESH_ALERT)
        }
    }

    fun selectVibrationPattern(pattern: VibrationPattern) {
        TimerRepository.setVibrationPattern(pattern)
        if (uiState.value.status == TimerStatus.FINISHED) {
            TimerForegroundService.sendAction(appContext, TimerForegroundService.ACTION_REFRESH_ALERT)
        } else {
            playShortPatternPreview(pattern, uiState.value.customVibrationTimings)
        }
    }

    fun saveCustomVibration(timings: List<Long>) {
        TimerRepository.setCustomVibrationTimings(timings)
        if (uiState.value.status == TimerStatus.FINISHED) {
            TimerForegroundService.sendAction(appContext, TimerForegroundService.ACTION_REFRESH_ALERT)
        } else {
            playShortPatternPreview(VibrationPattern.CUSTOM, timings)
        }
    }

    fun startLiveTouchHold() {
        previewJob?.cancel()
        TimerRepository.setTestingVibration(false)
        previewController.startLiveTouchHold(uiState.value.vibrationIntensity)
    }

    fun stopLiveTouchHold() {
        previewController.stopAll()
    }

    fun playCustomTimingsPreview(timings: List<Long>) {
        playShortPatternPreview(VibrationPattern.CUSTOM, timings)
    }

    fun selectThemePalette(palette: LiquidThemePalette) {
        TimerRepository.setThemePalette(palette)
        if (uiState.value.status != TimerStatus.IDLE) {
            TimerForegroundService.sendAction(appContext, TimerForegroundService.ACTION_REFRESH_ALERT)
        }
    }

    fun selectGlassStyle(style: GlassStyle) = TimerRepository.setGlassStyle(style)

    fun updateGlassOpacity(opacityPercent: Int) {
        TimerRepository.setGlassOpacity(opacityPercent)
    }

    fun toggleRearDisplay() {
        val newValue = !uiState.value.rearDisplayEnabled
        TimerRepository.setRearDisplayEnabled(newValue)
        if (newValue) {
            RearDisplayController.launchOnRearDisplay(appContext)
        } else {
            RearDisplayController.dismissRearDisplay(appContext)
        }
    }

    fun setWearableBridgeEnabled(enabled: Boolean) {
        TimerRepository.setWearableBridgeEnabled(enabled)
        if (!enabled) {
            WearableNotificationBridge.cancelAllActiveAlerts(
                context = appContext,
                alarmIds = AlarmRepository.alarms.value.map { it.id }
            )
        }
    }

    fun togglePreviewVibration() {
        val current = uiState.value
        if (current.status == TimerStatus.FINISHED) return

        if (current.isTestingVibration) {
            stopPreview()
            return
        }

        playShortPatternPreview(current.vibrationPattern, current.customVibrationTimings)
    }

    private fun playShortPatternPreview(pattern: VibrationPattern, customTimings: List<Long>) {
        previewJob?.cancel()
        TimerRepository.setTestingVibration(true)
        previewController.playPreview(
            intensityPercent = uiState.value.vibrationIntensity,
            pattern = pattern,
            customTimings = customTimings
        )
        val totalDurationMs = if (pattern == VibrationPattern.CUSTOM) {
            (customTimings.sum() + 180L).coerceIn(700L, 6_000L)
        } else {
            1_100L
        }
        previewJob = viewModelScope.launch {
            delay(totalDurationMs)
            stopPreview()
        }
    }

    private fun stopPreview() {
        previewJob?.cancel()
        previewController.stopAll()
        TimerRepository.setTestingVibration(false)
    }

    fun startOrResume() {
        stopPreview()
        val current = uiState.value
        when (current.status) {
            TimerStatus.IDLE -> {
                val duration = current.configuredDurationMillis
                if (duration > 0L) {
                    TimerForegroundService.sendAction(
                        context = appContext,
                        action = TimerForegroundService.ACTION_START,
                        durationMillis = duration,
                        useForegroundStart = true
                    )
                    if (hasRearDisplay && current.rearDisplayEnabled) {
                        RearDisplayController.launchOnRearDisplay(appContext)
                    }
                }
            }
            TimerStatus.PAUSED -> {
                TimerForegroundService.sendAction(
                    context = appContext,
                    action = TimerForegroundService.ACTION_RESUME,
                    useForegroundStart = true
                )
            }
            TimerStatus.RUNNING, TimerStatus.FINISHED -> Unit
        }
    }

    fun pause() {
        TimerForegroundService.sendAction(appContext, TimerForegroundService.ACTION_PAUSE)
    }

    fun reset() {
        stopPreview()
        TimerForegroundService.sendAction(appContext, TimerForegroundService.ACTION_RESET)
    }

    fun stopAlarm() {
        stopPreview()
        TimerForegroundService.sendAction(appContext, TimerForegroundService.ACTION_STOP_ALARM)
    }

    fun addOneMinute() {
        stopPreview()
        val useForeground = uiState.value.status == TimerStatus.FINISHED
        TimerForegroundService.sendAction(
            context = appContext,
            action = TimerForegroundService.ACTION_ADD_ONE_MINUTE,
            useForegroundStart = useForeground
        )
    }

    override fun onCleared() {
        stopPreview()
        super.onCleared()
    }
}
