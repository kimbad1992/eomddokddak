package com.liquidglass.timer.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.liquidglass.timer.MainActivity
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Schedules, cancels, and reconciles wall-clock alarms and snooze triggers via
 * AlarmManager.setAlarmClock so alarms fire reliably through Doze & HyperOS sleep.
 */
object AlarmScheduler {

    const val EXTRA_ALARM_ID = "extra_alarm_id"
    const val EXTRA_IS_SNOOZE = "extra_is_snooze"
    const val EXTRA_IS_DEADLINE = "extra_is_deadline"
    const val EXTRA_IS_TEST = "extra_is_test"
    const val EXTRA_TRIGGER_KIND = "trigger_kind"
    const val EXTRA_EXPECTED_AT = "scheduled_at"
    const val EXTRA_RESUME_EPISODE = "resume_episode"

    @Synchronized
    fun applyPauses(context: Context, edit: PauseEdit): String {
        val active = AlarmRepository.activeRinging.value
        val changed = edit.changes(AlarmRepository.alarms.value.outsideQueue(active), ZonedDateTime.now(), active?.alarm?.id)
        if (changed.isEmpty()) return "변경할 반복 알람이 없습니다"
        // Commit dates and expected timestamps together before replacing any PendingIntent.
        AlarmRepository.upsertAll(changed, synchronous = true)
        var precision = AlarmSchedulePrecision.EXACT
        var first: Long? = null
        for (alarm in changed) {
            val at = alarm.scheduledTriggerEpochMillis?.takeIf { alarm.enabled } ?: continue
            val result = installPrimary(context, alarm, at, alreadyStored = true)
            precision = AlarmSchedulePolicy.combine(precision, result.precision)
            first = minOf(first ?: at, at)
        }
        val action = if (edit.remove) "건너뛰기 취소" else "건너뛰기 설정"
        val label = "알람 ${changed.size}개 · $action"
        return first?.let {
            AlarmSchedulePolicy.notice(label, precision, AlarmScheduleCalculator.formatRemainingUntil(it))
        } ?: label
    }

    fun schedulePrimary(
        context: Context,
        alarm: AlarmItem,
        minTriggerAfterMillis: Long? = null,
        synchronousStore: Boolean = true
    ): AlarmScheduleResult? {
        if (!alarm.enabled) {
            cancelAllForAlarm(context, alarm.id)
            return null
        }
        val cleanAlarm = alarm.copy(snoozeUntilEpochMillis = null)
        val referenceNow = if (minTriggerAfterMillis != null) {
            Instant.ofEpochMilli(minTriggerAfterMillis).atZone(ZoneId.systemDefault())
        } else {
            ZonedDateTime.now()
        }
        val triggerAt = AlarmScheduleCalculator.computeNextTriggerMillis(cleanAlarm, referenceNow)
        return installPrimary(context, alarm, triggerAt, synchronousStore)
    }

    private fun installPrimary(
        context: Context,
        alarm: AlarmItem,
        at: Long,
        synchronous: Boolean = true,
        alreadyStored: Boolean = false
    ): AlarmScheduleResult {
        val plan = AlarmSchedulePolicy.planPrimaryInstall(alarm, at)
        if (!alreadyStored) AlarmRepository.updateScheduledTrigger(alarm.id, at, synchronous = synchronous)
        val primaryPrecision = scheduleEvent(context, alarm.id, plan.primaryAtMillis, AlarmTriggerKind.PRIMARY)
        var deadlineAt: Long? = null
        var deadlinePrecision: AlarmSchedulePrecision? = null
        if (plan.cancelCurrentDeadline) {
            cancelEvent(context, alarm.id, AlarmTriggerKind.DEADLINE)
        }
        val deadlineEventAt = plan.deadlineEventAtMillis
        if (deadlineEventAt != null) {
            deadlineAt = deadlineEventAt
            deadlinePrecision = scheduleEvent(context, alarm.id, deadlineEventAt, AlarmTriggerKind.DEADLINE)
        }
        return AlarmScheduleResult(
            triggerAtMillis = plan.primaryAtMillis,
            primaryPrecision = primaryPrecision,
            deadlineAtMillis = deadlineAt,
            deadlinePrecision = deadlinePrecision
        )
    }

