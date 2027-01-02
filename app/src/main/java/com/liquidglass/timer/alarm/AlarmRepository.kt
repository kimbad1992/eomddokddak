package com.liquidglass.timer.alarm

import android.content.Context
import android.os.UserManager
import com.liquidglass.timer.alarm.mission.NfcObservation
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

    private val _lastReadLogId = MutableStateFlow(0L)
    val lastReadLogId: StateFlow<Long> = _lastReadLogId.asStateFlow()

    private val _savedSounds = MutableStateFlow<List<SavedAlarmSound>>(emptyList())
    val savedSounds: StateFlow<List<SavedAlarmSound>> = _savedSounds.asStateFlow()

    private val _savedNfcTags = MutableStateFlow<List<SavedNfcTag>>(emptyList())
    val savedNfcTags: StateFlow<List<SavedNfcTag>> = _savedNfcTags.asStateFlow()

    @Volatile
    private var store: AlarmStore? = null

    @Volatile
    private var logStore: AlarmLogStore? = null

    fun initialize(context: Context) {
        val unlocked = isUserUnlocked(context)
        if (store != null && (logStore != null || !unlocked)) return
        synchronized(this) {
            if (store == null) {
                val created = AlarmStore(context)
                store = created
                val loadedAlarms = created.loadAll().sortedWith(compareBy({ it.hour }, { it.minute }, { it.id }))
                _alarms.value = loadedAlarms
                val loadedSounds = created.loadSavedSounds()
                val seeded = SavedAlarmSoundLibrary.seedFromAlarms(loadedSounds, loadedAlarms)
                    .filter { AlarmMediaHelper.isLocalFilePresentIfFileUri(it.uriString) }
                _savedSounds.value = seeded
                if (seeded != loadedSounds) {
                    created.saveSavedSounds(seeded)
                }
                _savedNfcTags.value = created.loadSavedNfcTags()
                NextAlarmSurfaces.observe(context.applicationContext)
            } else if (unlocked) {
                val reloaded = store?.loadAll()
                if (reloaded != null && _alarms.value.isEmpty() && reloaded.isNotEmpty()) {
                    _alarms.value = reloaded.sortedWith(compareBy({ it.hour }, { it.minute }, { it.id }))
                    val seeded = SavedAlarmSoundLibrary.seedFromAlarms(_savedSounds.value, _alarms.value)
                        .filter { AlarmMediaHelper.isLocalFilePresentIfFileUri(it.uriString) }
                    if (seeded != _savedSounds.value) {
                        _savedSounds.value = seeded
                        store?.saveSavedSounds(seeded)
                    }
                }
            }
            if (logStore == null && unlocked) {
                runCatching {
                    val createdLogs = AlarmLogStore(context)
                    logStore = createdLogs
                    _logs.value = createdLogs.loadAll()
                    _lastReadLogId.value = createdLogs.loadLastReadLogId()
                }
            }
        }
    }

    fun isUserUnlocked(context: Context): Boolean {
        return runCatching {
            context.applicationContext.getSystemService(UserManager::class.java)?.isUserUnlocked != false
        }.getOrDefault(true)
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

    fun markAllLogsRead() {
        val maxId = _logs.value.maxOfOrNull { it.id } ?: return
        if (maxId > _lastReadLogId.value) {
            _lastReadLogId.value = maxId
            logStore?.saveLastReadLogId(maxId)
        }
    }

    fun recordSavedSound(uriString: String?, title: String) {
        if (!SavedAlarmSoundLibrary.isReusableCustomSound(uriString)) return
        _savedSounds.update { current ->
            val next = SavedAlarmSoundLibrary.record(current, uriString, title)
            store?.saveSavedSounds(next)
            next
        }
    }

    fun removeSavedSound(uriString: String) {
        _savedSounds.update { current ->
            val next = SavedAlarmSoundLibrary.remove(current, uriString)
            store?.saveSavedSounds(next)
            next
        }
    }

    fun saveNfcTag(uid: String?, name: String?): SavedNfcTag? {
        var saved: SavedNfcTag? = null
        _savedNfcTags.update { current ->
            val (next, item) = SavedNfcTagLibrary.upsert(current, uid, name)
            saved = item
            if (item != null) store?.saveSavedNfcTags(next)
            next
        }
        return saved
    }

    fun renameNfcTag(uid: String?, name: String?) {
        _savedNfcTags.update { current ->
            val next = SavedNfcTagLibrary.rename(current, uid, name)
            store?.saveSavedNfcTags(next)
            next
        }
    }

    fun deleteNfcTag(uid: String?) {
        _savedNfcTags.update { current ->
            val next = SavedNfcTagLibrary.remove(current, uid)
            store?.saveSavedNfcTags(next)
            next
        }
    }

    fun nextId(context: Context): Long {
        initialize(context)
        return store?.nextId() ?: System.currentTimeMillis()
    }

    fun nextGroupId(context: Context): Long {
        initialize(context)
        return store?.nextGroupId() ?: (System.currentTimeMillis() % 1_000_000L + 1000L)
    }

    /** Distinct groups present in the current alarms, ordered by first appearance. */
    fun groups(): List<AlarmGroup> {
        val seen = LinkedHashMap<Long, String>()
        for (alarm in _alarms.value) {
            if (alarm.isGrouped && !seen.containsKey(alarm.groupId)) {
                seen[alarm.groupId] = alarm.groupName
            }
        }
        return seen.map { (id, name) -> AlarmGroup(id, name) }
    }

    fun getById(id: Long): AlarmItem? = _alarms.value.firstOrNull { it.id == id }

    fun upsert(alarm: AlarmItem, synchronous: Boolean = false) {
        _alarms.update { current ->
            val updated = current.filterNot { it.id == alarm.id } + alarm
            val sorted = updated.sortedWith(compareBy({ it.hour }, { it.minute }, { it.id }))
            store?.saveAll(sorted, synchronous = synchronous)
            sorted
        }
    }

    fun upsertAll(alarmsToUpsert: List<AlarmItem>, synchronous: Boolean = false) {
        if (alarmsToUpsert.isEmpty()) return
        val incomingIds = alarmsToUpsert.map { it.id }.toSet()
        _alarms.update { current ->
            val updated = current.filterNot { it.id in incomingIds } + alarmsToUpsert
            val sorted = updated.sortedWith(compareBy({ it.hour }, { it.minute }, { it.id }))
            store?.saveAll(sorted, synchronous = synchronous)
            sorted
        }
    }

    fun delete(alarmId: Long, synchronous: Boolean = false) {
        _alarms.update { current ->
            val filtered = current.filterNot { it.id == alarmId }
            store?.saveAll(filtered, synchronous = synchronous)
            filtered
        }
    }

    fun deleteAll(alarmIds: Set<Long>, synchronous: Boolean = false) {
        if (alarmIds.isEmpty()) return
        _alarms.update { current ->
            val filtered = current.filterNot { it.id in alarmIds }
            store?.saveAll(filtered, synchronous = synchronous)
            filtered
        }
    }

    fun setEnabled(alarmId: Long, enabled: Boolean, synchronous: Boolean = false): AlarmItem? {
        var result: AlarmItem? = null
        _alarms.update { current ->
            val mapped = current.map { item ->
                if (item.id == alarmId) {
                    val next = item.copy(
                        enabled = enabled,
                        snoozeUntilEpochMillis = if (!enabled) null else item.snoozeUntilEpochMillis,
                        snoozeUsedCount = if (!enabled) 0 else item.snoozeUsedCount,
                        activeDeadlineEpochMillis = if (!enabled) null else item.activeDeadlineEpochMillis,
                        firstTriggeredEpochMillis = if (!enabled) null else item.firstTriggeredEpochMillis,
                        scheduledTriggerEpochMillis = if (!enabled) null else item.scheduledTriggerEpochMillis
                    )
                    result = next
                    next
                } else {
                    item
                }
            }
            store?.saveAll(mapped, synchronous = synchronous)
            mapped
        }
        return result
    }

    /**
     * Enables or disables every alarm in [groupId] at once, applying the same
     * runtime-state clearing as [setEnabled] when disabling. Returns the updated
     * alarms in the group (empty when the group does not exist).
     */
    fun setGroupEnabled(groupId: Long, enabled: Boolean): List<AlarmItem> {
        if (groupId == 0L) return emptyList()
        var updated: List<AlarmItem> = emptyList()
        _alarms.update { current ->
            val mapped = current.map { item ->
                if (item.groupId == groupId && !item.hasMissionInProgress) {
                    val next = item.copy(
                        enabled = enabled,
                        snoozeUntilEpochMillis = if (!enabled) null else item.snoozeUntilEpochMillis,
                        snoozeUsedCount = if (!enabled) 0 else item.snoozeUsedCount,
                        activeDeadlineEpochMillis = if (!enabled) null else item.activeDeadlineEpochMillis,
                        firstTriggeredEpochMillis = if (!enabled) null else item.firstTriggeredEpochMillis,
                        scheduledTriggerEpochMillis = if (!enabled) null else item.scheduledTriggerEpochMillis
                    )
                    next
                } else {
                    item
                }
            }
            updated = mapped.filter { it.groupId == groupId && !it.hasMissionInProgress }
            store?.saveAll(mapped)
            mapped
        }
        return updated
    }

    /** Renames every alarm in [groupId] to [newName] (blank name ungroups them). */
    fun renameGroup(groupId: Long, newName: String): List<AlarmItem> {
        if (groupId == 0L) return emptyList()
        var updated: List<AlarmItem> = emptyList()
        _alarms.update { current ->
            val mapped = current.map { item ->
                if (item.groupId == groupId) {
                    val next = if (newName.isBlank()) {
                        item.copy(groupId = 0L, groupName = "")
                    } else {
                        item.copy(groupName = newName)
                    }
                    next
                } else {
                    item
                }
            }
            updated = mapped.filter { it.groupId == groupId }
            store?.saveAll(mapped)
            mapped
        }
        return updated
    }

    fun updateRuntimeState(
        alarmId: Long,
        snoozeUntilEpochMillis: Long?,
        snoozeUsedCount: Int,
        activeDeadlineEpochMillis: Long?,
        firstTriggeredEpochMillis: Long? = null,
        preserveFirstTriggered: Boolean = false,
        synchronous: Boolean = false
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
            store?.saveAll(mapped, synchronous = synchronous)
            mapped
        }
        return result
    }

    fun recordPrecision(id: Long, kind: AlarmTriggerKind, result: AlarmSchedulePrecision) {
        _alarms.update { current ->
            val alarm = current.firstOrNull { it.id == id } ?: return@update current
            if ((alarm.precisions[kind] ?: AlarmSchedulePrecision.EXACT) == result) return@update current
            val warnings = if (result == AlarmSchedulePrecision.EXACT) alarm.precisions - kind
                else alarm.precisions + (kind to result)
            val next = current.map { if (it.id == id) it.copy(precisions = warnings) else it }
            store?.saveAll(next)
            next
        }
    }

    fun updateScheduledTrigger(
        alarmId: Long,
        scheduledTriggerEpochMillis: Long?,
        synchronous: Boolean = false
    ): AlarmItem? {
        var result: AlarmItem? = null
        _alarms.update { current ->
            val mapped = current.map { item ->
                if (item.id == alarmId) {
                    val next = item.copy(scheduledTriggerEpochMillis = scheduledTriggerEpochMillis)
                    result = next
                    next
                } else {
                    item
                }
            }
            store?.saveAll(mapped, synchronous = synchronous)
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

    // Ringing activity and foreground service are both on the main thread.
    private var nfcStatus: NfcObservation? = null

    fun observeNfc(ring: ActiveRingingAlarm, result: NfcObservation) {
        val active = _activeRinging.value ?: return
        if (active.alarm.id != ring.alarm.id || active.triggeredAtMillis != ring.triggeredAtMillis ||
            active.alarm.missionType != AlarmMissionType.NFC) return
        // A re-arm must not erase a tag mismatch or an actual reader error.
        if ((result == NfcObservation.WAITING || result == NfcObservation.LOCKED) &&
            nfcStatus != null && nfcStatus != NfcObservation.WAITING && nfcStatus != NfcObservation.LOCKED) return
        nfcStatus = result
    }

    fun nfcObservationFor(alarmId: Long, episode: Long): NfcObservation? {
        val ring = _activeRinging.value ?: return null
        return nfcStatus.takeIf { ring.alarm.id == alarmId && ring.episodeFirstTriggeredMillis == episode }
    }

    fun setActiveRinging(ringing: ActiveRingingAlarm?) {
        val previous = _activeRinging.value
        if (ringing == null || previous?.alarm?.id != ringing.alarm.id ||
            previous.triggeredAtMillis != ringing.triggeredAtMillis) nfcStatus = null
        _activeRinging.value = ringing
    }
}
