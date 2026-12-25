package com.liquidglass.timer.alarm

import com.liquidglass.timer.model.TimerUiState
import com.liquidglass.timer.model.VibrationPattern
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

enum class AlarmMissionType(
    val id: String,
    val displayName: String,
    val shortLabel: String
) {
    SLIDE("slide", "밀어서 끄기", "기본"),
    NFC("nfc", "NFC 태그 찍기", "NFC"),
    WALK_STEPS("walk_steps", "일어나서 걷기", "걷기"),
    SHAKE("shake", "흔들기", "흔들기"),
    MATH("math", "수학 문제", "수학"),
    MEMORY("memory", "기억력 타일", "기억력");

    val requiresMissionUi: Boolean
        get() = this != SLIDE

    companion object {
        fun fromId(id: String?): AlarmMissionType {
            return entries.firstOrNull { it.id == id } ?: SLIDE
        }
    }
}

enum class MissionDifficulty(
    val level: Int,
    val displayName: String
) {
    EASY(1, "쉬움"),
    MEDIUM(2, "보통"),
    HARD(3, "어려움");

    companion object {
        fun fromLevel(level: Int): MissionDifficulty {
            return entries.firstOrNull { it.level == level } ?: MEDIUM
        }
    }
}

/**
 * Wall-clock alarm configuration including independent sound/vibration,
 * snooze limit, optional deadline time, and wake-up dismissal mission.
 *
 * repeatDays uses ISO-8601 day numbers: 1 = Monday .. 7 = Sunday.
 */
