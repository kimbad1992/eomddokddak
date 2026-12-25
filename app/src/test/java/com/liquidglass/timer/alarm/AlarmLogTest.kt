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
}
