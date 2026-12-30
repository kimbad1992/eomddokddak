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
    val deadlineMinuteOfDay: Int? = null, // local clock, 0..1439. Null disables the wake-up deadline.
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
    val memo: String = "", // Reminder note displayed when the alarm rings
    val pauses: Set<AlarmPause> = emptySet(),
    val precisions: Map<AlarmTriggerKind, AlarmSchedulePrecision> = emptyMap()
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

    val isRandomSound: Boolean
        get() = AlarmRandomSound.isRandomUri(soundUri)

    val hasCustomSoundClip: Boolean
        get() = !isRandomSound && (soundStartMs > 0L || soundEndMs > 0L)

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

    val minuteOfDay: Int get() = hour * 60 + minute
    val deadlineEnabled: Boolean get() = missionType.requiresMissionUi && deadlineMinuteOfDay != null
    val hasMissionInProgress: Boolean
        get() = enabled && missionType.requiresMissionUi &&
            (firstTriggeredEpochMillis != null || snoozeUntilEpochMillis != null)

    // A follow-up at the limit is the final ring. Only automatic retries can occur later.
    val pendingKind: AlarmTriggerKind
        get() {
            val at = snoozeUntilEpochMillis ?: return AlarmTriggerKind.PRIMARY
            val limit = activeDeadlineEpochMillis?.takeIf { deadlineEnabled } ?: return AlarmTriggerKind.SNOOZE
            return when {
                at < limit -> AlarmTriggerKind.SNOOZE
                at == limit -> AlarmTriggerKind.DEADLINE
                else -> AlarmTriggerKind.RETRY
            }
        }

    val pendingLabel: String
        get() = when (pendingKind) {
            AlarmTriggerKind.DEADLINE -> "기상 마감"
            AlarmTriggerKind.RETRY -> "재시도"
            else -> "스누즈"
        }

    fun expectsTrigger(kind: AlarmTriggerKind, atMillis: Long): Boolean {
        if (!enabled) return false
        if (!inEpisode && (kind == AlarmTriggerKind.PRIMARY || kind == AlarmTriggerKind.DEADLINE) &&
            scheduledTriggerEpochMillis?.let { excludesPrimary(it, ZoneId.systemDefault()) } == true
        ) return false
        return when (kind) {
            AlarmTriggerKind.PRIMARY -> scheduledTriggerEpochMillis == atMillis && !hasMissionInProgress
            AlarmTriggerKind.SNOOZE, AlarmTriggerKind.RETRY ->
                snoozeUntilEpochMillis == atMillis && pendingKind == kind
            AlarmTriggerKind.DEADLINE -> deadlineEnabled && pendingKind != AlarmTriggerKind.RETRY &&
                (activeDeadlineEpochMillis ?: scheduledTriggerEpochMillis?.let {
                    AlarmScheduleCalculator.deadlineEpoch(this, it)
                }) == atMillis
        }
    }

    val formattedDeadlineClock: String
        get() {
            val totalMin = deadlineMinuteOfDay ?: return ""
            val prefix = if (totalMin < minuteOfDay) "다음 날 " else ""
            val dh = totalMin / 60
            val dm = totalMin % 60
            val period = if (dh < 12) "오전" else "오후"
            val h12 = when {
                dh == 0 -> 12
                dh > 12 -> dh - 12
                else -> dh
            }
            return prefix + String.format(Locale.US, "%s %d:%02d", period, h12, dm)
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
        const val DEFAULT_DEADLINE_DELAY_MINUTES = 15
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

/** Locally registered NFC tag UID + friendly name, reusable across alarm missions. */
data class SavedNfcTag(
    val uid: String,
    val name: String,
    val addedAtMillis: Long = 0L
) {
    val displayName: String
        get() = name.ifBlank { "NFC 태그" }
}

/** Pure-Kotlin normalization/upsert/remove rules for the saved NFC tag library. */
object SavedNfcTagLibrary {
    fun normalizeUid(raw: String?): String = raw?.trim()?.uppercase(java.util.Locale.US).orEmpty()

    fun normalizeName(raw: String?, uid: String): String {
        return raw?.trim()?.takeIf { it.isNotBlank() }
            ?: "NFC 태그 ${uid.filter { it.isLetterOrDigit() }.takeLast(4)}"
    }

    fun find(existing: List<SavedNfcTag>, uid: String?): SavedNfcTag? {
        val normalized = normalizeUid(uid)
        if (normalized.isEmpty()) return null
        return existing.firstOrNull { normalizeUid(it.uid) == normalized }
    }

    fun upsert(
        existing: List<SavedNfcTag>,
        uid: String?,
        name: String?,
        nowMillis: Long = System.currentTimeMillis()
    ): Pair<List<SavedNfcTag>, SavedNfcTag?> {
        val normalizedUid = normalizeUid(uid)
        if (normalizedUid.isEmpty() || normalizedUid.length > 96) return existing to null
        val cleanName = normalizeName(name, normalizedUid).take(40)
        val current = find(existing, normalizedUid)
        if (current != null) {
            val updated = current.copy(name = cleanName)
            return existing.map { if (normalizeUid(it.uid) == normalizedUid) updated else it } to updated
        }
        val created = SavedNfcTag(uid = normalizedUid, name = cleanName, addedAtMillis = nowMillis.coerceAtLeast(0L))
        val next = listOf(created) + existing
        return next to created
    }

    fun rename(existing: List<SavedNfcTag>, uid: String?, name: String?): List<SavedNfcTag> {
        val normalizedUid = normalizeUid(uid)
        if (normalizedUid.isEmpty()) return existing
        val cleanName = normalizeName(name, normalizedUid).take(40)
        return existing.map {
            if (normalizeUid(it.uid) == normalizedUid) it.copy(name = cleanName) else it
        }
    }

    fun remove(existing: List<SavedNfcTag>, uid: String?): List<SavedNfcTag> {
        val normalizedUid = normalizeUid(uid)
        if (normalizedUid.isEmpty()) return existing
        return existing.filterNot { normalizeUid(it.uid) == normalizedUid }
    }
}

/** Line-delimited persistence codec for [SavedNfcTag] entries. */
object SavedNfcTagCodec {
    private const val VERSION = "nfc1"

    fun encode(tags: List<SavedNfcTag>): String {
        return tags.joinToString("\n") { tag ->
            listOf(
                VERSION,
                AlarmCodec.escape(tag.uid),
                AlarmCodec.escape(tag.name),
                tag.addedAtMillis.coerceAtLeast(0L).toString()
            ).joinToString("|")
        }
    }

    fun decode(raw: String?): List<SavedNfcTag> {
        if (raw.isNullOrBlank()) return emptyList()
        val seen = LinkedHashSet<String>()
        val result = ArrayList<SavedNfcTag>()
        for (line in raw.lineSequence()) {
            if (line.isBlank()) continue
            val parts = line.split('|')
            if (parts.size < 4 || parts[0] != VERSION) continue
            val uid = SavedNfcTagLibrary.normalizeUid(AlarmCodec.unescape(parts[1]))
            if (uid.isEmpty() || uid.length > 96 || !seen.add(uid)) continue
            val name = SavedNfcTagLibrary.normalizeName(AlarmCodec.unescape(parts[2]), uid).take(40)
            val addedAt = parts[3].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            result.add(SavedNfcTag(uid = uid, name = name, addedAtMillis = addedAt))
        }
        return result
    }
}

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

enum class AlarmTriggerKind(val requestMask: Int) {
    PRIMARY(0), SNOOZE(0x20000000), DEADLINE(0x10000000), RETRY(0x30000000)
}

data class ActiveRingingAlarm(
    val alarm: AlarmItem,
    val triggeredAtMillis: Long,
    val episodeFirstTriggeredMillis: Long = triggeredAtMillis,
    val isFromSnooze: Boolean,
    val isDeadlineReached: Boolean,
    val isTestSimulation: Boolean = false,
    val missionQuietUntilEpochMillis: Long? = null,
    val queuedCount: Int = 0,
    val queuedIds: Set<Long> = emptySet()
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

    val isMissionRequiredNow: Boolean get() = alarm.missionType.requiresMissionUi

    fun snoozeHitsDeadline(atMillis: Long): Boolean {
        val limit = alarm.activeDeadlineEpochMillis ?: return false
        return atMillis + alarm.snoozeMinutes * 60_000L >= limit
    }

    fun snoozeActionLabel(atMillis: Long): String =
        if (snoozeHitsDeadline(atMillis)) "기상 마감에 다시 알림" else "${alarm.snoozeMinutes}분 뒤 다시 알림"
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

    /** Use the scheduled local date, never the time a delayed broadcast was delivered. */
    fun deadlineEpoch(
        alarm: AlarmItem,
        primaryMillis: Long,
        zone: ZoneId = ZoneId.systemDefault()
    ): Long? {
        val limit = alarm.deadlineMinuteOfDay?.takeIf { alarm.deadlineEnabled } ?: return null
        if (limit == alarm.minuteOfDay) return primaryMillis
        val start = Instant.ofEpochMilli(primaryMillis).atZone(zone)
        val date = if (limit < alarm.minuteOfDay) start.toLocalDate().plusDays(1) else start.toLocalDate()
        val local = date.atTime(limit / 60, limit % 60)
        return ZonedDateTime.ofLocal(local, zone, start.offset).toInstant().toEpochMilli().coerceAtLeast(primaryMillis)
    }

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

        var date = now.toLocalDate()
        val time = java.time.LocalTime.of(alarm.hour.coerceIn(0, 23), alarm.minute.coerceIn(0, 59))
        while (true) {
            val through = alarm.pauses.filter { date in it }.maxOfOrNull { it.end }
            if (through != null) {
                date = through.plusDays(1)
                continue
            }
            if (date.dayOfWeek.value in validDays) {
                // Resolve each local time independently so a DST gap never shifts subsequent days.
                val candidate = ZonedDateTime.ofLocal(date.atTime(time), now.zone, now.offset)
                if (candidate.isAfter(now) && candidate.toLocalDate() == date) {
                    return candidate.toInstant().toEpochMilli()
                }
            }
            date = date.plusDays(1)
        }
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
            activeDeadlineEpochMillis to true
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
