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
 * - Preserve unfinished wake-up missions at their fixed deadline, including long waits and retries.
 * - Future snooze: reschedule exact trigger (clamped if system clock jumped backwards)
 *   and re-post the snooze notification on reboot/update/time changes.
 * - Expired snooze or expired primary alarm within [REBOOT_GRACE_WINDOW_MS] (5 min):
 *   fire immediately so brief reboots never drop an imminent alarm.
 * - Expired snooze or expired primary alarm beyond 5 min: mark as missed (disable one-shot
 *   so it never ghost-rings tomorrow; advance repeating alarm to next valid day).
 */
object AlarmReschedulePlanner {

    const val REBOOT_GRACE_WINDOW_MS = 5 * 60_000L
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

            if (!alarm.inEpisode && alarm.scheduledTriggerEpochMillis?.let {
                    alarm.excludesPrimary(it, zoneId)
                } == true
            ) {
                actions += Action.SchedulePrimary(alarm, AlarmScheduleCalculator.computeNextTriggerMillis(alarm, nowZdt), false)
                continue
            }

            val missionRecovery = recoverMission(alarm, nowMillis, zoneId, shouldRepostSnoozeNotif)
            if (missionRecovery != null) {
                actions += missionRecovery
                continue
            }

            val snoozeAt = alarm.snoozeUntilEpochMillis
            if (snoozeAt != null) {
                val isDeadline = alarm.pendingKind != AlarmTriggerKind.SNOOZE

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

    /** Preserve a waiting final ring or retry even when the ordinary snooze grace period is over. */
    private fun recoverMission(
        alarm: AlarmItem, now: Long, zone: ZoneId, repost: Boolean
    ): Action? {
        if (!alarm.missionType.requiresMissionUi) return null
        val wait = alarm.snoozeUntilEpochMillis
        val start = alarm.firstTriggeredEpochMillis ?: alarm.scheduledTriggerEpochMillis?.takeIf { it <= now }
        val limit = alarm.activeDeadlineEpochMillis ?: start?.let {
            AlarmScheduleCalculator.deadlineEpoch(alarm, it, zone)
        }
        if (limit == null) {
            if (wait != null || !alarm.hasMissionInProgress || start == null) return null
            if (now - start < AlarmRingingCoordinator.DEFAULT_AUTO_SILENCE_TIMEOUT_MS) {
                return Action.FireMissedWithinGrace(alarm, true, false, start)
            }
            val next = if (alarm.isRepeating) AlarmScheduleCalculator.computeNextTriggerMillis(
                alarm, Instant.ofEpochMilli(now).atZone(zone)
            ) else null
            return Action.MarkMissedAndReschedule(alarm, start, !alarm.isRepeating, next)
        }

        val episode = alarm.copy(activeDeadlineEpochMillis = limit, firstTriggeredEpochMillis = start)
        val due = wait ?: start ?: limit
        if (wait != null && wait > now && episode.pendingKind != AlarmTriggerKind.SNOOZE) {
            return Action.ScheduleSnooze(episode, wait, repost, clampedRuntime = episode != alarm)
        }
        if (now >= limit) {
            if (!alarm.hasMissionInProgress && now - limit > REBOOT_GRACE_WINDOW_MS) return null
            return Action.FireMissedWithinGrace(episode, true, true, due)
        }
        if (due > now) return null
        // The first ring or a due snooze has already arrived and the fixed deadline is
        // still in the future: resume the episode immediately even after the 5-minute
        // reboot grace window so it cannot silently wait for the deadline or be dropped.
        return Action.FireMissedWithinGrace(
            alarm = episode,
            isSnooze = wait != null,
            isDeadline = false,
            missedAtMillis = due
        )
    }
}
