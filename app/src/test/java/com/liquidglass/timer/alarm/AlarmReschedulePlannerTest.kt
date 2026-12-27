package com.liquidglass.timer.alarm

import com.liquidglass.timer.alarm.AlarmReschedulePlanner.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class AlarmReschedulePlannerTest {

    private val seoul = ZoneId.of("Asia/Seoul")

    @Test
    fun rebootRestoresFuturePrimaryAndSnoozeWithNotificationRepost() {
        val now = ZonedDateTime.of(2026, 12, 25, 6, 55, 0, 0, seoul)
        val nowMs = now.toInstant().toEpochMilli()
        val futureSnoozeMs = nowMs + 3 * 60_000L

        val alarms = listOf(
            AlarmItem(id = 1L, hour = 7, minute = 30, enabled = true),
            AlarmItem(id = 2L, hour = 6, minute = 50, enabled = true, snoozeMinutes = 5, snoozeUntilEpochMillis = futureSnoozeMs),
            AlarmItem(id = 3L, hour = 8, minute = 0, enabled = false)
        )

        val actions = AlarmReschedulePlanner.plan(alarms, nowMs, seoul, RescheduleReason.LOCKED_BOOT)
        assertEquals(3, actions.size)

        val primary = actions[0] as Action.SchedulePrimary
        assertEquals(1L, primary.alarm.id)
        assertEquals(ZonedDateTime.of(2026, 12, 25, 7, 30, 0, 0, seoul).toInstant().toEpochMilli(), primary.triggerAtMillis)

        val snooze = actions[1] as Action.ScheduleSnooze
        assertEquals(2L, snooze.alarm.id)
        assertEquals(futureSnoozeMs, snooze.snoozeAtMillis)
        assertTrue(snooze.repostSnoozeNotification)
        assertFalse(snooze.clampedRuntime)

        val cancelled = actions[2] as Action.CancelAll
        assertEquals(3L, cancelled.alarmId)
    }

    @Test
    fun rebootWithin5MinuteGrace_firesExpiredSnoozeAndOneShotImmediately() {
        val now = ZonedDateTime.of(2026, 12, 25, 7, 3, 0, 0, seoul)
        val nowMs = now.toInstant().toEpochMilli()
        val twoMinAgo = nowMs - 2 * 60_000L
        val fourMinAgo = nowMs - 4 * 60_000L

        val alarms = listOf(
            AlarmItem(
                id = 10L,
                hour = 6,
                minute = 55,
                enabled = true,
                snoozeUntilEpochMillis = twoMinAgo,
                missionType = AlarmMissionType.MATH,
                deadlineMinuteOfDay = 421,
                activeDeadlineEpochMillis = twoMinAgo
            ),
            AlarmItem(
                id = 11L,
                hour = 6,
                minute = 59,
                enabled = true,
                scheduledTriggerEpochMillis = fourMinAgo
            )
        )

        val actions = AlarmReschedulePlanner.plan(alarms, nowMs, seoul, RescheduleReason.BOOT)
        assertEquals(2, actions.size)

        val fireSnooze = actions[0] as Action.FireMissedWithinGrace
        assertEquals(10L, fireSnooze.alarm.id)
        assertTrue(fireSnooze.isSnooze)
        assertTrue(fireSnooze.isDeadline)

        val fireOneShot = actions[1] as Action.FireMissedWithinGrace
        assertEquals(11L, fireOneShot.alarm.id)
        assertFalse(fireOneShot.isSnooze)
    }

    @Test
    fun powerOffBeyond5MinuteGrace_marksMissedAndDisablesOneShotWithoutGhostRescheduling() {
        val now = ZonedDateTime.of(2026, 12, 25, 9, 0, 0, 0, seoul)
        val nowMs = now.toInstant().toEpochMilli()
        val twoHoursAgo = ZonedDateTime.of(2026, 12, 25, 7, 0, 0, 0, seoul).toInstant().toEpochMilli()

        val oneShot = AlarmItem(
            id = 20L,
            hour = 7,
            minute = 0,
            enabled = true,
            repeatDays = emptySet(),
            scheduledTriggerEpochMillis = twoHoursAgo
        )
        val repeating = AlarmItem(
            id = 21L,
            hour = 7,
            minute = 0,
            enabled = true,
            repeatDays = AlarmItem.EVERY_DAY,
            scheduledTriggerEpochMillis = twoHoursAgo
        )

        val actions = AlarmReschedulePlanner.plan(listOf(oneShot, repeating), nowMs, seoul, RescheduleReason.BOOT)
        val missedOneShot = actions[0] as Action.MarkMissedAndReschedule
        assertTrue(missedOneShot.disableOneShot)
        assertNull(missedOneShot.nextPrimaryTriggerMillis)
        assertEquals(twoHoursAgo, missedOneShot.missedAtMillis)

        val missedRepeating = actions[1] as Action.MarkMissedAndReschedule
        assertFalse(missedRepeating.disableOneShot)
        assertNotNull(missedRepeating.nextPrimaryTriggerMillis)
        assertEquals(
            ZonedDateTime.of(2026, 12, 26, 7, 0, 0, 0, seoul).toInstant().toEpochMilli(),
            missedRepeating.nextPrimaryTriggerMillis
        )
    }

    @Test
    fun backwardClockJump_clampsStretchedSnoozeBackToConfiguredSnoozeWindow() {
        val nowMs = ZonedDateTime.of(2026, 12, 25, 5, 0, 0, 0, seoul).toInstant().toEpochMilli()
        // Snooze was set for 07:05 before user moved clock back 2 hours to 05:00
        val stretchedSnooze = nowMs + 125 * 60_000L
        val alarm = AlarmItem(
            id = 30L,
            hour = 7,
            minute = 0,
            enabled = true,
            snoozeMinutes = 5,
            snoozeUntilEpochMillis = stretchedSnooze
        )

        val actions = AlarmReschedulePlanner.plan(listOf(alarm), nowMs, seoul, RescheduleReason.TIME_CHANGED)
        val snooze = actions.single() as Action.ScheduleSnooze
        assertTrue(snooze.clampedRuntime)
        assertEquals(nowMs + 5 * 60_000L, snooze.snoozeAtMillis)
    }

    @Test
    fun activeRingingAlarmIsSkippedDuringRescheduleToPreventDoubleFiring() {
        val nowMs = ZonedDateTime.of(2026, 12, 25, 7, 1, 0, 0, seoul).toInstant().toEpochMilli()
        val alarm = AlarmItem(
            id = 40L,
            hour = 7,
            minute = 0,
            enabled = true,
            scheduledTriggerEpochMillis = nowMs - 60_000L
        )
        val actions = AlarmReschedulePlanner.plan(
            alarms = listOf(alarm),
            nowMillis = nowMs,
            zoneId = seoul,
            reason = RescheduleReason.BOOT,
            activeRingingAlarmId = 40L
        )
        assertTrue(actions.isEmpty())
    }

    @Test
    fun dstSpringForwardAndFallBackAndLeapDay_scheduleAccurately() {
        val ny = ZoneId.of("America/New_York")
        // Spring forward: 2026-03-08 02:00 jumps to 03:00 (02:30 does not exist -> resolves to 03:30 EDT)
        val beforeSpring = ZonedDateTime.of(2026, 3, 8, 1, 0, 0, 0, ny)
        val springAlarm = AlarmItem(id = 50L, hour = 2, minute = 30, enabled = true)
        val springTrigger = AlarmScheduleCalculator.computeNextTriggerMillis(springAlarm, beforeSpring)
        assertTrue(springTrigger > beforeSpring.toInstant().toEpochMilli())

        // Fall back: 2026-11-01 02:00 repeats 01:00 -> daily 07:00 stays at local 07:00
        val beforeFall = ZonedDateTime.of(2026, 10, 31, 22, 0, 0, 0, ny)
        val fallAlarm = AlarmItem(id = 51L, hour = 7, minute = 0, enabled = true, repeatDays = AlarmItem.EVERY_DAY)
        val fallTrigger = AlarmScheduleCalculator.computeNextTriggerMillis(fallAlarm, beforeFall)
        val fallZdt = java.time.Instant.ofEpochMilli(fallTrigger).atZone(ny)
        assertEquals(7, fallZdt.hour)
        assertEquals(0, fallZdt.minute)
        assertEquals(1, fallZdt.dayOfMonth)

        // Exact boundary 07:00:00.000 -> must schedule next day (never double-fire same second)
        val exact = ZonedDateTime.of(2028, 2, 28, 7, 0, 0, 0, seoul)
        val leapAlarm = AlarmItem(id = 52L, hour = 7, minute = 0, enabled = true)
        val leapNext = java.time.Instant.ofEpochMilli(
            AlarmScheduleCalculator.computeNextTriggerMillis(leapAlarm, exact)
        ).atZone(seoul)
        assertEquals(2028, leapNext.year)
        assertEquals(2, leapNext.monthValue)
        assertEquals(29, leapNext.dayOfMonth)
    }
}
