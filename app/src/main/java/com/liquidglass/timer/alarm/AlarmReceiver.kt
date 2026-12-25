package com.liquidglass.timer.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.liquidglass.timer.service.WearableNotificationBridge

/**
 * Direct-Boot-aware BroadcastReceiver handling:
 * 1) Exact alarm triggers from AlarmManager (with handoff WakeLock + emergency notification fallback)
 * 2) Background-safe dismiss/snooze/cancel-snooze actions from notification shade & paired wearables
 * 3) Deadline/mission guard: tapping "알람 끄기" on a paired wearable while a mission is required
 *    never bypasses the mission — instead it immediately pushes a follow-up wearable alert guiding
 *    the user to complete the mission on their phone.
 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        when (intent.action) {
            ACTION_ALARM_FIRED -> {
                val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L)
                if (alarmId == -1L) return
                val isSnooze = intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_SNOOZE, false)
                val isDeadline = intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_DEADLINE, false)

                AlarmWakeLockHolder.acquireHandoff(appContext)
                val serviceIntent = Intent(appContext, AlarmForegroundService::class.java).apply {
                    action = AlarmForegroundService.ACTION_TRIGGER_ALARM
                    putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
                    putExtra(AlarmScheduler.EXTRA_IS_SNOOZE, isSnooze)
                    putExtra(AlarmScheduler.EXTRA_IS_DEADLINE, isDeadline)
                }
                try {
                    ContextCompat.startForegroundService(appContext, serviceIntent)
                } catch (_: Exception) {
                    runCatching {
                        AlarmRepository.initialize(appContext)
                        AlarmNotificationHelper.postEmergencyFallbackAlarmNotification(appContext, alarmId)
                    }
                    AlarmWakeLockHolder.releaseHandoff()
                }
            }

            ACTION_DISMISS_FROM_NOTIFICATION -> {
                val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L)
                val active = AlarmRepository.activeRinging.value
                if (active != null && (alarmId == -1L || active.alarm.id == alarmId)) {
                    if (active.isMissionRequiredNow) {
                        // Never bypass deadline/mission from wrist: push phone-mission guidance alert to wearable
                        WearableNotificationBridge.postMissionRequiredOnPhoneAlert(appContext, active)
                        runCatching {
                            val ringIntent = Intent(appContext, AlarmRingingActivity::class.java).apply {
                                addFlags(
                                    Intent.FLAG_ACTIVITY_NEW_TASK or
                                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                                )
                            }
                            appContext.startActivity(ringIntent)
                        }
                        return
                    }
                    WearableNotificationBridge.cancelAlarmRingingAlerts(appContext)
                    AlarmForegroundService.sendAction(
                        context = appContext,
                        action = AlarmForegroundService.ACTION_DISMISS,
                        alarmId = active.alarm.id
                    )
                } else {
                    WearableNotificationBridge.cancelAlarmRingingAlerts(appContext)
                }
            }

            ACTION_SNOOZE_FROM_NOTIFICATION -> {
                val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L)
                val active = AlarmRepository.activeRinging.value
                if (active != null && (alarmId == -1L || active.alarm.id == alarmId)) {
                    if (active.canSnooze) {
                        WearableNotificationBridge.cancelAlarmRingingAlerts(appContext)
                        AlarmForegroundService.sendAction(
                            context = appContext,
                            action = AlarmForegroundService.ACTION_SNOOZE,
                            alarmId = active.alarm.id
                        )
                    } else if (active.isMissionRequiredNow) {
                        WearableNotificationBridge.postMissionRequiredOnPhoneAlert(appContext, active)
                    }
                } else {
                    WearableNotificationBridge.cancelAlarmRingingAlerts(appContext)
                }
            }

            ACTION_CANCEL_SNOOZE -> {
                val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L)
                if (alarmId == -1L) return
                runCatching {
                    AlarmScheduler.cancelSnoozeAndReschedule(appContext, alarmId)
                }
            }
        }
    }

    companion object {
        const val ACTION_ALARM_FIRED = "com.liquidglass.timer.alarm.ACTION_ALARM_FIRED"
        const val ACTION_DISMISS_FROM_NOTIFICATION = "com.liquidglass.timer.alarm.ACTION_DISMISS_BROADCAST"
        const val ACTION_SNOOZE_FROM_NOTIFICATION = "com.liquidglass.timer.alarm.ACTION_SNOOZE_BROADCAST"
        const val ACTION_CANCEL_SNOOZE = "com.liquidglass.timer.alarm.ACTION_CANCEL_SNOOZE_BROADCAST"
    }
}
