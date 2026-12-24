package com.liquidglass.timer.alarm

import android.content.Context
import android.content.Intent
import android.content.res.AssetFileDescriptor
import android.media.MediaMetadataRetriever
import android.media.RingtoneManager
import android.net.Uri
import android.provider.OpenableColumns
import com.liquidglass.timer.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

enum class BuiltInAlarmSound(
    val uriString: String,
    val displayName: String,
    val rawResId: Int
) {
    HORN_WAKEUP(
        uriString = "builtin://alarm_1",
        displayName = "기상 나팔",
        rawResId = R.raw.alarm_builtin_1
    ),
    ROOSTER_WAKEUP(
        uriString = "builtin://alarm_2",
        displayName = "꼬끼오 기상",
        rawResId = R.raw.alarm_builtin_2
    );

    companion object {
        fun fromUri(uriString: String?): BuiltInAlarmSound? {
            if (uriString.isNullOrBlank()) return null
            return entries.firstOrNull { it.uriString == uriString }
        }
    }
}

data class ImportedAlarmAudio(
    val uriString: String,
    val displayTitle: String,
    val durationMs: Long
)

/**
 * Pure-Kotlin audio formatting and A-B clip range math (unit-tested on JVM).
 */
object AlarmAudioUtils {

    const val MIN_CLIP_DURATION_MS = 1_000L

    private val AUDIO_EXTENSIONS = setOf(
        "mp3", "m4a", "flac", "wav", "ogg", "aac", "opus", "amr", "wma", "3gp", "mp4", "mkv"
    )

    fun cleanAudioDisplayName(rawName: String?): String {
        val trimmed = rawName?.trim().orEmpty()
        if (trimmed.isBlank()) return "내 음악"
        val dotIndex = trimmed.lastIndexOf('.')
        val stripped = if (dotIndex > 0) {
            val ext = trimmed.substring(dotIndex + 1).lowercase(Locale.US)
            if (ext in AUDIO_EXTENSIONS) trimmed.substring(0, dotIndex) else trimmed
        } else {
            trimmed
        }
        return stripped.trim().ifBlank { "내 음악" }
    }

    fun formatMediaTime(ms: Long): String {
        val safeSec = (ms.coerceAtLeast(0L) / 1_000L)
        val minutes = safeSec / 60L
        val seconds = safeSec % 60L
        return String.format(Locale.US, "%d:%02d", minutes, seconds)
    }

    /**
     * Clamps [startMs, endMs] inside [0, totalDurationMs] with at least 1 second span
     * when totalDurationMs >= 1000ms. endMs <= 0L means "until the end of the track".
     */
    fun clampClipRange(
        startMs: Long,
        endMs: Long,
        totalDurationMs: Long
    ): Pair<Long, Long> {
        if (totalDurationMs <= 0L) return 0L to 0L
        if (totalDurationMs <= MIN_CLIP_DURATION_MS) return 0L to totalDurationMs

        val maxStart = (totalDurationMs - MIN_CLIP_DURATION_MS).coerceAtLeast(0L)
        val clampedStart = startMs.coerceIn(0L, maxStart)
        val rawEnd = if (endMs <= 0L || endMs > totalDurationMs) totalDurationMs else endMs
        val clampedEnd = rawEnd.coerceIn(
            (clampedStart + MIN_CLIP_DURATION_MS).coerceAtMost(totalDurationMs),
            totalDurationMs
        )
        return clampedStart to clampedEnd
    }

    fun isClipTrimmed(
        startMs: Long,
        endMs: Long,
        totalDurationMs: Long
    ): Boolean {
        if (totalDurationMs <= MIN_CLIP_DURATION_MS) return false
        val (s, e) = clampClipRange(startMs, endMs, totalDurationMs)
        return s > 200L || (e > 0L && e < totalDurationMs - 200L)
    }
}

/**
 * Handles importing local audio files into app-private storage (surviving reboots and
 * HyperOS background restrictions without requiring storage permissions), resolving
 * built-in raw resources, and reading media durations for the A-B loop picker.
 */
object AlarmMediaHelper {

    private const val MEDIA_DIR_NAME = "alarm_media"
    private const val MAX_LOCAL_COPY_BYTES = 40L * 1024L * 1024L // 40 MB

    fun isCustomLocalMedia(uriString: String?): Boolean {
        if (uriString.isNullOrBlank()) return false
        if (BuiltInAlarmSound.fromUri(uriString) != null) return false
        return uriString.startsWith("file:") || uriString.contains("document") || uriString.contains("external")
    }

    fun openBuiltInAssetFd(context: Context, uriString: String?): AssetFileDescriptor? {
        val builtIn = BuiltInAlarmSound.fromUri(uriString) ?: return null
        return runCatching { context.resources.openRawResourceFd(builtIn.rawResId) }.getOrNull()
    }

    suspend fun importAudioFromUri(
        context: Context,
        sourceUri: Uri
    ): Result<ImportedAlarmAudio> = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val resolver = appContext.contentResolver

