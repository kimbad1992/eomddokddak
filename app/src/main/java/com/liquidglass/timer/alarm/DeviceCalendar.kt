package com.liquidglass.timer.alarm

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Instances
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** UI-only data. The scheduler never queries calendars or stores events. */
object DeviceCalendar {
    fun allowed(context: Context) =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun sources(context: Context): Map<Long, String> = buildMap {
        context.contentResolver.query(Calendars.CONTENT_URI,
            arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME),
            Calendars.VISIBLE + "=1", null, Calendars.CALENDAR_DISPLAY_NAME)?.use { rows ->
            while (rows.moveToNext()) put(rows.getLong(0), rows.getString(1) ?: "기기 캘린더")
        }
    }

    fun events(context: Context, month: YearMonth, ids: Set<Long>): Map<LocalDate, List<String>> {
        if (ids.isEmpty()) return emptyMap()
        val zone = ZoneId.systemDefault()
        val uri = Instances.CONTENT_URI.buildUpon().apply {
            // Pad both ends for all-day events regardless of the device offset.
            ContentUris.appendId(this, month.atDay(1).minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
            ContentUris.appendId(this, month.plusMonths(1).atDay(2).atStartOfDay(zone).toInstant().toEpochMilli())
        }.build()
        val titles = mutableMapOf<LocalDate, MutableList<String>>()
        context.contentResolver.query(uri,
            arrayOf(Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.TITLE),
            Instances.VISIBLE + "=1 AND " + Instances.CALENDAR_ID + " IN (" + ids.joinToString(",") { "?" } + ")",
            ids.map { it.toString() }.toTypedArray(), Instances.BEGIN)?.use { rows ->
            while (rows.moveToNext()) {
                val days = calendarEventDays(month, rows.getLong(0), rows.getLong(1), rows.getInt(2) == 1, zone)
                for (date in days) titles.getOrPut(date) { mutableListOf() }.add(rows.getString(3) ?: "일정")
            }
        }
        return titles
    }
}
