package com.liquidglass.timer.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import com.liquidglass.timer.R
import com.liquidglass.timer.alarm.AlarmItem
import com.liquidglass.timer.alarm.AlarmScheduleCalculator
import com.liquidglass.timer.model.LiquidThemePalette
import com.liquidglass.timer.model.TimerStatus
import com.liquidglass.timer.model.formatMillisToClock
import org.json.JSONObject

data class TimerNotificationAction(
    val iconRes: Int,
    val title: String,
    val intent: PendingIntent
)

/**
 * Builds notifications supporting both:
 * 1) Android 16+ (API 36+) native Live Updates (Notification.ProgressStyle,
 *    setShortCriticalText, android.requestPromotedOngoing) surfaced on Xiaomi Hyper Island.
 * 2) Xiaomi HyperOS Focus Notification (`miui.focus.param` / `param_v2.param_island`) extras
 *    for direct Hyper Island countdown & alarm cards.
 */
object HyperIslandHelper {

    private const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"
    private const val EXTRA_MIUI_FOCUS_PARAM = "miui.focus.param"
    private const val EXTRA_MIUI_FOCUS_PICS = "miui.focus.pics"
    private const val PIC_KEY_TIMER = "miui.focus.pic_timer"

    fun buildTimerNotification(
        context: Context,
        channelId: String,
        title: String,
        contentText: String,
        status: TimerStatus,
        remainingMillis: Long,
        elapsedProgressPercent: Int,
        endEpochMillis: Long?,
        palette: LiquidThemePalette,
        contentIntent: PendingIntent,
        actions: List<TimerNotificationAction>
    ): Notification {
        val accentInt = Color.parseColor(palette.accentHex)
        val clockText = formatMillisToClock(remainingMillis)
        val shortChipText = when (status) {
            TimerStatus.RUNNING -> clockText
            TimerStatus.PAUSED -> "일시정지"
            TimerStatus.FINISHED -> "완료!"
            TimerStatus.IDLE -> "타이머"
        }
        val category = if (status == TimerStatus.FINISHED) {
            Notification.CATEGORY_ALARM
        } else {
            Notification.CATEGORY_PROGRESS
        }

        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            val builder = Notification.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_timer_notification)
                .setContentTitle(title)
                .setContentText(contentText)
                .setOngoing(true)
                .setOnlyAlertOnce(status != TimerStatus.FINISHED)
                .setColor(accentInt)
                .setCategory(category)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(contentIntent)
                .setShortCriticalText(shortChipText)

