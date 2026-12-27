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
import android.os.SystemClock
import com.liquidglass.timer.MainActivity
import com.liquidglass.timer.R
import com.liquidglass.timer.alarm.ActiveRingingAlarm
import com.liquidglass.timer.alarm.AlarmItem
import com.liquidglass.timer.alarm.AlarmReceiver
import com.liquidglass.timer.alarm.AlarmRingingActivity
import com.liquidglass.timer.alarm.AlarmScheduleCalculator
import com.liquidglass.timer.alarm.AlarmScheduler
import com.liquidglass.timer.data.TimerRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.ZoneId

enum class WearableActionKind {
    ALARM_DISMISS,
    ALARM_SNOOZE,
    ALARM_CANCEL_SNOOZE,
    TIMER_STOP,
    TIMER_ADD_ONE_MINUTE,
    WEARABLE_TEST_STOP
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

    const val ALARM_RINGING_ID = 71_001
    const val MISSION_PROMPT_ID = 71_002
    const val TIMER_FINISHED_ID = 71_003
    const val TEST_ALERT_ID = 71_004
    const val SNOOZE_BASE_ID = 72_000

    /**
     * Reuses a single fixed notification ID per alert type so companion apps that track
     * notifications by `(package, id)` or sync phone dismissals (Galaxy Fit 3 / Galaxy Wearable,
     * Wear OS) replace the single active card in place instead of piling up duplicate slots.
     */
    fun alarmNotificationIdForPulse(pulseIndex: Int): Int = ALARM_RINGING_ID

    fun timerNotificationIdForPulse(pulseIndex: Int): Int = TIMER_FINISHED_ID

    fun formatPulseElapsed(elapsedMillis: Long, pulseIndex: Int): String {
        val elapsedSeconds = maxOf(elapsedMillis / 1_000L, pulseIndex.coerceAtLeast(1).toLong())
        val minutes = elapsedSeconds / 60L
        val seconds = elapsedSeconds % 60L
        return "$minutes:${seconds.toString().padStart(2, '0')}"
    }

    fun isMissionPromptGraceActive(
        lastPromptElapsedMs: Long,
        nowElapsedMs: Long,
        graceMs: Long = WearableNotificationBridge.MISSION_PROMPT_GRACE_MS
    ): Boolean {
        if (lastPromptElapsedMs <= 0L) return false
        val delta = nowElapsedMs - lastPromptElapsedMs
        return delta in 0L until graceMs
    }

    fun buildAlarmRinging(
        active: ActiveRingingAlarm,
        pulseIndex: Int = 0,
        elapsedMillis: Long = 0L
    ): WearableAlertPayload {
        val alarm = active.alarm
        val baseTitle = alarm.label.ifBlank { "엄똑딱 알람" }
        val queueSuffix = if (active.queuedCount > 0) " (+${active.queuedCount}개 대기)" else ""
        val timeDisplay = "${alarm.formattedPeriodKr} ${alarm.formattedTime12}"
        val pulsePrefix = if (pulseIndex > 0) {
            "울림 ${formatPulseElapsed(elapsedMillis, pulseIndex)} · "
        } else {
            ""
        }

        val title = if (active.isDeadlineReached && active.isMissionRequiredNow) {
            "기상 마감 · $baseTitle$queueSuffix"
        } else {
            "$baseTitle$queueSuffix"
        }

        val memoSuffix = if (alarm.hasMemo) "${alarm.memoSingleLine} · " else ""

        val text = when {
            active.isDeadlineReached && active.isMissionRequiredNow ->
                "$timeDisplay · ${pulsePrefix}${memoSuffix}폰에서 [${alarm.missionType.shortLabel}] 미션을 완료해야 꺼집니다"
            active.isMissionRequiredNow ->
                "$timeDisplay · ${pulsePrefix}${memoSuffix}폰에서 [${alarm.missionType.shortLabel}] 미션으로 해제하세요"
            alarm.hasMemo ->
                "$timeDisplay · ${pulsePrefix}${alarm.memoSingleLine}"
            else ->
                "$timeDisplay · ${pulsePrefix}알람이 울리고 있습니다"
        }

        val actions = buildList {
            // The dismiss action only shows guidance when a mission is required.
            val actionTitle = if (active.isMissionRequiredNow) "폰에서 미션 수행" else "알람 끄기"
            add(WearableActionSpec(WearableActionKind.ALARM_DISMISS, actionTitle))
            if (active.canSnooze) {
                add(WearableActionSpec(WearableActionKind.ALARM_SNOOZE, snoozeTitle(active)))
            }
        }
        return WearableAlertPayload(title = title, text = text, actions = actions)
    }

