package com.liquidglass.timer.viewmodel

import android.app.Application
import android.os.SystemClock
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class WearableTestUiState(
    val isContinuousRunning: Boolean = false,
    val sentCount: Int = 0,
    val statusMessage: String? = null,
    val wristAcknowledged: Boolean = false
)

class TimerViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val previewController = AlertController(appContext)
    private var previewJob: Job? = null
    private var wearableTestJob: Job? = null

    val uiState: StateFlow<TimerUiState> = TimerRepository.state
    val hasRearDisplay: Boolean = RearDisplayController.hasRearDisplay(appContext)

    private val _wearableTestState = MutableStateFlow(WearableTestUiState())
    val wearableTestState: StateFlow<WearableTestUiState> = _wearableTestState.asStateFlow()

    init {
        TimerRepository.initialize(appContext)
        viewModelScope.launch {
            WearableNotificationBridge.wristTestAckCounter.drop(1).collect {
                wearableTestJob?.cancel()
                wearableTestJob = null
                WearableNotificationBridge.cancelWearableTestAlert(appContext)
                val previousCount = _wearableTestState.value.sentCount
                _wearableTestState.value = WearableTestUiState(
                    isContinuousRunning = false,
                    sentCount = previousCount,
                    statusMessage = "손목에서 테스트 응답이 확인되었습니다",
                    wristAcknowledged = true
                )
            }
        }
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
            stopWearableTest(clearMessage = true)
            WearableNotificationBridge.cancelAllActiveAlerts(
                context = appContext,
                alarmIds = AlarmRepository.alarms.value.map { it.id }
            )
        }
    }

    fun setWearableRepeatIntervalSeconds(seconds: Int) {
        TimerRepository.setWearableRepeatIntervalSeconds(seconds)
        if (seconds <= 0 && _wearableTestState.value.isContinuousRunning) {
            stopWearableTest(clearMessage = false, stoppedMessage = "연속 진동을 꺼서 테스트가 중지되었습니다")
        }
    }

    fun sendSingleWearableTest() {
        stopWearableTest(clearMessage = true)
        if (!WearableNotificationBridge.isEnabled()) return
        val sent = WearableNotificationBridge.postWearableTestAlert(
            context = appContext,
            isContinuous = false,
            pulseIndex = 0,
            elapsedMillis = 0L,
            cancelPrior = true
        )
        _wearableTestState.value = WearableTestUiState(
            isContinuousRunning = false,
            sentCount = if (sent) 1 else 0,
            statusMessage = if (sent) {
                "1회 테스트 알림을 전송했습니다 · 손목 버튼으로 응답을 확인하세요"
            } else {
                "테스트 알림 전송에 실패했습니다"
            },
            wristAcknowledged = false
        )
    }

    fun toggleContinuousWearableTest(
        fallbackIntervalSeconds: Int = TimerUiState.DEFAULT_WEARABLE_REPEAT_SECONDS
    ) {
        if (_wearableTestState.value.isContinuousRunning) {
            stopWearableTest(clearMessage = false, stoppedMessage = "연속 진동 테스트를 중지했습니다")
            return
        }
        if (!WearableNotificationBridge.isEnabled()) return

        val safeFallbackSec = TimerUiState.normalizeWearableRepeatSeconds(fallbackIntervalSeconds)
            .takeIf { it > 0 } ?: TimerUiState.DEFAULT_WEARABLE_REPEAT_SECONDS

        wearableTestJob?.cancel()
        val startedElapsedMs = SystemClock.elapsedRealtime()
        val initialSent = WearableNotificationBridge.postWearableTestAlert(
            context = appContext,
            isContinuous = true,
            pulseIndex = 0,
            elapsedMillis = 0L,
            cancelPrior = true
        )
        if (!initialSent) {
            _wearableTestState.value = WearableTestUiState(
                isContinuousRunning = false,
                sentCount = 0,
                statusMessage = "연속 진동 테스트 시작에 실패했습니다",
                wristAcknowledged = false
            )
            return
        }

        val initialIntervalSec = uiState.value.wearableRepeatIntervalSeconds
            .takeIf { it > 0 } ?: safeFallbackSec
        _wearableTestState.value = WearableTestUiState(
            isContinuousRunning = true,
            sentCount = 1,
            statusMessage = "${initialIntervalSec}초 간격 연속 진동 테스트 중 (1회 전송)",
            wristAcknowledged = false
        )

        wearableTestJob = viewModelScope.launch {
            var pulseIndex = 0
            var lastShownSec = 0L
            while (isActive) {
                val intervalSec = uiState.value.wearableRepeatIntervalSeconds
                    .takeIf { it > 0 } ?: safeFallbackSec
                val intervalMs = intervalSec * 1_000L
                val waitBeforeCancelMs = (intervalMs - WearableNotificationBridge.CANCEL_BEFORE_REPOST_GAP_MS)
                    .coerceAtLeast(500L)
                delay(waitBeforeCancelMs)

                if (!WearableNotificationBridge.isEnabled()) {
                    WearableNotificationBridge.cancelWearableTestAlert(appContext)
                    _wearableTestState.value = WearableTestUiState()
                    break
                }
                val elapsedBeforeCancel = SystemClock.elapsedRealtime() - startedElapsedMs
                if (elapsedBeforeCancel >= WearableNotificationBridge.TEST_CONTINUOUS_MAX_DURATION_MS) {
                    WearableNotificationBridge.cancelWearableTestAlert(appContext)
                    _wearableTestState.value = WearableTestUiState(
                        isContinuousRunning = false,
                        sentCount = pulseIndex + 1,
                        statusMessage = "연속 진동 테스트 완료 (${pulseIndex + 1}회 전송)",
                        wristAcknowledged = false
                    )
                    break
                }

                WearableNotificationBridge.cancelWearableTestAlert(appContext)
                delay(WearableNotificationBridge.CANCEL_BEFORE_REPOST_GAP_MS)

                if (!WearableNotificationBridge.isEnabled()) break
                val elapsedNow = (SystemClock.elapsedRealtime() - startedElapsedMs).coerceAtLeast(0L)
                pulseIndex += 1
                val rawSec = (elapsedNow / 1_000L).coerceAtLeast(pulseIndex.toLong())
                val monotonicSec = maxOf(rawSec, lastShownSec + 1L)
                lastShownSec = monotonicSec

                WearableNotificationBridge.postWearableTestAlert(
                    context = appContext,
                    isContinuous = true,
                    pulseIndex = pulseIndex,
                    elapsedMillis = monotonicSec * 1_000L,
                    cancelPrior = false
                )
                val activeIntervalSec = uiState.value.wearableRepeatIntervalSeconds
                    .takeIf { it > 0 } ?: safeFallbackSec
                _wearableTestState.value = WearableTestUiState(
                    isContinuousRunning = true,
                    sentCount = pulseIndex + 1,
                    statusMessage = "${activeIntervalSec}초 간격 연속 진동 테스트 중 (${pulseIndex + 1}회 전송)",
                    wristAcknowledged = false
                )
            }
        }
    }

    fun stopWearableTest(clearMessage: Boolean = true, stoppedMessage: String? = null) {
        wearableTestJob?.cancel()
        wearableTestJob = null
        WearableNotificationBridge.cancelWearableTestAlert(appContext)
        val prev = _wearableTestState.value
        _wearableTestState.value = if (clearMessage) {
            WearableTestUiState()
        } else {
            prev.copy(
                isContinuousRunning = false,
                statusMessage = stoppedMessage ?: prev.statusMessage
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
        stopWearableTest(clearMessage = true)
        super.onCleared()
    }
}
