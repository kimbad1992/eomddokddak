package com.liquidglass.timer.alarm

import java.time.LocalDate
import android.content.Context
import android.content.SharedPreferences
import android.os.UserManager
import com.liquidglass.timer.model.VibrationPattern
import com.liquidglass.timer.model.decodeTimings
import com.liquidglass.timer.model.encodeTimings

/**
 * Pure-Kotlin line-delimited serializer for AlarmItem lists, compatible with v1 through v8.
 * Version 10 appends date exclusions and booking warnings.
 * Version 9 stores a fixed minute of day in the former offset slot.
 */
object AlarmCodec {
    private const val CURRENT_VERSION = 10

    fun encode(alarms: List<AlarmItem>): String {
        return alarms.joinToString("\n") { alarm ->
            listOf(
                "v$CURRENT_VERSION",
                alarm.id.toString(),
                alarm.hour.toString(),
                alarm.minute.toString(),
                escape(alarm.label),
                if (alarm.enabled) "1" else "0",
                alarm.repeatDays.sorted().joinToString(","),
                if (alarm.soundEnabled) "1" else "0",
                escape(alarm.soundUri.orEmpty()),
                escape(alarm.soundTitle),
                if (alarm.vibrationEnabled) "1" else "0",
                alarm.vibrationIntensity.toString(),
                alarm.vibrationPattern.id,
                encodeTimings(alarm.customVibrationTimings),
                alarm.snoozeMinutes.toString(),
                alarm.snoozeUntilEpochMillis?.toString().orEmpty(),
                // v2 mission & deadline fields
                alarm.maxSnoozeCount.toString(),
                alarm.snoozeUsedCount.toString(),
                if (alarm.deadlineEnabled) "1" else "0",
                alarm.deadlineMinuteOfDay?.toString().orEmpty(),
                alarm.activeDeadlineEpochMillis?.toString().orEmpty(),
                alarm.missionType.id,
                alarm.missionTargetCount.toString(),
                alarm.missionDifficulty.level.toString(),
                escape(alarm.nfcTagUid.orEmpty()),
                escape(alarm.nfcTagName),
                // v3 audio A-B loop clip range
                alarm.soundStartMs.coerceAtLeast(0L).toString(),
                alarm.soundEndMs.coerceAtLeast(0L).toString(),
                // v4 wake-log episode first-trigger timestamp
                alarm.firstTriggeredEpochMillis?.toString().orEmpty(),
                // v5 alarm grouping (groupId 0 = ungrouped)
                alarm.groupId.toString(),
                escape(alarm.groupName),
                // v6 persisted primary scheduled trigger epoch for reboot missed-alarm detection
                alarm.scheduledTriggerEpochMillis?.toString().orEmpty(),
                // v7 one-shot delete-after-ring option & reminder memo
                if (alarm.shouldDeleteAfterRing) "1" else "0",
                escape(alarm.memo),
                // v8 per-alarm sound volume & loudness boost (10..200%)
                AlarmAudioUtils.clampSoundVolumePercent(alarm.soundVolumePercent).toString(),
                alarm.pauses.joinToString(";") {
                    listOf(it.start, it.end, it.groupId, it.vacation).joinToString(",")
                },
                alarm.precisions.entries.joinToString(";") { it.key.name + "," + it.value.name }
            ).joinToString("|")
        }
    }

