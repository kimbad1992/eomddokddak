package com.liquidglass.timer.alarm

import android.content.Context
import com.liquidglass.timer.model.VibrationPattern
import com.liquidglass.timer.model.decodeTimings
import com.liquidglass.timer.model.encodeTimings

/**
 * Pure-Kotlin line-delimited serializer for AlarmItem lists (backwards-compatible
 * with v1 lines and extended to v2 with mission, deadline, and snooze limit fields).
 */
object AlarmCodec {
    private const val VERSION_V1 = "v1"
    private const val VERSION_V2 = "v2"
    private const val VERSION_V3 = "v3"
    private const val VERSION_V4 = "v4"
    private const val VERSION_V5 = "v5"

    fun encode(alarms: List<AlarmItem>): String {
        return alarms.joinToString("\n") { alarm ->
            listOf(
                VERSION_V5,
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
                alarm.deadlineOffsetMinutes.toString(),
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
                escape(alarm.groupName)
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
        val version = parts[0]
        if (version != VERSION_V1 && version != VERSION_V2 && version != VERSION_V3 && version != VERSION_V4 && version != VERSION_V5) return null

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

        val hasV2 = (version == VERSION_V2 || version == VERSION_V3 || version == VERSION_V4 || version == VERSION_V5) && parts.size >= 26
        val maxSnoozeCount = if (hasV2) (parts[16].toIntOrNull()?.coerceIn(0, 10) ?: 3) else 3
        val snoozeUsedCount = if (hasV2) (parts[17].toIntOrNull()?.coerceAtLeast(0) ?: 0) else 0
        val deadlineEnabled = if (hasV2) parts[18] == "1" else false
        val deadlineOffsetMinutes = if (hasV2) (parts[19].toIntOrNull()?.coerceIn(5, 120) ?: 15) else 15
        val activeDeadlineEpoch = if (hasV2) parts[20].toLongOrNull() else null
        val missionType = if (hasV2) AlarmMissionType.fromId(parts[21]) else AlarmMissionType.SLIDE
        val missionTargetCount = if (hasV2) (parts[22].toIntOrNull()?.coerceIn(5, 200) ?: 20) else 20
        val missionDifficulty = if (hasV2) MissionDifficulty.fromLevel(parts[23].toIntOrNull() ?: 2) else MissionDifficulty.MEDIUM
        val nfcTagUid = if (hasV2) unescape(parts[24]).ifBlank { null } else null
        val nfcTagName = if (hasV2) unescape(parts[25]) else ""

        val hasV3 = (version == VERSION_V3 || version == VERSION_V4 || version == VERSION_V5) && parts.size >= 28
        val soundStartMs = if (hasV3) (parts[26].toLongOrNull()?.coerceAtLeast(0L) ?: 0L) else 0L
        val soundEndMs = if (hasV3) (parts[27].toLongOrNull()?.coerceAtLeast(0L) ?: 0L) else 0L

        val hasV4 = (version == VERSION_V4 || version == VERSION_V5) && parts.size >= 29
        val firstTriggeredEpoch = if (hasV4) parts[28].toLongOrNull() else null

        val hasV5 = version == VERSION_V5 && parts.size >= 31
        val groupId = if (hasV5) parts[29].toLongOrNull()?.coerceAtLeast(0L) ?: 0L else 0L
        val groupName = if (hasV5) unescape(parts[30]) else ""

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
            vibrationEnabled = vibrationEnabled,
            vibrationIntensity = vibrationIntensity,
            vibrationPattern = vibrationPattern,
            customVibrationTimings = customTimings,
            snoozeMinutes = snoozeMinutes,
            maxSnoozeCount = maxSnoozeCount,
            snoozeUsedCount = snoozeUsedCount,
            snoozeUntilEpochMillis = snoozeUntil,
            deadlineEnabled = deadlineEnabled,
            deadlineOffsetMinutes = deadlineOffsetMinutes,
            activeDeadlineEpochMillis = activeDeadlineEpoch,
            missionType = missionType,
            missionTargetCount = missionTargetCount,
            missionDifficulty = missionDifficulty,
            nfcTagUid = nfcTagUid,
            nfcTagName = nfcTagName,
            firstTriggeredEpochMillis = firstTriggeredEpoch,
            groupId = groupId,
            groupName = groupName
        )
    }

    private fun escape(value: String): String = buildString(value.length) {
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

    private fun unescape(value: String): String = buildString(value.length) {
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

class AlarmStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun loadAll(): List<AlarmItem> {
        return AlarmCodec.decode(prefs.getString(KEY_ALARMS, null))
    }

    fun saveAll(alarms: List<AlarmItem>) {
        prefs.edit().putString(KEY_ALARMS, AlarmCodec.encode(alarms)).apply()
    }

    fun nextId(): Long {
        val current = prefs.getLong(KEY_NEXT_ID, 100L)
        val maxExisting = loadAll().maxOfOrNull { it.id } ?: 100L
        val next = maxOf(current, maxExisting) + 1L
        prefs.edit().putLong(KEY_NEXT_ID, next).apply()
        return next
    }

    fun nextGroupId(): Long {
        val current = prefs.getLong(KEY_NEXT_GROUP_ID, 1000L)
        val next = current + 1L
        prefs.edit().putLong(KEY_NEXT_GROUP_ID, next).apply()
        return next
    }

    companion object {
        private const val PREFS_NAME = "eomddokddak_alarms_prefs"
        private const val KEY_ALARMS = "alarms_v1"
        private const val KEY_NEXT_ID = "next_alarm_id"
        private const val KEY_NEXT_GROUP_ID = "next_alarm_group_id"
    }
}
