package com.liquidglass.timer.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.liquidglass.timer.MainActivity
import com.liquidglass.timer.R
import com.liquidglass.timer.data.TimerRepository
import com.liquidglass.timer.service.HyperIslandHelper
import com.liquidglass.timer.service.TimerNotificationAction
import com.liquidglass.timer.service.WearableNotificationBridge

/**
 * Shared notification builder and channel manager for active alarm ringing,
 * snooze countdowns, missed alarms, and emergency receiver fallbacks.
 */
object AlarmNotificationHelper {

    const val CHANNEL_ALARM_RINGING_ID = "alarm_ringing_channel"
    const val CHANNEL_ALARM_SNOOZE_ID = "alarm_snooze_channel"
    const val CHANNEL_ALARM_MISSED_ID = "alarm_missed_channel"
    const val RINGING_NOTIFICATION_ID = 2001

    private const val REQ_RING_ACTIVITY = 210
    private const val REQ_DISMISS = 211
    private const val REQ_SNOOZE = 212
    private const val REQ_OPEN_APP = 213
    private const val REQ_CANCEL_SNOOZE_BASE = 20_000
    private const val REQ_MISSED_OPEN_BASE = 55_000

    fun snoozeNotificationId(alarmId: Long): Int = 2200 + (alarmId.toInt() and 0x7FFF)