    fun decode(raw: String?): List<AlarmItem> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence()
            .filter { it.isNotBlank() }
            .mapNotNull { line -> parseLine(line) }
            .toList()
    }

    private fun parseLine(line: String): AlarmItem? {
        val parts = line.split('|')
        if (parts.size < 16) return null
        val version = parts[0].takeIf { it.startsWith('v') }?.drop(1)?.toIntOrNull() ?: return null
        if (version !in 1..CURRENT_VERSION) return null

        val id = parts[1].toLongOrNull() ?: return null
        val hour = parts[2].toIntOrNull()?.coerceIn(0, 23) ?: return null
        val minute = parts[3].toIntOrNull()?.coerceIn(0, 59) ?: return null
        val label = unescape(parts[4])
        val enabled = parts[5] == "1"
        val repeatDays = parts[6]
            .split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..7 }
            .toSet()
        val soundEnabled = parts[7] == "1"
        val soundUri = unescape(parts[8]).ifBlank { null }
        val soundTitle = unescape(parts[9]).ifBlank { AlarmItem.DEFAULT_SOUND_TITLE }
        val vibrationEnabled = parts[10] == "1"
        val vibrationIntensity = parts[11].toIntOrNull()?.coerceIn(10, 100) ?: 85
        val vibrationPattern = VibrationPattern.fromId(parts[12])
        val customTimings = decodeTimings(parts[13])
        val snoozeMinutes = parts[14].toIntOrNull()?.coerceIn(0, 30) ?: 5
        val snoozeUntil = parts[15].toLongOrNull()

        val hasV2 = version >= 2 && parts.size >= 26
        val maxSnoozeCount = if (hasV2) (parts[16].toIntOrNull()?.coerceIn(0, 10) ?: 3) else 3
        val snoozeUsedCount = if (hasV2) (parts[17].toIntOrNull()?.coerceAtLeast(0) ?: 0) else 0
        val missionType = if (hasV2) AlarmMissionType.fromId(parts[21]) else AlarmMissionType.SLIDE
        val deadline = when {
            !hasV2 || parts[18] != "1" || !missionType.requiresMissionUi -> null
            version >= 9 -> parts[19].toIntOrNull()?.takeIf { it in 0..1439 }
            else -> {
                val offset = parts[19].toIntOrNull()?.coerceIn(5, 120) ?: AlarmItem.DEFAULT_DEADLINE_DELAY_MINUTES
                (hour * 60 + minute + offset) % 1440
            }
        }
        val activeDeadlineEpoch = if (deadline != null) parts[20].toLongOrNull() else null
        val missionTargetCount = if (hasV2) (parts[22].toIntOrNull()?.coerceIn(5, 200) ?: 20) else 20
        val missionDifficulty = if (hasV2) MissionDifficulty.fromLevel(parts[23].toIntOrNull() ?: 2) else MissionDifficulty.MEDIUM
        val nfcTagUid = if (hasV2) unescape(parts[24]).ifBlank { null } else null
        val nfcTagName = if (hasV2) unescape(parts[25]) else ""

        val hasV3 = version >= 3 && parts.size >= 28
        val soundStartMs = if (hasV3) (parts[26].toLongOrNull()?.coerceAtLeast(0L) ?: 0L) else 0L
        val soundEndMs = if (hasV3) (parts[27].toLongOrNull()?.coerceAtLeast(0L) ?: 0L) else 0L

        val hasV4 = version >= 4 && parts.size >= 29
        val firstTriggeredEpoch = if (hasV4) parts[28].toLongOrNull() else null

        val hasV5 = version >= 5 && parts.size >= 31
        val groupId = if (hasV5) parts[29].toLongOrNull()?.coerceAtLeast(0L) ?: 0L else 0L
        val groupName = if (hasV5) unescape(parts[30]) else ""

        val hasV6 = version >= 6 && parts.size >= 32
        val scheduledTriggerEpoch = if (hasV6) parts[31].toLongOrNull() else null

        val hasV7 = version >= 7 && parts.size >= 34
        val deleteAfterRing = if (hasV7) (parts[32] == "1" && repeatDays.isEmpty()) else false
        val memo = if (hasV7) unescape(parts[33]) else ""

        val hasV8 = version >= 8 && parts.size >= 35
        val soundVolumePercent = if (hasV8) {
            AlarmAudioUtils.clampSoundVolumePercent(
                parts[34].toIntOrNull() ?: AlarmItem.DEFAULT_SOUND_VOLUME_PERCENT
            )
        } else {
            AlarmItem.DEFAULT_SOUND_VOLUME_PERCENT
        }

        return AlarmItem(
            id = id,
            hour = hour,
            minute = minute,
            label = label,
            enabled = enabled,
            repeatDays = repeatDays,
            soundEnabled = soundEnabled,
            soundUri = soundUri,
            soundTitle = soundTitle,
            soundStartMs = soundStartMs,
            soundEndMs = soundEndMs,
            soundVolumePercent = soundVolumePercent,
            vibrationEnabled = vibrationEnabled,
            vibrationIntensity = vibrationIntensity,
            vibrationPattern = vibrationPattern,
            customVibrationTimings = customTimings,
            snoozeMinutes = snoozeMinutes,
            maxSnoozeCount = maxSnoozeCount,
            snoozeUsedCount = snoozeUsedCount,
            snoozeUntilEpochMillis = snoozeUntil,
            deadlineMinuteOfDay = deadline,
            activeDeadlineEpochMillis = activeDeadlineEpoch,
            missionType = missionType,
            missionTargetCount = missionTargetCount,
            missionDifficulty = missionDifficulty,
            nfcTagUid = nfcTagUid,
            nfcTagName = nfcTagName,
            firstTriggeredEpochMillis = firstTriggeredEpoch,
            groupId = groupId,
            groupName = groupName,
            scheduledTriggerEpochMillis = scheduledTriggerEpoch,
            deleteAfterRing = deleteAfterRing,
            memo = memo,
            pauses = if (version < 10) emptySet() else parts.getOrNull(35).orEmpty().split(';')
                .filter { it.isNotBlank() }.mapNotNull { entry ->
                    runCatching {
                        val (start, end, owner, vacation) = entry.split(',')
                        AlarmPause(LocalDate.parse(start), LocalDate.parse(end), owner.toLong(), vacation.toBooleanStrict())
                    }.getOrNull()
                }.toSet(),
            precisions = if (version < 10) emptyMap() else parts.getOrNull(36).orEmpty().split(';')
                .filter { it.isNotBlank() }.mapNotNull { entry ->
                    runCatching {
                        val (kind, result) = entry.split(',')
                        AlarmTriggerKind.valueOf(kind) to AlarmSchedulePrecision.valueOf(result)
                    }.getOrNull()
                }.toMap()
        )
    }

    internal fun escape(value: String): String = buildString(value.length) {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '|' -> append("\\p")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                else -> append(ch)
            }
        }
    }

    internal fun unescape(value: String): String = buildString(value.length) {
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '\\' && i + 1 < value.length) {
                when (value[i + 1]) {
                    '\\' -> append('\\')
                    'p' -> append('|')
                    'n' -> append('\n')
                    'r' -> append('\r')
                    else -> append(value[i + 1])
                }
                i += 2
            } else {
                append(ch)
                i++
            }
        }
    }
}

