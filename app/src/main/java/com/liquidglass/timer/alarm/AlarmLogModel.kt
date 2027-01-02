package com.liquidglass.timer.alarm

import com.liquidglass.timer.alarm.mission.NfcObservation
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * Immutable wake-up log entry recorded whenever an alarm episode is dismissed.
 * Captures snooze count, total delay beyond original scheduled trigger, exact wake-up
 * timestamp, mission used, and optional front-camera wake-up verification photo path.
 */
data class AlarmLogEntry(
    val id: Long,
    val alarmId: Long,
    val alarmLabel: String,
    val scheduledTimeMillis: Long,
    val dismissedTimeMillis: Long,
    val snoozeCount: Int,
    val delaySeconds: Long,
    val missionType: AlarmMissionType,
    val dismissedViaEmergency: Boolean = false,
    val isTestSimulation: Boolean = false,
    val photoPath: String? = null,
    val missedByTimeout: Boolean = false,
    val nfcObservation: NfcObservation? = null
) {
    val delayMinutes: Int
        get() = (delaySeconds.coerceAtLeast(0L) / 60L).toInt()

    val isOnTime: Boolean
        get() = !missedByTimeout && snoozeCount == 0 && delaySeconds < 60L
}

/**
 * Pure Kotlin helpers for alarm wake-up delay calculations and Korean display formatting.
 */
object AlarmLogCalculator {

    private val dayNamesKr = arrayOf("", "월", "화", "수", "목", "금", "토", "일")

    fun computeDelaySeconds(scheduledMillis: Long, dismissedMillis: Long): Long {
        if (scheduledMillis <= 0L || dismissedMillis <= scheduledMillis) return 0L
        return (dismissedMillis - scheduledMillis) / 1_000L
    }

    fun computeDelayMinutes(scheduledMillis: Long, dismissedMillis: Long): Int {
        return (computeDelaySeconds(scheduledMillis, dismissedMillis) / 60L).toInt()
    }

    fun formatDelaySummary(
        delaySeconds: Long,
        snoozeCount: Int,
        missedByTimeout: Boolean = false
    ): String {
        if (missedByTimeout) return "미응답 (자동 종료)"
        val safeSec = delaySeconds.coerceAtLeast(0L)
        val totalMin = (safeSec / 60L).toInt()
        val remSec = (safeSec % 60L).toInt()
        return when {
            snoozeCount == 0 && totalMin == 0 -> if (remSec < 5) "정시 기상" else "+${remSec}초 지연"
            totalMin < 60 -> "+${totalMin}분 지연"
            else -> {
                val h = totalMin / 60
                val m = totalMin % 60
                if (m == 0) "+${h}시간 지연" else "+${h}시간 ${m}분 지연"
            }
        }
    }

    fun formatExactWakeTime(
        epochMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val zdt = Instant.ofEpochMilli(epochMillis).atZone(zoneId)
        val period = if (zdt.hour < 12) "오전" else "오후"
        val h12 = when {
            zdt.hour == 0 -> 12
            zdt.hour > 12 -> zdt.hour - 12
            else -> zdt.hour
        }
        return String.format(Locale.US, "%s %d:%02d:%02d", period, h12, zdt.minute, zdt.second)
    }

    fun formatLogDate(
        epochMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val zdt = Instant.ofEpochMilli(epochMillis).atZone(zoneId)
        val dow = dayNamesKr.getOrElse(zdt.dayOfWeek.value) { "" }
        return String.format(Locale.US, "%d월 %d일 (%s)", zdt.monthValue, zdt.dayOfMonth, dow)
    }

    fun countUnread(logs: List<AlarmLogEntry>, lastReadLogId: Long): Int =
        logs.count { it.id > lastReadLogId }
}

/**
 * Pure Kotlin line-delimited serializer for AlarmLogEntry records.
 */
object AlarmLogCodec {
    private const val VERSION_V1 = "log1"
    private const val VERSION_V2 = "log2"

    fun encode(logs: List<AlarmLogEntry>): String {
        return logs.joinToString("\n") { log ->
            listOf(
                VERSION_V2,
                log.id.toString(),
                log.alarmId.toString(),
                escape(log.alarmLabel),
                log.scheduledTimeMillis.toString(),
                log.dismissedTimeMillis.toString(),
                log.snoozeCount.coerceAtLeast(0).toString(),
                log.delaySeconds.coerceAtLeast(0L).toString(),
                log.missionType.id,
                if (log.dismissedViaEmergency) "1" else "0",
                if (log.isTestSimulation) "1" else "0",
                escape(log.photoPath.orEmpty()),
                if (log.missedByTimeout) "1" else "0",
                // Optional trailing field: older log2 readers ignore it.
                log.nfcObservation?.name.orEmpty()
            ).joinToString("|")
        }
    }

    fun decode(raw: String?): List<AlarmLogEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence()
            .filter { it.isNotBlank() }
            .mapNotNull { parseLine(it) }
            .toList()
    }

    private fun parseLine(line: String): AlarmLogEntry? {
        val parts = line.split('|')
        if (parts.size < 12) return null
        val version = parts[0]
        if (version != VERSION_V1 && version != VERSION_V2) return null
        val id = parts[1].toLongOrNull() ?: return null
        val alarmId = parts[2].toLongOrNull() ?: return null
        val label = unescape(parts[3])
        val scheduled = parts[4].toLongOrNull() ?: return null
        val dismissed = parts[5].toLongOrNull() ?: return null
        val snoozeCount = parts[6].toIntOrNull()?.coerceAtLeast(0) ?: 0
        val delaySeconds = parts[7].toLongOrNull()?.coerceAtLeast(0L)
            ?: AlarmLogCalculator.computeDelaySeconds(scheduled, dismissed)
        val missionType = AlarmMissionType.fromId(parts[8])
        val emergency = parts[9] == "1"
        val isTest = parts[10] == "1"
        val photoPath = unescape(parts[11]).ifBlank { null }
        val missedByTimeout = version == VERSION_V2 && parts.size >= 13 && parts[12] == "1"

        return AlarmLogEntry(
            id = id,
            alarmId = alarmId,
            alarmLabel = label,
            scheduledTimeMillis = scheduled,
            dismissedTimeMillis = dismissed,
            snoozeCount = snoozeCount,
            delaySeconds = delaySeconds,
            missionType = missionType,
            dismissedViaEmergency = emergency,
            isTestSimulation = isTest,
            photoPath = photoPath,
            missedByTimeout = missedByTimeout,
            nfcObservation = if (missionType == AlarmMissionType.NFC && version == VERSION_V2)
                NfcObservation.entries.firstOrNull { it.name == parts.getOrNull(13) } else null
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
