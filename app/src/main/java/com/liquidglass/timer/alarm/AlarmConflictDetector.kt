package com.liquidglass.timer.alarm

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

enum class AlarmConflictKind {
    /** Another alarm already has the exact same hour, minute, and repeat-day set. */
    EXACT_DUPLICATE,
    /** Another enabled alarm shares the same hour and minute on at least one overlapping day. */
    OVERLAPPING_DAYS
}

data class AlarmTimeConflict(
    val existingAlarm: AlarmItem,
    val kind: AlarmConflictKind,
    val overlappingDays: Set<Int>
)

/**
 * Pure-Kotlin detector for duplicate or overlapping alarm schedules so the editor can
 * warn/prevent accidental duplicate times before saving.
 */
object AlarmConflictDetector {

    fun findTimeConflict(
        candidate: AlarmItem,
        existingAlarms: List<AlarmItem>,
        now: ZonedDateTime = ZonedDateTime.now()
    ): AlarmTimeConflict? {
        val sameClock = existingAlarms.filter {
            it.id != candidate.id && it.hour == candidate.hour && it.minute == candidate.minute
        }
        if (sameClock.isEmpty()) return null

        // 1. Exact duplicate (same time + identical repeat-day set), preferring enabled alarm first
        val exactMatch = sameClock
            .filter { it.repeatDays == candidate.repeatDays }
            .sortedByDescending { it.enabled }
            .firstOrNull()
        if (exactMatch != null) {
            return AlarmTimeConflict(
                existingAlarm = exactMatch,
                kind = AlarmConflictKind.EXACT_DUPLICATE,
                overlappingDays = candidate.repeatDays
            )
        }

        // 2. Partial schedule overlap with another enabled alarm at the same clock time
        val enabledSameClock = sameClock.filter { it.enabled }
        for (existing in enabledSameClock) {
            val overlap = computeOverlappingDays(candidate, existing, now)
            if (overlap.isNotEmpty()) {
                return AlarmTimeConflict(
                    existingAlarm = existing,
                    kind = AlarmConflictKind.OVERLAPPING_DAYS,
                    overlappingDays = overlap
                )
            }
        }
        return null
    }

    private fun computeOverlappingDays(
        a: AlarmItem,
        b: AlarmItem,
        now: ZonedDateTime
    ): Set<Int> {
        val aDays = a.repeatDays.filter { it in 1..7 }.toSet()
        val bDays = b.repeatDays.filter { it in 1..7 }.toSet()

        return when {
            aDays.isNotEmpty() && bDays.isNotEmpty() -> aDays intersect bDays
            aDays.isEmpty() && bDays.isEmpty() -> setOf(nextTriggerIsoDay(a, now))
            aDays.isEmpty() -> {
                val triggerDay = nextTriggerIsoDay(a, now)
                if (triggerDay in bDays) setOf(triggerDay) else emptySet()
            }
            else -> {
                val triggerDay = nextTriggerIsoDay(b, now)
                if (triggerDay in aDays) setOf(triggerDay) else emptySet()
            }
        }
    }

    private fun nextTriggerIsoDay(alarm: AlarmItem, now: ZonedDateTime): Int {
        val triggerMs = AlarmScheduleCalculator.computeNextTriggerMillis(
            alarm = alarm.copy(snoozeUntilEpochMillis = null),
            now = now
        )
        return Instant.ofEpochMilli(triggerMs).atZone(now.zone).dayOfWeek.value
    }

    fun formatConflictSummary(conflict: AlarmTimeConflict): String {
        val alarm = conflict.existingAlarm
        val clock = "${alarm.formattedPeriodKr} ${alarm.formattedTime12}"
        val labelPart = if (alarm.label.isNotBlank()) " · ${alarm.label}" else ""
        val statePart = if (!alarm.enabled) " (꺼짐)" else ""
        return when (conflict.kind) {
            AlarmConflictKind.EXACT_DUPLICATE ->
                "이미 동일한 시각·반복 알람이 있습니다 ($clock$labelPart$statePart)"
            AlarmConflictKind.OVERLAPPING_DAYS -> {
                val daysText = AlarmScheduleCalculator.formatRepeatSummary(conflict.overlappingDays)
                "기존 알람($clock$labelPart)과 ${daysText}에 겹쳐 순차 울림됩니다"
            }
        }
    }
}
