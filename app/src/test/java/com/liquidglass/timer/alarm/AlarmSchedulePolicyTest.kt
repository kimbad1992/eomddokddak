package com.liquidglass.timer.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmSchedulePolicyTest {

    @Test
    fun exactFallbackAndFailureAreClassifiedHonestly() {
        assertEquals(
            AlarmSchedulePrecision.EXACT,
            AlarmSchedulePolicy.classifyExactAttempt(
                exactSucceeded = true,
                fallbackAttempted = false,
                fallbackSucceeded = false
            )
        )
        assertEquals(
            AlarmSchedulePrecision.INEXACT_FALLBACK,
            AlarmSchedulePolicy.classifyExactAttempt(
                exactSucceeded = false,
                fallbackAttempted = true,
                fallbackSucceeded = true
            )
        )
        assertEquals(
            AlarmSchedulePrecision.FAILED,
            AlarmSchedulePolicy.classifyExactAttempt(
                exactSucceeded = false,
                fallbackAttempted = true,
                fallbackSucceeded = false
            )
        )
        assertEquals(
            AlarmSchedulePrecision.FAILED,
            AlarmSchedulePolicy.classifyExactAttempt(
                exactSucceeded = false,
                fallbackAttempted = false,
                fallbackSucceeded = true
            )
        )
    }

    @Test
    fun weakComponentWinsForPrimaryAndDeadlineResult() {
        assertEquals(
            AlarmSchedulePrecision.EXACT,
            AlarmSchedulePolicy.combine(AlarmSchedulePrecision.EXACT, null)
        )
        assertEquals(
            AlarmSchedulePrecision.EXACT,
            AlarmSchedulePolicy.combine(AlarmSchedulePrecision.EXACT, AlarmSchedulePrecision.EXACT)
        )
        assertEquals(
            AlarmSchedulePrecision.INEXACT_FALLBACK,
            AlarmSchedulePolicy.combine(AlarmSchedulePrecision.EXACT, AlarmSchedulePrecision.INEXACT_FALLBACK)
        )
        assertEquals(
            AlarmSchedulePrecision.INEXACT_FALLBACK,
            AlarmSchedulePolicy.combine(AlarmSchedulePrecision.INEXACT_FALLBACK, AlarmSchedulePrecision.EXACT)
        )
        assertEquals(
            AlarmSchedulePrecision.FAILED,
            AlarmSchedulePolicy.combine(AlarmSchedulePrecision.EXACT, AlarmSchedulePrecision.FAILED)
        )
        assertEquals(
            AlarmSchedulePrecision.FAILED,
            AlarmSchedulePolicy.combine(AlarmSchedulePrecision.FAILED, AlarmSchedulePrecision.EXACT)
        )

        val deadlineFailed = AlarmScheduleResult(
            triggerAtMillis = 1_800_000_000_000L,
            primaryPrecision = AlarmSchedulePrecision.EXACT,
            deadlineAtMillis = 1_800_000_900_000L,
            deadlinePrecision = AlarmSchedulePrecision.FAILED
        )
        assertEquals(AlarmSchedulePrecision.FAILED, deadlineFailed.precision)
        assertFalse(deadlineFailed.isExact)

        val exact = deadlineFailed.copy(deadlinePrecision = AlarmSchedulePrecision.EXACT)
        assertTrue(exact.isExact)
    }

    @Test
    fun noticeNeverReportsInexactOrFailedAsPlainSuccessAndNamesAction() {
        val exact = AlarmScheduleResult(
            triggerAtMillis = 1L,
            primaryPrecision = AlarmSchedulePrecision.EXACT,
            deadlineAtMillis = 2L,
            deadlinePrecision = AlarmSchedulePrecision.EXACT
        )
        val inexact = exact.copy(deadlinePrecision = AlarmSchedulePrecision.INEXACT_FALLBACK)
        val failed = exact.copy(primaryPrecision = AlarmSchedulePrecision.FAILED)

        val exactText = AlarmSchedulePolicy.notice("오전 7:00", exact, "3분 후 울림")
        val inexactText = AlarmSchedulePolicy.notice("오전 7:00", inexact, "3분 후 울림")
        val failedText = AlarmSchedulePolicy.notice("오전 7:00", failed, "3분 후 울림")
        val groupFailedText = AlarmSchedulePolicy.notice(
            "그룹 알람 2개",
            AlarmSchedulePrecision.FAILED,
            "3분 후 울림"
        )

        assertEquals("오전 7:00 · 3분 후 울림", exactText)
        assertNotEquals(exactText, inexactText)
        assertNotEquals(exactText, failedText)
        assertTrue(inexactText.startsWith("정확 예약 실패"))
        assertTrue(inexactText.contains("설정 > 정확한 알람 예약"))
        assertTrue(inexactText.contains("부정확"))
        assertTrue(failedText.startsWith("알람 예약 실패"))
        assertTrue(failedText.contains("설정 > 정확한 알람 예약"))
        assertTrue(groupFailedText.startsWith("알람 예약 실패"))
        assertFalse(groupFailedText.contains("켜졌습니다"))
        // Warning and action come before the target label so long notices truncate safely.
        assertTrue(inexactText.indexOf("설정 > 정확한 알람 예약") < inexactText.indexOf("오전 7:00"))
        assertTrue(failedText.indexOf("설정 > 정확한 알람 예약") < failedText.indexOf("오전 7:00"))
    }

    @Test
    fun primaryInstallPlanSplitsEventsAndProtectsActiveRepeatDeadline() {
        val zone = java.time.ZoneId.of("Asia/Seoul")
        val seven = java.time.ZonedDateTime.of(2026, 12, 25, 7, 0, 0, 0, zone)
            .toInstant().toEpochMilli()
        val eight = java.time.ZonedDateTime.of(2026, 12, 25, 8, 0, 0, 0, zone)
            .toInstant().toEpochMilli()
        val nextDaySeven = seven + 24 * 60 * 60_000L

        val laterDeadline = AlarmItem(
            id = 1L, hour = 7, minute = 0, enabled = true,
            missionType = AlarmMissionType.MATH, deadlineMinuteOfDay = 480,
            scheduledTriggerEpochMillis = seven
        )
        val laterPlan = AlarmSchedulePolicy.planPrimaryInstall(laterDeadline, seven, zone)
        assertEquals(seven, laterPlan.primaryAtMillis)
        assertEquals(eight, laterPlan.deadlineEventAtMillis)
        assertTrue(laterPlan.cancelCurrentDeadline)
        assertFalse(laterPlan.deadlineHandledByPrimary)

        val sameTime = laterDeadline.copy(deadlineMinuteOfDay = 420)
        val samePlan = AlarmSchedulePolicy.planPrimaryInstall(sameTime, seven, zone)
        assertEquals(seven, samePlan.primaryAtMillis)
        assertNull(samePlan.deadlineEventAtMillis)
        assertTrue(samePlan.cancelCurrentDeadline)
        assertTrue(samePlan.deadlineHandledByPrimary)

        val midnight = laterDeadline.copy(hour = 23, minute = 50, deadlineMinuteOfDay = 10)
        val lateTrigger = java.time.ZonedDateTime.of(2026, 12, 25, 23, 50, 0, 0, zone)
            .toInstant().toEpochMilli()
        val midnightDeadline = java.time.ZonedDateTime.of(2026, 12, 26, 0, 10, 0, 0, zone)
            .toInstant().toEpochMilli()
        val midnightPlan = AlarmSchedulePolicy.planPrimaryInstall(midnight, lateTrigger, zone)
        assertEquals(lateTrigger, midnightPlan.primaryAtMillis)
        assertEquals(midnightDeadline, midnightPlan.deadlineEventAtMillis)
        assertFalse(midnightPlan.deadlineHandledByPrimary)

        val activeRepeat = laterDeadline.copy(
            repeatDays = AlarmItem.EVERY_DAY,
            firstTriggeredEpochMillis = seven,
            activeDeadlineEpochMillis = eight
        )
        val repeatPlan = AlarmSchedulePolicy.planPrimaryInstall(activeRepeat, nextDaySeven, zone)
        assertEquals(nextDaySeven, repeatPlan.primaryAtMillis)
        assertNull(repeatPlan.deadlineEventAtMillis)
        assertFalse(repeatPlan.cancelCurrentDeadline)
        assertFalse(repeatPlan.deadlineHandledByPrimary)
        assertEquals(eight, activeRepeat.activeDeadlineEpochMillis)
    }
}
