package com.liquidglass.timer.alarm

import android.content.Context
import java.io.File

/**
 * Persistent storage for AlarmLogEntry records + private wake-up photo file lifecycle.
 */
class AlarmLogStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadAll(): List<AlarmLogEntry> {
        return AlarmLogCodec.decode(prefs.getString(KEY_LOGS, null))
            .sortedByDescending { it.dismissedTimeMillis }
    }

    fun saveAll(logs: List<AlarmLogEntry>) {
        val capped = logs
            .sortedByDescending { it.dismissedTimeMillis }
            .take(MAX_STORED_LOGS)
        prefs.edit().putString(KEY_LOGS, AlarmLogCodec.encode(capped)).apply()
        pruneOrphanPhotos(capped)
    }

    fun nextLogId(): Long {
        val now = System.currentTimeMillis()
        val prev = prefs.getLong(KEY_LAST_LOG_ID, 0L)
        val next = if (now > prev) now else prev + 1L
        prefs.edit().putLong(KEY_LAST_LOG_ID, next).apply()
        return next
    }

    fun loadLastReadLogId(): Long = prefs.getLong(KEY_LAST_READ_LOG_ID, 0L)

    fun saveLastReadLogId(logId: Long) {
        prefs.edit().putLong(KEY_LAST_READ_LOG_ID, logId).apply()
    }

    fun photoFileFor(logId: Long): File {
        val dir = File(appContext.filesDir, PHOTO_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "wake_${logId}.jpg")
    }

    fun deletePhotoIfPresent(photoPath: String?) {
        if (photoPath.isNullOrBlank()) return
        runCatching {
            val file = File(photoPath)
            if (file.exists()) file.delete()
        }
    }

    private fun pruneOrphanPhotos(activeLogs: List<AlarmLogEntry>) {
        val keepPaths = activeLogs.mapNotNull { it.photoPath }.toSet()
        runCatching {
            val dir = File(appContext.filesDir, PHOTO_DIR_NAME)
            if (!dir.exists()) return
            dir.listFiles()?.forEach { file ->
                if (file.isFile && file.absolutePath !in keepPaths) {
                    file.delete()
                }
            }
        }
    }

    companion object {
        private const val PREFS_NAME = "eomddokddak_alarm_logs_prefs"
        private const val KEY_LOGS = "alarm_logs_v1"
        private const val KEY_LAST_LOG_ID = "last_log_id"
        private const val KEY_LAST_READ_LOG_ID = "last_read_log_id"
        private const val PHOTO_DIR_NAME = "alarm_logs"
        private const val MAX_STORED_LOGS = 100
    }
}