    private fun snoozeTitle(active: ActiveRingingAlarm) =
        if (active.snoozeHitsDeadline(System.currentTimeMillis())) "기상 마감에 알림"
        else "${active.alarm.snoozeMinutes}분 스누즈"

    fun buildMissionRequiredPrompt(active: ActiveRingingAlarm): WearableAlertPayload {
        val alarm = active.alarm
        val title = if (active.isDeadlineReached) {
            "기상 마감 · 폰에서 미션 수행 필요"
        } else {
            "폰에서 미션 수행 필요"
        }
        val text = "${alarm.missionType.displayName} 미션을 휴대폰에서 완료해야 알람이 꺼집니다"
        val actions = buildList {
            if (active.canSnooze) {
                add(WearableActionSpec(WearableActionKind.ALARM_SNOOZE, snoozeTitle(active)))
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
            title = "$baseTitle · ${alarm.pendingLabel}",
            text = "${snoozeClock}에 다시 울립니다",
            actions = listOf(
                WearableActionSpec(WearableActionKind.ALARM_CANCEL_SNOOZE, if (alarm.hasMissionInProgress) "폰에서 미션 수행" else "스누즈 해제")
            )
        )
    }

    fun buildTimerFinished(
        vibrationLabel: String,
        pulseIndex: Int = 0,
        elapsedMillis: Long = 0L
    ): WearableAlertPayload {
        val pulsePrefix = if (pulseIndex > 0) {
            "종료 ${formatPulseElapsed(elapsedMillis, pulseIndex)} · "
        } else {
            ""
        }
        return WearableAlertPayload(
            title = "타이머 완료",
            text = "${pulsePrefix}설정한 시간이 종료되었습니다 ($vibrationLabel)",
            actions = listOf(
                WearableActionSpec(WearableActionKind.TIMER_STOP, "진동 끄기"),
                WearableActionSpec(WearableActionKind.TIMER_ADD_ONE_MINUTE, "+1분 연장")
            )
        )
    }

    fun buildWearableTest(
        isContinuous: Boolean,
        pulseIndex: Int = 0,
        elapsedMillis: Long = 0L
    ): WearableAlertPayload {
        if (!isContinuous) {
            return WearableAlertPayload(
                title = "엄똑딱 웨어러블 테스트",
                text = "연동이 정상 동작합니다 · 손목 버튼으로 응답을 확인하세요",
                actions = listOf(
                    WearableActionSpec(WearableActionKind.WEARABLE_TEST_STOP, "테스트 확인")
                )
            )
        }
        val text = if (pulseIndex <= 0) {
            "연속 진동 테스트 시작 · 손목 버튼으로 종료할 수 있습니다"
        } else {
            "연속 진동 ${formatPulseElapsed(elapsedMillis, pulseIndex)} (${pulseIndex + 1}회) · 버튼으로 종료"
        }
        return WearableAlertPayload(
            title = "엄똑딱 연속 진동 테스트",
            text = text,
            actions = listOf(
                WearableActionSpec(WearableActionKind.WEARABLE_TEST_STOP, "테스트 종료")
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

    /**
     * Smart bands (Galaxy Fit 3 Global / Mi Band 9 Pro Global) buzz once (~1–1.5s) per mirrored
     * notification and do not expose a raw continuous motor-hold API to third-party Android apps.
     * Re-posting on a single fixed notification ID with fresh elapsed text lets Galaxy Wearable
     * replace/clear cleanly without stacking cards, while the user-configurable repeat interval
     * (`1회만` / `5초` / `10초` / `15초`) controls notification tray accumulation on one-way push
     * bands such as Mi Band 9 Pro (Mi Fitness).
     */
    const val DEFAULT_REPEAT_PULSE_INTERVAL_MS = 5_000L
    const val CANCEL_BEFORE_REPOST_GAP_MS = 150L
    const val MISSION_PROMPT_GRACE_MS = 6_000L
    const val TIMER_MAX_PULSE_DURATION_MS = 5 * 60_000L
    const val TEST_CONTINUOUS_MAX_DURATION_MS = 60_000L

    private const val WEARABLE_GROUP_ALARM = "eomddokddak_wearable_alarm"
    private const val WEARABLE_GROUP_SNOOZE = "eomddokddak_wearable_snooze"
    private const val WEARABLE_GROUP_TIMER = "eomddokddak_wearable_timer"
    private const val WEARABLE_GROUP_TEST = "eomddokddak_wearable_test"

    private const val REQ_WRIST_DISMISS = 75_001
    private const val REQ_WRIST_SNOOZE = 75_002
    private const val REQ_WRIST_TIMER_STOP = 75_003
    private const val REQ_WRIST_TIMER_ADD_MIN = 75_004
    private const val REQ_WRIST_OPEN_RINGING = 75_005
    private const val REQ_WRIST_OPEN_APP = 75_006
    private const val REQ_WRIST_TEST_STOP = 75_007
    private const val REQ_WRIST_CANCEL_SNOOZE_BASE = 76_000

    private val _wristTestAckCounter = MutableStateFlow(0L)
    val wristTestAckCounter: StateFlow<Long> = _wristTestAckCounter.asStateFlow()

    @Volatile
    private var lastMissionPromptElapsedMs: Long = 0L

    fun notifyWristTestAcknowledged() {
        _wristTestAckCounter.update { it + 1L }
    }

    fun wearableSnoozeNotificationId(alarmId: Long): Int =
        WearableAlertPayloadBuilder.SNOOZE_BASE_ID + (alarmId.toInt() and 0x7FFF)

    fun isEnabled(): Boolean = TimerRepository.state.value.wearableBridgeEnabled

    /** Returns configured repeat pulse interval in ms, or 0L when set to single-shot (`1회만`). */
    fun repeatPulseIntervalMs(): Long {
        val sec = TimerRepository.state.value.wearableRepeatIntervalSeconds
        return if (sec <= 0) 0L else sec * 1_000L
    }

    fun isMissionPromptGraceActive(nowElapsedMs: Long = SystemClock.elapsedRealtime()): Boolean =
        WearableAlertPayloadBuilder.isMissionPromptGraceActive(
            lastPromptElapsedMs = lastMissionPromptElapsedMs,
            nowElapsedMs = nowElapsedMs,
            graceMs = MISSION_PROMPT_GRACE_MS
        )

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

    fun postAlarmRingingAlert(
        context: Context,
        active: ActiveRingingAlarm,
        pulseIndex: Int = 0,
        elapsedMillis: Long = 0L,
        cancelPrior: Boolean = true
    ) {
        if (!isEnabled()) return
        ensureChannel(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val payload = WearableAlertPayloadBuilder.buildAlarmRinging(
            active = active,
            pulseIndex = pulseIndex,
            elapsedMillis = elapsedMillis
        )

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

        if (active.alarm.hasMemo) {
            builder.setStyle(Notification.BigTextStyle().bigText(payload.text))
        }

        for (action in payload.actions) {
            builder.addAction(buildNotificationAction(context, action, active.alarm.id))
        }

        val notifId = WearableAlertPayloadBuilder.alarmNotificationIdForPulse(pulseIndex)
        runCatching {
            if (cancelPrior) {
                // Cancel prior fixed slot & mission prompt first so wearable companions trigger a fresh buzz
                nm.cancel(WearableAlertPayloadBuilder.ALARM_RINGING_ID)
                nm.cancel(WearableAlertPayloadBuilder.MISSION_PROMPT_ID)
            }
            nm.notify(notifId, builder.build())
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

        lastMissionPromptElapsedMs = SystemClock.elapsedRealtime()
        runCatching {
            nm.cancel(WearableAlertPayloadBuilder.ALARM_RINGING_ID)
            nm.cancel(WearableAlertPayloadBuilder.MISSION_PROMPT_ID)
            nm.notify(WearableAlertPayloadBuilder.MISSION_PROMPT_ID, builder.build())
        }
    }

    fun cancelAlarmRingingAlerts(context: Context, resetMissionPromptGrace: Boolean = true) {
        if (resetMissionPromptGrace) {
            lastMissionPromptElapsedMs = 0L
        }
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching {
            nm.cancel(WearableAlertPayloadBuilder.ALARM_RINGING_ID)
            nm.cancel(WearableAlertPayloadBuilder.MISSION_PROMPT_ID)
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

    fun postTimerFinishedAlert(
        context: Context,
        vibrationLabel: String,
        pulseIndex: Int = 0,
        elapsedMillis: Long = 0L,
        cancelPrior: Boolean = true
    ) {
        if (!isEnabled()) return
        ensureChannel(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val payload = WearableAlertPayloadBuilder.buildTimerFinished(
            vibrationLabel = vibrationLabel,
            pulseIndex = pulseIndex,
            elapsedMillis = elapsedMillis
        )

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

        val notifId = WearableAlertPayloadBuilder.timerNotificationIdForPulse(pulseIndex)
        runCatching {
            if (cancelPrior) {
                nm.cancel(WearableAlertPayloadBuilder.TIMER_FINISHED_ID)
            }
            nm.notify(notifId, builder.build())
        }
    }

    fun cancelTimerFinishedAlert(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching {
            nm.cancel(WearableAlertPayloadBuilder.TIMER_FINISHED_ID)
        }
    }

    fun postWearableTestAlert(
        context: Context,
        isContinuous: Boolean,
        pulseIndex: Int = 0,
        elapsedMillis: Long = 0L,
        cancelPrior: Boolean = true
    ): Boolean {
        if (!isEnabled()) return false
        ensureChannel(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return false
        val payload = WearableAlertPayloadBuilder.buildWearableTest(
            isContinuous = isContinuous,
            pulseIndex = pulseIndex,
            elapsedMillis = elapsedMillis
        )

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
            .setGroup(WEARABLE_GROUP_TEST)
            .setGroupAlertBehavior(Notification.GROUP_ALERT_ALL)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(openAppIntent)

        for (action in payload.actions) {
            builder.addAction(buildNotificationAction(context, action, -1L))
        }

        return runCatching {
            if (cancelPrior) {
                nm.cancel(WearableAlertPayloadBuilder.TEST_ALERT_ID)
            }
            nm.notify(WearableAlertPayloadBuilder.TEST_ALERT_ID, builder.build())
        }.isSuccess
    }

    fun cancelWearableTestAlert(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching {
            nm.cancel(WearableAlertPayloadBuilder.TEST_ALERT_ID)
        }
    }

    fun cancelAllActiveAlerts(context: Context, alarmIds: List<Long>) {
        cancelAlarmRingingAlerts(context)
        cancelTimerFinishedAlert(context)
        cancelWearableTestAlert(context)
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

            WearableActionKind.WEARABLE_TEST_STOP -> {
                val intent = Intent(context, TimerActionReceiver::class.java).apply {
                    action = TimerActionReceiver.ACTION_STOP_WEARABLE_TEST
                }
                android.R.drawable.ic_menu_close_clear_cancel to PendingIntent.getBroadcast(
                    context,
                    REQ_WRIST_TEST_STOP,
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
