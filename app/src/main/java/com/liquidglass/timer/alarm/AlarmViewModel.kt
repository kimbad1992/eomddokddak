package com.liquidglass.timer.alarm

import android.app.Application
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalTime

class AlarmViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val vibrationPreview = AlertController(appContext)
    private val soundPreview = AlarmSoundController(appContext)
    private var previewJob: Job? = null
    private var toastJob: Job? = null
    private var undoExpireJob: Job? = null
    private var highlightSequence: Long = 0L

    val alarms: StateFlow<List<AlarmItem>> = AlarmRepository.alarms
    val activeRinging: StateFlow<ActiveRingingAlarm?> = AlarmRepository.activeRinging
    val alarmLogs: StateFlow<List<AlarmLogEntry>> = AlarmRepository.logs
    val lastReadLogId: StateFlow<Long> = AlarmRepository.lastReadLogId
    val savedSounds: StateFlow<List<SavedAlarmSound>> = AlarmRepository.savedSounds

    private val _isPreviewing = MutableStateFlow(false)
    val isPreviewing: StateFlow<Boolean> = _isPreviewing.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _undoToastState = MutableStateFlow(AlarmUndoToastState())
    val undoToastState: StateFlow<AlarmUndoToastState> = _undoToastState.asStateFlow()

    private val _restoredHighlightTokens = MutableStateFlow<Map<Long, Long>>(emptyMap())
    val restoredHighlightTokens: StateFlow<Map<Long, Long>> = _restoredHighlightTokens.asStateFlow()

    private val _latestRestoredFocus = MutableStateFlow<RestoredAlarmFocus?>(null)
    val latestRestoredFocus: StateFlow<RestoredAlarmFocus?> = _latestRestoredFocus.asStateFlow()

    init {
        AlarmRepository.initialize(appContext)
        TimerRepository.initialize(appContext)
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { AlarmScheduler.rescheduleAll(appContext, RescheduleReason.APP_START) }
        }
    }

    fun createNewDraft(): AlarmItem {
        var suggested = LocalTime.now().plusMinutes(10)
        val existingOneShots = AlarmRepository.alarms.value
            .filter { it.repeatDays.isEmpty() }
            .map { it.hour to it.minute }
            .toSet()
        for (step in 0 until 60) {
            val candidate = suggested.plusMinutes(step.toLong())
            if ((candidate.hour to candidate.minute) !in existingOneShots) {
                suggested = candidate
                break
            }
        }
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

    private fun openPendingMission(alarmId: Long): Boolean {
        if (AlarmRepository.getById(alarmId)?.hasMissionInProgress != true) return false
        AlarmScheduler.resumeMission(appContext, alarmId)
        return true
    }

    fun saveAlarm(draft: AlarmItem) {
        stopPreview()
        if (openPendingMission(draft.id)) return
        val conflict = AlarmConflictDetector.findTimeConflict(draft, AlarmRepository.alarms.value)
        if (conflict != null && conflict.kind == AlarmConflictKind.EXACT_DUPLICATE) {
            showBanner(AlarmConflictDetector.formatConflictSummary(conflict))
            return
        }
        val normalized = resolveGroup(draft).copy(
            enabled = true,
            soundVolumePercent = AlarmAudioUtils.clampSoundVolumePercent(draft.soundVolumePercent),
            deleteAfterRing = draft.deleteAfterRing && draft.repeatDays.isEmpty(),
            memo = draft.memo.trim().take(AlarmItem.MAX_MEMO_LENGTH),
            snoozeUntilEpochMillis = null,
            snoozeUsedCount = 0,
            activeDeadlineEpochMillis = null,
            firstTriggeredEpochMillis = null,
            scheduledTriggerEpochMillis = null
        )
        if (AlarmRepository.activeRinging.value != null) {
            AlarmForegroundService.sendAction(
                appContext,
                AlarmForegroundService.ACTION_CANCEL_EXTERNAL,
                normalized.id
            )
        }
        AlarmRepository.upsert(normalized)
        if (normalized.soundEnabled) {
            AlarmRepository.recordSavedSound(normalized.soundUri, normalized.soundTitle)
        }
        _undoToastState.update { it.removeById(normalized.id) }
        pruneUnusedMediaAsync()
        AlarmScheduler.cancelFollowUps(appContext, normalized.id)
        cancelSnoozeNotification(normalized.id)
        val triggerAt = AlarmScheduler.schedulePrimary(appContext, normalized)
        if (triggerAt != null) {
            val remaining = AlarmScheduleCalculator.formatRemainingUntil(triggerAt)
            showBanner("${normalized.formattedPeriodKr} ${normalized.formattedTime12} · $remaining")
        }
    }

    /**
     * Resolves the group on [draft]: a blank name ungroups it; a name matching an
     * existing group reuses that group's id; a kept id with a changed name renames
     * the whole group; otherwise a fresh group id is allocated.
     */
    private fun resolveGroup(draft: AlarmItem): AlarmItem {
        val name = draft.groupName.trim()
        if (name.isBlank()) {
            return draft.copy(groupId = 0L, groupName = "")
        }
        val current = AlarmRepository.alarms.value
        val sameNameGroup = current.firstOrNull {
            it.groupId != 0L && it.groupName == name && it.id != draft.id
        }
        if (sameNameGroup != null) {
            return draft.copy(groupId = sameNameGroup.groupId, groupName = name)
        }
        if (draft.groupId != 0L) {
            // Editing an alarm in an existing group and renaming it.
            if (current.any { it.id != draft.id && it.groupId == draft.groupId }) {
                AlarmRepository.renameGroup(draft.groupId, name)
            }
            return draft.copy(groupName = name)
        }
        return draft.copy(groupId = AlarmRepository.nextGroupId(appContext), groupName = name)
    }

    /** Enables or disables every alarm in [groupId], rescheduling/cancelling each one. */
    fun setGroupEnabled(groupId: Long, enabled: Boolean) {
        if (groupId == 0L) return
        val updated = AlarmRepository.setGroupEnabled(groupId, enabled)
        if (updated.isEmpty()) {
            alarms.value.firstOrNull { it.groupId == groupId && it.hasMissionInProgress }?.let { openPendingMission(it.id) }
            return
        }
        if (enabled) {
            var nextTrigger: Long? = null
            for (alarm in updated) {
                val triggerAt = AlarmScheduler.schedulePrimary(appContext, alarm)
                if (triggerAt != null && (nextTrigger == null || triggerAt < nextTrigger)) {
                    nextTrigger = triggerAt
                }
            }
            if (nextTrigger != null) {
                showBanner("그룹 알람 ${updated.size}개가 켜졌습니다 · ${AlarmScheduleCalculator.formatRemainingUntil(nextTrigger)}")
            } else {
                showBanner("그룹 알람 ${updated.size}개가 켜졌습니다")
            }
        } else {
            val hasActiveService = AlarmRepository.activeRinging.value != null
            for (alarm in updated) {
                AlarmScheduler.cancelAllForAlarm(appContext, alarm.id)
                cancelSnoozeNotification(alarm.id)
                if (hasActiveService) {
                    AlarmForegroundService.sendAction(appContext, AlarmForegroundService.ACTION_CANCEL_EXTERNAL, alarm.id)
                }
            }
            showBanner("그룹 알람 ${updated.size}개가 꺼졌습니다")
        }
    }

    fun toggleAlarm(alarmId: Long, enabled: Boolean) {
        if (openPendingMission(alarmId)) return
        val updated = AlarmRepository.setEnabled(alarmId, enabled, synchronous = true) ?: return
        if (enabled) {
            val triggerAt = AlarmScheduler.schedulePrimary(appContext, updated)
            if (triggerAt != null) {
                val remaining = AlarmScheduleCalculator.formatRemainingUntil(triggerAt)
                showBanner("${updated.formattedPeriodKr} ${updated.formattedTime12} · $remaining")
            }
        } else {
            AlarmScheduler.cancelAllForAlarm(appContext, alarmId)
            cancelSnoozeNotification(alarmId)
            if (AlarmRepository.activeRinging.value != null) {
                AlarmForegroundService.sendAction(appContext, AlarmForegroundService.ACTION_CANCEL_EXTERNAL, alarmId)
            }
            showBanner("알람이 꺼졌습니다")
        }
    }

    fun deleteAlarm(alarmId: Long) {
        deleteAlarms(setOf(alarmId))
    }

    /**
     * Deletes one or more selected alarms atomically and pushes the entire batch onto
     * the LIFO multi-undo stack so users can restore them one by one or all at once.
     */
    fun deleteAlarms(alarmIds: Set<Long>) {
        if (alarmIds.isEmpty()) return
        val selected = alarms.value.filter { it.id in alarmIds }
        val deletedList = selected.filterNot { it.hasMissionInProgress }
        val deletableIds = deletedList.mapTo(mutableSetOf()) { it.id }
        if (deletedList.size < selected.size) showBanner("진행 중인 미션 알람은 유지됩니다")
        if (deletableIds.isEmpty()) {
            selected.firstOrNull()?.let { openPendingMission(it.id) }
            return
        }
        val hasActiveService = AlarmRepository.activeRinging.value != null
        for (alarmId in deletableIds) {
            AlarmScheduler.cancelAllForAlarm(appContext, alarmId)
            cancelSnoozeNotification(alarmId)
            if (hasActiveService) {
                AlarmForegroundService.sendAction(appContext, AlarmForegroundService.ACTION_CANCEL_EXTERNAL, alarmId)
            }
        }
        AlarmRepository.deleteAll(deletableIds)
        if (deletedList.isNotEmpty()) {
            val sanitizedBatch = deletedList.map { deleted ->
                deleted.copy(
                    snoozeUntilEpochMillis = null,
                    snoozeUsedCount = 0,
                    activeDeadlineEpochMillis = null,
                    firstTriggeredEpochMillis = null,
                    scheduledTriggerEpochMillis = null
                )
            }
            _restoredHighlightTokens.update { it - deletableIds }
            _undoToastState.update { it.pushAll(sanitizedBatch) }
            scheduleUndoTimeout()
        }
        pruneUnusedMediaAsync()
    }

    /** Restores the most recently deleted alarm from the multi-undo stack, rescheduling if enabled. */
    fun restoreDeleted() {
        val (restoredRaw, nextState) = _undoToastState.value.popLatest()
        if (restoredRaw == null) return
        val restored = restoredRaw.copy(
            snoozeUntilEpochMillis = null,
            snoozeUsedCount = 0,
            activeDeadlineEpochMillis = null,
            firstTriggeredEpochMillis = null,
            scheduledTriggerEpochMillis = null
        )
        _undoToastState.value = nextState
        AlarmRepository.upsert(restored)
        if (restored.enabled) {
            AlarmScheduler.schedulePrimary(appContext, restored)
        }
        markAlarmsRestored(listOf(restored))
        if (nextState.isVisible) {
            scheduleUndoTimeout()
        } else {
            undoExpireJob?.cancel()
            undoExpireJob = null
        }
    }

    /** Restores every deleted alarm currently held in the multi-undo stack. */
    fun restoreAllDeleted() {
        val (restoredListRaw, nextState) = _undoToastState.value.popAll()
        if (restoredListRaw.isEmpty()) return
        val restoredList = restoredListRaw.map {
            it.copy(
                snoozeUntilEpochMillis = null,
                snoozeUsedCount = 0,
                activeDeadlineEpochMillis = null,
                firstTriggeredEpochMillis = null,
                scheduledTriggerEpochMillis = null
            )
        }
        _undoToastState.value = nextState
        undoExpireJob?.cancel()
        undoExpireJob = null
        AlarmRepository.upsertAll(restoredList)
        for (alarm in restoredList) {
            if (alarm.enabled) {
                AlarmScheduler.schedulePrimary(appContext, alarm)
            }
        }
        markAlarmsRestored(restoredList)
    }

    fun dismissDeleted() {
        undoExpireJob?.cancel()
        undoExpireJob = null
        _undoToastState.update { it.clear() }
        pruneUnusedMediaAsync()
    }

    private fun scheduleUndoTimeout() {
        undoExpireJob?.cancel()
        val timeoutMs = _undoToastState.value.durationMillis
        undoExpireJob = viewModelScope.launch {
            delay(timeoutMs)
            dismissDeleted()
        }
    }

    private fun markAlarmsRestored(restoredAlarms: List<AlarmItem>) {
        if (restoredAlarms.isEmpty()) return
        val newTokens = restoredAlarms.associate { alarm ->
            highlightSequence += 1L
            alarm.id to highlightSequence
        }
        _restoredHighlightTokens.update { it + newTokens }
        val focusAlarm = restoredAlarms.first()
        _latestRestoredFocus.value = RestoredAlarmFocus(
            alarmId = focusAlarm.id,
            token = newTokens.getValue(focusAlarm.id)
        )
        newTokens.forEach { (id, token) ->
            viewModelScope.launch {
                delay(RESTORE_HIGHLIGHT_DURATION_MS)
                _restoredHighlightTokens.update { current ->
                    if (current[id] == token) current - id else current
                }
            }
        }
    }

    fun testRingAlarm(alarm: AlarmItem) {
        stopPreview()
        if (openPendingMission(alarm.id)) return
        AlarmForegroundService.launchTestRing(
            context = appContext,
            alarmId = alarm.id,
            simulateDeadline = alarm.deadlineEnabled && alarm.missionType.requiresMissionUi
        )
    }

    fun cancelSnooze(alarmId: Long) {
        if (openPendingMission(alarmId)) return
        AlarmScheduler.cancelSnoozeAndReschedule(appContext, alarmId)
        showBanner("다시 알림이 해제되었습니다")
    }

    fun deleteAlarmLog(logId: Long) {
        AlarmRepository.deleteLog(logId)
    }

    fun clearAllAlarmLogs() {
        AlarmRepository.clearAllLogs()
        showBanner("기상 로그가 모두 삭제되었습니다")
    }

    fun markAllAlarmLogsRead() {
        AlarmRepository.markAllLogsRead()
    }

    fun recordSavedSound(uriString: String?, title: String) {
        AlarmRepository.recordSavedSound(uriString, title)
    }

    fun removeSavedSound(uriString: String) {
        AlarmRepository.removeSavedSound(uriString)
        pruneUnusedMediaAsync()
    }

    fun updatePreviewVolume(volumePercent: Int) {
        if (_isPreviewing.value) {
            soundPreview.updateLiveVolume(volumePercent)
        }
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
                endMs = config.soundEndMs,
                volumePercent = config.soundVolumePercent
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
        val activeUris = AlarmRepository.alarms.value.mapNotNull { it.soundUri }
        val undoUris = _undoToastState.value.deletedAlarms.mapNotNull { it.soundUri }
        val savedUris = AlarmRepository.savedSounds.value.map { it.uriString }
        val referenced = (activeUris + undoUris + savedUris).toSet()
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
        AlarmNotificationHelper.cancelSnoozeNotification(appContext, alarmId)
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
        soundPreview.release()
        toastJob?.cancel()
        undoExpireJob?.cancel()
        super.onCleared()
    }

    companion object {
        private const val RESTORE_HIGHLIGHT_DURATION_MS = 2_600L
    }
}