    fun scheduleEvent(
        context: Context,
        alarmId: Long,
        at: Long,
        kind: AlarmTriggerKind
    ): AlarmSchedulePrecision {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_ALARM_FIRED
            putExtra(EXTRA_ALARM_ID, alarmId)
            putExtra(EXTRA_TRIGGER_KIND, kind.name)
            putExtra(EXTRA_EXPECTED_AT, at)
        }
        val pending = try {
            PendingIntent.getBroadcast(
                context, requestCodeFor(alarmId, kind), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } catch (_: Exception) {
            null
        }
        val result = if (pending == null) AlarmSchedulePrecision.FAILED else scheduleExact(context, at, pending)
        AlarmRepository.recordPrecision(alarmId, kind, result)
        return result
    }

    private fun cancelEvent(context: Context, alarmId: Long, kind: AlarmTriggerKind) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, AlarmReceiver::class.java).apply { action = AlarmReceiver.ACTION_ALARM_FIRED }
        val pending = PendingIntent.getBroadcast(
            context, requestCodeFor(alarmId, kind), intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        manager.cancel(pending)
        pending.cancel()
    }

    fun cancelWait(context: Context, alarmId: Long) {
        cancelEvent(context, alarmId, AlarmTriggerKind.SNOOZE)
        cancelEvent(context, alarmId, AlarmTriggerKind.RETRY)
    }

    fun cancelFollowUps(context: Context, alarmId: Long) {
        cancelWait(context, alarmId)
        cancelEvent(context, alarmId, AlarmTriggerKind.DEADLINE)
    }

    fun cancelAllForAlarm(context: Context, alarmId: Long) {
        cancelEvent(context, alarmId, AlarmTriggerKind.PRIMARY)
        cancelFollowUps(context, alarmId)
    }

    /** Re-enter the same real episode without deleting its deadline or consuming a snooze. */
    fun resumeMission(context: Context, alarmId: Long) {
        AlarmRepository.initialize(context.applicationContext)
        val alarm = AlarmRepository.getById(alarmId)?.takeIf { it.hasMissionInProgress } ?: return
        if (AlarmRepository.activeRinging.value?.alarm?.id == alarmId) {
            context.startActivity(Intent(context, AlarmRingingActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            })
        } else {
            fireAlarmImmediately(context, alarmId, isSnooze = true,
                isDeadline = alarm.activeDeadlineEpochMillis?.let { it <= System.currentTimeMillis() } == true,
                episode = alarm.firstTriggeredEpochMillis ?: 0L)
        }
    }

    /**
     * Background-safe snooze cancellation callable from both BroadcastReceiver
     * (notification button) and ViewModel without needing to start a Foreground Service.
     */
    fun cancelSnoozeAndReschedule(context: Context, alarmId: Long) {
        val appContext = context.applicationContext
        AlarmRepository.initialize(appContext)
        val existing = AlarmRepository.getById(alarmId) ?: return
        if (existing.hasMissionInProgress) {
            resumeMission(appContext, alarmId)
            return
        }
        if (existing.snoozeUntilEpochMillis == null) return
        cancelFollowUps(appContext, alarmId)
        AlarmNotificationHelper.cancelSnoozeNotification(appContext, alarmId)

        val alarm = AlarmRepository.updateRuntimeState(
            alarmId = alarmId,
            snoozeUntilEpochMillis = null,
            snoozeUsedCount = 0,
            activeDeadlineEpochMillis = null,
            firstTriggeredEpochMillis = null,
            synchronous = true
        ) ?: return

        if (!alarm.isRepeating) {
            if (alarm.shouldDeleteAfterRing) {
                AlarmRepository.delete(alarm.id, synchronous = true)
            } else {
                AlarmRepository.setEnabled(alarm.id, false, synchronous = true)
            }
            cancelAllForAlarm(appContext, alarm.id)
        } else if (alarm.enabled) {
            schedulePrimary(appContext, alarm, synchronousStore = true)
        }
    }

    @Synchronized
    fun rescheduleAll(
        context: Context,
        reason: RescheduleReason = RescheduleReason.BOOT
    ) {
        val appContext = context.applicationContext
        AlarmRepository.initialize(appContext)
        val now = System.currentTimeMillis()
        val activeId = AlarmRepository.activeRinging.value?.alarm?.id
        val actions = AlarmReschedulePlanner.plan(
            alarms = AlarmRepository.alarms.value,
            nowMillis = now,
            zoneId = ZoneId.systemDefault(),
            reason = reason,
            activeRingingAlarmId = activeId
        )

        for (action in actions) {
            when (action) {
                is AlarmReschedulePlanner.Action.CancelAll -> {
                    cancelAllForAlarm(appContext, action.alarmId)
                    AlarmNotificationHelper.cancelSnoozeNotification(appContext, action.alarmId)
                }

                is AlarmReschedulePlanner.Action.SchedulePrimary -> {
                    val target = if (action.clearRuntimeState) {
                        AlarmRepository.updateRuntimeState(
                            alarmId = action.alarm.id,
                            snoozeUntilEpochMillis = null,
                            snoozeUsedCount = 0,
                            activeDeadlineEpochMillis = null,
                            firstTriggeredEpochMillis = null,
                            synchronous = true
                        ) ?: action.alarm
                    } else {
                        action.alarm
                    }
                    installPrimary(appContext, target, action.triggerAtMillis)
                }

                is AlarmReschedulePlanner.Action.ScheduleSnooze -> {
                    val target = if (action.clampedRuntime) {
                        AlarmRepository.updateRuntimeState(
                            alarmId = action.alarm.id,
                            snoozeUntilEpochMillis = action.snoozeAtMillis,
                            snoozeUsedCount = action.alarm.snoozeUsedCount,
                            activeDeadlineEpochMillis = action.alarm.activeDeadlineEpochMillis,
                            firstTriggeredEpochMillis = action.alarm.firstTriggeredEpochMillis,
                            synchronous = true
                        ) ?: action.alarm
                    } else {
                        action.alarm
                    }
                    scheduleEvent(appContext, target.id, action.snoozeAtMillis, target.pendingKind)
                    val limit = target.activeDeadlineEpochMillis
                    if (limit != null && limit > action.snoozeAtMillis) {
                        scheduleEvent(appContext, target.id, limit, AlarmTriggerKind.DEADLINE)
                    }
                    if (action.repostSnoozeNotification) {
                        AlarmNotificationHelper.postSnoozeNotification(appContext, target, action.snoozeAtMillis)
                    }
                }

                is AlarmReschedulePlanner.Action.FireMissedWithinGrace -> {
                    val alarm = action.alarm
                    val start = alarm.firstTriggeredEpochMillis ?: action.missedAtMillis
                    // Keep the original date when a delayed alarm is delivered after a reboot.
                    if (alarm.missionType.requiresMissionUi) {
                        AlarmRepository.updateRuntimeState(
                            alarm.id, null, alarm.snoozeUsedCount,
                            alarm.activeDeadlineEpochMillis ?: AlarmScheduleCalculator.deadlineEpoch(alarm, start),
                            firstTriggeredEpochMillis = start, synchronous = true
                        )
                    } else if (action.isSnooze) {
                        AlarmRepository.updateRuntimeState(alarm.id, null, alarm.snoozeUsedCount, null,
                            preserveFirstTriggered = true, synchronous = true)
                    } else if (alarm.isRepeating) {
                        schedulePrimary(appContext, alarm, minTriggerAfterMillis = now + 61_000L)
                    } else {
                        AlarmRepository.updateScheduledTrigger(alarm.id, null, synchronous = true)
                    }
                    fireAlarmImmediately(
                        appContext, alarm.id, action.isSnooze || alarm.missionType.requiresMissionUi,
                        action.isDeadline, episode = start.takeIf { alarm.missionType.requiresMissionUi }
                    )
                }

                is AlarmReschedulePlanner.Action.MarkMissedAndReschedule -> {
                    AlarmNotificationHelper.cancelSnoozeNotification(appContext, action.alarm.id)
                    cancelFollowUps(appContext, action.alarm.id)
                    if (action.disableOneShot) {
                        AlarmRepository.setEnabled(action.alarm.id, false, synchronous = true)
                        cancelAllForAlarm(appContext, action.alarm.id)
                    } else {
                        val cleaned = AlarmRepository.updateRuntimeState(
                            alarmId = action.alarm.id,
                            snoozeUntilEpochMillis = null,
                            snoozeUsedCount = 0,
                            activeDeadlineEpochMillis = null,
                            firstTriggeredEpochMillis = null,
                            synchronous = true
                        ) ?: action.alarm
                        val nextAt = action.nextPrimaryTriggerMillis
                        if (nextAt != null && cleaned.enabled) {
                            installPrimary(appContext, cleaned, nextAt)
                        }
                    }
                    AlarmNotificationHelper.postMissedAlarmNotification(
                        context = appContext,
                        alarm = action.alarm,
                        missedAtMillis = action.missedAtMillis
                    )
                    if (AlarmRepository.isUserUnlocked(appContext)) {
                        runCatching {
                            val logId = AlarmRepository.nextLogId(appContext)
                            val scheduledMs = action.alarm.firstTriggeredEpochMillis ?: action.missedAtMillis
                            AlarmRepository.addLog(
                                AlarmLogEntry(
                                    id = logId,
                                    alarmId = action.alarm.id,
                                    alarmLabel = action.alarm.label.ifBlank {
                                        "${action.alarm.formattedPeriodKr} ${action.alarm.formattedTime12} 알람"
                                    },
                                    scheduledTimeMillis = scheduledMs,
                                    dismissedTimeMillis = now,
                                    snoozeCount = action.alarm.snoozeUsedCount,
                                    delaySeconds = AlarmLogCalculator.computeDelaySeconds(scheduledMs, now),
                                    missionType = action.alarm.missionType,
                                    dismissedViaEmergency = false,
                                    isTestSimulation = false,
                                    photoPath = null,
                                    missedByTimeout = true
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    private fun fireAlarmImmediately(
        context: Context,
        alarmId: Long,
        isSnooze: Boolean,
        isDeadline: Boolean,
        episode: Long? = null
    ) {
        AlarmWakeLockHolder.acquireHandoff(context)
        val serviceIntent = Intent(context, AlarmForegroundService::class.java).apply {
            action = AlarmForegroundService.ACTION_TRIGGER_ALARM
            putExtra(EXTRA_ALARM_ID, alarmId)
            putExtra(EXTRA_IS_SNOOZE, isSnooze)
            putExtra(EXTRA_IS_DEADLINE, isDeadline)
            if (episode != null) putExtra(EXTRA_RESUME_EPISODE, episode)
        }
        try {
            ContextCompat.startForegroundService(context, serviceIntent)
        } catch (_: Exception) {
            AlarmNotificationHelper.postEmergencyFallbackAlarmNotification(context, alarmId)
            AlarmWakeLockHolder.releaseHandoff()
        }
    }

    private fun scheduleExact(
        context: Context,
        triggerAtMillis: Long,
        pendingIntent: PendingIntent
    ): AlarmSchedulePrecision {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
            ?: return AlarmSchedulePolicy.classifyExactAttempt(false, false, false)
        val showIntent = try {
            PendingIntent.getActivity(
                context,
                REQ_SHOW_APP,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } catch (_: Exception) {
            return AlarmSchedulePolicy.classifyExactAttempt(false, false, false)
        }

        val exactSucceeded = try {
            val clockInfo = AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent)
            alarmManager.setAlarmClock(clockInfo, pendingIntent)
            true
        } catch (_: Exception) {
            false
        }
        if (exactSucceeded) {
            return AlarmSchedulePolicy.classifyExactAttempt(true, false, false)
        }
        // Keep the existing while-idle fallback attempt, but report it honestly as inexact.
        val fallbackSucceeded = try {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
            true
        } catch (_: Exception) {
            false
        }
        return AlarmSchedulePolicy.classifyExactAttempt(false, true, fallbackSucceeded)
    }

    private fun requestCodeFor(alarmId: Long, kind: AlarmTriggerKind): Int =
        (alarmId.toInt() and 0x0FFFFFFF) or kind.requestMask

    private const val REQ_SHOW_APP = 30001
}
