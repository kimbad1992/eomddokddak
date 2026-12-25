package com.liquidglass.timer.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.net.Uri
import com.liquidglass.timer.MainActivity
import com.liquidglass.timer.R
import com.liquidglass.timer.alarm.ActiveRingingAlarm
import com.liquidglass.timer.alarm.AlarmItem
import com.liquidglass.timer.alarm.AlarmReceiver
import com.liquidglass.timer.alarm.AlarmRingingActivity
import com.liquidglass.timer.alarm.AlarmScheduleCalculator
import com.liquidglass.timer.alarm.AlarmScheduler
import com.liquidglass.timer.data.TimerRepository
import java.time.ZoneId

enum class WearableActionKind {
    ALARM_DISMISS,
    ALARM_SNOOZE,
    ALARM_CANCEL_SNOOZE,
    TIMER_STOP,
    TIMER_ADD_ONE_MINUTE
}

data class WearableActionSpec(
    val kind: WearableActionKind,
    val title: String
)

data class WearableAlertPayload(
    val title: String,
    val text: String,
    val actions: List<WearableActionSpec>
)

/**
 * Pure-Kotlin payload builder for companion wearable alerts (Galaxy Fit 3 / Mi Band 9 Pro).
 * Kept Android-free so every alarm, deadline-mission, snooze, and timer-finish rule is JVM unit-tested.
 */
object WearableAlertPayloadBuilder {

    fun buildAlarmRinging(active: ActiveRingingAlarm): WearableAlertPayload {
        val alarm = active.alarm
        val baseTitle = alarm.label.ifBlank { "엄똑딱 알람" }
        val queueSuffix = if (active.queuedCount > 0) " (+${active.queuedCount}개 대기)" else ""
        val timeDisplay = "${alarm.formattedPeriodKr} ${alarm.formattedTime12}"

        val title = if (active.isDeadlineReached && active.isMissionRequiredNow) {
            "데드라인 · $baseTitle$queueSuffix"
        } else {
            "$baseTitle$queueSuffix"
        }

        val text = when {
            active.isDeadlineReached && active.isMissionRequiredNow ->
                "$timeDisplay · 폰에서 [${alarm.missionType.shortLabel}] 미션을 완료해야 꺼집니다"
            active.isMissionRequiredNow ->
                "$timeDisplay · 폰에서 [${alarm.missionType.shortLabel}] 미션으로 해제하세요"
            else ->
                "$timeDisplay · 알람이 울리고 있습니다"
        }

        val actions = buildList {
            // Expose "알람 끄기" on wrist: dismisses immediately when allowed, or replies with a
            // phone-mission guidance alert when deadline/mission is required (never bypasses mission).
            add(WearableActionSpec(WearableActionKind.ALARM_DISMISS, "알람 끄기"))
            if (active.canSnooze) {
                add(WearableActionSpec(WearableActionKind.ALARM_SNOOZE, "${alarm.snoozeMinutes}분 스누즈"))
            }
        }
        return WearableAlertPayload(title = title, text = text, actions = actions)
    }

    fun buildMissionRequiredPrompt(active: ActiveRingingAlarm): WearableAlertPayload {
        val alarm = active.alarm
        val title = if (active.isDeadlineReached) {
            "데드라인 · 폰에서 미션 수행 필요"
        } else {
            "폰에서 미션 수행 필요"
        }
        val text = "${alarm.missionType.displayName} 미션을 휴대폰에서 완료해야 알람이 꺼집니다"
        val actions = buildList {
            if (active.canSnooze) {
                add(WearableActionSpec(WearableActionKind.ALARM_SNOOZE, "${alarm.snoozeMinutes}분 스누즈"))
            }
        }
        return WearableAlertPayload(title = title, text = text, actions = actions)
    }

