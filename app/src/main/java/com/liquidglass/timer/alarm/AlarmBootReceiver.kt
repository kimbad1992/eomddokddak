package com.liquidglass.timer.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Automatically restores all enabled exact alarms after device reboot,
 * clock/timezone adjustments, or app updates.
 */
class AlarmBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                AlarmScheduler.rescheduleAll(context.applicationContext)
            }
        }
    }
}
