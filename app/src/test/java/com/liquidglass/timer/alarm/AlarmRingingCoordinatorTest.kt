package com.liquidglass.timer.alarm

import com.liquidglass.timer.alarm.AlarmRingingCoordinator.DismissReason
import com.liquidglass.timer.alarm.AlarmRingingCoordinator.Effect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmRingingCoordinatorTest {

    private fun makeAlarm(
        id: Long,
        hour: Int = 7,
        minute: Int = 0,
        repeatDays: Set<Int> = emptySet(),
        snoozeMinutes: Int = 5,
        maxSnoozeCount: Int = 3,
        snoozeUsedCount: Int = 0,
        deadlineEnabled: Boolean = false,
        deadlineMinuteOfDay: Int = 430,
        activeDeadlineEpochMillis: Long? = null,
        missionType: AlarmMissionType = AlarmMissionType.SLIDE,
        enabled: Boolean = true,
        deleteAfterRing: Boolean = false
    ): AlarmItem = AlarmItem(
        id = id,
        hour = hour,
        minute = minute,
        label = "알람 $id",
        enabled = enabled,
        repeatDays = repeatDays,
        snoozeMinutes = snoozeMinutes,
        maxSnoozeCount = maxSnoozeCount,
        snoozeUsedCount = snoozeUsedCount,
        deadlineMinuteOfDay = deadlineMinuteOfDay.takeIf { deadlineEnabled },
        activeDeadlineEpochMillis = activeDeadlineEpochMillis,
        missionType = missionType,
        deleteAfterRing = deleteAfterRing
    )

    @Test
    fun overlappingAlarm_enqueuesWhileActiveAndAtomicallySwitchesOnDismiss() {
        val coordinator = AlarmRingingCoordinator()
        val alarmA = makeAlarm(id = 1L, hour = 7, minute = 0)
        val alarmB = makeAlarm(id = 2L, hour = 7, minute = 1, repeatDays = setOf(1, 2, 3, 4, 5))
        val store = mutableMapOf(1L to alarmA, 2L to alarmB)
        val t0 = 1_766_617_200_000L

        // 07:00 Alarm A fires
        val effA = coordinator.onTrigger(alarmA, 1L, false, false, false, t0) { store[it] }
        assertTrue(effA.any { it is Effect.StartRinging && it.active.alarm.id == 1L && it.active.queuedCount == 0 })
        assertEquals(1L, coordinator.activeAlarmId)

        // 07:01 Alarm B arrives while A is still ringing (< 3 min)
        val t1 = t0 + 60_000L
        val effB = coordinator.onTrigger(alarmB, 2L, false, false, false, t1) { store[it] }
        assertEquals(1L, coordinator.activeAlarmId)
        assertEquals(listOf(2L), coordinator.queuedAlarmIds)
        assertTrue(effB.any { it is Effect.UpdateRinging && it.active.queuedCount == 1 })
        // Repeating alarm B has its next occurrence safeguarded immediately while queued
        assertTrue(effB.any { it is Effect.ScheduleRepeatingPrimary && it.alarmId == 2L })

        // 07:02 User dismisses A -> must switch atomically to B WITHOUT ClearActiveAndStopService
        val t2 = t0 + 120_000L
        val effDismissA = coordinator.onDismiss(1L, t2, lookupAlarm = { store[it] })
        assertFalse(effDismissA.any { it is Effect.ClearActiveAndStopService })
        val startB = effDismissA.filterIsInstance<Effect.StartRinging>().single()
        assertEquals(2L, startB.active.alarm.id)
        assertEquals(0, startB.active.queuedCount)
        // B's original fire epoch (t1) is preserved for accurate wake-delay tracking
        assertEquals(t1, startB.active.episodeFirstTriggeredMillis)
        assertEquals(2L, coordinator.activeAlarmId)

        // Dismiss B -> now service stops cleanly
        val effDismissB = coordinator.onDismiss(2L, t2 + 10_000L, lookupAlarm = { store[it] })
        assertTrue(effDismissB.any { it is Effect.ClearActiveAndStopService })
        assertNull(coordinator.active)
    }

    @Test
    fun threeAlarmCascade_switchesInFifoOrderAcrossSnoozeAndDismiss() {
        val coordinator = AlarmRingingCoordinator()
        val a = makeAlarm(id = 1L, minute = 0)
        val b = makeAlarm(id = 2L, minute = 1)
        val c = makeAlarm(id = 3L, minute = 2)
        val store = mutableMapOf(1L to a, 2L to b, 3L to c)
        val t0 = 1_766_617_200_000L

        coordinator.onTrigger(a, 1L, false, false, false, t0) { store[it] }
        coordinator.onTrigger(b, 2L, false, false, false, t0 + 30_000L) { store[it] }
        coordinator.onTrigger(c, 3L, false, false, false, t0 + 60_000L) { store[it] }
        assertEquals(2, coordinator.active?.queuedCount)
        assertEquals(listOf(2L, 3L), coordinator.queuedAlarmIds)

        // Snooze A -> B starts immediately with 1 remaining queued (C)
        val effSnoozeA = coordinator.onSnooze(1L, t0 + 70_000L) { store[it] }
        assertTrue(effSnoozeA.any { it is Effect.ScheduleSnooze && it.alarmId == 1L })
        assertTrue(effSnoozeA.any { it is Effect.PostSnoozeNotification && it.alarmId == 1L })
        assertFalse(effSnoozeA.any { it is Effect.ClearActiveAndStopService })
        assertEquals(2L, coordinator.activeAlarmId)
        assertEquals(1, coordinator.active?.queuedCount)

        // Dismiss B -> C starts immediately with 0 remaining queued
        coordinator.onDismiss(2L, t0 + 80_000L, lookupAlarm = { store[it] })
        assertEquals(3L, coordinator.activeAlarmId)
        assertEquals(0, coordinator.active?.queuedCount)
    }

    @Test
    fun unattendedAlarm_forOver3Minutes_isPreemptedByIncomingAlarm() {
        val coordinator = AlarmRingingCoordinator()
        val alarmA = makeAlarm(id = 1L, snoozeMinutes = 5, maxSnoozeCount = 3, snoozeUsedCount = 0)
        val alarmB = makeAlarm(id = 2L, minute = 4)
        val store = mutableMapOf(1L to alarmA, 2L to alarmB)
        val t0 = 1_766_617_200_000L

        coordinator.onTrigger(alarmA, 1L, false, false, false, t0) { store[it] }
        // 3 minutes 30 seconds pass with zero interaction -> B arrives and preempts A
        val tLater = t0 + 210_000L
        val effects = coordinator.onTrigger(alarmB, 2L, false, false, false, tLater) { store[it] }

        // A is auto-snoozed cleanly instead of being dropped silently
        assertTrue(effects.any { it is Effect.ScheduleSnooze && it.alarmId == 1L })
        assertTrue(effects.any { it is Effect.StartRinging && it.active.alarm.id == 2L })
        assertEquals(2L, coordinator.activeAlarmId)
    }

    @Test
    fun activeMissionInteraction_preventsUnattendedPreemption() {
        val coordinator = AlarmRingingCoordinator()
        val alarmA = makeAlarm(id = 1L, missionType = AlarmMissionType.MATH)
        val alarmB = makeAlarm(id = 2L, minute = 4)
        val store = mutableMapOf(1L to alarmA, 2L to alarmB)
        val t0 = 1_766_617_200_000L

        coordinator.onTrigger(alarmA, 1L, false, false, false, t0) { store[it] }
        // User actively solves math at t+2m30s
        coordinator.onMissionActivity(t0 + 150_000L)
        // B arrives at t+4m00s (only 1m30s since last interaction) -> must NOT preempt A
        val effects = coordinator.onTrigger(alarmB, 2L, false, false, false, t0 + 240_000L) { store[it] }

        assertEquals(1L, coordinator.activeAlarmId)
        assertEquals(listOf(2L), coordinator.queuedAlarmIds)
        assertTrue(effects.any { it is Effect.UpdateRinging && it.active.queuedCount == 1 })
    }

    @Test
    fun incomingDeadlineAlarm_preemptsNonDeadlineActiveAlarm() {
        val coordinator = AlarmRingingCoordinator()
        val alarmA = makeAlarm(id = 1L, snoozeMinutes = 0) // Cannot snooze -> becomes missed
        val alarmB = makeAlarm(
            id = 2L,
            deadlineEnabled = true,
            missionType = AlarmMissionType.NFC
        )
        val store = mutableMapOf(1L to alarmA, 2L to alarmB)
        val t0 = 1_766_617_200_000L

        coordinator.onTrigger(alarmA, 1L, false, false, false, t0) { store[it] }
        val effects = coordinator.onTrigger(alarmB, 2L, isSnooze = true, isDeadlineFlag = true, isTest = false, nowMillis = t0 + 30_000L) { store[it] }

        assertEquals(2L, coordinator.activeAlarmId)
        assertTrue(coordinator.active?.isDeadlineReached == true)
        assertTrue(effects.any { it is Effect.PostMissedAlarmNotification && it.alarm.id == 1L })
        assertTrue(effects.any { it is Effect.RecordWakeLog && it.alarm.id == 1L && it.missedByTimeout })
        assertTrue(effects.any { it is Effect.DisableOneShotAlarm && it.alarmId == 1L })
    }

    @Test
    fun realtimeDeadlineEscalation_locksOutSnoozeAndKeepsMissionWhileRinging() {
        val coordinator = AlarmRingingCoordinator()
        val t0 = java.time.ZonedDateTime.of(2026, 12, 25, 7, 0, 0, 0, java.time.ZoneId.systemDefault())
            .toInstant().toEpochMilli()
        val alarm = makeAlarm(
            id = 5L,
            deadlineEnabled = true,
            missionType = AlarmMissionType.MATH
        )
        val store = mapOf(5L to alarm)

        val effStart = coordinator.onTrigger(alarm, 5L, false, false, false, t0) { store[it] }
        assertFalse(coordinator.active!!.isDeadlineReached)
        assertTrue(coordinator.active!!.canSnooze)
        assertTrue(coordinator.active!!.isMissionRequiredNow)
        val watch = effStart.filterIsInstance<Effect.ArmDeadlineWatch>().single()
        assertEquals(t0 + 10 * 60_000L, watch.deadlineEpochMillis)

        // Real-time deadline arrives while still ringing
        val effTick = coordinator.onDeadlineReachedTick(5L, t0 + 10 * 60_000L)
        assertTrue(effTick.any { it is Effect.UpdateRinging })
        assertTrue(coordinator.active!!.isDeadlineReached)
        assertFalse(coordinator.active!!.canSnooze)
        assertTrue(coordinator.active!!.isMissionRequiredNow)
    }

    @Test
    fun autoSilenceTimeout_autoSnoozesOnceThenMarksMissedEvenOnUnlimitedSnooze() {
        val coordinator = AlarmRingingCoordinator()
        val t0 = 1_766_617_200_000L
        val unlimited = makeAlarm(id = 10L, snoozeMinutes = 5, maxSnoozeCount = 0, snoozeUsedCount = 0)
        val store = mutableMapOf(10L to unlimited)

        // First ring -> 15 min timeout -> auto-snooze 1x
        coordinator.onTrigger(unlimited, 10L, false, false, false, t0) { store[it] }
        val effTimeout1 = coordinator.onAutoSilenceTimeout(10L, t0 + 15 * 60_000L) { store[it] }
        assertTrue(effTimeout1.any { it is Effect.ScheduleSnooze && it.alarmId == 10L })
        assertFalse(effTimeout1.any { it is Effect.PostMissedAlarmNotification })

        // Simulate persisted snoozeUsedCount = 1 for second ring -> 15 min timeout -> MUST mark missed (no infinite loop!)
        val afterSnooze = unlimited.copy(snoozeUsedCount = 1, firstTriggeredEpochMillis = t0)
        store[10L] = afterSnooze
        val tSecond = t0 + 20 * 60_000L
        coordinator.onTrigger(afterSnooze, 10L, isSnooze = true, isDeadlineFlag = false, isTest = false, nowMillis = tSecond) { store[it] }
        val effTimeout2 = coordinator.onAutoSilenceTimeout(10L, tSecond + 15 * 60_000L) { store[it] }

        assertFalse(effTimeout2.any { it is Effect.ScheduleSnooze })
        assertTrue(effTimeout2.any { it is Effect.PostMissedAlarmNotification && it.alarm.id == 10L })
        val log = effTimeout2.filterIsInstance<Effect.RecordWakeLog>().single()
        assertTrue(log.missedByTimeout)
        assertTrue(effTimeout2.any { it is Effect.DisableOneShotAlarm && it.alarmId == 10L })
    }

    @Test
    fun captureWatchdog_recoversStuckSilentDismissAndPromotesQueuedAlarm() {
        val coordinator = AlarmRingingCoordinator()
        val a = makeAlarm(id = 1L)
        val b = makeAlarm(id = 2L, minute = 1)
        val store = mapOf(1L to a, 2L to b)
        val t0 = 1_766_617_200_000L

        coordinator.onTrigger(a, 1L, false, false, false, t0) { store[it] }
        coordinator.onTrigger(b, 2L, false, false, false, t0 + 30_000L) { store[it] }

        val effSilence = coordinator.onSilenceForCapture(1L)
        assertTrue(coordinator.isCapturingDismiss)
        assertTrue(effSilence.any { it is Effect.SilenceAudioAndVibration })
        assertTrue(effSilence.any { it is Effect.ArmCaptureWatchdog && it.alarmId == 1L })

        // Activity died before sending ACTION_DISMISS -> watchdog fires at +4s
        val effWatchdog = coordinator.onCaptureWatchdogTimeout(1L, t0 + 34_000L) { store[it] }
        assertTrue(effWatchdog.any { it is Effect.RecordWakeLog && it.alarm.id == 1L && !it.missedByTimeout })
        assertTrue(effWatchdog.any { it is Effect.StartRinging && it.active.alarm.id == 2L })
        assertEquals(2L, coordinator.activeAlarmId)
        assertFalse(coordinator.isCapturingDismiss)
    }

    @Test
    fun testVsRealPrecedence_andDuplicateDismissProtection() {
        val coordinator = AlarmRingingCoordinator()
        val real = makeAlarm(id = 1L)
        val testAlarm = makeAlarm(id = 99L)
        val store = mapOf(1L to real, 99L to testAlarm)
        val t0 = 1_766_617_200_000L

        // Start test ring, then real alarm preempts it
        coordinator.onTrigger(testAlarm, 99L, false, false, isTest = true, nowMillis = t0) { store[it] }
        assertTrue(coordinator.activeIsTest)

        coordinator.onTrigger(real, 1L, false, false, isTest = false, nowMillis = t0 + 5_000L) { store[it] }
        assertEquals(1L, coordinator.activeAlarmId)
        assertFalse(coordinator.activeIsTest)

        // Test trigger while real alarm is ringing is ignored
        val ignoredTest = coordinator.onTrigger(testAlarm, 99L, false, false, isTest = true, nowMillis = t0 + 10_000L) { store[it] }
        assertTrue(ignoredTest.isEmpty())
        assertEquals(1L, coordinator.activeAlarmId)

        // Double dismiss records only 1 wake log
        val firstDismiss = coordinator.onDismiss(1L, t0 + 15_000L, lookupAlarm = { store[it] })
        assertEquals(1, firstDismiss.filterIsInstance<Effect.RecordWakeLog>().size)
        val secondDismiss = coordinator.onDismiss(1L, t0 + 16_000L, lookupAlarm = { store[it] })
        assertEquals(0, secondDismiss.filterIsInstance<Effect.RecordWakeLog>().size)
    }

    @Test
    fun externalCancelOrDelete_removesQueuedOrStopsActiveWithoutFakeWakeLog() {
        val coordinator = AlarmRingingCoordinator()
        val a = makeAlarm(id = 1L)
        val b = makeAlarm(id = 2L, minute = 1)
        val store = mapOf(1L to a, 2L to b)
        val t0 = 1_766_617_200_000L

        coordinator.onTrigger(a, 1L, false, false, false, t0) { store[it] }
        coordinator.onTrigger(b, 2L, false, false, false, t0 + 30_000L) { store[it] }
        assertEquals(1, coordinator.active?.queuedCount)

        // Delete queued B -> removed cleanly, badge resets to 0
        val effRemoveB = coordinator.onExternalCancelOrDelete(2L, t0 + 40_000L) { store[it] }
        assertTrue(effRemoveB.any { it is Effect.UpdateRinging && it.active.queuedCount == 0 })
        assertTrue(coordinator.queuedAlarmIds.isEmpty())

        // Turn OFF active A in alarm list -> stops immediately WITHOUT fake wake log
        val effCancelA = coordinator.onExternalCancelOrDelete(1L, t0 + 50_000L) { store[it] }
        assertEquals(0, effCancelA.filterIsInstance<Effect.RecordWakeLog>().size)
        assertTrue(effCancelA.any { it is Effect.ClearActiveAndStopService })
        assertNull(coordinator.active)
    }

    @Test
    fun oneShotDeleteAfterRing_deletesOnDismissButPreservesOnSnoozeTestAndMissedTimeout() {
        val t0 = 1_766_617_200_000L

        // 1. User dismisses one-shot auto-delete alarm -> deletes cleanly after logging
        val autoDel = makeAlarm(id = 201L, snoozeMinutes = 5, deleteAfterRing = true)
        val store = mutableMapOf(201L to autoDel)
        val c1 = AlarmRingingCoordinator()
        c1.onTrigger(autoDel, 201L, false, false, false, t0) { store[it] }
        val snoozeEff = c1.onSnooze(201L, t0 + 10_000L) { store[it] }
        assertFalse(snoozeEff.any { it is Effect.DeleteOneShotAlarm })

        c1.onTrigger(autoDel, 201L, true, false, false, t0 + 310_000L) { store[it] }
        val dismissEff = c1.onDismiss(201L, t0 + 320_000L, lookupAlarm = { store[it] })
        assertTrue(dismissEff.any { it is Effect.DeleteOneShotAlarm && it.alarmId == 201L })
        assertFalse(dismissEff.any { it is Effect.DisableOneShotAlarm })
        assertEquals(1, dismissEff.filterIsInstance<Effect.RecordWakeLog>().size)

        // 2. Test simulation must never delete the alarm
        val cTest = AlarmRingingCoordinator()
        cTest.onTrigger(autoDel, 201L, false, false, isTest = true, nowMillis = t0) { store[it] }
        val testDismiss = cTest.onDismiss(201L, t0 + 5_000L, lookupAlarm = { store[it] })
        assertFalse(testDismiss.any { it is Effect.DeleteOneShotAlarm })

        // 3. Missed auto-timeout disables instead of deleting so the user doesn't lose unread reminder memos
        val noSnoozeAutoDel = makeAlarm(id = 202L, snoozeMinutes = 0, deleteAfterRing = true)
        val store2 = mapOf(202L to noSnoozeAutoDel)
        val cMissed = AlarmRingingCoordinator()
        cMissed.onTrigger(noSnoozeAutoDel, 202L, false, false, false, t0) { store2[it] }
        val missedEff = cMissed.onAutoSilenceTimeout(202L, t0 + 15 * 60_000L) { store2[it] }
        assertFalse(missedEff.any { it is Effect.DeleteOneShotAlarm })
        assertTrue(missedEff.any { it is Effect.DisableOneShotAlarm && it.alarmId == 202L })

        // 4. Repeating alarm never deletes even if deleteAfterRing flag was set
        val repeating = makeAlarm(id = 203L, repeatDays = setOf(1, 3, 5), deleteAfterRing = true)
        val store3 = mapOf(203L to repeating)
        val cRep = AlarmRingingCoordinator()
        cRep.onTrigger(repeating, 203L, false, false, false, t0) { store3[it] }
        val repDismiss = cRep.onDismiss(203L, t0 + 5_000L, lookupAlarm = { store3[it] })
        assertFalse(repDismiss.any { it is Effect.DeleteOneShotAlarm })
        assertTrue(repDismiss.any { it is Effect.ScheduleRepeatingPrimary && it.alarmId == 203L })
    }
}
