package com.liquidglass.timer.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class AlarmConflictDetectorTest {

    // Fixed Wednesday 2026-12-23 06:00 local time
    private val wednesdayMorning: ZonedDateTime =
        ZonedDateTime.of(2026, 12, 23, 6, 0, 0, 0, ZoneId.of("Asia/Seoul"))

    private fun alarm(
        id: Long,
        hour: Int,
        minute: Int,
        repeatDays: Set<Int> = emptySet(),
        enabled: Boolean = true,
        label: String = ""
    ) = AlarmItem(
        id = id,
        hour = hour,
        minute = minute,
        repeatDays = repeatDays,
        enabled = enabled,
        label = label
    )

    @Test
    fun detectsExactDuplicateTimeAndRepeatDays() {
        val existing = alarm(1L, 7, 0, AlarmItem.WEEKDAYS, label = "출근")
        val draft = alarm(2L, 7, 0, AlarmItem.WEEKDAYS)

        val conflict = AlarmConflictDetector.findTimeConflict(draft, listOf(existing), wednesdayMorning)
        assertNotNull(conflict)
        assertEquals(AlarmConflictKind.EXACT_DUPLICATE, conflict?.kind)
        assertEquals(1L, conflict?.existingAlarm?.id)
    }

    @Test
    fun editingExistingAlarmDoesNotConflictWithItself() {
        val existing = alarm(1L, 7, 0, AlarmItem.WEEKDAYS, label = "출근")
        val edited = existing.copy(label = "출근 준비")

        val conflict = AlarmConflictDetector.findTimeConflict(edited, listOf(existing), wednesdayMorning)
        assertNull(conflict)
    }

    @Test
    fun disjointRepeatDaysAtSameClockDoNotConflict() {
        val weekday = alarm(1L, 7, 0, AlarmItem.WEEKDAYS)
        val weekend = alarm(2L, 7, 0, AlarmItem.WEEKEND)

        val conflict = AlarmConflictDetector.findTimeConflict(weekend, listOf(weekday), wednesdayMorning)
        assertNull(conflict)
    }

    @Test
    fun detectsPartialDayOverlapBetweenEnabledRepeatingAlarms() {
        val weekdays = alarm(1L, 7, 0, AlarmItem.WEEKDAYS)
        val everyDay = alarm(2L, 7, 0, AlarmItem.EVERY_DAY)

        val conflict = AlarmConflictDetector.findTimeConflict(everyDay, listOf(weekdays), wednesdayMorning)
        assertNotNull(conflict)
        assertEquals(AlarmConflictKind.OVERLAPPING_DAYS, conflict?.kind)
        assertEquals(AlarmItem.WEEKDAYS, conflict?.overlappingDays)
    }

    @Test
    fun detectsOneShotOverlappingEnabledRepeatingAlarmOnNextTriggerDay() {
        // Wednesday (ISO day 3) 06:00 -> one-shot 07:00 fires today (Wednesday)
        val wedAlarm = alarm(1L, 7, 0, setOf(3))
        val oneShot = alarm(2L, 7, 0, emptySet())

        val conflict = AlarmConflictDetector.findTimeConflict(oneShot, listOf(wedAlarm), wednesdayMorning)
        assertNotNull(conflict)
        assertEquals(AlarmConflictKind.OVERLAPPING_DAYS, conflict?.kind)
        assertEquals(setOf(3), conflict?.overlappingDays)
    }

    @Test
    fun disabledAlarmDoesNotTriggerPartialOverlapWarning() {
        val disabledWeekday = alarm(1L, 7, 0, AlarmItem.WEEKDAYS, enabled = false)
        val everyDay = alarm(2L, 7, 0, AlarmItem.EVERY_DAY)

        val conflict = AlarmConflictDetector.findTimeConflict(everyDay, listOf(disabledWeekday), wednesdayMorning)
        assertNull(conflict)
    }
}
