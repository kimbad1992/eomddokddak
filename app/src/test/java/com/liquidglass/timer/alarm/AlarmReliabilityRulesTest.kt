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

/**
 * Dedicated deterministic regression checks for the mandatory alarm reliability rules:
 * exact first ring + independent fixed deadline, pre-deadline timeout, deadline boundary
 * duplicate timers, overlap/ghost protection and reboot recovery without losing an episode.
 */
class AlarmReliabilityRulesTest {
    private val zone = ZoneId.of("Asia/Seoul")
    private val start = ZonedDateTime.of(2026, 12, 25, 7, 0, 0, 0, zone).toInstant().toEpochMilli()
    private fun at(minutes: Int) = start + minutes * 60_000L

    private fun missionAlarm(
        id: Long = 1L,
        deadlineMinuteOfDay: Int? = 480,
        hour: Int = 7,
        minute: Int = 0,
        repeatDays: Set<Int> = emptySet(),
        snoozeMinutes: Int = 5,
        maxSnoozeCount: Int = 3,
        snoozeUsedCount: Int = 0,
        firstTriggered: Long? = null,
        snoozeUntil: Long? = null,
        activeDeadline: Long? = null,
        scheduledTrigger: Long? = null
    ) = AlarmItem(
        id = id,
        hour = hour,
        minute = minute,
        enabled = true,
        repeatDays = repeatDays,
        snoozeMinutes = snoozeMinutes,
        maxSnoozeCount = maxSnoozeCount,
        snoozeUsedCount = snoozeUsedCount,
        deadlineMinuteOfDay = deadlineMinuteOfDay,
        missionType = if (deadlineMinuteOfDay != null) AlarmMissionType.MATH else AlarmMissionType.SLIDE,
        firstTriggeredEpochMillis = firstTriggered,
        snoozeUntilEpochMillis = snoozeUntil,
        activeDeadlineEpochMillis = activeDeadline,
        scheduledTriggerEpochMillis = scheduledTrigger
    )

    @Test
    fun exactWallClockAndIndependentDeadlineCoverSameTimeAndMidnightCrossing() {
        val nowZdt = ZonedDateTime.of(2026, 12, 25, 23, 0, 0, 0, zone)
        val lateAlarm = AlarmItem(id = 1L, hour = 23, minute = 50, enabled = true)
        val primary = AlarmScheduleCalculator.computeNextTriggerMillis(lateAlarm, nowZdt)
        assertEquals(
            ZonedDateTime.of(2026, 12, 25, 23, 50, 0, 0, zone).toInstant().toEpochMilli(),
            primary
        )

        val midnightDeadlineAlarm = lateAlarm.copy(
            missionType = AlarmMissionType.MATH,
            deadlineMinuteOfDay = 10 // 00:10 next day
        )
        val deadline = AlarmScheduleCalculator.deadlineEpoch(midnightDeadlineAlarm, primary, zone)
        assertEquals(
            ZonedDateTime.of(2026, 12, 26, 0, 10, 0, 0, zone).toInstant().toEpochMilli(),
            deadline
        )
        assertTrue(deadline != null && deadline > primary)

        val sameTime = AlarmItem(
            id = 2L, hour = 7, minute = 30, enabled = true,
            missionType = AlarmMissionType.MATH, deadlineMinuteOfDay = 7 * 60 + 30
        )
        val samePrimary = ZonedDateTime.of(2026, 12, 25, 7, 30, 0, 0, zone)
            .toInstant().toEpochMilli()
        assertEquals(
            samePrimary,
            AlarmScheduleCalculator.deadlineEpoch(sameTime, samePrimary, zone)
        )
    }

