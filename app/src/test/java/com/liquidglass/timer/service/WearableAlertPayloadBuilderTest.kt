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
            deadlineEnabled = true,
            missionType = AlarmMissionType.MATH
        )
        val atDeadline = ActiveRingingAlarm(
            alarm = alarm,
            triggeredAtMillis = 2_000L,
            isFromSnooze = true,
            isDeadlineReached = true
        )

        val payload = WearableAlertPayloadBuilder.buildAlarmRinging(atDeadline)
        assertEquals("데드라인 · 기상", payload.title)
        assertTrue(payload.text.contains("폰에서 [수학] 미션을 완료해야 꺼집니다"))
        assertEquals(listOf(WearableActionKind.ALARM_DISMISS), payload.actions.map { it.kind })

        // Tapping "알람 끄기" on wrist replies with explicit phone-mission prompt and no snooze bypass
        val prompt = WearableAlertPayloadBuilder.buildMissionRequiredPrompt(atDeadline)
        assertEquals("데드라인 · 폰에서 미션 수행 필요", prompt.title)
        assertTrue(prompt.text.contains("수학 문제 미션을 휴대폰에서 완료해야 알람이 꺼집니다"))
        assertTrue(prompt.actions.isEmpty())
    }

    @Test
    fun preDeadlineMissionAlarm_allowsSnoozeAndShowsNormalWristActions() {
        val alarm = AlarmItem(
            id = 3L,
            hour = 7,
            minute = 0,
            snoozeMinutes = 5,
            deadlineEnabled = true,
            missionType = AlarmMissionType.NFC
        )
        val preDeadline = ActiveRingingAlarm(
            alarm = alarm,
            triggeredAtMillis = 1_000L,
            isFromSnooze = false,
            isDeadlineReached = false
        )

        val payload = WearableAlertPayloadBuilder.buildAlarmRinging(preDeadline)
        assertFalse(payload.title.contains("데드라인"))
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
            deadlineEnabled = false,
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
}
