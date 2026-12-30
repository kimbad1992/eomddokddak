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
 * 3) A mission alarm's wearable action directs the user back to the phone.
 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        when (intent.action) {
            ACTION_ALARM_FIRED -> {
                val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L)
                if (alarmId == -1L) return
                val kind = intent.getStringExtra(AlarmScheduler.EXTRA_TRIGGER_KIND) ?: return
                val expectedAt = intent.getLongExtra(AlarmScheduler.EXTRA_EXPECTED_AT, -1L)
                AlarmWakeLockHolder.acquireHandoff(appContext)
                val serviceIntent = Intent(appContext, AlarmForegroundService::class.java).apply {
                    action = AlarmForegroundService.ACTION_TRIGGER_ALARM
                    putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
                    putExtra(AlarmScheduler.EXTRA_TRIGGER_KIND, kind)
                    putExtra(AlarmScheduler.EXTRA_EXPECTED_AT, expectedAt)
                }
                try {
                    ContextCompat.startForegroundService(appContext, serviceIntent)
                } catch (_: Exception) {
                    runCatching {
                        AlarmRepository.initialize(appContext)
                        val event = AlarmTriggerKind.entries.firstOrNull { it.name == kind }
                        if (event != null && AlarmRepository.getById(alarmId)?.expectsTrigger(event, expectedAt) == true) {
                            AlarmNotificationHelper.postEmergencyFallbackAlarmNotification(appContext, alarmId)
                        }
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