/** Pure-Kotlin line-delimited serializer for reusable [SavedAlarmSound] choices. */
object SavedAlarmSoundCodec {
    private const val VERSION = "s1"

    fun encode(sounds: List<SavedAlarmSound>): String {
        return sounds.joinToString("\n") { sound ->
            listOf(
                VERSION,
                AlarmCodec.escape(sound.uriString),
                AlarmCodec.escape(sound.title),
                sound.addedAtMillis.coerceAtLeast(0L).toString()
            ).joinToString("|")
        }
    }

    fun decode(raw: String?): List<SavedAlarmSound> {
        if (raw.isNullOrBlank()) return emptyList()
        val seen = LinkedHashSet<String>()
        val result = ArrayList<SavedAlarmSound>()
        for (line in raw.lineSequence()) {
            if (line.isBlank()) continue
            val parts = line.split('|')
            if (parts.size < 4 || parts[0] != VERSION) continue
            val uri = AlarmCodec.unescape(parts[1]).trim()
            if (!SavedAlarmSoundLibrary.isReusableCustomSound(uri)) continue
            if (!seen.add(uri)) continue
            val title = AlarmCodec.unescape(parts[2]).trim().ifBlank { "내 알람음" }
            val addedAt = parts[3].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            result.add(SavedAlarmSound(uriString = uri, title = title, addedAtMillis = addedAt))
        }
        return result.take(SavedAlarmSoundLibrary.MAX_SAVED_SOUNDS)
    }
}

/**
 * Direct-Boot-aware persistent alarm store backed by Device-Protected Storage
 * (`createDeviceProtectedStorageContext`) with automatic one-time migration from legacy
 * Credential-Encrypted storage, backup snapshot fallback, and optional synchronous commit.
 */
class AlarmStore(context: Context) {
    private val appContext = context.applicationContext
    private val deviceContext = appContext.createDeviceProtectedStorageContext()
    private val prefs: SharedPreferences = deviceContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    init {
        migrateLegacyCredentialStorageIfNeeded()
    }

