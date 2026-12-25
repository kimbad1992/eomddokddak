package com.liquidglass.timer.alarm

import java.time.Instant
import java.time.ZoneId

enum class RescheduleReason {
    LOCKED_BOOT,
    BOOT,
    TIME_CHANGED,
    TIMEZONE_CHANGED,
    PACKAGE_REPLACED,
    PERMISSION_GRANTED,
    APP_START
}

/**
 * Pure-Kotlin planner determining how every alarm should be restored after
 * reboot / Direct Boot / clock change / timezone change / app restart.
 *
 * Policies:
 * - Future snooze: reschedule exact trigger (clamped if system clock jumped backwards)
 *   and re-post the snooze notification on reboot/update/time changes.
 * - Expired snooze or expired primary alarm within [REBOOT_GRACE_WINDOW_MS] (5 min):
 *   fire immediately so brief reboots never drop an imminent alarm.
 * - Expired snooze or expired primary alarm beyond 5 min: mark as missed (disable one-shot
 *   so it never ghost-rings tomorrow; advance repeating alarm to next valid day).
 */
object AlarmReschedulePlanner {

    const val REBOOT_GRACE_WINDOW_MS = 5 * 60_000L
    const val DEADLINE_TOLERANCE_MS = 3_000L
    private const val SNOOZE_BACKWARD_CLOCK_SLACK_MS = 90_000L

    sealed interface Action {
        data class CancelAll(val alarmId: Long) : Action

        data class SchedulePrimary(
            val alarm: AlarmItem,
            val triggerAtMillis: Long,
            val clearRuntimeState: Boolean
        ) : Action

        data class ScheduleSnooze(
            val alarm: AlarmItem,
            val snoozeAtMillis: Long,
            val isDeadline: Boolean,
            val repostSnoozeNotification: Boolean,
            val clampedRuntime: Boolean
        ) : Action

        data class FireMissedWithinGrace(
            val alarm: AlarmItem,
            val isSnooze: Boolean,
            val isDeadline: Boolean,
            val missedAtMillis: Long
        ) : Action

        data class MarkMissedAndReschedule(
            val alarm: AlarmItem,
            val missedAtMillis: Long,
            val disableOneShot: Boolean,
            val nextPrimaryTriggerMillis: Long?
        ) : Action
    }

    fun plan(
        alarms: List<AlarmItem>,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        reason: RescheduleReason = RescheduleReason.BOOT,
        activeRingingAlarmId: Long? = null
    ): List<Action> {
        val nowZdt = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        val shouldRepostSnoozeNotif = reason != RescheduleReason.APP_START
        val actions = mutableListOf<Action>()

        for (alarm in alarms) {
            if (activeRingingAlarmId != null && alarm.id == activeRingingAlarmId) {
                continue
            }

            if (!alarm.enabled) {
                actions += Action.CancelAll(alarm.id)
                continue
            }

            val snoozeAt = alarm.snoozeUntilEpochMillis
            if (snoozeAt != null) {
                val isDeadline = alarm.deadlineEnabled &&
                    alarm.activeDeadlineEpochMillis != null &&
                    snoozeAt >= alarm.activeDeadlineEpochMillis - DEADLINE_TOLERANCE_MS

                if (snoozeAt > nowMillis) {
                    val snoozeSpanMs = alarm.snoozeMinutes.coerceAtLeast(1) * 60_000L
                    val maxAllowedFuture = nowMillis + snoozeSpanMs + SNOOZE_BACKWARD_CLOCK_SLACK_MS
                    val (effectiveSnoozeAt, clamped) = if (snoozeAt > maxAllowedFuture) {
                        (nowMillis + snoozeSpanMs) to true
                    } else {
                        snoozeAt to false
                    }
                    actions += Action.ScheduleSnooze(
                        alarm = alarm,
                        snoozeAtMillis = effectiveSnoozeAt,
                        isDeadline = isDeadline,
                        repostSnoozeNotification = shouldRepostSnoozeNotif,
                        clampedRuntime = clamped
                    )
                } else {
                    val latenessMs = nowMillis - snoozeAt
                    if (latenessMs <= REBOOT_GRACE_WINDOW_MS) {
                        actions += Action.FireMissedWithinGrace(
                            alarm = alarm,
                            isSnooze = true,
                            isDeadline = isDeadline,
                            missedAtMillis = snoozeAt
                        )
                    } else {
                        val nextPrimary = if (alarm.isRepeating) {
                            AlarmScheduleCalculator.computeNextTriggerMillis(
                                alarm = alarm.copy(snoozeUntilEpochMillis = null),
                                now = nowZdt
                            )
                        } else {
                            null
                        }
                        actions += Action.MarkMissedAndReschedule(
                            alarm = alarm,
                            missedAtMillis = snoozeAt,
                            disableOneShot = !alarm.isRepeating,
                            nextPrimaryTriggerMillis = nextPrimary
                        )
                    }
                }
                continue
            }

            val scheduledAt = alarm.scheduledTriggerEpochMillis
            if (scheduledAt != null && scheduledAt <= nowMillis) {
                val latenessMs = nowMillis - scheduledAt
                if (latenessMs <= REBOOT_GRACE_WINDOW_MS) {
                    actions += Action.FireMissedWithinGrace(
                        alarm = alarm,
                        isSnooze = false,
                        isDeadline = false,
                        missedAtMillis = scheduledAt
                    )
                } else {
                    val nextPrimary = if (alarm.isRepeating) {
                        AlarmScheduleCalculator.computeNextTriggerMillis(
                            alarm = alarm.copy(snoozeUntilEpochMillis = null),
                            now = nowZdt
                        )
                    } else {
                        null
                    }
                    actions += Action.MarkMissedAndReschedule(
                        alarm = alarm,
                        missedAtMillis = scheduledAt,
                        disableOneShot = !alarm.isRepeating,
                        nextPrimaryTriggerMillis = nextPrimary
                    )
                }
                continue
            }

            val nextTrigger = AlarmScheduleCalculator.computeNextTriggerMillis(
                alarm = alarm.copy(snoozeUntilEpochMillis = null),
                now = nowZdt
            )
            val needsRuntimeCleanup = alarm.activeDeadlineEpochMillis != null ||
                alarm.firstTriggeredEpochMillis != null ||
                alarm.snoozeUsedCount != 0
            actions += Action.SchedulePrimary(
                alarm = alarm,
                triggerAtMillis = nextTrigger,
                clearRuntimeState = needsRuntimeCleanup
            )
        }

        return actions
    }
}
