package com.liquidglass.timer.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.liquidglass.timer.MainActivity

/**
 * Schedules and cancels wall-clock alarms and snooze triggers via
 * AlarmManager.setAlarmClock so alarms fire reliably through Doze & HyperOS sleep.
 */
object AlarmScheduler {

    const val EXTRA_ALARM_ID = "extra_alarm_id"
    const val EXTRA_IS_SNOOZE = "extra_is_snooze"
    const val EXTRA_IS_DEADLINE = "extra_is_deadline"
    const val EXTRA_IS_TEST = "extra_is_test"

    fun schedulePrimary(context: Context, alarm: AlarmItem): Long? {
        if (!alarm.enabled) {
            cancelAllForAlarm(context, alarm.id)
            return null
        }
        val cleanAlarm = alarm.copy(snoozeUntilEpochMillis = null)
        val triggerAt = AlarmScheduleCalculator.computeNextTriggerMillis(cleanAlarm)
        scheduleExact(
            context = context,
            triggerAtMillis = triggerAt,
            pendingIntent = buildAlarmPendingIntent(context, alarm.id, isSnooze = false)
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
        val pi = buildAlarmPendingIntent(context, alarmId, isSnooze = true)
        alarmManager.cancel(pi)
        pi.cancel()
    }

    fun cancelAllForAlarm(context: Context, alarmId: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val primaryPi = buildAlarmPendingIntent(context, alarmId, isSnooze = false)
        alarmManager.cancel(primaryPi)
        primaryPi.cancel()

        val snoozePi = buildAlarmPendingIntent(context, alarmId, isSnooze = true)
        alarmManager.cancel(snoozePi)
        snoozePi.cancel()
    }

    fun rescheduleAll(context: Context) {
        AlarmRepository.initialize(context)
        val now = System.currentTimeMillis()
        AlarmRepository.alarms.value.forEach { alarm ->
            if (!alarm.enabled) {
                cancelAllForAlarm(context, alarm.id)
            } else {
                val snoozeAt = alarm.snoozeUntilEpochMillis
                if (snoozeAt != null && snoozeAt > now) {
                    scheduleSnooze(context, alarm, snoozeAt)
                } else {
                    if (snoozeAt != null) {
                        AlarmRepository.setSnoozeUntil(alarm.id, null)
                    }
                    schedulePrimary(context, alarm)
                }
            }
        }
    }

    private fun scheduleExact(
        context: Context,
        triggerAtMillis: Long,
        pendingIntent: PendingIntent
    ) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val showIntent = PendingIntent.getActivity(
            context,
            REQ_SHOW_APP,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            val clockInfo = AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent)
            alarmManager.setAlarmClock(clockInfo, pendingIntent)
        } catch (_: SecurityException) {
            try {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            } catch (_: Exception) {
            }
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
        val baseCode = (alarmId.toInt() and 0x0FFFFFFF)
        val requestCode = if (isSnooze) baseCode or 0x20000000 else baseCode
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private const val REQ_SHOW_APP = 30001
}
