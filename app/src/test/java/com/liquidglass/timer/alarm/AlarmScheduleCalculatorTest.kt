package com.liquidglass.timer.alarm

import com.liquidglass.timer.alarm.mission.MathMissionGenerator
import com.liquidglass.timer.alarm.mission.MemoryMissionGenerator
import com.liquidglass.timer.alarm.mission.NfcMissionHelper
import com.liquidglass.timer.model.VibrationPattern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.random.Random

class AlarmScheduleCalculatorTest {

    private val seoul = ZoneId.of("Asia/Seoul")

    @Test
    fun countdownKeepsTheMinuteAndSuffixTogether() {
        for (minutes in listOf(7, 6)) {
            val duration = (2 * 1440 + 9 * 60 + minutes) * 60_000L
            assertEquals("2일 9시간 ${minutes}분 후", AlarmScheduleCalculator.remainingTimeLabel(duration, 0))
            assertEquals("2일 9시간\n${minutes}분 후",
                AlarmScheduleCalculator.remainingTimeLabel(duration, 0, splitMinutes = true))
            assertEquals("2일 9시간 ${minutes}분 후 울림", AlarmScheduleCalculator.formatRemainingUntil(duration, 0))
        }
        val longest = (7 * 1440 - 1) * 60_000L
        assertEquals("6일 23시간 59분 후", AlarmScheduleCalculator.remainingTimeLabel(longest, 0))
        assertEquals("6일 23시간\n59분 후", AlarmScheduleCalculator.remainingTimeLabel(longest, 0, true))
    }

    @Test
    fun countdownRoundsUpAndOmitsEmptyUnits() {
        fun label(millis: Long) = AlarmScheduleCalculator.remainingTimeLabel(millis, 0, true)
        assertEquals("잠시 후", label(-1))
        assertEquals("잠시 후", label(60_000))
        assertEquals("2분 후", label(60_001))
        assertEquals("1시간 후", label(3_600_000))
        assertEquals("1일 후", label(86_400_000))
        assertEquals("1일\n1분 후", label(86_400_001))
    }

    @Test
    fun oneShotAlarm_inFutureToday_schedulesSameDay() {
        val now = ZonedDateTime.of(2026, 12, 24, 7, 0, 0, 0, seoul)
        val alarm = AlarmItem(id = 1L, hour = 7, minute = 30)

        val expected = ZonedDateTime.of(2026, 12, 24, 7, 30, 0, 0, seoul).toInstant().toEpochMilli()
        assertEquals(expected, AlarmScheduleCalculator.computeNextTriggerMillis(alarm, now))
    }

    @Test
    fun oneShotAlarm_alreadyPassedToday_schedulesTomorrow() {
        val now = ZonedDateTime.of(2026, 12, 24, 8, 15, 0, 0, seoul)
        val alarm = AlarmItem(id = 2L, hour = 7, minute = 30)

        val expected = ZonedDateTime.of(2026, 12, 25, 7, 30, 0, 0, seoul).toInstant().toEpochMilli()
        assertEquals(expected, AlarmScheduleCalculator.computeNextTriggerMillis(alarm, now))
    }

    @Test
    fun repeatingAlarm_wrapsAcrossWeekBoundary() {
        val now = ZonedDateTime.of(2026, 12, 27, 20, 0, 0, 0, seoul)
        val alarm = AlarmItem(id = 3L, hour = 6, minute = 45, repeatDays = setOf(1, 3))

        val expected = ZonedDateTime.of(2026, 12, 28, 6, 45, 0, 0, seoul).toInstant().toEpochMilli()
        assertEquals(expected, AlarmScheduleCalculator.computeNextTriggerMillis(alarm, now))
    }

    @Test
    fun repeatingAlarm_sameDayPassed_schedulesNextWeekSameDay() {
        val now = ZonedDateTime.of(2026, 12, 24, 9, 0, 0, 0, seoul)
        val alarm = AlarmItem(id = 4L, hour = 8, minute = 0, repeatDays = setOf(4))

        val expected = ZonedDateTime.of(2026, 12, 31, 8, 0, 0, 0, seoul).toInstant().toEpochMilli()
        assertEquals(expected, AlarmScheduleCalculator.computeNextTriggerMillis(alarm, now))
    }

    @Test
    fun snoozeTrigger_clampsToDeadlineAndFlagsDeadline() {
        val now = 1_700_000_000_000L
        val deadline = now + 7 * 60_000L

        // 5-min snooze stays before 7-min deadline
        val (firstAt, firstHits) = AlarmScheduleCalculator.computeSnoozeTrigger(
            nowMillis = now,
            snoozeMinutes = 5,
            deadlineEnabled = true,
            activeDeadlineEpochMillis = deadline
        )
        assertEquals(now + 5 * 60_000L, firstAt)
        assertFalse(firstHits)

        // Next 5-min snooze at t+5m would exceed t+7m, so it clamps to deadline and marks deadline=true
        val (secondAt, secondHits) = AlarmScheduleCalculator.computeSnoozeTrigger(
            nowMillis = now + 5 * 60_000L,
            snoozeMinutes = 5,
            deadlineEnabled = true,
            activeDeadlineEpochMillis = deadline
        )
        assertEquals(deadline, secondAt)
        assertTrue(secondHits)
    }

