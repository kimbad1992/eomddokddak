package com.liquidglass.timer.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class AlarmLogTest {

    @Test
    fun delayCalculationAndFormattingWorkAccurately() {
        val base = 1_700_000_000_000L
        assertEquals(0L, AlarmLogCalculator.computeDelaySeconds(base, base))
        assertEquals(0L, AlarmLogCalculator.computeDelaySeconds(base, base - 5_000L))
        assertEquals(735L, AlarmLogCalculator.computeDelaySeconds(base, base + 735_000L))
        assertEquals(12, AlarmLogCalculator.computeDelayMinutes(base, base + 735_000L))

        assertEquals("정시 기상", AlarmLogCalculator.formatDelaySummary(2L, snoozeCount = 0))
        assertEquals("+42초 지연", AlarmLogCalculator.formatDelaySummary(42L, snoozeCount = 0))
        assertEquals("+12분 지연", AlarmLogCalculator.formatDelaySummary(735L, snoozeCount = 2))
        assertEquals("+1시간 15분 지연", AlarmLogCalculator.formatDelaySummary(4_500L, snoozeCount = 3))
    }

    @Test
    fun exactWakeTimeAndDateFormatInKorean() {
        val zone = ZoneId.of("Asia/Seoul")
        val morning = ZonedDateTime.of(2026, 12, 25, 7, 12, 4, 0, zone).toInstant().toEpochMilli()
        assertEquals("오전 7:12:04", AlarmLogCalculator.formatExactWakeTime(morning, zone))
        assertEquals("12월 25일 (금)", AlarmLogCalculator.formatLogDate(morning, zone))

        val evening = ZonedDateTime.of(2026, 12, 25, 19, 5, 30, 0, zone).toInstant().toEpochMilli()
        assertEquals("오후 7:05:30", AlarmLogCalculator.formatExactWakeTime(evening, zone))
    }

    @Test
    fun alarmLogCodecRoundTripsAllFieldsSafely() {
        val entries = listOf(
            AlarmLogEntry(
                id = 1001L,
                alarmId = 101L,
                alarmLabel = "기상 | 출근",
                scheduledTimeMillis = 1_766_617_200_000L,
                dismissedTimeMillis = 1_766_617_935_000L,
                snoozeCount = 2,
                delaySeconds = 735L,
                missionType = AlarmMissionType.NFC,
                dismissedViaEmergency = false,
                isTestSimulation = false,
                photoPath = "/data/user/0/com.liquidglass.timer/files/alarm_logs/wake_1001.jpg"
            ),
            AlarmLogEntry(
                id = 1002L,
                alarmId = 102L,
                alarmLabel = "",
                scheduledTimeMillis = 1_766_620_000_000L,
                dismissedTimeMillis = 1_766_620_002_000L,
                snoozeCount = 0,
                delaySeconds = 2L,
                missionType = AlarmMissionType.SLIDE,
                dismissedViaEmergency = true,
                isTestSimulation = true,
                photoPath = null
            )
        )

        val encoded = AlarmLogCodec.encode(entries)
        val decoded = AlarmLogCodec.decode(encoded)
        assertEquals(entries, decoded)
        assertFalse(decoded[0].isOnTime)
        assertEquals(12, decoded[0].delayMinutes)
        assertTrue(decoded[1].isOnTime)
    }

    @Test
    fun missedByTimeoutLog_roundTripsV2AndDecodesLegacyV1() {
        val missed = AlarmLogEntry(
            id = 2001L,
            alarmId = 55L,
            alarmLabel = "기상",
            scheduledTimeMillis = 1_766_617_200_000L,
            dismissedTimeMillis = 1_766_618_100_000L,
            snoozeCount = 1,
            delaySeconds = 900L,
            missionType = AlarmMissionType.SLIDE,
            missedByTimeout = true
        )
        val decoded = AlarmLogCodec.decode(AlarmLogCodec.encode(listOf(missed)))
        assertEquals(listOf(missed), decoded)
        assertFalse(decoded[0].isOnTime)
        assertEquals("미응답 (자동 종료)", AlarmLogCalculator.formatDelaySummary(900L, 1, missedByTimeout = true))

        val legacyV1 = "log1|2002|56|구로그|1766617200000|1766617202000|0|2|slide|0|0|"
        val legacyDecoded = AlarmLogCodec.decode(legacyV1)
        assertEquals(1, legacyDecoded.size)
        assertFalse(legacyDecoded[0].missedByTimeout)
        assertTrue(legacyDecoded[0].isOnTime)
    }

    @Test
    fun unreadLogCount_clearsAfterMarkingReadAndCountsOnlyNewEntries() {
        val logs = listOf(
            AlarmLogEntry(100L, 1L, "기상", 1_000L, 2_000L, 0, 1L, AlarmMissionType.SLIDE),
            AlarmLogEntry(200L, 1L, "출근", 3_000L, 4_000L, 0, 1L, AlarmMissionType.SLIDE),
            AlarmLogEntry(300L, 2L, "회의", 5_000L, 6_000L, 0, 1L, AlarmMissionType.SLIDE)
        )
        assertEquals(3, AlarmLogCalculator.countUnread(logs, lastReadLogId = 0L))
        assertEquals(2, AlarmLogCalculator.countUnread(logs, lastReadLogId = 100L))
        assertEquals(1, AlarmLogCalculator.countUnread(logs, lastReadLogId = 200L))
        assertEquals(0, AlarmLogCalculator.countUnread(logs, lastReadLogId = 300L))
        assertEquals(0, AlarmLogCalculator.countUnread(emptyList(), lastReadLogId = 0L))
    }
}