    @Test
    fun repeatingNextOccurrenceReservationNeverOverwritesActiveEpisodeDeadline() {
        val coordinator = AlarmRingingCoordinator(zoneId = zone)
        val repeating = missionAlarm(
            id = 10L,
            deadlineMinuteOfDay = 480,
            repeatDays = AlarmItem.EVERY_DAY,
            scheduledTrigger = start
        )
        val store = mutableMapOf(10L to repeating)
        val effects = coordinator.onTrigger(repeating, 10L, false, false, false, start) { store[it] }

        val persisted = effects.filterIsInstance<Effect.PersistRuntimeState>().single()
        assertEquals(start, persisted.firstTriggeredEpochMillis)
        assertEquals(at(60), persisted.activeDeadlineEpochMillis)
        val deadlineWatch = effects.filterIsInstance<Effect.ArmDeadlineWatch>().single()
        assertEquals(at(60), deadlineWatch.deadlineEpochMillis)
        assertTrue(effects.any { it is Effect.ScheduleRepeatingPrimary && it.alarmId == 10L })

        // Simulate the next repeat reservation already stored as the next day's trigger.
        val nextDayStart = start + 24 * 60 * 60_000L
        val activeState = repeating.copy(
            firstTriggeredEpochMillis = start,
            activeDeadlineEpochMillis = at(60),
            scheduledTriggerEpochMillis = nextDayStart
        )
        assertTrue(activeState.expectsTrigger(AlarmTriggerKind.DEADLINE, at(60)))
        assertFalse(activeState.expectsTrigger(AlarmTriggerKind.PRIMARY, start))

        // Reboot before deadline (even after 5-minute grace) resumes this episode;
        // it must not emit SchedulePrimary(clearRuntimeState=true) and wipe the deadline.
        val actions = AlarmReschedulePlanner.plan(
            alarms = listOf(activeState),
            nowMillis = at(20),
            zoneId = zone,
            reason = RescheduleReason.BOOT
        )
        val action = actions.single()
        assertTrue(action is Action.FireMissedWithinGrace)
        val resumed = action as Action.FireMissedWithinGrace
        assertFalse(resumed.isDeadline)
        assertEquals(at(60), resumed.alarm.activeDeadlineEpochMillis)
        assertEquals(start, resumed.alarm.firstTriggeredEpochMillis)
        assertEquals(nextDayStart, resumed.alarm.scheduledTriggerEpochMillis)
    }

    @Test
    fun deadlineWhileSnoozedGetsFinalRingAndBlocksSnoozeWithoutGhostAfterDismiss() {
        val coordinator = AlarmRingingCoordinator(zoneId = zone)
        val alarm = missionAlarm(deadlineMinuteOfDay = 432, snoozeMinutes = 5) // deadline 07:12
        val store = mutableMapOf(1L to alarm)
        coordinator.onTrigger(alarm, 1L, false, false, false, start) { store[it] }

        // Manual snooze near deadline is clamped to the fixed deadline, never passing it.
        val snoozeEffects = coordinator.onSnooze(1L, at(10)) { store[it] }
        val snoozeState = snoozeEffects.filterIsInstance<Effect.PersistRuntimeState>().single()
        assertEquals(at(12), snoozeState.snoozeUntilEpochMillis)
        assertEquals(at(12), snoozeState.activeDeadlineEpochMillis)
        assertEquals(start, snoozeState.firstTriggeredEpochMillis)
        assertEquals(1, snoozeState.snoozeUsedCount)
        assertTrue(snoozeEffects.any { it is Effect.ScheduleSnooze && it.snoozeTriggerMillis == at(12) })
        val snoozed = alarm.copy(
            firstTriggeredEpochMillis = start,
            snoozeUntilEpochMillis = at(12),
            activeDeadlineEpochMillis = at(12),
            snoozeUsedCount = 1
        )
        store[1L] = snoozed
        assertTrue(snoozed.expectsTrigger(AlarmTriggerKind.DEADLINE, at(12)))
        assertFalse(snoozed.expectsTrigger(AlarmTriggerKind.SNOOZE, at(12)))

        // Deadline event rings the same episode as a final ring and rejects further snooze.
        val finalStart = coordinator.onTrigger(snoozed, 1L, true, true, false, at(12)) { store[it] }
        assertTrue(finalStart.any { it is Effect.StartRinging && it.active.isDeadlineReached })
        assertTrue(coordinator.active!!.isDeadlineReached)
        assertFalse(coordinator.active!!.canSnooze)
        assertTrue(coordinator.onSnooze(1L, at(13)) { store[it] }.isEmpty())

        // Mission success dismisses normally; stale old primary/snooze/deadline events are ignored.
        coordinator.onSilenceForCapture(1L, DismissInput.MISSION)
        val dismissed = coordinator.onDismiss(1L, at(14), lookupAlarm = { store[it] })
        assertTrue(dismissed.any { it is Effect.CancelSnoozeScheduleAndNotif })
        assertTrue(dismissed.any { it is Effect.DisableOneShotAlarm && it.alarmId == 1L })
        assertNull(coordinator.active)

        val nextDay = start + 24 * 60 * 60_000L
        val dismissedState = alarm.copy(scheduledTriggerEpochMillis = nextDay)
        assertFalse(dismissedState.expectsTrigger(AlarmTriggerKind.PRIMARY, start))
        assertFalse(dismissedState.expectsTrigger(AlarmTriggerKind.DEADLINE, at(12)))
        assertFalse(dismissedState.expectsTrigger(AlarmTriggerKind.SNOOZE, at(12)))
    }