    fun missedNotificationId(alarmId: Long): Int = 36_000 + (alarmId.toInt() and 0x7FFF)

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        val ringingChannel = NotificationChannel(
            CHANNEL_ALARM_RINGING_ID,
            context.getString(R.string.notification_channel_alarm_ringing),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notification_channel_alarm_ringing_desc)
            setSound(null, null)
            enableVibration(false)
            setBypassDnd(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val snoozeChannel = NotificationChannel(
            CHANNEL_ALARM_SNOOZE_ID,
            context.getString(R.string.notification_channel_alarm_snooze),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.notification_channel_alarm_snooze_desc)
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val missedChannel = NotificationChannel(
            CHANNEL_ALARM_MISSED_ID,
            context.getString(R.string.notification_channel_alarm_missed),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notification_channel_alarm_missed_desc)
            setShowBadge(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        nm.createNotificationChannel(ringingChannel)
        nm.createNotificationChannel(snoozeChannel)
        nm.createNotificationChannel(missedChannel)
    }

    fun buildRingingNotification(context: Context, active: ActiveRingingAlarm): Notification {
        ensureChannels(context)
        val alarm = active.alarm
        val displayAlarm = if (active.queuedCount > 0 || active.isDeadlineReached) {
            val baseLabel = alarm.label.ifBlank { "엄똑딱 알람" }
            val prefix = if (active.isDeadlineReached) "기상 마감 · " else ""
            val queue = if (active.queuedCount > 0) " (+${active.queuedCount}개 대기 중)" else ""
            alarm.copy(label = "$prefix$baseLabel$queue")
        } else alarm

        val fullScreenPendingIntent = PendingIntent.getActivity(
            context,
            REQ_RING_ACTIVITY,
            Intent(context, AlarmRingingActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val actions = buildList {
            if (active.isMissionRequiredNow) {
                add(
                    TimerNotificationAction(
                        iconRes = android.R.drawable.ic_lock_idle_alarm,
                        title = "${alarm.missionType.shortLabel} 미션",
                        intent = fullScreenPendingIntent
                    )
                )
            } else {
                add(
                    TimerNotificationAction(
                        iconRes = android.R.drawable.ic_menu_close_clear_cancel,
                        title = "알람 끄기",
                        intent = broadcastAlarmActionIntent(
                            context = context,
                            action = AlarmReceiver.ACTION_DISMISS_FROM_NOTIFICATION,
                            alarmId = alarm.id,
                            requestCode = REQ_DISMISS
                        )
                    )
                )
            }

            if (active.canSnooze) {
                add(
                    TimerNotificationAction(
                        iconRes = android.R.drawable.ic_popup_reminder,
                        title = if (active.snoozeHitsDeadline(System.currentTimeMillis())) "기상 마감에 알림" else "${alarm.snoozeMinutes}분 뒤",
                        intent = broadcastAlarmActionIntent(
                            context = context,
                            action = AlarmReceiver.ACTION_SNOOZE_FROM_NOTIFICATION,
                            alarmId = alarm.id,
                            requestCode = REQ_SNOOZE
                        )
                    )
                )
            }
        }

        return HyperIslandHelper.buildAlarmRingingNotification(
            context = context,
            channelId = CHANNEL_ALARM_RINGING_ID,
            alarm = displayAlarm,
            palette = TimerRepository.state.value.themePalette,
            fullScreenIntent = fullScreenPendingIntent,
            actions = actions
        )
    }

    fun postSnoozeNotification(context: Context, alarm: AlarmItem, snoozeAtMillis: Long) {
        ensureChannels(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val openAppIntent = PendingIntent.getActivity(
            context,
            REQ_OPEN_APP,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Use BroadcastReceiver PendingIntent so cancelling snooze works reliably when app is backgrounded
        val cancelIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_CANCEL_SNOOZE
            putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarm.id)
        }
        val cancelPendingIntent = PendingIntent.getBroadcast(
            context,
            REQ_CANCEL_SNOOZE_BASE + (alarm.id.toInt() and 0x7FFF),
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelSnoozeAction = TimerNotificationAction(
            iconRes = android.R.drawable.ic_menu_close_clear_cancel,
            title = if (alarm.hasMissionInProgress) "지금 미션 수행" else "스누즈 해제",
            intent = cancelPendingIntent
        )

        val notification = HyperIslandHelper.buildAlarmSnoozeNotification(
            context = context,
            channelId = CHANNEL_ALARM_SNOOZE_ID,
            alarm = alarm,
            snoozeAtMillis = snoozeAtMillis,
            palette = TimerRepository.state.value.themePalette,
            contentIntent = openAppIntent,
            cancelAction = cancelSnoozeAction
        )
        runCatching { nm.notify(snoozeNotificationId(alarm.id), notification) }
        WearableNotificationBridge.postAlarmSnoozedAlert(context, alarm, snoozeAtMillis)
    }

    fun cancelSnoozeNotification(context: Context, alarmId: Long) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { nm.cancel(snoozeNotificationId(alarmId)) }
        WearableNotificationBridge.cancelAlarmSnoozedAlert(context, alarmId)
    }

    fun postMissedAlarmNotification(context: Context, alarm: AlarmItem, missedAtMillis: Long) {
        ensureChannels(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val openAppIntent = PendingIntent.getActivity(
            context,
            REQ_MISSED_OPEN_BASE + (alarm.id.toInt() and 0x7FFF),
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val clock = AlarmScheduleCalculator.formatClockFromEpoch(missedAtMillis)
        val labelPart = alarm.label.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
        val notification = Notification.Builder(context, CHANNEL_ALARM_MISSED_ID)
            .setSmallIcon(R.drawable.ic_timer_notification)
            .setContentTitle("놓친 알람 ($clock)")
            .setContentText("${alarm.formattedPeriodKr} ${alarm.formattedTime12}$labelPart 알람이 응답 없이 종료되었습니다")
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(openAppIntent)
            .build()
        runCatching { nm.notify(missedNotificationId(alarm.id), notification) }
    }

    fun postEmergencyFallbackAlarmNotification(context: Context, alarmId: Long) {
        ensureChannels(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val alarm = AlarmRepository.getById(alarmId)
        val title = alarm?.label?.ifBlank { null } ?: "엄똑딱 알람"
        val timeText = alarm?.let { "${it.formattedPeriodKr} ${it.formattedTime12}" } ?: "알람 시간입니다"
        val openAppIntent = PendingIntent.getActivity(
            context,
            REQ_RING_ACTIVITY,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(context, CHANNEL_ALARM_RINGING_ID)
            .setSmallIcon(R.drawable.ic_timer_notification)
            .setContentTitle(title)
            .setContentText("$timeText · 탭하여 알람을 확인하세요")
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setFullScreenIntent(openAppIntent, true)
            .setContentIntent(openAppIntent)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(RINGING_NOTIFICATION_ID, notification) }
    }

    fun buildCleanupNotification(context: Context): Notification {
        ensureChannels(context)
        return Notification.Builder(context, CHANNEL_ALARM_SNOOZE_ID)
            .setSmallIcon(R.drawable.ic_timer_notification)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText("알람 상태 정리 중...")
            .setOngoing(false)
            .build()
    }

    private fun broadcastAlarmActionIntent(
        context: Context,
        action: String,
        alarmId: Long,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            this.action = action
            putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