    fun buildAlarmSnoozed(
        alarm: AlarmItem,
        snoozeAtMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): WearableAlertPayload {
        val baseTitle = alarm.label.ifBlank { "엄똑딱 알람" }
        val snoozeClock = AlarmScheduleCalculator.formatClockFromEpoch(snoozeAtMillis, zoneId)
        return WearableAlertPayload(
            title = "$baseTitle · 스누즈",
            text = "${snoozeClock}에 다시 울립니다",
            actions = listOf(
                WearableActionSpec(WearableActionKind.ALARM_CANCEL_SNOOZE, "스누즈 해제")
            )
        )
    }

    fun buildTimerFinished(vibrationLabel: String): WearableAlertPayload {
        return WearableAlertPayload(
            title = "타이머 완료",
            text = "설정한 시간이 종료되었습니다 ($vibrationLabel)",
            actions = listOf(
                WearableActionSpec(WearableActionKind.TIMER_STOP, "진동 끄기"),
                WearableActionSpec(WearableActionKind.TIMER_ADD_ONE_MINUTE, "+1분 연장")
            )
        )
    }
}

/**
 * Companion notification bridge for paired smart bands / watches (Galaxy Wearable / Galaxy Fit 3,
 * Mi Fitness / Xiaomi Smart Band 9 Pro).
 *
 * Why a separate notification is needed:
 * - Wearable companion apps drop foreground-service ongoing notifications (`FLAG_ONGOING_EVENT` /
 *   `FLAG_FOREGROUND_SERVICE`) and silent channels (`sound == null && !vibrationEnabled`).
 * - This bridge posts non-ongoing (`setOngoing(false)`), non-local (`setLocalOnly(false)`),
 *   `IMPORTANCE_HIGH` alerts backed by a tiny 100ms silent WAV channel sound so the phone's own
 *   alarm sound/vibration is untouched while the band buzzes reliably and shows working wrist
 *   action buttons backed by `PendingIntent.getBroadcast`.
 */
object WearableNotificationBridge {

    const val CHANNEL_WEARABLE_BRIDGE_ID = "wearable_band_bridge_channel_v1"

    private const val WEARABLE_GROUP_ALARM = "eomddokddak_wearable_alarm"
    private const val WEARABLE_GROUP_SNOOZE = "eomddokddak_wearable_snooze"
    private const val WEARABLE_GROUP_TIMER = "eomddokddak_wearable_timer"

    private const val WEARABLE_ALARM_RINGING_ID = 71_001
    private const val WEARABLE_MISSION_PROMPT_ID = 71_002
    private const val WEARABLE_TIMER_FINISHED_ID = 71_003
    private const val WEARABLE_SNOOZE_BASE_ID = 72_000

    private const val REQ_WRIST_DISMISS = 75_001
    private const val REQ_WRIST_SNOOZE = 75_002
    private const val REQ_WRIST_TIMER_STOP = 75_003
    private const val REQ_WRIST_TIMER_ADD_MIN = 75_004
    private const val REQ_WRIST_OPEN_RINGING = 75_005
    private const val REQ_WRIST_OPEN_APP = 75_006
    private const val REQ_WRIST_CANCEL_SNOOZE_BASE = 76_000

    fun wearableSnoozeNotificationId(alarmId: Long): Int =
        WEARABLE_SNOOZE_BASE_ID + (alarmId.toInt() and 0x7FFF)

