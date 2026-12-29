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
import kotlin.math.pow
import kotlin.math.roundToInt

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
    ),
    TTORI_WAKEUP(
        uriString = "builtin://alarm_3",
        displayName = "또리",
        rawResId = R.raw.alarm_builtin_3
    ),
    COOKIE_SONG(
        uriString = "builtin://alarm_4",
        displayName = "쿠키송",
        rawResId = R.raw.alarm_builtin_4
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
    const val MAX_BOOST_MILLIBELS = 1_500 // +15.0 dB via Android LoudnessEnhancer

    private val AUDIO_EXTENSIONS = setOf(
        "mp3", "m4a", "flac", "wav", "ogg", "aac", "opus", "amr", "wma", "3gp", "mp4", "mkv"
    )

    fun clampSoundVolumePercent(percent: Int): Int {
        return percent.coerceIn(
            AlarmItem.MIN_SOUND_VOLUME_PERCENT,
            AlarmItem.MAX_SOUND_VOLUME_PERCENT
        )
    }

    fun isVolumeBoosted(percent: Int): Boolean {
        return clampSoundVolumePercent(percent) > AlarmItem.DEFAULT_SOUND_VOLUME_PERCENT
    }

    /**
     * Converts 10%..200% into MediaPlayer linear gain (0.04..1.0).
     * 10%..100% uses a smooth perceptual curve; >100% holds player gain at 1.0
     * and applies digital loudness boost via [computeBoostMillibels].
     */
    fun computePlayerLinearGain(percent: Int): Float {
        val clamped = clampSoundVolumePercent(percent)
        if (clamped >= AlarmItem.DEFAULT_SOUND_VOLUME_PERCENT) return 1.0f
        val normalized = clamped / 100f
        return normalized.pow(1.45f).coerceIn(0.04f, 1.0f)
    }

    /**
     * Converts 101%..200% into Android LoudnessEnhancer target gain in millibels
     * (0 mB at <=100%, up to +1500 mB / +15.0 dB at 200%).
     */
    fun computeBoostMillibels(percent: Int): Int {
        val clamped = clampSoundVolumePercent(percent)
        if (clamped <= AlarmItem.DEFAULT_SOUND_VOLUME_PERCENT) return 0
        val boostRatio = (clamped - AlarmItem.DEFAULT_SOUND_VOLUME_PERCENT) /
            (AlarmItem.MAX_SOUND_VOLUME_PERCENT - AlarmItem.DEFAULT_SOUND_VOLUME_PERCENT).toFloat()
        return (boostRatio * MAX_BOOST_MILLIBELS).roundToInt().coerceIn(0, MAX_BOOST_MILLIBELS)
    }

    /** Formats boost decibels for compact UI captions (e.g. "+7.5 dB", "+15 dB"). */
    fun formatBoostDecibels(percent: Int): String {
        val mb = computeBoostMillibels(percent)
        if (mb <= 0) return "0 dB"
        val tenths = (mb / 10.0).roundToInt() // 10 mB = 0.1 dB
        return if (tenths % 10 == 0) {
            "+${tenths / 10} dB"
        } else {
            String.format(Locale.US, "+%.1f dB", tenths / 10.0)
        }
    }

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
 * Pure-Kotlin manager for the reusable saved alarm sound list (deduplicated, MRU-ordered,
 * and auto-seeded from existing alarms' custom sounds).
 */
object SavedAlarmSoundLibrary {

    const val MAX_SAVED_SOUNDS = 12

    fun isReusableCustomSound(uriString: String?): Boolean {
        if (uriString.isNullOrBlank()) return false
        if (AlarmRandomSound.isRandomUri(uriString)) return false
        return BuiltInAlarmSound.fromUri(uriString) == null
    }

    fun record(
        existing: List<SavedAlarmSound>,
        uriString: String?,
        title: String,
        nowMillis: Long = System.currentTimeMillis()
    ): List<SavedAlarmSound> {
        if (!isReusableCustomSound(uriString)) return existing
        val normalizedUri = uriString!!.trim()
        val cleanTitle = title.trim().ifBlank { "내 알람음" }
        val updated = SavedAlarmSound(
            uriString = normalizedUri,
            title = cleanTitle,
            addedAtMillis = nowMillis
        )
        return (listOf(updated) + existing.filterNot { it.uriString == normalizedUri })
            .take(MAX_SAVED_SOUNDS)
    }

    fun remove(existing: List<SavedAlarmSound>, uriString: String): List<SavedAlarmSound> {
        return existing.filterNot { it.uriString == uriString }
    }

    /**
     * Merges any custom sounds already attached to existing alarms into [existing]
     * without duplicating URIs or reordering already-saved entries.
     */
    fun seedFromAlarms(
        existing: List<SavedAlarmSound>,
        alarms: List<AlarmItem>
    ): List<SavedAlarmSound> {
        val seen = existing.mapTo(LinkedHashSet()) { it.uriString }
        val result = existing.toMutableList()
        for (alarm in alarms) {
            val uri = alarm.soundUri?.trim()
            if (!isReusableCustomSound(uri) || uri == null) continue
            if (seen.add(uri)) {
                result.add(
                    SavedAlarmSound(
                        uriString = uri,
                        title = alarm.soundTitle.trim().ifBlank { "내 알람음" },
                        addedAtMillis = 0L
                    )
                )
            }
            if (result.size >= MAX_SAVED_SOUNDS) break
        }
        return result.take(MAX_SAVED_SOUNDS)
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
        if (AlarmRandomSound.isRandomUri(uriString)) return false
        if (BuiltInAlarmSound.fromUri(uriString) != null) return false
        return uriString.startsWith("file:") || uriString.contains("document") || uriString.contains("external")
    }

    /** Returns false only when a local file:// copy no longer exists on disk. */
    fun isLocalFilePresentIfFileUri(uriString: String?): Boolean {
        if (uriString.isNullOrBlank()) return false
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return false
        if (uri.scheme != "file") return true
        val path = uri.path ?: return false
        val file = File(path)
        return file.exists() && file.length() > 0L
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