    @Test
    fun manualSnoozeDisabledOrExhaustedBeforeDeadlineStillKeepsRinging() {
        val cases = listOf(
            missionAlarm(snoozeMinutes = 0, deadlineMinuteOfDay = 480) to false,
            missionAlarm(
                maxSnoozeCount = 1,
                snoozeUsedCount = 1,
                firstTriggered = start,
                deadlineMinuteOfDay = 480
            ) to true
        )
        for ((item, isSnoozeRing) in cases) {
            val coordinator = AlarmRingingCoordinator(zoneId = zone)
            coordinator.onTrigger(item, item.id, isSnoozeRing, false, false, start) { item }
            assertFalse(coordinator.active!!.canSnooze)
            assertTrue(coordinator.onSnooze(item.id, at(1)) { item }.isEmpty())
            assertEquals(item.id, coordinator.activeAlarmId)
            val timeout = coordinator.onAutoSilenceTimeout(item.id, at(15)) { item }
            assertTrue(timeout.any { it is Effect.ArmAutoSilence })
            assertTrue(timeout.none { it is Effect.SilenceAudioAndVibration || it is Effect.ScheduleSnooze })
            assertEquals(item.id, coordinator.activeAlarmId)
            assertFalse(coordinator.active!!.isDeadlineReached)
        }
    }

    @Test
    fun futureExplicitSnoozeIsPreservedWhilePastDueEpisodeResumesBeforeDeadline() {
        val futureSnooze = missionAlarm(
            deadlineMinuteOfDay = 480,
            firstTriggered = start,
            snoozeUntil = at(10),
            activeDeadline = at(60),
            snoozeUsedCount = 1,
            scheduledTrigger = start + 24 * 60 * 60_000L
        )
        val snoozeAction = AlarmReschedulePlanner.plan(
            alarms = listOf(futureSnooze),
            nowMillis = at(4),
            zoneId = zone,
            reason = RescheduleReason.BOOT
        ).single() as Action.ScheduleSnooze
        assertEquals(at(10), snoozeAction.snoozeAtMillis)
        assertEquals(at(60), snoozeAction.alarm.activeDeadlineEpochMillis)
        assertEquals(1, snoozeAction.alarm.snoozeUsedCount)
        assertEquals(start, snoozeAction.alarm.firstTriggeredEpochMillis)

        // Expired snooze / first ring past 5-minute grace but still before deadline: resume immediately.
        val expiredSnooze = futureSnooze.copy(snoozeUntilEpochMillis = at(10))
        val resumeExpired = AlarmReschedulePlanner.plan(
            alarms = listOf(expiredSnooze),
            nowMillis = at(20),
            zoneId = zone,
            reason = RescheduleReason.BOOT
        ).single() as Action.FireMissedWithinGrace
        assertTrue(resumeExpired.isSnooze)
        assertFalse(resumeExpired.isDeadline)
        assertEquals(at(10), resumeExpired.missedAtMillis)
        assertEquals(at(60), resumeExpired.alarm.activeDeadlineEpochMillis)
        assertEquals(start, resumeExpired.alarm.firstTriggeredEpochMillis)

        val duePrimary = missionAlarm(deadlineMinuteOfDay = 480, scheduledTrigger = start)
        val resumePrimary = AlarmReschedulePlanner.plan(
            alarms = listOf(duePrimary),
            nowMillis = at(20),
            zoneId = zone,
            reason = RescheduleReason.BOOT
        ).single() as Action.FireMissedWithinGrace
        assertFalse(resumePrimary.isSnooze)
        assertFalse(resumePrimary.isDeadline)
        assertEquals(start, resumePrimary.missedAtMillis)
        assertEquals(at(60), resumePrimary.alarm.activeDeadlineEpochMillis)
    }

