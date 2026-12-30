package com.liquidglass.timer.alarm

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Direct-Boot-aware receiver restoring all enabled exact alarms and detecting
 * missed alarms after device reboot (before & after unlock), clock/timezone
 * adjustments, exact-alarm permission changes, or app updates.
 */
class AlarmBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val reason = when (intent.action) {
            Intent.ACTION_LOCKED_BOOT_COMPLETED -> RescheduleReason.LOCKED_BOOT
            Intent.ACTION_BOOT_COMPLETED,
            ACTION_QUICKBOOT_POWERON,
            ACTION_HTC_QUICKBOOT_POWERON -> RescheduleReason.BOOT
            Intent.ACTION_TIME_CHANGED -> RescheduleReason.TIME_CHANGED
            Intent.ACTION_TIMEZONE_CHANGED -> RescheduleReason.TIMEZONE_CHANGED
            Intent.ACTION_MY_PACKAGE_REPLACED -> RescheduleReason.PACKAGE_REPLACED
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> RescheduleReason.PERMISSION_GRANTED
            else -> return
        }

        val appContext = context.applicationContext
        val pendingResult = goAsync()
        Thread {
            try {
                AlarmWakeLockHolder.acquireHandoff(appContext)
                AlarmScheduler.rescheduleAll(appContext, reason)
                NextAlarmSurfaces.render(appContext)
            } catch (_: Exception) {
            } finally {
                // Only release handoff lock if no ringing service took ownership
                if (AlarmRepository.activeRinging.value == null) {
                    AlarmWakeLockHolder.releaseHandoff()
                }
                runCatching { pendingResult.finish() }
            }
        }.start()
    }

    companion object {
        private const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
        private const val ACTION_HTC_QUICKBOOT_POWERON = "com.htc.intent.action.QUICKBOOT_POWERON"
    }
}