data class AlarmItem(
    val id: Long,
    val hour: Int,
    val minute: Int,
    val label: String = "",
    val enabled: Boolean = true,
    val repeatDays: Set<Int> = emptySet(),
    val soundEnabled: Boolean = true,
    val soundUri: String? = null,
    val soundTitle: String = DEFAULT_SOUND_TITLE,
    val soundStartMs: Long = 0L,
    val soundEndMs: Long = 0L, // 0L = play to end of track
    val soundVolumePercent: Int = DEFAULT_SOUND_VOLUME_PERCENT, // 10..100 normal, 105..200 boosted
    val vibrationEnabled: Boolean = true,
    val vibrationIntensity: Int = 85,
    val vibrationPattern: VibrationPattern = VibrationPattern.RHYTHM,
    val customVibrationTimings: List<Long> = TimerUiState.DEFAULT_CUSTOM_TIMINGS,
    val snoozeMinutes: Int = 5,
    val maxSnoozeCount: Int = 3, // 0 = unlimited, 1, 3
    val snoozeUsedCount: Int = 0,
    val snoozeUntilEpochMillis: Long? = null,
    val deadlineEnabled: Boolean = false,
    val deadlineOffsetMinutes: Int = 15, // 10, 15, 20, 30 min after alarm time
    val activeDeadlineEpochMillis: Long? = null,
    val missionType: AlarmMissionType = AlarmMissionType.SLIDE,
    val missionTargetCount: Int = 20, // Steps (10/20/30/50) or Shakes (15/30/50)
    val missionDifficulty: MissionDifficulty = MissionDifficulty.MEDIUM,
    val nfcTagUid: String? = null, // null = any NFC tag accepted
    val nfcTagName: String = "",
    val firstTriggeredEpochMillis: Long? = null, // First ring epoch of current snooze episode
    val groupId: Long = 0L, // 0 = ungrouped; otherwise shared with other alarms in the same group
    val groupName: String = "",
    val scheduledTriggerEpochMillis: Long? = null, // Persisted primary trigger epoch for missed-alarm detection
    val deleteAfterRing: Boolean = false, // One-shot only: auto-delete alarm after ringing is dismissed
    val memo: String = "" // Reminder note displayed when the alarm rings
) {
    val isGrouped: Boolean
        get() = groupId != 0L && groupName.isNotBlank()
    val isRepeating: Boolean
        get() = repeatDays.isNotEmpty()
    val shouldDeleteAfterRing: Boolean
        get() = deleteAfterRing && !isRepeating
    val trimmedMemo: String
        get() = memo.trim()
    val hasMemo: Boolean
        get() = trimmedMemo.isNotEmpty()
    val memoSingleLine: String
        get() = trimmedMemo.replace(Regex("\\s*\\r?\\n\\s*"), " · ")

    val hasCustomSoundClip: Boolean
        get() = soundStartMs > 0L || soundEndMs > 0L

    val soundClipLabel: String?
        get() = if (!hasCustomSoundClip) {
            null
        } else {
            val startStr = AlarmAudioUtils.formatMediaTime(soundStartMs)
            val endStr = if (soundEndMs > 0L) AlarmAudioUtils.formatMediaTime(soundEndMs) else "끝"
            "$startStr~$endStr"
        }

    val isSnoozed: Boolean
        get() = snoozeUntilEpochMillis != null && snoozeUntilEpochMillis > System.currentTimeMillis()

    val formattedTime24: String
        get() = String.format(Locale.US, "%02d:%02d", hour, minute)

    val formattedPeriodKr: String
        get() = if (hour < 12) "오전" else "오후"

    val formattedTime12: String
        get() {
            val h12 = when {
                hour == 0 -> 12
                hour > 12 -> hour - 12
                else -> hour
            }
            return String.format(Locale.US, "%d:%02d", h12, minute)
        }

    val formattedDeadlineClock: String
        get() {
            val totalMin = (hour * 60 + minute + deadlineOffsetMinutes) % (24 * 60)
            val dh = totalMin / 60
            val dm = totalMin % 60
            val period = if (dh < 12) "오전" else "오후"
            val h12 = when {
                dh == 0 -> 12
                dh > 12 -> dh - 12
                else -> dh
            }
            return String.format(Locale.US, "%s %d:%02d", period, h12, dm)
        }

    val isSoundBoosted: Boolean
        get() = soundVolumePercent > DEFAULT_SOUND_VOLUME_PERCENT

    val alertSummary: String
        get() {
            val soundLabel = when {
                soundVolumePercent > DEFAULT_SOUND_VOLUME_PERCENT -> "소리 ${soundVolumePercent}% 증폭"
                soundVolumePercent != DEFAULT_SOUND_VOLUME_PERCENT -> "소리 ${soundVolumePercent}%"
                else -> "소리"
            }
            return when {
                soundEnabled && vibrationEnabled ->
                    "$soundLabel · ${vibrationPattern.displayName} ${vibrationIntensity}%"
                soundEnabled -> "$soundLabel ($soundTitle)"
                vibrationEnabled -> "진동만 · ${vibrationPattern.displayName} ${vibrationIntensity}%"
                else -> "무음 (화면 알림)"
            }
        }

    val missionSummary: String
        get() = when (missionType) {
            AlarmMissionType.SLIDE -> "밀어서 끄기"
            AlarmMissionType.NFC -> if (nfcTagUid.isNullOrBlank()) {
                "NFC (아무 태그)"
            } else {
                "NFC (${nfcTagName.ifBlank { nfcTagUid.take(8) }})"
            }
            AlarmMissionType.WALK_STEPS -> "걷기 ${missionTargetCount}걸음"
            AlarmMissionType.SHAKE -> "흔들기 ${missionTargetCount}회"
            AlarmMissionType.MATH -> "수학 (${missionDifficulty.displayName})"
            AlarmMissionType.MEMORY -> "기억력 (${missionDifficulty.displayName})"
        }

    companion object {
        const val DEFAULT_SOUND_TITLE = "기본 알람음"
        const val MIN_SOUND_VOLUME_PERCENT = 10
        const val DEFAULT_SOUND_VOLUME_PERCENT = 100
        const val MAX_SOUND_VOLUME_PERCENT = 200
        val SOUND_VOLUME_PRESETS = listOf(50, 100, 150, 200)
        const val MAX_MEMO_LENGTH = 200
        val SNOOZE_OPTIONS = listOf(0, 3, 5, 10)
        val MAX_SNOOZE_OPTIONS = listOf(1, 3, 0) // 1회, 3회, 무제한(0)
        val DEADLINE_OFFSET_OPTIONS = listOf(10, 15, 20, 30)
        val WALK_STEP_OPTIONS = listOf(10, 20, 30, 50)
        val SHAKE_COUNT_OPTIONS = listOf(15, 30, 50)
        val WEEKDAYS = setOf(1, 2, 3, 4, 5)
        val WEEKEND = setOf(6, 7)
        val EVERY_DAY = setOf(1, 2, 3, 4, 5, 6, 7)
    }
}