    private fun applyPersistEffects(effects: List<Effect>, store: MutableMap<Long, AlarmItem>) {
        effects.filterIsInstance<Effect.PersistRuntimeState>().forEach { effect ->
            val current = store[effect.alarmId] ?: return@forEach
            store[effect.alarmId] = current.copy(
                snoozeUntilEpochMillis = effect.snoozeUntilEpochMillis,
                snoozeUsedCount = effect.snoozeUsedCount,
                activeDeadlineEpochMillis = effect.activeDeadlineEpochMillis,
                firstTriggeredEpochMillis = if (effect.preserveFirstTriggered) {
                    current.firstTriggeredEpochMillis
                } else {
                    effect.firstTriggeredEpochMillis
                }
            )
        }
    }

    private fun beginPreemptionByB(
        bAlarm: AlarmItem,
        aDeadlineMinute: Int = 480
    ): Triple<AlarmRingingCoordinator, MutableMap<Long, AlarmItem>, List<Effect>> {
        val coordinator = AlarmRingingCoordinator(zoneId = zone)
        val missionA = missionAlarm(
            id = 1L,
            deadlineMinuteOfDay = aDeadlineMinute,
            snoozeMinutes = 5,
            repeatDays = AlarmItem.EVERY_DAY,
            scheduledTrigger = start
        )
        val store = mutableMapOf(1L to missionA, bAlarm.id to bAlarm)
        val firstA = coordinator.onTrigger(missionA, 1L, false, false, false, start) { store[it] }
        applyPersistEffects(firstA, store)
        store[1L] = store[1L]!!.copy(scheduledTriggerEpochMillis = start + 24 * 60 * 60_000L)

        // Duplicate primary trigger for the active alarm must not reset its episode/deadline.
        assertTrue(coordinator.onTrigger(store[1L]!!, 1L, false, false, false, at(1)) { store[it] }.isEmpty())
        assertEquals(start, coordinator.active!!.triggeredAtMillis)
        assertEquals(at(aDeadlineMinute - 420), coordinator.active!!.alarm.activeDeadlineEpochMillis)
        assertEquals(start, coordinator.active!!.alarm.firstTriggeredEpochMillis)

        val preempt = coordinator.onTrigger(bAlarm, bAlarm.id, false, false, false, at(10)) { store[it] }
        applyPersistEffects(preempt, store)
        val persistA = preempt.filterIsInstance<Effect.PersistRuntimeState>().single { it.alarmId == 1L }
        assertNull(persistA.snoozeUntilEpochMillis)
        assertEquals(0, persistA.snoozeUsedCount)
        assertEquals(at(aDeadlineMinute - 420), persistA.activeDeadlineEpochMillis)
        assertEquals(start, persistA.firstTriggeredEpochMillis)
        assertTrue(preempt.none { it is Effect.ScheduleSnooze && it.alarmId == 1L })
        assertTrue(preempt.none { it is Effect.RecordWakeLog && it.alarm.id == 1L })
        assertTrue(preempt.any { it is Effect.StartRinging && it.active.alarm.id == bAlarm.id })
        assertEquals(bAlarm.id, coordinator.activeAlarmId)
        assertEquals(listOf(1L), coordinator.queuedAlarmIds)
        assertEquals(1, coordinator.active!!.queuedCount)
        assertEquals(start, store[1L]!!.firstTriggeredEpochMillis)
        assertEquals(at(aDeadlineMinute - 420), store[1L]!!.activeDeadlineEpochMillis)
        assertEquals(0, store[1L]!!.snoozeUsedCount)
        assertNull(store[1L]!!.snoozeUntilEpochMillis)
        return Triple(coordinator, store, preempt)
    }

