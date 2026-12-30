package com.liquidglass.timer.alarm

import com.liquidglass.timer.alarm.AlarmReschedulePlanner.Action
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class AlarmPausesTest {
    private val zone = ZoneId.of("Asia/Seoul")
    private val friday = LocalDate.of(2027, 1, 1)
    private val now = friday.atTime(6, 30).atZone(zone)
    private fun ZonedDateTime.ms() = toInstant().toEpochMilli()
    private val first = now.plusMinutes(30).ms()
    private val daily = AlarmItem(1, 7, 0, repeatDays = (1..7).toSet(), groupId = 7, groupName = "출근",
        scheduledTriggerEpochMillis = first)
    private val group = PauseTarget(7, group = true)
    private val single = PauseTarget(1)

    @Test fun groupSkipsOnlyThatDaysRemainingEnabledRepeaters() {
        val mixed = listOf(daily, daily.copy(id = 2, hour = 8), daily.copy(id = 3, repeatDays = setOf(1)),
            daily.copy(id = 4, enabled = false), daily.copy(id = 5, repeatDays = emptySet()),
            daily.copy(id = 6, hour = 5), daily.copy(id = 7, groupId = 8),
            daily.copy(id = 8, snoozeUntilEpochMillis = first), daily.copy(id = 9, firstTriggeredEpochMillis = first),
            daily.copy(id = 10), daily.copy(id = 11, scheduledTriggerEpochMillis = now.ms()))
        val edit = group.nextSkip(mixed, now, 10)!!
        val changed = edit.changes(mixed, now, 10)
        assertEquals(listOf(1L, 2L), changed.map { it.id })
        assertTrue(changed.all { it.enabled && it.nextDate(now) == friday.plusDays(1) })
        assertEquals(first + 86400000L, changed.first().scheduledTriggerEpochMillis)
        assertTrue(edit.changes(mixed, now.plusHours(3), null).isEmpty())
    }

    @Test fun ordinaryQueuedAlarmStaysOutOfGroupEditEvenWithFuturePrimaryBooked() {
        val coordinator = AlarmRingingCoordinator(zoneId = zone)
        val second = daily.copy(id = 2)
        coordinator.onTrigger(daily, 1, false, false, false, first) { daily }
        coordinator.onTrigger(second, 2, false, false, false, first) { second }
        val active = coordinator.active!!
        assertEquals(setOf(2L), active.queuedIds)
        val booked = listOf(daily, second).map { it.copy(scheduledTriggerEpochMillis = first + 86400000L) }
        val candidates = booked.outsideQueue(active)
        assertNull(group.nextSkip(candidates, now.plusHours(1), active.alarm.id))
        assertTrue(PauseEdit(group, setOf(AlarmPause(friday.plusDays(1), groupId = 7)))
            .changes(candidates, now.plusHours(1), active.alarm.id).isEmpty())
        assertEquals(listOf(2L), coordinator.queuedAlarmIds)
    }

    @Test fun inclusiveVacationJumpsMonthsThenHonorsWeeklyDaysAndUndo() {
        val weekly = daily.copy(repeatDays = setOf(5), missionType = AlarmMissionType.MATH, deadlineMinuteOfDay = 480)
        val range = AlarmPause(friday, friday.plusWeeks(8), vacation = true)
        val edit = PauseEdit(single, setOf(range))
        val changed = edit.changes(listOf(weekly), now, null).single()
        val next = now.plusMinutes(30).plusWeeks(9).ms()
        assertEquals(next, changed.scheduledTriggerEpochMillis)
        assertEquals(next + 3600000, AlarmSchedulePolicy.planPrimaryInstall(changed, next, zone).deadlineEventAtMillis)
        assertFalse(changed.expectsTrigger(AlarmTriggerKind.PRIMARY, first))
        assertFalse(changed.expectsTrigger(AlarmTriggerKind.DEADLINE, first + 3600000))
        assertEquals(first, edit.copy(remove = true).changes(listOf(changed), now, null).single().scheduledTriggerEpochMillis)
        for (reason in RescheduleReason.entries) {
            val action = AlarmReschedulePlanner.plan(listOf(changed), now.plusWeeks(4).ms(), zone, reason).single()
            assertEquals(next, (action as Action.SchedulePrimary).triggerAtMillis)
        }
    }

    @Test fun overlappingGroupUndoLeavesIndividualDayAndViceVersa() {
        val individual = daily.copy(pauses = setOf(AlarmPause(friday)))
        val edit = PauseEdit(group, setOf(AlarmPause(friday, friday.plusDays(2), 7, true)))
        val changed = edit.changes(listOf(individual), now, null)
        val restored = edit.copy(remove = true).changes(changed, now, null).single()
        assertEquals(individual.pauses, restored.pauses)
        assertEquals(friday.plusDays(1), restored.nextDate(now))
        val keepGroup = PauseEdit(single, individual.pauses, remove = true).changes(changed, now, null).single()
        assertEquals(friday.plusDays(3), keepGroup.nextDate(now))
    }

    @Test fun midnightDeadlineBelongsToFirstRingAndSurvivesVacationOnFollowingDay() {
        val late = friday.atTime(23, 50).atZone(zone)
        val limit = late.plusMinutes(20).ms()
        val mission = daily.copy(hour = 23, minute = 50, missionType = AlarmMissionType.MATH,
            deadlineMinuteOfDay = 10, scheduledTriggerEpochMillis = late.ms(),
            pauses = setOf(AlarmPause(friday.plusDays(1))))
        val active = mission.copy(activeDeadlineEpochMillis = limit, firstTriggeredEpochMillis = late.ms())
        val afterMidnight = late.plusMinutes(12)
        assertTrue(AlarmReschedulePlanner.plan(listOf(active), afterMidnight.ms(), zone).single() is Action.FireMissedWithinGrace)
        assertTrue(active.expectsTrigger(AlarmTriggerKind.DEADLINE, limit))
        assertNull(group.nextSkip(listOf(active), afterMidnight, null))
        assertFalse(AlarmSchedulePolicy.planPrimaryInstall(active, late.plusDays(2).ms(), zone).cancelCurrentDeadline)
        val wait = active.copy(snoozeUntilEpochMillis = late.plusMinutes(16).ms())
        val action = AlarmReschedulePlanner.plan(listOf(wait), afterMidnight.ms(), zone).single() as Action.ScheduleSnooze
        assertEquals(wait.snoozeUntilEpochMillis, action.snoozeAtMillis)
    }

    @Test fun staleExcludedPrimaryDoesNotFireOrLogMissedAfterReboot() {
        val stale = daily.copy(pauses = setOf(AlarmPause(friday)), missionType = AlarmMissionType.MATH, deadlineMinuteOfDay = 480)
        for (minutes in listOf(31L, 70L, 150L)) {
            val plan = AlarmReschedulePlanner.plan(listOf(stale), now.plusMinutes(minutes).ms(), zone).single()
            assertEquals(first + 86400000L, (plan as Action.SchedulePrimary).triggerAtMillis)
        }
        assertTrue(upcomingAlarms(listOf(stale), now.ms(), null, zone).isEmpty())
    }

    @Test fun skippedDstGapDoesNotMoveFollowingWallClock() {
        val before = ZonedDateTime.parse("2027-03-14T01:30-05:00[America/New_York]")
        val alarm = daily.copy(hour = 2, minute = 30, pauses = setOf(AlarmPause(before.toLocalDate())))
        assertEquals(before.plusDays(1).withHour(2).ms(), AlarmScheduleCalculator.computeNextTriggerMillis(alarm, before))
    }

    @Test fun codecRoundTripAndCleanDuplicatePreserveConfiguration() {
        val source = daily.copy(missionType = AlarmMissionType.MATH, deadlineMinuteOfDay = 500,
            firstTriggeredEpochMillis = first, activeDeadlineEpochMillis = first + 4800000,
            snoozeUntilEpochMillis = first + 300000, snoozeUsedCount = 2, soundVolumePercent = 145,
            soundStartMs = 350, soundEndMs = 3900, memo = "메모|\n문자", pauses = setOf(AlarmPause(friday),
                AlarmPause(friday.plusDays(1), friday.plusMonths(1), 7, true)),
            precisions = mapOf(AlarmTriggerKind.SNOOZE to AlarmSchedulePrecision.INEXACT_FALLBACK))
        val encoded = AlarmCodec.encode(listOf(source))
        assertEquals(source, AlarmCodec.decode(encoded).single())
        val v9 = encoded.split('|').take(35).joinToString("|").replaceFirst("v10|", "v9|")
        assertEquals(source.copy(pauses = emptySet(), precisions = emptyMap()), AlarmCodec.decode(v9).single())
        val clone = source.duplicateDraft(2)
        assertEquals(source.copy(id = 2, pauses = emptySet(), precisions = emptyMap(), snoozeUsedCount = 0,
            activeDeadlineEpochMillis = null, firstTriggeredEpochMillis = null,
            snoozeUntilEpochMillis = null, scheduledTriggerEpochMillis = null), clone)
        assertTrue(upcomingAlarms(listOf(clone), now.ms(), null, zone).isEmpty())
    }

    @Test fun nextSurfaceUsesStoredFollowupsAndWorstPrecisionWithoutInventingBookings() {
        val delayed = daily.copy(id = 2, missionType = AlarmMissionType.MATH,
            deadlineMinuteOfDay = 480, firstTriggeredEpochMillis = now.ms() - 60000,
            activeDeadlineEpochMillis = first + 3600000, snoozeUntilEpochMillis = first - 60000,
            precisions = mapOf(AlarmTriggerKind.DEADLINE to AlarmSchedulePrecision.FAILED))
        val rows = upcomingAlarms(listOf(daily, daily.copy(id = 3, enabled = false), delayed), now.ms(), null, zone)
        assertEquals(listOf(2L, 1L), rows.map { it.alarm.id })
        assertEquals("예약 실패", rows.first().title)
        assertEquals("오전 7:00", rows.last().clock)
        val retry = delayed.copy(snoozeUntilEpochMillis = first + 3900000)
        assertEquals(AlarmTriggerKind.RETRY, upcomingAlarms(listOf(daily, retry), now.ms(), 1, zone).single().kind)
        assertTrue(upcomingAlarms(listOf(daily), first, null, zone).isEmpty())
    }

    @Test fun holidaysNeverSkipAutomaticallyAndEventsUseExclusiveEnd() {
        assertEquals("신정", KoreanHolidays[friday])
        assertEquals(first, AlarmScheduleCalculator.computeNextTriggerMillis(daily, now))
        assertEquals("설날 대체공휴일", KoreanHolidays[LocalDate.of(2027, 2, 9)])
        assertNull(KoreanHolidays[LocalDate.of(2027, 6, 7)])
        val utc = friday.atStartOfDay(ZoneOffset.UTC)
        val jan = YearMonth.from(friday)
        assertEquals(listOf(friday), calendarEventDays(jan, utc.ms(), utc.plusDays(1).ms(), true, ZoneId.of("America/New_York")))
        assertEquals(listOf(friday, friday.plusDays(1)), calendarEventDays(jan, utc.ms(), utc.plusDays(1).ms(), false, zone))
        assertEquals(listOf(friday), calendarEventDays(jan, utc.minusDays(1).ms(), utc.plusDays(1).minusHours(9).ms(), false, zone))
    }
}
