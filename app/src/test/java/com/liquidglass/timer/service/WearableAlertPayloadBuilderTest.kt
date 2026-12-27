package com.liquidglass.timer.service

import com.liquidglass.timer.alarm.ActiveRingingAlarm
import com.liquidglass.timer.alarm.AlarmItem
import com.liquidglass.timer.alarm.AlarmMissionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class WearableAlertPayloadBuilderTest {

    @Test
    fun normalAlarm_exposesDismissAndSnoozeActionsAndQueueCount() {
        val alarm = AlarmItem(id = 1L, hour = 7, minute = 30, label = "출근", snoozeMinutes = 5)
        val active = ActiveRingingAlarm(
            alarm = alarm,
            triggeredAtMillis = 1_000L,
            isFromSnooze = false,
            isDeadlineReached = false,
            queuedCount = 2
        )

        val payload = WearableAlertPayloadBuilder.buildAlarmRinging(active)
        assertEquals("출근 (+2개 대기)", payload.title)
        assertTrue(payload.text.contains("오전 7:30"))
        assertEquals(
            listOf(WearableActionKind.ALARM_DISMISS, WearableActionKind.ALARM_SNOOZE),
            payload.actions.map { it.kind }
        )
        assertEquals("알람 끄기", payload.actions[0].title)
        assertEquals("5분 스누즈", payload.actions[1].title)
    }

    @Test
    fun deadlineMissionAlarm_guidesUserToPhoneAndBlocksSnoozeAction() {
        val alarm = AlarmItem(
            id = 2L,
            hour = 7,
            minute = 0,
            label = "기상",
            snoozeMinutes = 5,
            deadlineMinuteOfDay = 435,
            missionType = AlarmMissionType.MATH
        )
        val atDeadline = ActiveRingingAlarm(
            alarm = alarm,
            triggeredAtMillis = 2_000L,
            isFromSnooze = true,
            isDeadlineReached = true
        )

        val payload = WearableAlertPayloadBuilder.buildAlarmRinging(atDeadline)
        assertEquals("기상 마감 · 기상", payload.title)
        assertTrue(payload.text.contains("폰에서 [수학] 미션을 완료해야 꺼집니다"))
        assertEquals(listOf(WearableActionKind.ALARM_DISMISS), payload.actions.map { it.kind })

        assertEquals("폰에서 미션 수행", payload.actions.single().title)
        val prompt = WearableAlertPayloadBuilder.buildMissionRequiredPrompt(atDeadline)
        assertEquals("기상 마감 · 폰에서 미션 수행 필요", prompt.title)
        assertTrue(prompt.text.contains("수학 문제 미션을 휴대폰에서 완료해야 알람이 꺼집니다"))
        assertTrue(prompt.actions.isEmpty())
    }

    @Test
    fun preDeadlineMissionAlarm_allowsSnoozeAndGuidesUserToPhone() {
        val alarm = AlarmItem(
            id = 3L,
            hour = 7,
            minute = 0,
            snoozeMinutes = 5,
            deadlineMinuteOfDay = 435,
            missionType = AlarmMissionType.NFC
        )
        val preDeadline = ActiveRingingAlarm(
            alarm = alarm,
            triggeredAtMillis = 1_000L,
            isFromSnooze = false,
            isDeadlineReached = false
        )

        val payload = WearableAlertPayloadBuilder.buildAlarmRinging(preDeadline)
        assertFalse(payload.title.contains("기상 마감"))
        assertTrue(payload.text.contains("폰에서"))
        assertEquals("폰에서 미션 수행", payload.actions.first().title)
        assertEquals(
            listOf(WearableActionKind.ALARM_DISMISS, WearableActionKind.ALARM_SNOOZE),
            payload.actions.map { it.kind }
        )
    }

    @Test
    fun nonDeadlineMissionPrompt_stillOffersSnoozeWhenAllowed() {
        val alarm = AlarmItem(
            id = 4L,
            hour = 7,
            minute = 0,
            snoozeMinutes = 3,
            missionType = AlarmMissionType.WALK_STEPS
        )
        val ringing = ActiveRingingAlarm(
            alarm = alarm,
            triggeredAtMillis = 1_000L,
            isFromSnooze = false,
            isDeadlineReached = false
        )
        val prompt = WearableAlertPayloadBuilder.buildMissionRequiredPrompt(ringing)
        assertEquals("폰에서 미션 수행 필요", prompt.title)
        assertTrue(prompt.text.contains("일어나서 걷기"))
        assertEquals(listOf(WearableActionKind.ALARM_SNOOZE), prompt.actions.map { it.kind })
        assertEquals("3분 스누즈", prompt.actions[0].title)
    }

    @Test
    fun waitingMissionOffersPhoneResumeForSnoozeDeadlineAndRetry() {
        val limit = 1_800_000_000_000L
        val alarm = AlarmItem(
            id = 8, hour = 7, minute = 0, label = "운동", missionType = AlarmMissionType.SHAKE,
            deadlineMinuteOfDay = 435, activeDeadlineEpochMillis = limit, firstTriggeredEpochMillis = limit - 900_000
        )
        for ((time, label) in listOf(limit - 300_000 to "스누즈", limit to "기상 마감", limit + 300_000 to "재시도")) {
            val waiting = alarm.copy(snoozeUntilEpochMillis = time)
            val payload = WearableAlertPayloadBuilder.buildAlarmSnoozed(waiting, time)
            assertEquals("운동 · $label", payload.title)
            assertEquals("폰에서 미션 수행", payload.actions.single().title)
        }
    }

    @Test
    fun snoozeAndTimerFinishedPayloads_includeAllWristControlActions() {
        val seoul = ZoneId.of("Asia/Seoul")
        val snoozeMs = ZonedDateTime.of(2026, 12, 25, 7, 15, 0, 0, seoul).toInstant().toEpochMilli()
        val alarm = AlarmItem(id = 5L, hour = 7, minute = 10, label = "헬스")

        val snooze = WearableAlertPayloadBuilder.buildAlarmSnoozed(alarm, snoozeMs, seoul)
        assertEquals("헬스 · 스누즈", snooze.title)
        assertEquals("오전 7:15에 다시 울립니다", snooze.text)
        assertEquals(listOf(WearableActionKind.ALARM_CANCEL_SNOOZE), snooze.actions.map { it.kind })

        val timer = WearableAlertPayloadBuilder.buildTimerFinished("강함 (80%)")
        assertEquals("타이머 완료", timer.title)
        assertEquals(
            listOf(WearableActionKind.TIMER_STOP, WearableActionKind.TIMER_ADD_ONE_MINUTE),
            timer.actions.map { it.kind }
        )
    }

    @Test
    fun repeatingAlarmPulses_reuseFixedIdAndProduceUniqueTextWhilePreservingActions() {
        val alarm = AlarmItem(id = 6L, hour = 7, minute = 30, label = "출근", snoozeMinutes = 5)
        val active = ActiveRingingAlarm(
            alarm = alarm,
            triggeredAtMillis = 1_000L,
            isFromSnooze = false,
            isDeadlineReached = false
        )

        val pulse0 = WearableAlertPayloadBuilder.buildAlarmRinging(active, pulseIndex = 0, elapsedMillis = 0L)
        val pulse1 = WearableAlertPayloadBuilder.buildAlarmRinging(active, pulseIndex = 1, elapsedMillis = 5_000L)
        val pulse2 = WearableAlertPayloadBuilder.buildAlarmRinging(active, pulseIndex = 2, elapsedMillis = 10_000L)
        val pulseMinute = WearableAlertPayloadBuilder.buildAlarmRinging(active, pulseIndex = 13, elapsedMillis = 65_000L)

        assertEquals("오전 7:30 · 알람이 울리고 있습니다", pulse0.text)
        assertEquals("오전 7:30 · 울림 0:05 · 알람이 울리고 있습니다", pulse1.text)
        assertEquals("오전 7:30 · 울림 0:10 · 알람이 울리고 있습니다", pulse2.text)
        assertEquals("오전 7:30 · 울림 1:05 · 알람이 울리고 있습니다", pulseMinute.text)
        assertEquals(setOf(pulse0.text, pulse1.text, pulse2.text, pulseMinute.text).size, 4)

        // All pulses keep identical wrist dismiss/snooze controls
        assertEquals(pulse0.actions, pulse1.actions)
        assertEquals(pulse0.actions, pulse2.actions)

        // Consecutive pulses reuse the single fixed notification ID so Galaxy Fit 3 / Wear OS replace in place
        val id0 = WearableAlertPayloadBuilder.alarmNotificationIdForPulse(0)
        val id1 = WearableAlertPayloadBuilder.alarmNotificationIdForPulse(1)
        val id2 = WearableAlertPayloadBuilder.alarmNotificationIdForPulse(2)
        assertEquals(WearableAlertPayloadBuilder.ALARM_RINGING_ID, id0)
        assertEquals(id0, id1)
        assertEquals(id0, id2)
    }

    @Test
    fun repeatingDeadlineMissionAndTimerPulses_keepMissionGuardAndDistinctTimerText() {
        val alarm = AlarmItem(
            id = 7L,
            hour = 6,
            minute = 45,
            label = "기상",
            deadlineMinuteOfDay = 435,
            missionType = AlarmMissionType.MATH
        )
        val atDeadline = ActiveRingingAlarm(
            alarm = alarm,
            triggeredAtMillis = 2_000L,
            isFromSnooze = true,
            isDeadlineReached = true
        )

        val pulse1 = WearableAlertPayloadBuilder.buildAlarmRinging(atDeadline, pulseIndex = 1, elapsedMillis = 5_000L)
        assertEquals("기상 마감 · 기상", pulse1.title)
        assertTrue(pulse1.text.contains("울림 0:05"))
        assertTrue(pulse1.text.contains("폰에서 [수학] 미션을 완료해야 꺼집니다"))
        assertEquals(listOf(WearableActionKind.ALARM_DISMISS), pulse1.actions.map { it.kind })

        val timer0 = WearableAlertPayloadBuilder.buildTimerFinished("강함 (80%)", pulseIndex = 0, elapsedMillis = 0L)
        val timer1 = WearableAlertPayloadBuilder.buildTimerFinished("강함 (80%)", pulseIndex = 1, elapsedMillis = 5_000L)
        val timer2 = WearableAlertPayloadBuilder.buildTimerFinished("강함 (80%)", pulseIndex = 2, elapsedMillis = 10_000L)
        assertEquals("설정한 시간이 종료되었습니다 (강함 (80%))", timer0.text)
        assertEquals("종료 0:05 · 설정한 시간이 종료되었습니다 (강함 (80%))", timer1.text)
        assertEquals("종료 0:10 · 설정한 시간이 종료되었습니다 (강함 (80%))", timer2.text)
        assertEquals(timer0.actions, timer1.actions)
        assertEquals(
            WearableAlertPayloadBuilder.TIMER_FINISHED_ID,
            WearableAlertPayloadBuilder.timerNotificationIdForPulse(0)
        )
        assertEquals(
            WearableAlertPayloadBuilder.timerNotificationIdForPulse(0),
            WearableAlertPayloadBuilder.timerNotificationIdForPulse(1)
        )
    }

    @Test
    fun missionPromptGraceWindow_protectsRecentPromptAndExpiresCleanly() {
        assertFalse(WearableAlertPayloadBuilder.isMissionPromptGraceActive(0L, 1_000L, 6_000L))
        assertTrue(WearableAlertPayloadBuilder.isMissionPromptGraceActive(10_000L, 10_000L, 6_000L))
        assertTrue(WearableAlertPayloadBuilder.isMissionPromptGraceActive(10_000L, 15_999L, 6_000L))
        assertFalse(WearableAlertPayloadBuilder.isMissionPromptGraceActive(10_000L, 16_000L, 6_000L))
        assertFalse(WearableAlertPayloadBuilder.isMissionPromptGraceActive(10_000L, 9_500L, 6_000L))
    }

    @Test
    fun alarmWithMemo_surfacesReminderContentAcrossInitialAndRepeatingPulses() {
        val alarm = AlarmItem(
            id = 8L,
            hour = 9,
            minute = 15,
            label = "출발 준비",
            memo = "여권 챙기기\n충전기 확인"
        )
        val active = ActiveRingingAlarm(
            alarm = alarm,
            triggeredAtMillis = 1_000L,
            isFromSnooze = false,
            isDeadlineReached = false
        )

        val pulse0 = WearableAlertPayloadBuilder.buildAlarmRinging(active, pulseIndex = 0, elapsedMillis = 0L)
        val pulse1 = WearableAlertPayloadBuilder.buildAlarmRinging(active, pulseIndex = 1, elapsedMillis = 4_000L)

        assertEquals("오전 9:15 · 여권 챙기기 · 충전기 확인", pulse0.text)
        assertEquals("오전 9:15 · 울림 0:04 · 여권 챙기기 · 충전기 확인", pulse1.text)
        assertEquals(
            listOf(WearableActionKind.ALARM_DISMISS, WearableActionKind.ALARM_SNOOZE),
            pulse0.actions.map { it.kind }
        )
    }

    @Test
    fun wearableTestPayloads_coverSingleAndContinuousPulsesWithWristStopAction() {
        val single = WearableAlertPayloadBuilder.buildWearableTest(isContinuous = false)
        assertEquals("엄똑딱 웨어러블 테스트", single.title)
        assertEquals(listOf(WearableActionKind.WEARABLE_TEST_STOP), single.actions.map { it.kind })
        assertEquals("테스트 확인", single.actions.single().title)

        val cont0 = WearableAlertPayloadBuilder.buildWearableTest(isContinuous = true, pulseIndex = 0, elapsedMillis = 0L)
        val cont1 = WearableAlertPayloadBuilder.buildWearableTest(isContinuous = true, pulseIndex = 1, elapsedMillis = 5_000L)
        val cont2 = WearableAlertPayloadBuilder.buildWearableTest(isContinuous = true, pulseIndex = 2, elapsedMillis = 10_000L)

        assertEquals("엄똑딱 연속 진동 테스트", cont0.title)
        assertTrue(cont1.text.contains("0:05"))
        assertTrue(cont1.text.contains("2회"))
        assertTrue(cont2.text.contains("0:10"))
        assertTrue(cont2.text.contains("3회"))
        assertEquals(setOf(cont0.text, cont1.text, cont2.text).size, 3)
        assertEquals(listOf(WearableActionKind.WEARABLE_TEST_STOP), cont1.actions.map { it.kind })
        assertEquals("테스트 종료", cont1.actions.single().title)
    }
}