    @Test
    fun preemptedDeadlineMissionNeedsNoSnoozeAndResumesImmediatelyWhenBEnds() {
        val normalB = AlarmItem(
            id = 2L, hour = 7, minute = 10, enabled = true,
            scheduledTriggerEpochMillis = at(10)
        )

        // 1. B is dismissed at 07:11 -> A resumes immediately with 0 snoozes used.
        val (dismissCoordinator, dismissStore, _) = beginPreemptionByB(normalB)
        val dismissEffects = dismissCoordinator.onDismiss(2L, at(11)) { dismissStore[it] }
        val resumedA = dismissEffects.filterIsInstance<Effect.StartRinging>()
            .single { it.active.alarm.id == 1L }
        assertEquals(at(11), resumedA.active.triggeredAtMillis)
        assertEquals(start, resumedA.active.alarm.firstTriggeredEpochMillis)
        assertEquals(start, resumedA.active.episodeFirstTriggeredMillis)
        assertEquals(at(60), resumedA.active.alarm.activeDeadlineEpochMillis)
        assertEquals(0, resumedA.active.alarm.snoozeUsedCount)
        assertFalse(resumedA.active.isDeadlineReached)
        assertTrue(dismissEffects.any {
            it is Effect.ArmDeadlineWatch && it.alarmId == 1L && it.deadlineEpochMillis == at(60)
        })
        assertTrue(dismissEffects.none { it is Effect.ScheduleRepeatingPrimary && it.alarmId == 1L })
        assertTrue(dismissEffects.none { it is Effect.RecordWakeLog && it.alarm.id == 1L })
        assertEquals(1L, dismissCoordinator.activeAlarmId)
        assertTrue(dismissCoordinator.queuedAlarmIds.isEmpty())

        // 2. B is snoozed at 07:11 -> A resumes immediately at 07:11.
        val (snoozeCoordinator, snoozeStore, _) = beginPreemptionByB(normalB)
        val snoozeEffects = snoozeCoordinator.onSnooze(2L, at(11)) { snoozeStore[it] }
        val snoozeResumedA = snoozeEffects.filterIsInstance<Effect.StartRinging>()
            .single { it.active.alarm.id == 1L }
        assertEquals(at(11), snoozeResumedA.active.triggeredAtMillis)
        assertEquals(at(60), snoozeResumedA.active.alarm.activeDeadlineEpochMillis)
        assertEquals(0, snoozeResumedA.active.alarm.snoozeUsedCount)
        assertTrue(snoozeEffects.any {
            it is Effect.ScheduleSnooze && it.alarmId == 2L && it.snoozeTriggerMillis == at(16)
        })
        assertEquals(1L, snoozeCoordinator.activeAlarmId)

        // 3. B reaches its final ring and pauses for retry at 07:35 -> A resumes immediately.
        val deadlineB = missionAlarm(
            id = 2L,
            deadlineMinuteOfDay = 440, // 07:20
            hour = 7,
            minute = 10,
            scheduledTrigger = at(10)
        )
        val (pauseCoordinator, pauseStore, _) = beginPreemptionByB(deadlineB)
        pauseCoordinator.onDeadlineReachedTick(2L, at(20))
        val pauseEffects = pauseCoordinator.onAutoSilenceTimeout(2L, at(35)) { pauseStore[it] }
        val pauseResumedA = pauseEffects.filterIsInstance<Effect.StartRinging>()
            .single { it.active.alarm.id == 1L }
        assertEquals(at(35), pauseResumedA.active.triggeredAtMillis)
        assertEquals(start, pauseResumedA.active.alarm.firstTriggeredEpochMillis)
        assertEquals(at(60), pauseResumedA.active.alarm.activeDeadlineEpochMillis)
        assertEquals(0, pauseResumedA.active.alarm.snoozeUsedCount)
        assertTrue(pauseEffects.any {
            it is Effect.ScheduleSnooze && it.alarmId == 2L && it.snoozeTriggerMillis == at(40)
        })
        assertEquals(1L, pauseCoordinator.activeAlarmId)
    }

