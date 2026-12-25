package com.liquidglass.timer.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Background-safe BroadcastReceiver handling timer finished actions tapped from
 * either the notification shade or a paired smart band / watch.
 */
class TimerActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        when (intent.action) {
            ACTION_STOP_TIMER -> {
                WearableNotificationBridge.cancelTimerFinishedAlert(appContext)
                runCatching {
                    TimerForegroundService.sendAction(
                        context = appContext,
                        action = TimerForegroundService.ACTION_STOP_ALARM,
                        useForegroundStart = false
                    )
                }
            }

            ACTION_ADD_ONE_MINUTE -> {
                WearableNotificationBridge.cancelTimerFinishedAlert(appContext)
                runCatching {
                    TimerForegroundService.sendAction(
                        context = appContext,
                        action = TimerForegroundService.ACTION_ADD_ONE_MINUTE,
                        useForegroundStart = true
                    )
                }
            }

            ACTION_STOP_WEARABLE_TEST -> {
                WearableNotificationBridge.cancelWearableTestAlert(appContext)
                WearableNotificationBridge.notifyWristTestAcknowledged()
            }
        }
    }

    companion object {
        const val ACTION_STOP_TIMER = "com.liquidglass.timer.action.WEARABLE_STOP_TIMER"
        const val ACTION_ADD_ONE_MINUTE = "com.liquidglass.timer.action.WEARABLE_ADD_ONE_MINUTE"
        const val ACTION_STOP_WEARABLE_TEST = "com.liquidglass.timer.action.WEARABLE_STOP_TEST"
    }
}