    @Test
    fun deadlineMode_onlyRequiresMissionAtDeadlineAndBlocksSnooze() {
        val baseAlarm = AlarmItem(
            id = 10L,
            hour = 7,
            minute = 0,
            snoozeMinutes = 5,
            maxSnoozeCount = 3,
            snoozeUsedCount = 1,
            deadlineEnabled = true,
            deadlineOffsetMinutes = 15,
            missionType = AlarmMissionType.NFC
        )

        val preDeadline = ActiveRingingAlarm(
            alarm = baseAlarm,
            triggeredAtMillis = 1_000L,
            isFromSnooze = true,
            isDeadlineReached = false
        )
        assertFalse(preDeadline.isMissionRequiredNow)
        assertTrue(preDeadline.canSnooze)
        assertEquals(2, preDeadline.remainingSnoozes)

        val atDeadline = preDeadline.copy(isDeadlineReached = true)
        assertTrue(atDeadline.isMissionRequiredNow)
        assertFalse(atDeadline.canSnooze)
    }

    @Test
    fun snoozeLimit_disablesSnoozeWhenExhausted() {
        val exhaustedAlarm = AlarmItem(
            id = 11L,
            hour = 7,
            minute = 0,
            snoozeMinutes = 5,
            maxSnoozeCount = 1,
            snoozeUsedCount = 1,
            deadlineEnabled = false,
            missionType = AlarmMissionType.MATH
        )
        val active = ActiveRingingAlarm(
            alarm = exhaustedAlarm,
            triggeredAtMillis = 1_000L,
            isFromSnooze = true,
            isDeadlineReached = false
        )
        assertFalse(active.canSnooze)
        assertEquals(0, active.remainingSnoozes)
        assertTrue(active.isMissionRequiredNow)
    }

    @Test
    fun missionGeneratorsAndNfcHelper_produceValidOutputs() {
        val rng = Random(42)
        MissionDifficulty.entries.forEach { diff ->
            val math = MathMissionGenerator.generateSet(diff, rng)
            assertEquals(MathMissionGenerator.problemCount(diff), math.size)
            math.forEach { assertTrue(it.answer >= 0) }

            val memory = MemoryMissionGenerator.generateRound(diff, rng)
            assertEquals(MemoryMissionGenerator.tileCount(diff), memory.targetIndices.size)
            assertTrue(memory.targetIndices.all { it in 0 until (memory.gridSize * memory.gridSize) })
        }

        val uid = NfcMissionHelper.formatUid(byteArrayOf(0x04, 0xA1.toByte(), 0x0F, 0xFF.toByte()))
        assertEquals("04:A1:0F:FF", uid)
        assertTrue(NfcMissionHelper.matchesExpectedUid(uid, null))
        assertTrue(NfcMissionHelper.matchesExpectedUid(uid, "04:a1:0f:ff"))
        assertFalse(NfcMissionHelper.matchesExpectedUid(uid, "04:00:00:00"))
    }

    @Test
    fun alarmCodecV2_roundTripsAllMissionAndDeadlineFields() {
        val original = listOf(
            AlarmItem(
                id = 201L,
                hour = 6,
                minute = 30,
                label = "기상 | 출근\\준비",
                enabled = true,
                repeatDays = AlarmItem.WEEKDAYS,
                soundEnabled = true,
                soundUri = "content://media/internal/audio/media/42",
                soundTitle = "Morning Bell",
                vibrationEnabled = true,
                vibrationIntensity = 95,
                vibrationPattern = VibrationPattern.CUSTOM,
                customVibrationTimings = listOf(0L, 90L, 110L, 95L, 260L, 420L),
                snoozeMinutes = 5,
                maxSnoozeCount = 3,
                snoozeUsedCount = 1,
                snoozeUntilEpochMillis = 1_800_000_000_000L,
                deadlineEnabled = true,
                deadlineOffsetMinutes = 20,
                activeDeadlineEpochMillis = 1_800_000_900_000L,
                missionType = AlarmMissionType.NFC,
                missionTargetCount = 30,
                missionDifficulty = MissionDifficulty.HARD,
                nfcTagUid = "04:A1:2F:8B:11:22:33",
                nfcTagName = "화장실|거울"
            )
        )

        val encoded = AlarmCodec.encode(original)
        val decoded = AlarmCodec.decode(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun formatRepeatAndDeadlineClock_areAccurate() {
        assertEquals("한 번만", AlarmScheduleCalculator.formatRepeatSummary(emptySet()))
        assertEquals("매일", AlarmScheduleCalculator.formatRepeatSummary(AlarmItem.EVERY_DAY))
        assertEquals("평일", AlarmScheduleCalculator.formatRepeatSummary(AlarmItem.WEEKDAYS))
        assertEquals("주말", AlarmScheduleCalculator.formatRepeatSummary(AlarmItem.WEEKEND))
        assertEquals("일요일", AlarmScheduleCalculator.formatRepeatSummary(setOf(7)))
        assertEquals("월, 수, 금", AlarmScheduleCalculator.formatRepeatSummary(setOf(5, 1, 3)))

        val alarm = AlarmItem(id = 1L, hour = 7, minute = 50, deadlineOffsetMinutes = 20)
        assertEquals("오전 8:10", alarm.formattedDeadlineClock)

        val dec26 = ZonedDateTime.of(2026, 12, 26, 8, 0, 0, 0, seoul).toInstant().toEpochMilli()
        val dec25 = ZonedDateTime.of(2026, 12, 25, 23, 0, 0, 0, seoul).toInstant().toEpochMilli()
        val jan1NextYear = ZonedDateTime.of(2027, 1, 1, 7, 30, 0, 0, seoul).toInstant().toEpochMilli()
        assertEquals("12월 26일 (토)", AlarmScheduleCalculator.formatDateFromEpoch(dec26, dec25, seoul))
        assertEquals("2027년 1월 1일 (금)", AlarmScheduleCalculator.formatDateFromEpoch(jan1NextYear, dec25, seoul))
    }
}
