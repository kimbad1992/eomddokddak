package com.liquidglass.timer.alarm

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.util.SizeF
import android.util.TypedValue
import dev.glassomui.GlassomPalette
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import com.liquidglass.timer.MainActivity
import com.liquidglass.timer.R
import com.liquidglass.timer.data.TimerPreferences
import com.liquidglass.timer.ui.theme.toGlassomThemeSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.format.TextStyle
import java.util.Locale

class NextAlarmWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        NextAlarmSurfaces.refresh(context) { pending.finish() }
    }
}

object NextAlarmSurfaces {
    const val ACTION_OPEN = "com.liquidglass.timer.OPEN_NEXT_ALARM"
    private const val CHANNEL = "next_alarm"
    private const val NOTICE = 3701
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun prefs(context: Context) =
        context.createDeviceProtectedStorageContext().getSharedPreferences(CHANNEL, Context.MODE_PRIVATE)

    fun enabled(context: Context) = prefs(context).getBoolean("show", true)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("show", enabled).remove("posted").apply()
        refresh(context)
    }

    // Started once by the repository. Coalesce the writes of a single scheduling transaction.
    fun observe(context: Context) {
        scope.launch {
            combine(AlarmRepository.alarms, AlarmRepository.activeRinging.map { it?.alarm?.id }.distinctUntilChanged()) {
                alarms, id -> alarms to id
            }.collectLatest {
                delay(150)
                render(context)
            }
        }
    }

    fun refresh(context: Context, done: () -> Unit = {}) {
        val app = context.applicationContext
        scope.launch {
            try {
                AlarmRepository.initialize(app)
                render(app)
            } finally {
                done()
            }
        }
    }

    @Synchronized
    fun render(context: Context) {
        if (!AlarmRepository.isUserUnlocked(context)) return
        val list = upcomingAlarms(AlarmRepository.alarms.value, System.currentTimeMillis(),
            AlarmRepository.activeRinging.value?.alarm?.id)
        // A disabled launcher or blocked notification channel must never interrupt scheduling.
        runCatching { notification(context, list.firstOrNull()) }
        runCatching {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, NextAlarmWidget::class.java))
            if (ids.isEmpty()) return
            val theme = TimerPreferences(context).themePalette.toGlassomThemeSpec()
            val palette = GlassomPalette.of(theme.darkTheme, theme.brand)
            val ink = palette.ink.toArgb()
            val tint = palette.paper.copy(alpha = if (theme.reduceTransparency) 1f else 0.92f).toArgb()
            fun layout(wide: Boolean, tall: Boolean) = RemoteViews(context.packageName, R.layout.next_alarm_widget).apply {
                val first = list.firstOrNull()
                setColorStateList(R.id.widget_panel, "setBackgroundTintList", ColorStateList.valueOf(tint))
                setTextColor(R.id.widget_date, palette.accent.toArgb())
                if (tall) {
                    setTextViewTextSize(R.id.widget_date, TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTextViewTextSize(R.id.widget_time, TypedValue.COMPLEX_UNIT_SP, 23f)
                }
                setTextColor(R.id.widget_time, ink)
                setTextViewText(R.id.widget_date, when {
                    first == null -> "다음 알람"
                    wide -> first.title + " · " + first.day
                    first.precision != AlarmSchedulePrecision.EXACT -> first.title
                    else -> first.local.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.KOREAN) + " · " + first.title
                })
                setTextViewText(R.id.widget_time, if (first == null) "예약 없음" else first.clock +
                    if (wide && first.name.isNotBlank()) "  " + first.name else "")
                setOnClickPendingIntent(R.id.widget_panel, open(context, first?.alarm?.id))
                listOf(R.id.widget_second, R.id.widget_third).forEachIndexed { index, row ->
                    val item = list.getOrNull(index + 1)
                    if (tall && item != null) {
                        val detail = if (item.kind == AlarmTriggerKind.PRIMARY &&
                            item.precision == AlarmSchedulePrecision.EXACT) item.name else item.title
                        setViewVisibility(row, View.VISIBLE)
                        setTextViewText(row, item.day + "  " + item.clock + "  " + detail)
                        setTextColor(row, ink)
                        setOnClickPendingIntent(row, open(context, item.alarm.id))
                    } else setViewVisibility(row, View.GONE)
                }
            }
            manager.updateAppWidget(ids, RemoteViews(mapOf(
                SizeF(110f, 40f) to layout(false, false),
                SizeF(220f, 40f) to layout(true, false),
                SizeF(220f, 134f) to layout(true, true)
            )))
        }
    }

    private fun open(context: Context, id: Long?): PendingIntent =
        PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN
            data = Uri.parse("eomttokddak://alarms/" + (id ?: 0L))
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun notification(context: Context, next: UpcomingAlarm?) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val settings = prefs(context)
        if (next == null || !enabled(context)) {
            manager.cancel(NOTICE)
            settings.edit().remove("posted").apply()
            return
        }
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        if (manager.getNotificationChannel(CHANNEL) == null) manager.createNotificationChannel(NotificationChannel(CHANNEL, "다음 알람", NotificationManager.IMPORTANCE_LOW).apply {
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        })
        if (!manager.areNotificationsEnabled() || manager.getNotificationChannel(CHANNEL).importance == 0) return
        val weekday = next.local.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.KOREAN)
        val title = next.title + " · " + weekday + " " + next.clock
        val detail = listOf(next.day, next.name).filter { it.isNotBlank() }.joinToString(" · ")
        // Respect a dismissal until this booking changes. Do not store the label here.
        val key = listOf(next.alarm.id, next.at, title.hashCode(), detail.hashCode(),
            android.provider.Settings.Global.getInt(context.contentResolver, "boot_count", 0)).joinToString("/")
        if (settings.getString("posted", null) == key) return
        val notice = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_timer_notification).setContentTitle(title).setContentText(detail)
            .setShowWhen(false).setSilent(true).setOnlyAlertOnce(true).setLocalOnly(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(open(context, next.alarm.id)).build()
        manager.notify(NOTICE, notice)
        settings.edit().putString("posted", key).apply()
    }
}
