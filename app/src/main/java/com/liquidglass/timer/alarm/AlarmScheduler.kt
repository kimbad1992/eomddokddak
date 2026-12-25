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

    fun schedulePrimary(
        context: Context,
        alarm: AlarmItem,
        minTriggerAfterMillis: Long? = null,
        synchronousStore: Boolean = true
    ): Long? {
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
        scheduleExact(
            context = context,
            triggerAtMillis = triggerAt,
            pendingIntent = buildAlarmPendingIntent(context, alarm.id, isSnooze = false)
        )
        AlarmRepository.updateScheduledTrigger(
            alarmId = alarm.id,
            scheduledTriggerEpochMillis = triggerAt,
            synchronous = synchronousStore
        )
        return triggerAt
    }

    fun scheduleSnooze(
        context: Context,
        alarm: AlarmItem,
        snoozeTriggerMillis: Long,
        isDeadlineTrigger: Boolean = false
    ) {
        scheduleExact(
            context = context,
            triggerAtMillis = snoozeTriggerMillis,
            pendingIntent = buildAlarmPendingIntent(
                context = context,
                alarmId = alarm.id,
                isSnooze = true,
                isDeadline = isDeadlineTrigger
            )
        )
    }

    fun cancelSnooze(context: Context, alarmId: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = findExistingAlarmPendingIntent(context, alarmId, isSnooze = true) ?: return
        alarmManager.cancel(pi)
        pi.cancel()
    }

    fun cancelAllForAlarm(context: Context, alarmId: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        findExistingAlarmPendingIntent(context, alarmId, isSnooze = false)?.let { pi ->
            alarmManager.cancel(pi)
            pi.cancel()
        }
        findExistingAlarmPendingIntent(context, alarmId, isSnooze = true)?.let { pi ->
            alarmManager.cancel(pi)
            pi.cancel()
        }
    }

    /**
     * Background-safe snooze cancellation callable from both BroadcastReceiver
     * (notification button) and ViewModel without needing to start a Foreground Service.
     */
    fun cancelSnoozeAndReschedule(context: Context, alarmId: Long) {
        val appContext = context.applicationContext
        AlarmRepository.initialize(appContext)
        cancelSnooze(appContext, alarmId)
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
                    scheduleExact(
                        context = appContext,
                        triggerAtMillis = action.triggerAtMillis,
                        pendingIntent = buildAlarmPendingIntent(appContext, target.id, isSnooze = false)
                    )
                    AlarmRepository.updateScheduledTrigger(
                        alarmId = target.id,
                        scheduledTriggerEpochMillis = action.triggerAtMillis,
                        synchronous = true
                    )
                }

                is AlarmReschedulePlanner.Action.ScheduleSnooze -> {
                    val target = if (action.clampedRuntime) {
                        AlarmRepository.updateRuntimeState(
                            alarmId = action.alarm.id,
                            snoozeUntilEpochMillis = action.snoozeAtMillis,
                            snoozeUsedCount = action.alarm.snoozeUsedCount,
                            activeDeadlineEpochMillis = action.alarm.activeDeadlineEpochMillis,
                            preserveFirstTriggered = true,
                            synchronous = true
                        ) ?: action.alarm
                    } else {
                        action.alarm
                    }
                    scheduleSnooze(
                        context = appContext,
                        alarm = target,
                        snoozeTriggerMillis = action.snoozeAtMillis,
                        isDeadlineTrigger = action.isDeadline
                    )
                    if (action.repostSnoozeNotification) {
                        AlarmNotificationHelper.postSnoozeNotification(appContext, target, action.snoozeAtMillis)
                    }
                }

                is AlarmReschedulePlanner.Action.FireMissedWithinGrace -> {
                    // Advance persisted schedule before firing so LOCKED_BOOT -> BOOT never double-fires
                    if (!action.isSnooze) {
                        if (action.alarm.isRepeating) {
                            schedulePrimary(
                                context = appContext,
                                alarm = action.alarm,
                                minTriggerAfterMillis = now + 61_000L,
                                synchronousStore = true
                            )
                        } else {
                            AlarmRepository.updateScheduledTrigger(
                                alarmId = action.alarm.id,
                                scheduledTriggerEpochMillis = null,
                                synchronous = true
                            )
                        }
                    } else {
                        AlarmRepository.updateRuntimeState(
                            alarmId = action.alarm.id,
                            snoozeUntilEpochMillis = null,
                            snoozeUsedCount = action.alarm.snoozeUsedCount,
                            activeDeadlineEpochMillis = action.alarm.activeDeadlineEpochMillis,
                            preserveFirstTriggered = true,
                            synchronous = true
                        )
                    }
                    fireAlarmImmediately(
                        context = appContext,
                        alarmId = action.alarm.id,
                        isSnooze = action.isSnooze,
                        isDeadline = action.isDeadline
                    )
                }

                is AlarmReschedulePlanner.Action.MarkMissedAndReschedule -> {
                    AlarmNotificationHelper.cancelSnoozeNotification(appContext, action.alarm.id)
                    cancelSnooze(appContext, action.alarm.id)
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
                            scheduleExact(
                                context = appContext,
                                triggerAtMillis = nextAt,
                                pendingIntent = buildAlarmPendingIntent(appContext, cleaned.id, isSnooze = false)
                            )
                            AlarmRepository.updateScheduledTrigger(
                                alarmId = cleaned.id,
                                scheduledTriggerEpochMillis = nextAt,
                                synchronous = true
                            )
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
        isDeadline: Boolean
    ) {
        AlarmWakeLockHolder.acquireHandoff(context)
        val serviceIntent = Intent(context, AlarmForegroundService::class.java).apply {
            action = AlarmForegroundService.ACTION_TRIGGER_ALARM
            putExtra(EXTRA_ALARM_ID, alarmId)
            putExtra(EXTRA_IS_SNOOZE, isSnooze)
            putExtra(EXTRA_IS_DEADLINE, isDeadline)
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
    ): Boolean {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return false
        val showIntent = PendingIntent.getActivity(
            context,
            REQ_SHOW_APP,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return try {
            val clockInfo = AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent)
            alarmManager.setAlarmClock(clockInfo, pendingIntent)
            true
        } catch (_: SecurityException) {
            try {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
                false
            } catch (_: Exception) {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun buildAlarmPendingIntent(
        context: Context,
        alarmId: Long,
        isSnooze: Boolean,
        isDeadline: Boolean = false
    ): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_ALARM_FIRED
            putExtra(EXTRA_ALARM_ID, alarmId)
            putExtra(EXTRA_IS_SNOOZE, isSnooze)
            putExtra(EXTRA_IS_DEADLINE, isDeadline)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCodeFor(alarmId, isSnooze),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun findExistingAlarmPendingIntent(
        context: Context,
        alarmId: Long,
        isSnooze: Boolean
    ): PendingIntent? {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_ALARM_FIRED
        }
        return PendingIntent.getBroadcast(
            context,
            requestCodeFor(alarmId, isSnooze),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun requestCodeFor(alarmId: Long, isSnooze: Boolean): Int {
        val baseCode = (alarmId.toInt() and 0x0FFFFFFF)
        return if (isSnooze) baseCode or 0x20000000 else baseCode
    }

    private const val REQ_SHOW_APP = 30001
}