    @Test
    fun deadlineEventDuringOtherAlarmKeepsQueuedMissionFinalRing() {
        // A's deadline arrives at 08:00 while B rings -> B is resolved and A enters final ring.
        val bAlarm = AlarmItem(
            id = 2L, hour = 7, minute = 10, enabled = true,
            scheduledTriggerEpochMillis = at(10)
        )
        val (coordinator, store, _) = beginPreemptionByB(bAlarm)
        val dueA = store[1L]!!
        assertTrue(dueA.expectsTrigger(AlarmTriggerKind.DEADLINE, at(60)))
        val deadlineEffects = coordinator.onTrigger(
            loaded = dueA,
            alarmId = 1L,
            isSnooze = true,
            isDeadlineFlag = true,
            isTest = false,
            nowMillis = at(60)
        ) { store[it] }
        val finalA = deadlineEffects.filterIsInstance<Effect.StartRinging>()
            .single { it.active.alarm.id == 1L }
        assertTrue(finalA.active.isDeadlineReached)
        assertFalse(finalA.active.canSnooze)
        assertEquals(start, finalA.active.alarm.firstTriggeredEpochMillis)
        assertEquals(at(60), finalA.active.alarm.activeDeadlineEpochMillis)
        assertEquals(0, finalA.active.alarm.snoozeUsedCount)
        assertTrue(deadlineEffects.none { it is Effect.ScheduleSnooze && it.alarmId == 1L })
        assertTrue(deadlineEffects.none { it is Effect.RecordWakeLog && it.alarm.id == 1L })
        assertTrue(deadlineEffects.any { it is Effect.ScheduleSnooze && it.alarmId == 2L })
        assertEquals(1L, coordinator.activeAlarmId)
        assertTrue(coordinator.queuedAlarmIds.isEmpty())
        // Duplicate deadline event for the already-final A is ignored without resetting the final ring.
        assertTrue(
            coordinator.onTrigger(dueA, 1L, true, true, false, at(60)) { store[it] }.isEmpty()
        )
        assertTrue(coordinator.active!!.isDeadlineReached)

        // If B is in its own final ring, A's deadline queues once with the deadline flag;
        // when B pauses for retry, A starts its final ring immediately.
        val deadlineB = missionAlarm(
            id = 2L,
            deadlineMinuteOfDay = 440, // 07:20
            hour = 7,
            minute = 10,
            scheduledTrigger = at(10)
        )
        val (c2, store2, _) = beginPreemptionByB(deadlineB, aDeadlineMinute = 450) // A deadline 07:30
        c2.onDeadlineReachedTick(2L, at(20))
        assertTrue(c2.active!!.isDeadlineReached)
        val aDeadlineAt = at(30)
        val queuedUpdate = c2.onTrigger(
            loaded = store2[1L]!!,
            alarmId = 1L,
            isSnooze = true,
            isDeadlineFlag = true,
            isTest = false,
            nowMillis = aDeadlineAt
        ) { store2[it] }
        assertEquals(2L, c2.activeAlarmId)
        assertTrue(c2.active!!.isDeadlineReached)
        assertEquals(listOf(1L), c2.queuedAlarmIds)
        assertTrue(queuedUpdate.any { it is Effect.UpdateRinging && it.active.queuedCount == 1 })
        val pauseB = c2.onAutoSilenceTimeout(2L, at(35)) { store2[it] }
        val finalResumedA = pauseB.filterIsInstance<Effect.StartRinging>()
            .single { it.active.alarm.id == 1L }
        assertTrue(finalResumedA.active.isDeadlineReached)
        assertFalse(finalResumedA.active.canSnooze)
        assertEquals(aDeadlineAt, finalResumedA.active.alarm.activeDeadlineEpochMillis)
        assertEquals(start, finalResumedA.active.alarm.firstTriggeredEpochMillis)
        assertEquals(0, finalResumedA.active.alarm.snoozeUsedCount)
        assertEquals(1L, c2.activeAlarmId)
        assertTrue(c2.queuedAlarmIds.isEmpty())
    }

    @Test
    fun codecRoundTripPreservesActiveEpisodeRuntimeFields() {
        val alarm = missionAlarm(
            id = 77L,
            deadlineMinuteOfDay = 480,
            firstTriggered = start,
            snoozeUntil = at(15),
            activeDeadline = at(60),
            snoozeUsedCount = 2,
            scheduledTrigger = start + 24 * 60 * 60_000L
        )
        val decoded = AlarmCodec.decode(AlarmCodec.encode(listOf(alarm))).single()
        assertEquals(alarm, decoded)
        assertEquals(start, decoded.firstTriggeredEpochMillis)
        assertEquals(at(15), decoded.snoozeUntilEpochMillis)
        assertEquals(at(60), decoded.activeDeadlineEpochMillis)
        assertEquals(AlarmTriggerKind.SNOOZE, decoded.pendingKind)
        assertTrue(decoded.expectsTrigger(AlarmTriggerKind.SNOOZE, at(15)))
    }
}