            builder.addExtras(
                Bundle().apply {
                    putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true)
                }
            )

            when (status) {
                TimerStatus.RUNNING -> {
                    if (endEpochMillis != null) {
                        builder
                            .setShowWhen(true)
                            .setWhen(endEpochMillis)
                            .setUsesChronometer(true)
                            .setChronometerCountDown(true)
                    }
                    builder.setStyle(
                        Notification.ProgressStyle()
                            .setProgress(elapsedProgressPercent.coerceIn(0, 100))
                    )
                }
                TimerStatus.PAUSED -> {
                    builder
                        .setShowWhen(false)
                        .setUsesChronometer(false)
                        .setStyle(
                            Notification.ProgressStyle()
                                .setProgress(elapsedProgressPercent.coerceIn(0, 100))
                        )
                }
                TimerStatus.FINISHED -> {
                    builder
                        .setShowWhen(true)
                        .setUsesChronometer(false)
                        .setStyle(
                            Notification.ProgressStyle()
                                .setProgress(100)
                        )
                }
                TimerStatus.IDLE -> Unit
            }

            actions.forEach { action ->
                builder.addAction(
                    Notification.Action.Builder(
                        Icon.createWithResource(context, action.iconRes),
                        action.title,
                        action.intent
                    ).build()
                )
            }

            builder.build()
        } else {
            val builder = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_timer_notification)
                .setContentTitle(title)
                .setContentText(contentText)
                .setOngoing(true)
                .setOnlyAlertOnce(status != TimerStatus.FINISHED)
                .setSilent(status != TimerStatus.FINISHED)
                .setColor(accentInt)
                .setCategory(category)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setContentIntent(contentIntent)

            if (status == TimerStatus.FINISHED) {
                builder.setPriority(NotificationCompat.PRIORITY_MAX)
            } else if (status == TimerStatus.RUNNING && endEpochMillis != null) {
                builder
                    .setShowWhen(true)
                    .setWhen(endEpochMillis)
                    .setUsesChronometer(true)
                    .setChronometerCountDown(true)
                    .setProgress(100, elapsedProgressPercent.coerceIn(0, 100), false)
            } else {
                builder.setProgress(100, elapsedProgressPercent.coerceIn(0, 100), false)
            }

            actions.forEach { action ->
                builder.addAction(
                    NotificationCompat.Action.Builder(
                        action.iconRes,
                        action.title,
                        action.intent
                    ).build()
                )
            }

            builder.build()
        }

        return attachHyperIslandExtras(
            context = context,
            notification = notification,
            status = status,
            remainingMillis = remainingMillis,
            elapsedProgressPercent = elapsedProgressPercent,
            endEpochMillis = endEpochMillis,
            palette = palette
        )
    }

    fun buildAlarmRingingNotification(
        context: Context,
        channelId: String,
        alarm: AlarmItem,
        palette: LiquidThemePalette,
        fullScreenIntent: PendingIntent,
        actions: List<TimerNotificationAction>
    ): Notification {
        val title = alarm.label.ifBlank { "엄똑딱 알람" }
        val timeDisplay = "${alarm.formattedPeriodKr} ${alarm.formattedTime12}"
        val contentText = if (alarm.hasMemo) {
            "$timeDisplay · ${alarm.memoSingleLine}"
        } else {
            "$timeDisplay · ${alarm.alertSummary}"
        }
        val coralInt = Color.parseColor("#FF5D8F")

        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            val builder = Notification.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_timer_notification)
                .setContentTitle(title)
                .setContentText(contentText)
                .setOngoing(true)
                .setColor(coralInt)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(fullScreenIntent)
                .setFullScreenIntent(fullScreenIntent, true)
                .setShortCriticalText("알람!")
                .setStyle(Notification.ProgressStyle().setProgress(100))

            builder.addExtras(
                Bundle().apply {
                    putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true)
                }
            )

            actions.forEach { action ->
                builder.addAction(
                    Notification.Action.Builder(
                        Icon.createWithResource(context, action.iconRes),
                        action.title,
                        action.intent
                    ).build()
                )
            }
            builder.build()
        } else {
            val builder = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_timer_notification)
                .setContentTitle(title)
                .setContentText(contentText)
                .setOngoing(true)
                .setColor(coralInt)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setContentIntent(fullScreenIntent)
                .setFullScreenIntent(fullScreenIntent, true)

            actions.forEach { action ->
                builder.addAction(
                    NotificationCompat.Action.Builder(
                        action.iconRes,
                        action.title,
                        action.intent
                    ).build()
                )
            }
            builder.build()
        }

        return attachAlarmFocusExtras(
            context = context,
            notification = notification,
            title = title,
            subtitle = contentText,
            rightLabel = alarm.formattedTime24,
            highlightHex = "#FF5D8F",
            enableFloat = true,
            countdownEndMillis = null,
            progressPercent = 100
        )
    }

    fun buildAlarmSnoozeNotification(
        context: Context,
        channelId: String,
        alarm: AlarmItem,
        snoozeAtMillis: Long,
        palette: LiquidThemePalette,
        contentIntent: PendingIntent,
        cancelAction: TimerNotificationAction
    ): Notification {
        val snoozeClock = AlarmScheduleCalculator.formatClockFromEpoch(snoozeAtMillis)
        val title = alarm.label.ifBlank { "엄똑딱 알람" }
        val contentText = "$snoozeClock 다시 울림 (${alarm.pendingLabel})"
        val accentInt = Color.parseColor(palette.accentHex)

        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            val builder = Notification.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_timer_notification)
                .setContentTitle(title)
                .setContentText(contentText)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setColor(accentInt)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(contentIntent)
                .setShowWhen(true)
                .setWhen(snoozeAtMillis)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setShortCriticalText(alarm.pendingLabel)
                .setStyle(Notification.ProgressStyle().setProgress(50))
                .addAction(
                    Notification.Action.Builder(
                        Icon.createWithResource(context, cancelAction.iconRes),
                        cancelAction.title,
                        cancelAction.intent
                    ).build()
                )

            builder.addExtras(
                Bundle().apply {
                    putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true)
                }
            )
            builder.build()
        } else {
            NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_timer_notification)
                .setContentTitle(title)
                .setContentText(contentText)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setColor(accentInt)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setContentIntent(contentIntent)
                .setShowWhen(true)
                .setWhen(snoozeAtMillis)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .addAction(
                    NotificationCompat.Action.Builder(
                        cancelAction.iconRes,
                        cancelAction.title,
                        cancelAction.intent
                    ).build()
                )
                .build()
        }

        return attachAlarmFocusExtras(
            context = context,
            notification = notification,
            title = "$title · ${alarm.pendingLabel}",
            subtitle = contentText,
            rightLabel = snoozeClock,
            highlightHex = palette.accentHex,
            enableFloat = false,
            countdownEndMillis = snoozeAtMillis,
            progressPercent = 50
        )
    }

    private fun attachAlarmFocusExtras(
        context: Context,
        notification: Notification,
        title: String,
        subtitle: String,
        rightLabel: String,
        highlightHex: String,
        enableFloat: Boolean,
        countdownEndMillis: Long?,
        progressPercent: Int
    ): Notification {
        val picInfo = JSONObject().apply {
            put("type", 1)
            put("pic", PIC_KEY_TIMER)
        }

        val textInfo = JSONObject().apply {
            put("title", title)
            put("content", subtitle)
            put("colorTitle", "#FFFFFF")
            put("colorContent", "#D6E2FF")
            put("narrowFont", true)
        }

        val bigIslandArea = JSONObject().apply {
            put(
                "imageTextInfoLeft",
                JSONObject().apply {
                    put("type", 1)
                    put("picInfo", picInfo)
                    put("textInfo", textInfo)
                }
            )
            if (countdownEndMillis != null) {
                put(
                    "sameWidthDigitInfo",
                    JSONObject().apply {
                        put(
                            "timerInfo",
                            JSONObject().apply {
                                put("timerType", -1)
                                put("timerWhen", countdownEndMillis)
                                put("timerSystemCurrent", System.currentTimeMillis())
                            }
                        )
                    }
                )
            } else {
                put(
                    "textInfo",
                    JSONObject().apply {
                        put("title", rightLabel)
                        put("highlightColor", highlightHex)
                    }
                )
            }
        }

        val smallIslandArea = JSONObject().apply {
            put("picInfo", picInfo)
            put(
                "combinePicInfo",
                JSONObject().apply {
                    put("picInfo", picInfo)
                    put(
                        "progressInfo",
                        JSONObject().apply {
                            put("progress", progressPercent.coerceIn(0, 100))
                            put("colorReach", highlightHex)
                            put("colorUnReach", "#33FFFFFF")
                        }
                    )
                }
            )
        }

        val paramV2 = JSONObject().apply {
            put("protocol", 1)
            put("business", "alarm")
            put("ticker", "$title · $rightLabel")
            put("tickerPic", PIC_KEY_TIMER)
            put("enableFloat", enableFloat)
            put("islandFirstFloat", enableFloat)
            put("updatable", true)
            put(
                "baseInfo",
                JSONObject().apply {
                    put("type", 2)
                    put("title", title)
                    put("content", subtitle)
                    put("subTitle", rightLabel)
                    put("colorTitle", "#FFFFFF")
                    put("colorTitleDark", "#FFFFFF")
                    put("colorContent", "#D6E2FF")
                    put("colorContentDark", "#D6E2FF")
                    put("colorSubTitle", highlightHex)
                    put("colorSubTitleDark", highlightHex)
                }
            )
            put(
                "param_island",
                JSONObject().apply {
                    put("islandProperty", 1)
                    put("highlightColor", highlightHex)
                    put("bigIslandArea", bigIslandArea)
                    put("smallIslandArea", smallIslandArea)
                }
            )
        }

        val rootJson = JSONObject().apply {
            put("param_v2", paramV2)
        }

        val picsBundle = Bundle().apply {
            putParcelable(
                PIC_KEY_TIMER,
                Icon.createWithResource(context, R.drawable.ic_timer_notification)
            )
        }

        notification.extras.putString(EXTRA_MIUI_FOCUS_PARAM, rootJson.toString())
        notification.extras.putBundle(EXTRA_MIUI_FOCUS_PICS, picsBundle)
        return notification
    }

    private fun attachHyperIslandExtras(
        context: Context,
        notification: Notification,
        status: TimerStatus,
        remainingMillis: Long,
        elapsedProgressPercent: Int,
        endEpochMillis: Long?,
        palette: LiquidThemePalette
    ): Notification {
        val clockText = formatMillisToClock(remainingMillis)
        val highlightHex = if (status == TimerStatus.FINISHED) "#FF5D8F" else palette.accentHex

        val titleText = when (status) {
            TimerStatus.RUNNING -> "엄똑딱"
            TimerStatus.PAUSED -> "일시정지됨"
            TimerStatus.FINISHED -> "타이머 완료"
            TimerStatus.IDLE -> "엄똑딱"
        }

        val subtitleText = when (status) {
            TimerStatus.RUNNING -> "$clockText 남음"
            TimerStatus.PAUSED -> "$clockText · 일시정지"
            TimerStatus.FINISHED -> "설정한 시간이 종료되었습니다"
            TimerStatus.IDLE -> ""
        }

        val picInfo = JSONObject().apply {
            put("type", 1)
            put("pic", PIC_KEY_TIMER)
        }

        val textInfo = JSONObject().apply {
            put("title", titleText)
            put("content", subtitleText)
            put("colorTitle", "#FFFFFF")
            put("colorContent", "#D6E2FF")
            put("narrowFont", true)
        }

        val imageTextInfoLeft = JSONObject().apply {
            put("type", 1)
            put("picInfo", picInfo)
            put("textInfo", textInfo)
        }

        val bigIslandArea = JSONObject().apply {
            put("imageTextInfoLeft", imageTextInfoLeft)
            if (status == TimerStatus.RUNNING && endEpochMillis != null) {
                put(
                    "sameWidthDigitInfo",
                    JSONObject().apply {
                        put(
                            "timerInfo",
                            JSONObject().apply {
                                put("timerType", -1)
                                put("timerWhen", endEpochMillis)
                                put("timerSystemCurrent", System.currentTimeMillis())
                            }
                        )
                    }
                )
            } else {
                put(
                    "textInfo",
                    JSONObject().apply {
                        put("title", if (status == TimerStatus.FINISHED) "00:00" else clockText)
                        put("highlightColor", highlightHex)
                    }
                )
            }
        }

        val smallIslandArea = JSONObject().apply {
            put("picInfo", picInfo)
            put(
                "combinePicInfo",
                JSONObject().apply {
                    put("picInfo", picInfo)
                    put(
                        "progressInfo",
                        JSONObject().apply {
                            put("progress", elapsedProgressPercent.coerceIn(0, 100))
                            put("colorReach", highlightHex)
                            put("colorUnReach", "#33FFFFFF")
                        }
                    )
                }
            )
        }

        val paramIsland = JSONObject().apply {
            put("islandProperty", 1)
            put("highlightColor", highlightHex)
            put("bigIslandArea", bigIslandArea)
            put("smallIslandArea", smallIslandArea)
        }

        val baseInfo = JSONObject().apply {
            put("type", 2)
            put("title", titleText)
            put("content", subtitleText)
            put("subTitle", clockText)
            put("colorTitle", "#FFFFFF")
            put("colorTitleDark", "#FFFFFF")
            put("colorContent", "#D6E2FF")
            put("colorContentDark", "#D6E2FF")
            put("colorSubTitle", highlightHex)
            put("colorSubTitleDark", highlightHex)
        }

        val paramV2 = JSONObject().apply {
            put("protocol", 1)
            put("business", "timer")
            put("ticker", "엄똑딱 · $clockText")
            put("tickerPic", PIC_KEY_TIMER)
            put("enableFloat", status == TimerStatus.FINISHED)
            put("islandFirstFloat", true)
            put("updatable", true)
            put("baseInfo", baseInfo)
            put("param_island", paramIsland)
        }

        val rootJson = JSONObject().apply {
            put("param_v2", paramV2)
        }

        val picsBundle = Bundle().apply {
            putParcelable(
                PIC_KEY_TIMER,
                Icon.createWithResource(context, R.drawable.ic_timer_notification)
            )
        }

        notification.extras.putString(EXTRA_MIUI_FOCUS_PARAM, rootJson.toString())
        notification.extras.putBundle(EXTRA_MIUI_FOCUS_PICS, picsBundle)
        return notification
    }
}