    private fun migrateLegacyCredentialStorageIfNeeded() {
        if (prefs.getBoolean(KEY_MIGRATED_TO_DE, false)) return
        val userManager = appContext.getSystemService(UserManager::class.java)
        if (userManager?.isUserUnlocked != true) return

        runCatching {
            val legacyPrefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val legacyRaw = legacyPrefs.getString(KEY_ALARMS, null)
            val currentRaw = prefs.getString(KEY_ALARMS, null)
            val editor = prefs.edit()
            if (currentRaw.isNullOrBlank() && !legacyRaw.isNullOrBlank()) {
                editor.putString(KEY_ALARMS, legacyRaw)
                editor.putString(KEY_ALARMS_BACKUP, legacyRaw)
            }
            val legacyNextId = legacyPrefs.getLong(KEY_NEXT_ID, 100L)
            if (legacyNextId > prefs.getLong(KEY_NEXT_ID, 100L)) {
                editor.putLong(KEY_NEXT_ID, legacyNextId)
            }
            val legacyNextGroupId = legacyPrefs.getLong(KEY_NEXT_GROUP_ID, 1000L)
            if (legacyNextGroupId > prefs.getLong(KEY_NEXT_GROUP_ID, 1000L)) {
                editor.putLong(KEY_NEXT_GROUP_ID, legacyNextGroupId)
            }
            editor.putBoolean(KEY_MIGRATED_TO_DE, true)
            editor.commit()
        }
    }

    @Synchronized
    fun loadAll(): List<AlarmItem> {
        migrateLegacyCredentialStorageIfNeeded()
        val raw = prefs.getString(KEY_ALARMS, null)
        val primary = AlarmCodec.decode(raw)
        if (primary.isNotEmpty() || raw.isNullOrBlank()) {
            return primary
        }
        // Fallback to last known good backup if primary raw string was corrupted
        return AlarmCodec.decode(prefs.getString(KEY_ALARMS_BACKUP, null))
    }

    @Synchronized
    fun saveAll(alarms: List<AlarmItem>, synchronous: Boolean = false) {
        val encoded = AlarmCodec.encode(alarms)
        val prev = prefs.getString(KEY_ALARMS, null)
        val editor = prefs.edit()
            .putString(KEY_ALARMS, encoded)
        if (!prev.isNullOrBlank()) {
            editor.putString(KEY_ALARMS_BACKUP, prev)
        }
        if (synchronous) {
            editor.commit()
        } else {
            editor.apply()
        }
    }

    @Synchronized
    fun nextId(): Long {
        val current = prefs.getLong(KEY_NEXT_ID, 100L)
        val maxExisting = loadAll().maxOfOrNull { it.id } ?: 100L
        val next = maxOf(current, maxExisting) + 1L
        prefs.edit().putLong(KEY_NEXT_ID, next).commit()
        return next
    }

    @Synchronized
    fun nextGroupId(): Long {
        val current = prefs.getLong(KEY_NEXT_GROUP_ID, 1000L)
        val next = current + 1L
        prefs.edit().putLong(KEY_NEXT_GROUP_ID, next).commit()
        return next
    }

    @Synchronized
    fun loadSavedSounds(): List<SavedAlarmSound> {
        return SavedAlarmSoundCodec.decode(prefs.getString(KEY_SAVED_SOUNDS, null))
    }

    @Synchronized
    fun saveSavedSounds(sounds: List<SavedAlarmSound>) {
        prefs.edit()
            .putString(KEY_SAVED_SOUNDS, SavedAlarmSoundCodec.encode(sounds))
            .apply()
    }

    @Synchronized
    fun loadSavedNfcTags(): List<SavedNfcTag> {
        return SavedNfcTagCodec.decode(prefs.getString(KEY_SAVED_NFC_TAGS, null))
    }

    @Synchronized
    fun saveSavedNfcTags(tags: List<SavedNfcTag>) {
        prefs.edit()
            .putString(KEY_SAVED_NFC_TAGS, SavedNfcTagCodec.encode(tags))
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "eomddokddak_alarms_prefs"
        private const val KEY_ALARMS = "alarms_v1"
        private const val KEY_ALARMS_BACKUP = "alarms_v1_backup"
        private const val KEY_SAVED_SOUNDS = "saved_alarm_sounds_v1"
        private const val KEY_SAVED_NFC_TAGS = "saved_nfc_tags_v1"
        private const val KEY_NEXT_ID = "next_alarm_id"
        private const val KEY_NEXT_GROUP_ID = "next_alarm_group_id"
        private const val KEY_MIGRATED_TO_DE = "migrated_to_device_protected_v1"
    }
}
