package com.liquidglass.timer.alarm

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

/**
 * Process-wide singleton holding all scheduled alarms and the currently ringing
 * alarm state so MainActivity, AlarmRingingActivity, RearTimerActivity, and
 * AlarmForegroundService stay strictly synchronized.
 */
object AlarmRepository {
    private val _alarms = MutableStateFlow<List<AlarmItem>>(emptyList())
    val alarms: StateFlow<List<AlarmItem>> = _alarms.asStateFlow()

    private val _activeRinging = MutableStateFlow<ActiveRingingAlarm?>(null)
    val activeRinging: StateFlow<ActiveRingingAlarm?> = _activeRinging.asStateFlow()

    private val _logs = MutableStateFlow<List<AlarmLogEntry>>(emptyList())
    val logs: StateFlow<List<AlarmLogEntry>> = _logs.asStateFlow()

    @Volatile
    private var store: AlarmStore? = null

    @Volatile
    private var logStore: AlarmLogStore? = null

    fun initialize(context: Context) {
        if (store != null && logStore != null) return
        synchronized(this) {
            if (store == null) {
                val created = AlarmStore(context)
                store = created
                _alarms.value = created.loadAll().sortedWith(compareBy({ it.hour }, { it.minute }, { it.id }))
            }
            if (logStore == null) {
                val createdLogs = AlarmLogStore(context)
                logStore = createdLogs
                _logs.value = createdLogs.loadAll()
            }
        }
    }

    fun nextLogId(context: Context): Long {
        initialize(context)
        return logStore?.nextLogId() ?: System.currentTimeMillis()
    }

    fun photoFileForLog(context: Context, logId: Long): File {
        initialize(context)
        return logStore?.photoFileFor(logId) ?: File(context.applicationContext.filesDir, "wake_${logId}.jpg")
    }

    fun addLog(entry: AlarmLogEntry) {
        _logs.update { current ->
            val next = (listOf(entry) + current.filterNot { it.id == entry.id })
                .sortedByDescending { it.dismissedTimeMillis }
            logStore?.saveAll(next)
            next
        }
    }

    fun deleteLog(logId: Long) {
        _logs.update { current ->
            val removed = current.firstOrNull { it.id == logId }
            logStore?.deletePhotoIfPresent(removed?.photoPath)
            val filtered = current.filterNot { it.id == logId }
            logStore?.saveAll(filtered)
            filtered
        }
    }

    fun clearAllLogs() {
        _logs.update { current ->
            current.forEach { logStore?.deletePhotoIfPresent(it.photoPath) }
            logStore?.saveAll(emptyList())
            emptyList()
        }
    }

    fun nextId(context: Context): Long {
        initialize(context)
        return store?.nextId() ?: System.currentTimeMillis()
    }

    fun getById(id: Long): AlarmItem? = _alarms.value.firstOrNull { it.id == id }

    fun upsert(alarm: AlarmItem) {
        _alarms.update { current ->
            val updated = current.filterNot { it.id == alarm.id } + alarm
            val sorted = updated.sortedWith(compareBy({ it.hour }, { it.minute }, { it.id }))
            store?.saveAll(sorted)
            sorted
        }
    }

    fun delete(alarmId: Long) {
        _alarms.update { current ->
            val filtered = current.filterNot { it.id == alarmId }
            store?.saveAll(filtered)
            filtered
        }
    }

    fun setEnabled(alarmId: Long, enabled: Boolean): AlarmItem? {
        var result: AlarmItem? = null
        _alarms.update { current ->
            val mapped = current.map { item ->
                if (item.id == alarmId) {
                    val next = item.copy(
                        enabled = enabled,
                        snoozeUntilEpochMillis = if (!enabled) null else item.snoozeUntilEpochMillis,
                        snoozeUsedCount = if (!enabled) 0 else item.snoozeUsedCount,
                        activeDeadlineEpochMillis = if (!enabled) null else item.activeDeadlineEpochMillis,
                        firstTriggeredEpochMillis = if (!enabled) null else item.firstTriggeredEpochMillis
                    )
                    result = next
                    next
                } else {
                    item
                }
            }
            store?.saveAll(mapped)
            mapped
        }
        return result
    }

    fun updateRuntimeState(
        alarmId: Long,
        snoozeUntilEpochMillis: Long?,
        snoozeUsedCount: Int,
        activeDeadlineEpochMillis: Long?,
        firstTriggeredEpochMillis: Long? = null,
        preserveFirstTriggered: Boolean = false
    ): AlarmItem? {
        var result: AlarmItem? = null
        _alarms.update { current ->
            val mapped = current.map { item ->
                if (item.id == alarmId) {
                    val next = item.copy(
                        snoozeUntilEpochMillis = snoozeUntilEpochMillis,
                        snoozeUsedCount = snoozeUsedCount,
                        activeDeadlineEpochMillis = activeDeadlineEpochMillis,
                        firstTriggeredEpochMillis = if (preserveFirstTriggered) {
                            item.firstTriggeredEpochMillis
                        } else {
                            firstTriggeredEpochMillis
                        }
                    )
                    result = next
                    next
                } else {
                    item
                }
            }
            store?.saveAll(mapped)
            mapped
        }
        return result
    }

    fun setSnoozeUntil(alarmId: Long, snoozeEpochMillis: Long?): AlarmItem? {
        var result: AlarmItem? = null
        _alarms.update { current ->
            val mapped = current.map { item ->
                if (item.id == alarmId) {
                    val next = item.copy(snoozeUntilEpochMillis = snoozeEpochMillis)
                    result = next
                    next
                } else {
                    item
                }
            }
            store?.saveAll(mapped)
            mapped
        }
        return result
    }

    fun updateMissionQuietUntil(quietUntilEpochMillis: Long?) {
        _activeRinging.update { current ->
            current?.copy(missionQuietUntilEpochMillis = quietUntilEpochMillis)
        }
    }

    fun setActiveRinging(ringing: ActiveRingingAlarm?) {
        _activeRinging.value = ringing
    }
}