    fun isEnabled(): Boolean = TimerRepository.state.value.wearableBridgeEnabled

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val silentUri = Uri.parse("android.resource://${context.packageName}/${R.raw.wearable_bridge_silent}")
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val channel = NotificationChannel(
            CHANNEL_WEARABLE_BRIDGE_ID,
            context.getString(R.string.notification_channel_wearable_bridge),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notification_channel_wearable_bridge_desc)
            setSound(silentUri, audioAttrs)
            enableVibration(false)
            setBypassDnd(true)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(channel)
    }

    fun postAlarmRingingAlert(context: Context, active: ActiveRingingAlarm) {
        if (!isEnabled()) return
        ensureChannel(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val payload = WearableAlertPayloadBuilder.buildAlarmRinging(active)

        val openRingingIntent = PendingIntent.getActivity(
            context,
            REQ_WRIST_OPEN_RINGING,
            Intent(context, AlarmRingingActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = Notification.Builder(context, CHANNEL_WEARABLE_BRIDGE_ID)
            .setSmallIcon(R.drawable.ic_timer_notification)
            .setContentTitle(payload.title)
            .setContentText(payload.text)
            .setOngoing(false)
            .setAutoCancel(true)
            .setLocalOnly(false)
            .setOnlyAlertOnce(false)
            .setGroup(WEARABLE_GROUP_ALARM)
            .setGroupAlertBehavior(Notification.GROUP_ALERT_ALL)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(openRingingIntent)

        for (action in payload.actions) {
            builder.addAction(buildNotificationAction(context, action, active.alarm.id))
        }

        runCatching {
            // Cancel prior instance first so wearable companions always trigger a fresh wrist buzz
            nm.cancel(WEARABLE_ALARM_RINGING_ID)
            nm.cancel(WEARABLE_MISSION_PROMPT_ID)
            nm.notify(WEARABLE_ALARM_RINGING_ID, builder.build())
        }
    }

    fun postMissionRequiredOnPhoneAlert(context: Context, active: ActiveRingingAlarm) {
        if (!isEnabled()) return
        ensureChannel(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val payload = WearableAlertPayloadBuilder.buildMissionRequiredPrompt(active)

        val openRingingIntent = PendingIntent.getActivity(
            context,
            REQ_WRIST_OPEN_RINGING,
            Intent(context, AlarmRingingActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = Notification.Builder(context, CHANNEL_WEARABLE_BRIDGE_ID)
            .setSmallIcon(R.drawable.ic_timer_notification)
            .setContentTitle(payload.title)
            .setContentText(payload.text)
            .setStyle(Notification.BigTextStyle().bigText(payload.text))
            .setOngoing(false)
            .setAutoCancel(true)
            .setLocalOnly(false)
            .setOnlyAlertOnce(false)
            .setGroup(WEARABLE_GROUP_ALARM)
            .setGroupAlertBehavior(Notification.GROUP_ALERT_ALL)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(openRingingIntent)

        for (action in payload.actions) {
            builder.addAction(buildNotificationAction(context, action, active.alarm.id))
        }

        runCatching {
            nm.cancel(WEARABLE_MISSION_PROMPT_ID)
            nm.notify(WEARABLE_MISSION_PROMPT_ID, builder.build())
        }
    }

    fun cancelAlarmRingingAlerts(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching {
            nm.cancel(WEARABLE_ALARM_RINGING_ID)
            nm.cancel(WEARABLE_MISSION_PROMPT_ID)
        }
    }

    fun postAlarmSnoozedAlert(context: Context, alarm: AlarmItem, snoozeAtMillis: Long) {
        if (!isEnabled()) return
        ensureChannel(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val payload = WearableAlertPayloadBuilder.buildAlarmSnoozed(alarm, snoozeAtMillis)

        val openAppIntent = PendingIntent.getActivity(
            context,
            REQ_WRIST_OPEN_APP,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = Notification.Builder(context, CHANNEL_WEARABLE_BRIDGE_ID)
            .setSmallIcon(R.drawable.ic_timer_notification)
            .setContentTitle(payload.title)
            .setContentText(payload.text)
            .setOngoing(false)
            .setAutoCancel(true)
            .setLocalOnly(false)
            .setOnlyAlertOnce(false)
            .setGroup(WEARABLE_GROUP_SNOOZE)
            .setGroupAlertBehavior(Notification.GROUP_ALERT_ALL)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(openAppIntent)

        for (action in payload.actions) {
            builder.addAction(buildNotificationAction(context, action, alarm.id))
        }

        val notifId = wearableSnoozeNotificationId(alarm.id)
        runCatching {
            nm.cancel(notifId)
            nm.notify(notifId, builder.build())
        }
    }

    fun cancelAlarmSnoozedAlert(context: Context, alarmId: Long) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { nm.cancel(wearableSnoozeNotificationId(alarmId)) }
    }

    fun postTimerFinishedAlert(context: Context, vibrationLabel: String) {
        if (!isEnabled()) return
        ensureChannel(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val payload = WearableAlertPayloadBuilder.buildTimerFinished(vibrationLabel)

        val openAppIntent = PendingIntent.getActivity(
            context,
            REQ_WRIST_OPEN_APP,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = Notification.Builder(context, CHANNEL_WEARABLE_BRIDGE_ID)
            .setSmallIcon(R.drawable.ic_timer_notification)
            .setContentTitle(payload.title)
            .setContentText(payload.text)
            .setOngoing(false)
            .setAutoCancel(true)
            .setLocalOnly(false)
            .setOnlyAlertOnce(false)
            .setGroup(WEARABLE_GROUP_TIMER)
            .setGroupAlertBehavior(Notification.GROUP_ALERT_ALL)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(openAppIntent)

        for (action in payload.actions) {
            builder.addAction(buildNotificationAction(context, action, -1L))
        }

        runCatching {
            nm.cancel(WEARABLE_TIMER_FINISHED_ID)
            nm.notify(WEARABLE_TIMER_FINISHED_ID, builder.build())
        }
    }

    fun cancelTimerFinishedAlert(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { nm.cancel(WEARABLE_TIMER_FINISHED_ID) }
    }

    fun cancelAllActiveAlerts(context: Context, alarmIds: List<Long>) {
        cancelAlarmRingingAlerts(context)
        cancelTimerFinishedAlert(context)
        alarmIds.forEach { cancelAlarmSnoozedAlert(context, it) }
    }

    private fun buildNotificationAction(
        context: Context,
        spec: WearableActionSpec,
        alarmId: Long
    ): Notification.Action {
        val (iconRes, pendingIntent) = when (spec.kind) {
            WearableActionKind.ALARM_DISMISS -> {
                val intent = Intent(context, AlarmReceiver::class.java).apply {
                    action = AlarmReceiver.ACTION_DISMISS_FROM_NOTIFICATION
                    putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
                }
                android.R.drawable.ic_menu_close_clear_cancel to PendingIntent.getBroadcast(
                    context,
                    REQ_WRIST_DISMISS,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }

            WearableActionKind.ALARM_SNOOZE -> {
                val intent = Intent(context, AlarmReceiver::class.java).apply {
                    action = AlarmReceiver.ACTION_SNOOZE_FROM_NOTIFICATION
                    putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
                }
                android.R.drawable.ic_popup_reminder to PendingIntent.getBroadcast(
                    context,
                    REQ_WRIST_SNOOZE,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }

            WearableActionKind.ALARM_CANCEL_SNOOZE -> {
                val intent = Intent(context, AlarmReceiver::class.java).apply {
                    action = AlarmReceiver.ACTION_CANCEL_SNOOZE
                    putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
                }
                android.R.drawable.ic_menu_close_clear_cancel to PendingIntent.getBroadcast(
                    context,
                    REQ_WRIST_CANCEL_SNOOZE_BASE + (alarmId.toInt() and 0x7FFF),
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }

            WearableActionKind.TIMER_STOP -> {
                val intent = Intent(context, TimerActionReceiver::class.java).apply {
                    action = TimerActionReceiver.ACTION_STOP_TIMER
                }
                android.R.drawable.ic_menu_close_clear_cancel to PendingIntent.getBroadcast(
                    context,
                    REQ_WRIST_TIMER_STOP,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }

            WearableActionKind.TIMER_ADD_ONE_MINUTE -> {
                val intent = Intent(context, TimerActionReceiver::class.java).apply {
                    action = TimerActionReceiver.ACTION_ADD_ONE_MINUTE
                }
                android.R.drawable.ic_input_add to PendingIntent.getBroadcast(
                    context,
                    REQ_WRIST_TIMER_ADD_MIN,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }
        }

        return Notification.Action.Builder(
            Icon.createWithResource(context, iconRes),
            spec.title,
            pendingIntent
        ).build()
    }
}