        // Try taking persistable permission in case we fall back to content:// for huge files
        runCatching {
            resolver.takePersistableUriPermission(
                sourceUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }

        val (rawFileName, reportedSize) = queryDisplayNameAndSize(appContext, sourceUri)
        val safeExt = extractExtension(rawFileName, resolver.getType(sourceUri))

        // Copy up to 40 MB into internal filesDir so 6 AM alarms never lose URI read grants
        val finalUriString = if (reportedSize in 1L..MAX_LOCAL_COPY_BYTES || reportedSize <= 0L) {
            copyToInternalStorage(appContext, sourceUri, safeExt)
                ?: sourceUri.toString()
        } else {
            sourceUri.toString()
        }

        val durationMs = resolveDurationMs(appContext, finalUriString)
        val fallbackMetaTitle = if (rawFileName.isNullOrBlank()) {
            resolveEmbeddedTitle(appContext, finalUriString)
        } else {
            null
        }
        val cleanTitle = AlarmAudioUtils.cleanAudioDisplayName(rawFileName ?: fallbackMetaTitle)

        if (durationMs <= 0L && !canOpenDataSource(appContext, finalUriString)) {
            return@withContext Result.failure(IllegalStateException("재생할 수 없는 오디오 파일입니다."))
        }

        Result.success(
            ImportedAlarmAudio(
                uriString = finalUriString,
                displayTitle = cleanTitle,
                durationMs = durationMs
            )
        )
    }

    suspend fun resolveDurationMsAsync(context: Context, uriString: String?): Long =
        withContext(Dispatchers.IO) {
            resolveDurationMs(context, uriString)
        }

    fun resolveDurationMs(context: Context, uriString: String?): Long {
        val appContext = context.applicationContext
        val retriever = MediaMetadataRetriever()
        return try {
            val builtIn = BuiltInAlarmSound.fromUri(uriString)
            if (builtIn != null) {
                appContext.resources.openRawResourceFd(builtIn.rawResId).use { afd ->
                    retriever.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                }
            } else {
                val targetUri = if (!uriString.isNullOrBlank()) {
                    Uri.parse(uriString)
                } else {
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                } ?: return 0L

                if (targetUri.scheme == "file" && !targetUri.path.isNullOrBlank()) {
                    retriever.setDataSource(targetUri.path)
                } else {
                    retriever.setDataSource(appContext, targetUri)
                }
            }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun pruneUnusedMediaFiles(context: Context, referencedUris: Set<String>) {
        val dir = File(context.applicationContext.filesDir, MEDIA_DIR_NAME)
        if (!dir.exists() || !dir.isDirectory) return
        dir.listFiles()?.forEach { file ->
            val fileUri = Uri.fromFile(file).toString()
            if (fileUri !in referencedUris) {
                runCatching { file.delete() }
            }
        }
    }

    private fun copyToInternalStorage(
        context: Context,
        sourceUri: Uri,
        ext: String
    ): String? {
        val dir = File(context.filesDir, MEDIA_DIR_NAME).apply { mkdirs() }
        val destFile = File(dir, "alarm_${System.currentTimeMillis()}.$ext")
        return try {
            var copiedBytes = 0L
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        copiedBytes += read
                        if (copiedBytes > MAX_LOCAL_COPY_BYTES) {
                            destFile.delete()
                            return null
                        }
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            } ?: return null

            if (copiedBytes <= 0L) {
                destFile.delete()
                null
            } else {
                Uri.fromFile(destFile).toString()
            }
        } catch (_: Exception) {
            destFile.delete()
            null
        }
    }

    private fun queryDisplayNameAndSize(context: Context, uri: Uri): Pair<String?, Long> {
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                    val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else -1L
                    name to size
                } else {
                    null to -1L
                }
            } ?: (null to -1L)
        } catch (_: Exception) {
            null to -1L
        }
    }

    private fun resolveEmbeddedTitle(context: Context, uriString: String): String? {
        val retriever = MediaMetadataRetriever()
        return try {
            val uri = Uri.parse(uriString)
            if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun canOpenDataSource(context: Context, uriString: String): Boolean {
        return try {
            val uri = Uri.parse(uriString)
            if (uri.scheme == "file") {
                val path = uri.path
                !path.isNullOrBlank() && File(path).exists() && File(path).length() > 0L
            } else {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun extractExtension(fileName: String?, mimeType: String?): String {
        val fromName = fileName?.substringAfterLast('.', "")
            ?.lowercase(Locale.US)
            ?.filter { it.isLetterOrDigit() }
            ?.takeIf { it.length in 2..5 }
        if (fromName != null) return fromName

        return when (mimeType?.lowercase(Locale.US)) {
            "audio/mpeg" -> "mp3"
            "audio/mp4", "audio/x-m4a", "audio/aac" -> "m4a"
            "audio/flac", "audio/x-flac" -> "flac"
            "audio/wav", "audio/x-wav" -> "wav"
            "audio/ogg", "application/ogg" -> "ogg"
            else -> "audio"
        }
    }
}
