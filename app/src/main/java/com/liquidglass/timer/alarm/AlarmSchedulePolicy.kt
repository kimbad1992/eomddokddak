package com.liquidglass.timer.alarm

import java.time.ZoneId

/**
 * Pure-Kotlin classification and primary-install planning for actual alarm scheduling.
 * Kept independent of Android so the exact/fallback/failure decision, event split, and
 * user-facing notices are deterministically testable on the JVM.
 */
enum class AlarmSchedulePrecision {
    EXACT,
    INEXACT_FALLBACK,
    FAILED
}

data class AlarmScheduleResult(
    val triggerAtMillis: Long,
    val primaryPrecision: AlarmSchedulePrecision,
    val deadlineAtMillis: Long? = null,
    val deadlinePrecision: AlarmSchedulePrecision? = null
) {
    val precision: AlarmSchedulePrecision
        get() = AlarmSchedulePolicy.combine(primaryPrecision, deadlinePrecision)

    val isExact: Boolean
        get() = precision == AlarmSchedulePrecision.EXACT
}

data class AlarmPrimaryInstallPlan(
    val primaryAtMillis: Long,
    val deadlineEventAtMillis: Long?,
    val cancelCurrentDeadline: Boolean,
    val deadlineHandledByPrimary: Boolean
)

object AlarmSchedulePolicy {
    /**
     * Decides how AlarmScheduler.installPrimary must split PRIMARY and DEADLINE events:
     * - a later deadline gets its own DEADLINE event;
     * - a same-time deadline is finalized by the first PRIMARY event (no duplicate DEADLINE);
     * - an unresolved mission's next repeating booking never cancels or replaces the active deadline.
     */
    fun planPrimaryInstall(
        alarm: AlarmItem,
        triggerAtMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): AlarmPrimaryInstallPlan {
        if (alarm.hasMissionInProgress) {
            return AlarmPrimaryInstallPlan(
                primaryAtMillis = triggerAtMillis,
                deadlineEventAtMillis = null,
                cancelCurrentDeadline = false,
                deadlineHandledByPrimary = false
            )
        }
        val deadline = if (alarm.deadlineEnabled) {
            AlarmScheduleCalculator.deadlineEpoch(alarm, triggerAtMillis, zoneId)
        } else {
            null
        }
        return when {
            deadline == null -> AlarmPrimaryInstallPlan(
                primaryAtMillis = triggerAtMillis,
                deadlineEventAtMillis = null,
                cancelCurrentDeadline = true,
                deadlineHandledByPrimary = false
            )
            deadline > triggerAtMillis -> AlarmPrimaryInstallPlan(
                primaryAtMillis = triggerAtMillis,
                deadlineEventAtMillis = deadline,
                cancelCurrentDeadline = true,
                deadlineHandledByPrimary = false
            )
            else -> AlarmPrimaryInstallPlan(
                primaryAtMillis = triggerAtMillis,
                deadlineEventAtMillis = null,
                cancelCurrentDeadline = true,
                deadlineHandledByPrimary = true
            )
        }
    }

    /** Maps the exact alarm attempt plus optional while-idle fallback to an honest precision. */
    fun classifyExactAttempt(
        exactSucceeded: Boolean,
        fallbackAttempted: Boolean,
        fallbackSucceeded: Boolean
    ): AlarmSchedulePrecision = when {
        exactSucceeded -> AlarmSchedulePrecision.EXACT
        fallbackAttempted && fallbackSucceeded -> AlarmSchedulePrecision.INEXACT_FALLBACK
        else -> AlarmSchedulePrecision.FAILED
    }

    /** The weakest component wins; a failed deadline can never be reported as success. */
    fun combine(
        primary: AlarmSchedulePrecision,
        deadline: AlarmSchedulePrecision?
    ): AlarmSchedulePrecision = when {
        primary == AlarmSchedulePrecision.FAILED ||
            deadline == AlarmSchedulePrecision.FAILED -> AlarmSchedulePrecision.FAILED
        primary == AlarmSchedulePrecision.INEXACT_FALLBACK ||
            deadline == AlarmSchedulePrecision.INEXACT_FALLBACK -> AlarmSchedulePrecision.INEXACT_FALLBACK
        else -> AlarmSchedulePrecision.EXACT
    }

    fun notice(
        label: String,
        result: AlarmScheduleResult,
        remainingText: String
    ): String = notice(label, result.precision, remainingText)

    fun notice(
        label: String,
        precision: AlarmSchedulePrecision,
        remainingText: String
    ): String = when (precision) {
        AlarmSchedulePrecision.EXACT ->
            "$label · $remainingText"
        // Put warning and action first so long banners remain readable even if truncated.
        AlarmSchedulePrecision.INEXACT_FALLBACK ->
            "정확 예약 실패 · 부정확하게 예약됨. 설정 > 정확한 알람 예약 허용 후 다시 저장하세요. ($label)"
        AlarmSchedulePrecision.FAILED ->
            "알람 예약 실패. 설정 > 정확한 알람 예약 권한을 허용한 뒤 다시 저장하세요. ($label)"
    }
}