/** A named set of alarms that can be enabled/disabled together (groupId 0 = ungrouped). */
data class AlarmGroup(
    val id: Long,
    val name: String
)

/** Reusable custom alarm sound (imported music file or picked system ringtone). */
data class SavedAlarmSound(
    val uriString: String,
    val title: String,
    val addedAtMillis: Long = 0L
)

data class AlarmPreviewConfig(
    val soundEnabled: Boolean,
    val soundUri: String?,
    val soundStartMs: Long = 0L,
    val soundEndMs: Long = 0L,
    val soundVolumePercent: Int = AlarmItem.DEFAULT_SOUND_VOLUME_PERCENT,
    val vibrationEnabled: Boolean,
    val vibrationIntensity: Int,
    val vibrationPattern: VibrationPattern,
    val customTimings: List<Long>
)

data class ActiveRingingAlarm(
    val alarm: AlarmItem,
    val triggeredAtMillis: Long,
    val episodeFirstTriggeredMillis: Long = triggeredAtMillis,
    val isFromSnooze: Boolean,
    val isDeadlineReached: Boolean,
    val isTestSimulation: Boolean = false,
    val missionQuietUntilEpochMillis: Long? = null,
    val queuedCount: Int = 0
) {
    val canSnooze: Boolean
        get() {
            if (alarm.snoozeMinutes <= 0) return false
            if (isDeadlineReached) return false
            if (alarm.maxSnoozeCount > 0 && alarm.snoozeUsedCount >= alarm.maxSnoozeCount) return false
            return true
        }

    val remainingSnoozes: Int?
        get() = if (alarm.maxSnoozeCount <= 0) {
            null
        } else {
            (alarm.maxSnoozeCount - alarm.snoozeUsedCount).coerceAtLeast(0)
        }

    /**
     * When Deadline mode is enabled, missions activate ONLY on the deadline alarm
     * (never during pre-deadline snooze). When Deadline mode is disabled, missions
     * activate on final dismissal (while Snooze stays mission-free).
     */
    val isMissionRequiredNow: Boolean
        get() = when {
            !alarm.missionType.requiresMissionUi -> false
            alarm.deadlineEnabled -> isDeadlineReached
            else -> true
        }
}

object AlarmScheduleCalculator {

    private val dayLabels = mapOf(
        1 to "월",
        2 to "화",
        3 to "수",
        4 to "목",
        5 to "금",
        6 to "토",
        7 to "일"
    )

    fun dayShortLabel(isoDay: Int): String = dayLabels[isoDay] ?: ""

    fun computeNextTriggerMillis(
        alarm: AlarmItem,
        now: ZonedDateTime = ZonedDateTime.now()
    ): Long {
        val snoozeTarget = alarm.snoozeUntilEpochMillis
        val nowMillis = now.toInstant().toEpochMilli()
        if (snoozeTarget != null && snoozeTarget > nowMillis) {
            return snoozeTarget
        }

        val todayCandidate = now
            .withHour(alarm.hour.coerceIn(0, 23))
            .withMinute(alarm.minute.coerceIn(0, 59))
            .withSecond(0)
            .withNano(0)

        if (alarm.repeatDays.isEmpty()) {
            val target = if (todayCandidate.isAfter(now)) {
                todayCandidate
            } else {
                todayCandidate.plusDays(1)
            }
            return target.toInstant().toEpochMilli()
        }

        val validDays = alarm.repeatDays.filter { it in 1..7 }.toSet()
        if (validDays.isEmpty()) {
            val target = if (todayCandidate.isAfter(now)) todayCandidate else todayCandidate.plusDays(1)
            return target.toInstant().toEpochMilli()
        }

        for (dayOffset in 0L..7L) {
            val candidate = todayCandidate.plusDays(dayOffset)
            val isoDay = candidate.dayOfWeek.value
            if (isoDay in validDays && candidate.isAfter(now)) {
                return candidate.toInstant().toEpochMilli()
            }
        }

        return todayCandidate.plusDays(7).toInstant().toEpochMilli()
    }

