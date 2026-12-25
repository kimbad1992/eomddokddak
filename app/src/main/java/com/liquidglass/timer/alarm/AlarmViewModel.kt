package com.liquidglass.timer.alarm

import android.app.Application
import android.app.NotificationManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.liquidglass.timer.alert.AlertController
import com.liquidglass.timer.data.TimerRepository
import com.liquidglass.timer.model.VibrationPattern
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalTime

class AlarmViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val vibrationPreview = AlertController(appContext)
    private val soundPreview = AlarmSoundController(appContext)
    private var previewJob: Job? = null
    private var toastJob: Job? = null

    val alarms: StateFlow<List<AlarmItem>> = AlarmRepository.alarms
    val activeRinging: StateFlow<ActiveRingingAlarm?> = AlarmRepository.activeRinging
    val alarmLogs: StateFlow<List<AlarmLogEntry>> = AlarmRepository.logs

    private val _isPreviewing = MutableStateFlow(false)
    val isPreviewing: StateFlow<Boolean> = _isPreviewing.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    init {
        AlarmRepository.initialize(appContext)
        TimerRepository.initialize(appContext)
    }

    fun createNewDraft(): AlarmItem {
        val suggested = LocalTime.now().plusMinutes(10)
        val timerState = TimerRepository.state.value
        return AlarmItem(
            id = AlarmRepository.nextId(appContext),
            hour = suggested.hour,
            minute = suggested.minute,
            label = "",
            enabled = true,
            repeatDays = emptySet(),
            soundEnabled = true,
            soundUri = BuiltInAlarmSound.HORN_WAKEUP.uriString,
            soundTitle = BuiltInAlarmSound.HORN_WAKEUP.displayName,
            soundStartMs = 0L,
            soundEndMs = 0L,
            vibrationEnabled = true,
            vibrationIntensity = timerState.vibrationIntensity,
            vibrationPattern = timerState.vibrationPattern,
            customVibrationTimings = timerState.customVibrationTimings,
            snoozeMinutes = 5,
            snoozeUntilEpochMillis = null
        )
    }

    fun saveAlarm(draft: AlarmItem) {
        stopPreview()
        val normalized = draft.copy(
            enabled = true,
            snoozeUntilEpochMillis = null
        )
        AlarmRepository.upsert(normalized)
        pruneUnusedMediaAsync()
        AlarmScheduler.cancelSnooze(appContext, normalized.id)
        cancelSnoozeNotification(normalized.id)
        val triggerAt = AlarmScheduler.schedulePrimary(appContext, normalized)
        if (triggerAt != null) {
            val remaining = AlarmScheduleCalculator.formatRemainingUntil(triggerAt)
            showBanner("${normalized.formattedPeriodKr} ${normalized.formattedTime12} · $remaining")
        }
    }

    fun toggleAlarm(alarmId: Long, enabled: Boolean) {
        val updated = AlarmRepository.setEnabled(alarmId, enabled) ?: return
        if (enabled) {
            val triggerAt = AlarmScheduler.schedulePrimary(appContext, updated)
            if (triggerAt != null) {
                val remaining = AlarmScheduleCalculator.formatRemainingUntil(triggerAt)
                showBanner("${updated.formattedPeriodKr} ${updated.formattedTime12} · $remaining")
            }
        } else {
            AlarmScheduler.cancelAllForAlarm(appContext, alarmId)
            cancelSnoozeNotification(alarmId)
            showBanner("알람이 꺼졌습니다")
        }
    }

    fun deleteAlarm(alarmId: Long) {
        AlarmScheduler.cancelAllForAlarm(appContext, alarmId)
        cancelSnoozeNotification(alarmId)
        AlarmRepository.delete(alarmId)
        pruneUnusedMediaAsync()
        showBanner("알람이 삭제되었습니다")
    }

    fun testRingAlarm(alarm: AlarmItem) {
        stopPreview()
        AlarmForegroundService.launchTestRing(
            context = appContext,
            alarmId = alarm.id,
            simulateDeadline = alarm.deadlineEnabled && alarm.missionType.requiresMissionUi
        )
    }

    fun cancelSnooze(alarmId: Long) {
        AlarmForegroundService.sendAction(
            context = appContext,
            action = AlarmForegroundService.ACTION_CANCEL_SNOOZE,
            alarmId = alarmId
        )
        showBanner("다시 알림이 해제되었습니다")
    }

    fun deleteAlarmLog(logId: Long) {
        AlarmRepository.deleteLog(logId)
    }

    fun clearAllAlarmLogs() {
        AlarmRepository.clearAllLogs()
        showBanner("기상 로그가 모두 삭제되었습니다")
    }

    fun toggleEditorPreview(config: AlarmPreviewConfig) {
        if (_isPreviewing.value) {
            stopPreview()
            return
        }
        if (!config.soundEnabled && !config.vibrationEnabled) return

        previewJob?.cancel()
        _isPreviewing.value = true
        if (config.soundEnabled) {
            soundPreview.playPreview(
                soundUriString = config.soundUri,
                startMs = config.soundStartMs,
                endMs = config.soundEndMs
            )
        }
        if (config.vibrationEnabled) {
            vibrationPreview.playPreview(
                intensityPercent = config.vibrationIntensity,
                pattern = config.vibrationPattern,
                customTimings = config.customTimings
            )
        }
        val durationMs = when {
            config.soundEnabled && (config.soundStartMs > 0L || config.soundEndMs > 0L) -> 12_000L
            config.soundEnabled -> 6_500L
            config.vibrationPattern == VibrationPattern.CUSTOM -> (config.customTimings.sum() + 180L).coerceIn(800L, 6_000L)
            else -> 1_200L
        }
        previewJob = viewModelScope.launch {
            delay(durationMs)
            stopPreview()
        }
    }

    private fun pruneUnusedMediaAsync() {
        val referenced = AlarmRepository.alarms.value.mapNotNull { it.soundUri }.toSet()
        viewModelScope.launch(Dispatchers.IO) {
            AlarmMediaHelper.pruneUnusedMediaFiles(appContext, referenced)
        }
    }

    fun playStrengthSample(intensityPercent: Int) {
        vibrationPreview.playStrengthSample(intensityPercent)
    }

    fun startLiveTouchHold(intensityPercent: Int) {
        stopPreview()
        vibrationPreview.startLiveTouchHold(intensityPercent)
    }

    fun stopLiveTouchHold() {
        vibrationPreview.stopAll()
    }

    fun playCustomTimingsPreview(timings: List<Long>, intensityPercent: Int) {
        stopPreview()
        _isPreviewing.value = true
        vibrationPreview.playPreview(
            intensityPercent = intensityPercent,
            pattern = VibrationPattern.CUSTOM,
            customTimings = timings
        )
        previewJob = viewModelScope.launch {
            delay((timings.sum() + 180L).coerceIn(700L, 6_000L))
            stopPreview()
        }
    }

    fun stopPreview() {
        previewJob?.cancel()
        previewJob = null
        soundPreview.stop()
        vibrationPreview.stopAll()
        _isPreviewing.value = false
    }

    private fun cancelSnoozeNotification(alarmId: Long) {
        val nm = appContext.getSystemService(NotificationManager::class.java)
        nm?.cancel(AlarmForegroundService.snoozeNotificationId(alarmId))
    }

    private fun showBanner(message: String) {
        toastJob?.cancel()
        _statusBanner.value = message
        toastJob = viewModelScope.launch {
            delay(2_800L)
            _statusBanner.value = null
        }
    }

    override fun onCleared() {
        stopPreview()
        toastJob?.cancel()
        super.onCleared()
    }
}
