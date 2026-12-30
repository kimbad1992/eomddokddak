package com.liquidglass.timer.alarm

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Inclusive local dates of first rings. A group owns only the exclusions it added. */
data class AlarmPause(
    val start: LocalDate,
    val end: LocalDate = start,
    val groupId: Long = 0,
    val vacation: Boolean = false
) {
    init {
        require(start <= end && start.year in 1..9999 && end.year in 1..9999 && groupId >= 0)
    }

    operator fun contains(date: LocalDate) = date >= start && date <= end
}

fun AlarmItem.duplicateDraft(newId: Long) = copy(
    id = newId, enabled = true, snoozeUntilEpochMillis = null, snoozeUsedCount = 0,
    firstTriggeredEpochMillis = null, activeDeadlineEpochMillis = null, scheduledTriggerEpochMillis = null,
    pauses = emptySet(), precisions = emptyMap()
)

val AlarmItem.inEpisode: Boolean
    get() = firstTriggeredEpochMillis != null || snoozeUntilEpochMillis != null || activeDeadlineEpochMillis != null

fun AlarmItem.excludesPrimary(at: Long, zone: ZoneId): Boolean {
    if (!isRepeating || pauses.isEmpty()) return false
    val date = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
    return pauses.any { date in it }
}

// Ordinary alarms can be waiting for their turn without a persisted mission episode.
fun List<AlarmItem>.outsideQueue(active: ActiveRingingAlarm?): List<AlarmItem> =
    if (active == null || active.queuedIds.isEmpty()) this else filterNot { it.id in active.queuedIds }

data class PauseTarget(val id: Long, val group: Boolean = false) {
    fun matches(alarm: AlarmItem) = if (group) alarm.isGrouped && alarm.groupId == id else alarm.id == id
    val owner get() = if (group) id else 0L
}

data class PauseEdit(val target: PauseTarget, val dates: Set<AlarmPause>, val remove: Boolean = false) {
    /** Preview and commit share this calculation. Never move a due or unresolved occurrence. */
    fun changes(alarms: List<AlarmItem>, now: ZonedDateTime, activeId: Long?): List<AlarmItem> {
        val today = now.toLocalDate()
        return alarms.mapNotNull { alarm ->
            if (!target.matches(alarm) || !alarm.isRepeating || alarm.inEpisode || alarm.id == activeId ||
                (alarm.enabled && (alarm.scheduledTriggerEpochMillis ?: Long.MAX_VALUE) <= now.toInstant().toEpochMilli())
            ) return@mapNotNull null
            val current = alarm.pauses.filterTo(mutableSetOf()) { it.end >= today }
            val relevant = dates.filter { pause ->
                if (remove) {
                    (!target.group || pause.groupId == target.id) && pause in current
                } else {
                    alarm.enabled && pause.groupId == target.owner && pause.start >= today &&
                        alarm.nextDate(maxOf(now, pause.start.atStartOfDay(now.zone).minusNanos(1))) <= pause.end
                }
            }
            if (relevant.isEmpty()) return@mapNotNull null
            val updated = alarm.copy(pauses = if (remove) current - relevant.toSet() else current + relevant)
            if (!updated.enabled) updated else updated.copy(
                scheduledTriggerEpochMillis = AlarmScheduleCalculator.computeNextTriggerMillis(updated, now)
            )
        }
    }
}

fun AlarmItem.nextDate(now: ZonedDateTime): LocalDate =
    Instant.ofEpochMilli(AlarmScheduleCalculator.computeNextTriggerMillis(this, now)).atZone(now.zone).toLocalDate()

fun PauseTarget.nextSkip(alarms: List<AlarmItem>, now: ZonedDateTime, activeId: Long?): PauseEdit? {
    val first = alarms.asSequence().filter {
        matches(it) && it.enabled && it.isRepeating && !it.inEpisode && it.id != activeId &&
            (it.scheduledTriggerEpochMillis ?: Long.MAX_VALUE) > now.toInstant().toEpochMilli()
    }.minOfOrNull { it.nextDate(now) } ?: return null
    return PauseEdit(this, setOf(AlarmPause(first, groupId = owner)))
}

/** Only persisted bookings can appear on the three next-alarm surfaces. */
data class UpcomingAlarm(
    val alarm: AlarmItem, val at: Long, val kind: AlarmTriggerKind,
    val precision: AlarmSchedulePrecision, val local: ZonedDateTime
) {
    val name get() = alarm.label.ifBlank { alarm.groupName }
    val clock get() = local.format(clockFormat)
    val day get() = local.format(dayFormat)
    val title get() = when (precision) {
        AlarmSchedulePrecision.FAILED -> "예약 실패"
        AlarmSchedulePrecision.INEXACT_FALLBACK -> "부정확한 예약"
        AlarmSchedulePrecision.EXACT -> if (kind == AlarmTriggerKind.PRIMARY) "다음 알람" else alarm.pendingLabel
    }
    companion object {
        private val clockFormat = DateTimeFormatter.ofPattern("a h:mm", Locale.KOREAN)
        private val dayFormat = DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN)
    }
}

fun upcomingAlarms(
    alarms: List<AlarmItem>, nowMillis: Long, activeId: Long?, zone: ZoneId = ZoneId.systemDefault()
): List<UpcomingAlarm> = alarms.mapNotNull { alarm ->
    if (!alarm.enabled || alarm.id == activeId) return@mapNotNull null
    val kind = alarm.pendingKind
    val at = alarm.snoozeUntilEpochMillis ?: alarm.scheduledTriggerEpochMillis ?: return@mapNotNull null
    if (at <= nowMillis || (kind == AlarmTriggerKind.PRIMARY &&
            (alarm.inEpisode || alarm.excludesPrimary(at, zone)))) return@mapNotNull null
    val precision = AlarmSchedulePolicy.combine(
        alarm.precisions[kind] ?: AlarmSchedulePrecision.EXACT,
        if (alarm.deadlineEnabled && kind != AlarmTriggerKind.RETRY &&
            (alarm.activeDeadlineEpochMillis ?: AlarmScheduleCalculator.deadlineEpoch(alarm, at, zone))?.let { it > at } == true
        ) alarm.precisions[AlarmTriggerKind.DEADLINE] else null
    )
    UpcomingAlarm(alarm, at, kind, precision, Instant.ofEpochMilli(at).atZone(zone))
}.sortedWith(compareBy({ it.at }, { it.alarm.id }))