    /**
     * Computes next snooze epoch clamped to the active deadline if deadline mode is ON.
     * Returns pair(snoozeTriggerMillis, willHitDeadline).
     */
    fun computeSnoozeTrigger(
        nowMillis: Long,
        snoozeMinutes: Int,
        deadlineEnabled: Boolean,
        activeDeadlineEpochMillis: Long?
    ): Pair<Long, Boolean> {
        val rawNext = nowMillis + (snoozeMinutes.coerceAtLeast(1) * 60_000L)
        if (!deadlineEnabled || activeDeadlineEpochMillis == null) {
            return rawNext to false
        }
        return if (rawNext >= activeDeadlineEpochMillis) {
            activeDeadlineEpochMillis.coerceAtLeast(nowMillis + 5_000L) to true
        } else {
            rawNext to false
        }
    }

    fun formatRepeatSummary(repeatDays: Set<Int>): String {
        val cleaned = repeatDays.filter { it in 1..7 }.toSet()
        return when {
            cleaned.isEmpty() -> "한 번만"
            cleaned == AlarmItem.EVERY_DAY -> "매일"
            cleaned == AlarmItem.WEEKDAYS -> "평일"
            cleaned == AlarmItem.WEEKEND -> "주말"
            cleaned.size == 1 -> "${dayShortLabel(cleaned.single())}요일"
            else -> cleaned.sorted().joinToString(", ") { dayShortLabel(it) }
        }
    }

    fun formatRemainingUntil(triggerMillis: Long, nowMillis: Long = System.currentTimeMillis()): String =
        "${remainingTimeLabel(triggerMillis, nowMillis)} 울림"

    fun remainingTimeLabel(triggerMillis: Long, nowMillis: Long, splitMinutes: Boolean = false): String {
        val diffMillis = (triggerMillis - nowMillis).coerceAtLeast(0L)
        val totalMinutes = (diffMillis + 59_999L) / 60_000L
        if (totalMinutes <= 1L) return "잠시 후"

        val days = totalMinutes / (24 * 60)
        val hours = (totalMinutes % (24 * 60)) / 60
        val minutes = totalMinutes % 60

        val parts = buildList {
            if (days > 0) add("${days}일")
            if (hours > 0) add("${hours}시간")
            if (minutes > 0) add("${minutes}분")
        }
        val duration = if (splitMinutes && parts.size > 1) {
            parts.dropLast(1).joinToString(" ") + "\n" + parts.last()
        } else {
            parts.joinToString(" ")
        }
        return "$duration 후"
    }

    fun formatClockFromEpoch(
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
        return String.format(Locale.US, "%s %d:%02d", period, h12, zdt.minute)
    }

    fun formatDateFromEpoch(
        epochMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val target = Instant.ofEpochMilli(epochMillis).atZone(zoneId)
        val now = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        val dayKr = dayShortLabel(target.dayOfWeek.value)
        return if (target.year != now.year) {
            String.format(Locale.US, "%d년 %d월 %d일 (%s)", target.year, target.monthValue, target.dayOfMonth, dayKr)
        } else {
            String.format(Locale.US, "%d월 %d일 (%s)", target.monthValue, target.dayOfMonth, dayKr)
        }
    }

    fun allIsoDays(): List<Int> = DayOfWeek.entries.map { it.value }
}
