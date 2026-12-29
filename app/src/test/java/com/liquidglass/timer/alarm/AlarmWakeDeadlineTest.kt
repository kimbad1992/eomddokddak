package com.liquidglass.timer.alarm

import com.liquidglass.timer.alarm.AlarmReschedulePlanner.Action
import com.liquidglass.timer.alarm.AlarmRingingCoordinator.DismissInput
import com.liquidglass.timer.alarm.AlarmRingingCoordinator.Effect
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmWakeDeadlineTest {
    private val zone = ZoneId.of("Asia/Seoul")
    private val start = ZonedDateTime.of(2026, 12, 25, 7, 0, 0, 0, zone).toInstant().toEpochMilli()
    private fun at(minutes: Int) = start + minutes * 60_000L
    private val alarm = AlarmItem(
        id = 1L, hour = 7, minute = 0, missionType = AlarmMissionType.MATH,
        deadlineMinuteOfDay = 435, scheduledTriggerEpochMillis = start
    )

    private fun AlarmRingingCoordinator.ring(item: AlarmItem, now: Long = start, test: Boolean = false) =
        onTrigger(item, item.id, item.hasMissionInProgress,
            item.pendingKind in listOf(AlarmTriggerKind.DEADLINE, AlarmTriggerKind.RETRY), test, now) { item }

    private fun List<Effect>.waiting(item: AlarmItem): AlarmItem {
        assertTrue(none { it is Effect.RecordWakeLog || it is Effect.PostMissedAlarmNotification ||
            it is Effect.DisableOneShotAlarm || it is Effect.DeleteOneShotAlarm })
        val state = filterIsInstance<Effect.PersistRuntimeState>().single()
        assertEquals(state.snoozeUntilEpochMillis, filterIsInstance<Effect.ScheduleSnooze>().single().snoozeTriggerMillis)
        return item.copy(
            firstTriggeredEpochMillis = state.firstTriggeredEpochMillis,
            snoozeUntilEpochMillis = state.snoozeUntilEpochMillis,
            activeDeadlineEpochMillis = state.activeDeadlineEpochMillis,
            snoozeUsedCount = state.snoozeUsedCount
        )
    }

    @Test
    fun everyMissionRequiresCompletionEvenBeforeDeadlineAndRejectsExternalActions() {
        for (type in AlarmMissionType.entries.filter { it.requiresMissionUi }) {
            val coordinator = AlarmRingingCoordinator(zoneId = zone)
            val item = alarm.copy(missionType = type, deleteAfterRing = true)
            coordinator.ring(item)
            assertTrue(coordinator.active!!.isMissionRequiredNow)
            assertTrue(coordinator.onDismiss(1, at(1)) { item }.isEmpty())
            assertTrue(coordinator.onSilenceForCapture(1, DismissInput.SLIDE).isEmpty())
            assertTrue(coordinator.onExternalCancelOrDelete(1, at(1)) { item }.isEmpty())
            assertTrue(coordinator.onCaptureWatchdogTimeout(1, at(1)) { item }.isEmpty())
            assertTrue(coordinator.onSilenceForCapture(1, DismissInput.MISSION).isNotEmpty())
            val effects = coordinator.onDismiss(1, at(2)) { item }
            assertFalse(effects.filterIsInstance<Effect.RecordWakeLog>().single().dismissedViaEmergency)
            assertTrue(effects.contains(Effect.CancelSnoozeScheduleAndNotif(1)))
            assertTrue(effects.contains(Effect.DeleteOneShotAlarm(1)))
            assertNull(coordinator.active)
        }
    }

    @Test
    fun emergencySurvivesCaptureWatchdogAndRearmsOnlyNextRepeat() {
        val coordinator = AlarmRingingCoordinator(zoneId = zone)
        val repeating = alarm.copy(repeatDays = AlarmItem.EVERY_DAY)
        coordinator.ring(repeating, at(15))
        coordinator.onSilenceForCapture(1, DismissInput.EMERGENCY)
        val effects = coordinator.onCaptureWatchdogTimeout(1, at(16)) { repeating }
        assertTrue(effects.filterIsInstance<Effect.RecordWakeLog>().single().dismissedViaEmergency)
        assertTrue(effects.contains(Effect.CancelSnoozeScheduleAndNotif(1)))
        assertTrue(effects.any { it is Effect.ScheduleRepeatingPrimary })
        assertNull(effects.filterIsInstance<Effect.PersistRuntimeState>().single().activeDeadlineEpochMillis)
        assertNull(coordinator.active)
    }

    @Test
    fun snoozeClampsToFixedDeadlineEvenWithDelayedFirstRingAndCannotBypassOnReturn() {
        val coordinator = AlarmRingingCoordinator(zoneId = zone)
        coordinator.ring(alarm, at(2))
        val first = coordinator.onSnooze(1, at(3)) { alarm }.waiting(alarm)
        assertEquals(at(8), first.snoozeUntilEpochMillis)
        assertTrue(first.expectsTrigger(AlarmTriggerKind.SNOOZE, at(8)))
        coordinator.ring(first, at(8))
        assertTrue(coordinator.onDismiss(1, at(9)) { first }.isEmpty())
        assertTrue(coordinator.active!!.snoozeHitsDeadline(at(13)))
        val last = coordinator.onSnooze(1, at(13)) { first }.waiting(first)
        assertEquals(2, last.snoozeUsedCount)
        assertEquals(at(15), last.snoozeUntilEpochMillis)
        assertTrue(last.expectsTrigger(AlarmTriggerKind.DEADLINE, at(15)))
        assertFalse(last.expectsTrigger(AlarmTriggerKind.SNOOZE, at(8)))
        coordinator.ring(last, at(15))
        assertFalse(coordinator.active!!.canSnooze)
        assertTrue(coordinator.onSnooze(1, at(16)) { last }.isEmpty())
        coordinator.onSilenceForCapture(1, DismissInput.MISSION)
        val log = coordinator.onDismiss(1, at(17)) { last }.filterIsInstance<Effect.RecordWakeLog>().single()
        assertEquals(start, log.scheduledTimeMillis)
        assertEquals(2, log.snoozeCount)
    }

    @Test
    fun reachingLimitAtTimeoutOrSnoozeStartsOneFullFinalRing() {
        for (snooze in listOf(true, false)) {
            val coordinator = AlarmRingingCoordinator(zoneId = zone)
            coordinator.ring(alarm)
            val effects = if (snooze) coordinator.onSnooze(1, at(15)) { alarm }
                else coordinator.onAutoSilenceTimeout(1, at(15)) { alarm }
            assertTrue(effects.contains(Effect.ArmAutoSilence(1, 15 * 60_000L)))
            assertTrue(coordinator.active!!.isDeadlineReached)
            assertTrue(coordinator.onDeadlineReachedTick(1, at(15)).isEmpty())
            assertFalse(coordinator.active!!.canSnooze)
        }
    }

    @Test
    fun preDeadlineTimeoutKeepsRingingThenDeadlineFinalRingAndRetriesPreserveEpisode() {
        for (interval in listOf(0, 5)) {
            val coordinator = AlarmRingingCoordinator(zoneId = zone)
            val item = alarm.copy(snoozeMinutes = interval, maxSnoozeCount = 1, deadlineMinuteOfDay = 480)
            coordinator.ring(item)
            val firstTriggeredAt = coordinator.active!!.triggeredAtMillis

            // 15-minute timeout before the fixed deadline must not silence, auto-snooze, or sleep until deadline.
            val beforeDeadline = coordinator.onAutoSilenceTimeout(1, at(15)) { item }
            assertTrue(beforeDeadline.any { it is Effect.ArmAutoSilence && it.timeoutMs == 15 * 60_000L })
            assertTrue(beforeDeadline.none {
                it is Effect.SilenceAudioAndVibration || it is Effect.ScheduleSnooze ||
                    it is Effect.PersistRuntimeState || it is Effect.RecordWakeLog ||
                    it is Effect.PostMissedAlarmNotification
            })
            assertEquals(1L, coordinator.activeAlarmId)
            assertFalse(coordinator.active!!.isDeadlineReached)
            assertEquals(firstTriggeredAt, coordinator.active!!.triggeredAtMillis)

            // Deadline arrives while still ringing: mandatory final ring with snooze blocked.
            val finalRing = coordinator.onDeadlineReachedTick(1, at(60))
            assertTrue(finalRing.any { it is Effect.UpdateRinging && it.active.isDeadlineReached })
            assertTrue(finalRing.any { it is Effect.ArmAutoSilence && it.timeoutMs == 15 * 60_000L })
            assertTrue(coordinator.active!!.isDeadlineReached)
            assertFalse(coordinator.active!!.canSnooze)
            assertEquals(firstTriggeredAt, coordinator.active!!.triggeredAtMillis)

            // Duplicate timers at the deadline boundary must not cut the fresh 15-minute final ring.
            assertTrue(coordinator.onDeadlineReachedTick(1, at(60)).isEmpty())
            val staleBoundaryTimeout = coordinator.onAutoSilenceTimeout(1, at(60)) { item }
            assertTrue(staleBoundaryTimeout.any { it is Effect.ArmAutoSilence && it.timeoutMs == 15 * 60_000L })
            assertTrue(staleBoundaryTimeout.none { it is Effect.SilenceAudioAndVibration })
            val midFinalTimeout = coordinator.onAutoSilenceTimeout(1, at(61)) { item }
            assertTrue(midFinalTimeout.any { it is Effect.ArmAutoSilence && it.timeoutMs == 14 * 60_000L })
            assertTrue(midFinalTimeout.none { it is Effect.SilenceAudioAndVibration })
            assertTrue(coordinator.active!!.isDeadlineReached)

            // Only after the full 15-minute final ring does it enter the 5-minute retry pause.
            val waiting = coordinator.onAutoSilenceTimeout(1, at(75)) { item }.waiting(item)
            assertEquals(at(80), waiting.snoozeUntilEpochMillis)
            assertEquals(AlarmTriggerKind.RETRY, waiting.pendingKind)
            assertEquals(0, waiting.snoozeUsedCount)
            assertEquals(start, waiting.firstTriggeredEpochMillis)
            assertEquals(at(60), waiting.activeDeadlineEpochMillis)
            assertNull(coordinator.active)

            var next = waiting
            repeat(3) { i ->
                val ringAt = 80 + i * 20
                coordinator.ring(next, at(ringAt))
                assertTrue(coordinator.active!!.isDeadlineReached)
                assertFalse(coordinator.active!!.canSnooze)
                // Still in the fresh final/retry ring before 15 minutes -> no silence.
                val early = coordinator.onAutoSilenceTimeout(1, at(ringAt + 14)) { next }
                assertTrue(early.any { it is Effect.ArmAutoSilence && it.timeoutMs == 60_000L })
                assertTrue(early.none { it is Effect.SilenceAudioAndVibration })
                next = coordinator.onAutoSilenceTimeout(1, at(ringAt + 15)) { next }.waiting(next)
                assertTrue(next.expectsTrigger(AlarmTriggerKind.RETRY, at(ringAt + 20)))
                assertFalse(next.expectsTrigger(AlarmTriggerKind.DEADLINE, at(60)))
                assertEquals(waiting.snoozeUsedCount, next.snoozeUsedCount)
                assertEquals(start, next.firstTriggeredEpochMillis)
                assertEquals(at(60), next.activeDeadlineEpochMillis)
                assertNull(coordinator.active)
            }
        }
    }

    @Test
    fun fixedTimeSurvivesChangesToPrimaryAndEarlierMeansNextDay() {
        val changed = alarm.copy(hour = 6)
        assertEquals(at(15), AlarmScheduleCalculator.deadlineEpoch(changed, at(-60), zone))
        val overnight = alarm.copy(deadlineMinuteOfDay = 419)
        assertEquals("다음 날 오전 6:59", overnight.formattedDeadlineClock)
        assertEquals(at(1439), AlarmScheduleCalculator.deadlineEpoch(overnight, start, zone))
        val same = alarm.copy(deadlineMinuteOfDay = 420)
        val coordinator = AlarmRingingCoordinator(zoneId = zone)
        coordinator.ring(same)
        assertTrue(coordinator.active!!.isDeadlineReached)
        assertFalse(coordinator.active!!.canSnooze)
        assertNull(AlarmScheduleCalculator.deadlineEpoch(same.copy(missionType = AlarmMissionType.SLIDE), start, zone))
    }

    @Test
    fun bootKeepsLongWaitAndRetryAndRestartsExpiredActiveEpisodePastGrace() {
        val waiting = alarm.copy(
            firstTriggeredEpochMillis = start, snoozeUntilEpochMillis = at(60),
            deadlineMinuteOfDay = 480, activeDeadlineEpochMillis = at(60), snoozeMinutes = 0
        )
        fun recover(item: AlarmItem, minute: Int) =
            AlarmReschedulePlanner.plan(listOf(item), at(minute), zone).single()
        assertEquals(at(60), (recover(waiting, 19) as Action.ScheduleSnooze).snoozeAtMillis)
        val retry = waiting.copy(snoozeUntilEpochMillis = at(80))
        assertEquals(at(80), (recover(retry, 77) as Action.ScheduleSnooze).snoozeAtMillis)
        for (item in listOf(waiting, retry, waiting.copy(snoozeUntilEpochMillis = null))) {
            val restart = recover(item, 95) as Action.FireMissedWithinGrace
            assertTrue(restart.isDeadline)
            assertEquals(start, restart.alarm.firstTriggeredEpochMillis)
        }
        val resumedBeforeDeadline = recover(alarm, 10) as Action.FireMissedWithinGrace
        assertFalse(resumedBeforeDeadline.isDeadline)
        assertFalse(resumedBeforeDeadline.isSnooze)
        assertEquals(start, resumedBeforeDeadline.missedAtMillis)
        assertEquals(at(15), resumedBeforeDeadline.alarm.activeDeadlineEpochMillis)
        assertEquals(start, resumedBeforeDeadline.alarm.firstTriggeredEpochMillis)
        assertTrue((recover(alarm, 16) as Action.FireMissedWithinGrace).isDeadline)
        assertTrue(recover(alarm, 25) is Action.MarkMissedAndReschedule)
    }

    @Test
    fun queuedMissionCannotBeCancelledAndDeadlinePreemptsWithoutLosingOtherLimit() {
        val coordinator = AlarmRingingCoordinator(zoneId = zone)
        val first = alarm.copy(snoozeMinutes = 0)
        val other = alarm.copy(id = 2, minute = 1, deadlineMinuteOfDay = 422, scheduledTriggerEpochMillis = at(1))
        coordinator.ring(first)
        val queued = coordinator.ring(other, at(1)).filterIsInstance<Effect.PersistRuntimeState>().single()
        val saved = other.copy(firstTriggeredEpochMillis = queued.firstTriggeredEpochMillis,
            activeDeadlineEpochMillis = queued.activeDeadlineEpochMillis)
        assertTrue(saved.hasMissionInProgress)
        assertTrue(coordinator.onExternalCancelOrDelete(2, at(1)) { saved }.isEmpty())
        assertEquals(listOf(2L), coordinator.queuedAlarmIds)
        val effects = coordinator.onTrigger(saved, 2, true, true, false, at(2)) { first }
        assertTrue(effects.none { it is Effect.RecordWakeLog })
        // The preempted deadline mission A is requeued once without auto-snooze or silent waiting.
        assertTrue(effects.none { it is Effect.ScheduleSnooze && it.alarmId == 1L })
        val requeuedA = effects.filterIsInstance<Effect.PersistRuntimeState>().single { it.alarmId == 1L }
        assertNull(requeuedA.snoozeUntilEpochMillis)
        assertEquals(0, requeuedA.snoozeUsedCount)
        assertEquals(at(15), requeuedA.activeDeadlineEpochMillis)
        assertEquals(start, requeuedA.firstTriggeredEpochMillis)
        assertEquals(2L, coordinator.activeAlarmId)
        assertTrue(coordinator.active!!.isDeadlineReached)
        assertEquals(listOf(1L), coordinator.queuedAlarmIds)
    }

    @Test
    fun simulationSchedulesNothingAndNoDeadlineRetainsOrdinaryTimeout() {
        val coordinator = AlarmRingingCoordinator(zoneId = zone)
        val simulation = coordinator.ring(alarm, test = true) + coordinator.onAutoSilenceTimeout(1, at(15)) { alarm }
        assertTrue(simulation.none { it is Effect.PersistRuntimeState || it is Effect.ScheduleSnooze ||
            it is Effect.ArmDeadlineWatch || it is Effect.DisableOneShotAlarm })
        val normal = alarm.copy(deadlineMinuteOfDay = null)
        coordinator.ring(normal)
        assertTrue(coordinator.onDismiss(1, at(1)) { normal }.isEmpty())
        val waiting = coordinator.onAutoSilenceTimeout(1, at(15)) { normal }.waiting(normal)
        coordinator.ring(waiting, at(20))
        val missed = coordinator.onAutoSilenceTimeout(1, at(35)) { waiting }
        assertTrue(missed.filterIsInstance<Effect.RecordWakeLog>().single().missedByTimeout)
        assertTrue(missed.contains(Effect.DisableOneShotAlarm(1)))
    }
}
