package com.liquidglass.timer.model

import dev.glassomui.GlassStyle
import dev.glassomui.GlassomTokens
import java.util.Locale
import kotlin.math.ceil

enum class TimerStatus {
    IDLE,
    RUNNING,
    PAUSED,
    FINISHED
}

enum class VibrationPattern(
    val id: String,
    val displayName: String
) {
    RHYTHM("rhythm", "리듬"),
    HEARTBEAT("heartbeat", "심장박동"),
    CONTINUOUS("continuous", "강한 연속"),
    CUSTOM("custom", "커스텀");

    companion object {
        fun fromId(id: String?): VibrationPattern {
            return entries.firstOrNull { it.id == id } ?: RHYTHM
        }
    }
}

enum class LiquidThemePalette(
    val id: String,
    val displayName: String,
    val accentHex: String,
    val isMinimal: Boolean = false,
    val isLight: Boolean = false
) {
    CRYSTAL_LIGHT("crystal_light", "크리스탈", "#006CD7", isMinimal = false, isLight = true),
    CRYSTAL_DARK("crystal_dark", "다크 글래스", "#94B4D8", isMinimal = false, isLight = false),
    AURORA_CYAN("aurora_cyan", "오로라", "#38F9D7"),
    HYPER_SUNSET("hyper_sunset", "선셋", "#FF7A59"),
    EMERALD_MINT("emerald_mint", "에메랄드", "#34F5A6"),
    SAKURA_ROSE("sakura_rose", "사쿠라", "#FF77C8"),
    SAPPHIRE_ICE("sapphire_ice", "사파이어", "#60A5FA"),
    MINIMAL_DARK("minimal_dark", "모노 블랙", "#FFFFFF", isMinimal = true, isLight = false),
    MINIMAL_LIGHT("minimal_light", "모노 화이트", "#181A20", isMinimal = true, isLight = true);

    companion object {
        fun fromId(id: String?): LiquidThemePalette {
            return entries.firstOrNull { it.id == id } ?: CRYSTAL_LIGHT
        }
    }
}

data class TimerUiState(
    val selectedHours: Int = 0,
    val selectedMinutes: Int = 5,
    val selectedSeconds: Int = 0,
    val totalDurationMillis: Long = 5 * 60_000L,
    val remainingMillis: Long = 5 * 60_000L,
    val status: TimerStatus = TimerStatus.IDLE,
    val vibrationIntensity: Int = 80, // 10..100 (%)
    val vibrationPattern: VibrationPattern = VibrationPattern.RHYTHM,
    val customVibrationTimings: List<Long> = DEFAULT_CUSTOM_TIMINGS,
    val themePalette: LiquidThemePalette = LiquidThemePalette.CRYSTAL_LIGHT,
    val glassStyle: GlassStyle = GlassStyle.Prism,
    val glassOpacity: Int = GlassomTokens.Optics.APP_OPACITY, // 0..100 (%) — GlassomUI 4.0.0 app default 22%
    val rearDisplayEnabled: Boolean = true,
    val wearableBridgeEnabled: Boolean = true,
    val wearableRepeatIntervalSeconds: Int = DEFAULT_WEARABLE_REPEAT_SECONDS, // 0 = once, 5/10/15s repeat
    val isTestingVibration: Boolean = false,
    val expectedEndTimeMillis: Long? = null
) {
    val configuredDurationMillis: Long
        get() = ((selectedHours * 3600L) + (selectedMinutes * 60L) + selectedSeconds) * 1000L

    val canStart: Boolean
        get() = when (status) {
            TimerStatus.IDLE -> configuredDurationMillis > 0L
            TimerStatus.PAUSED -> remainingMillis > 0L
            TimerStatus.RUNNING, TimerStatus.FINISHED -> false
        }

    val progress: Float
        get() = if (totalDurationMillis > 0L) {
            (remainingMillis.toFloat() / totalDurationMillis.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

    val elapsedProgressPercent: Int
        get() = ((1f - progress) * 100f).toInt().coerceIn(0, 100)

    val vibrationStrengthLabel: String
        get() = when {
            vibrationIntensity <= 25 -> "매우 약함 (${vibrationIntensity}%)"
            vibrationIntensity <= 45 -> "약함 (${vibrationIntensity}%)"
            vibrationIntensity <= 70 -> "보통 (${vibrationIntensity}%)"
            vibrationIntensity <= 90 -> "강함 (${vibrationIntensity}%)"
            else -> "최대 (${vibrationIntensity}%)"
        }

    val headerBadgeLabel: String
        get() = "${vibrationPattern.displayName} · ${vibrationIntensity}%"

    companion object {
        const val DEFAULT_WEARABLE_REPEAT_SECONDS = 5
        val WEARABLE_CONTINUOUS_INTERVAL_OPTIONS: List<Int> = listOf(3, 5, 10, 15)
        val WEARABLE_REPEAT_OPTIONS: List<Int> = listOf(0) + WEARABLE_CONTINUOUS_INTERVAL_OPTIONS

        fun normalizeWearableRepeatSeconds(seconds: Int): Int =
            if (seconds in WEARABLE_REPEAT_OPTIONS) seconds else DEFAULT_WEARABLE_REPEAT_SECONDS

        // Default "톡톡 톡 토옥" pattern: alternating [off, on, off, on, ...]
        val DEFAULT_CUSTOM_TIMINGS: List<Long> = listOf(
            0L, 95L, 95L, 95L, 240L, 110L, 220L, 380L
        )
    }
}

fun formatMillisToClock(millis: Long): String {
    val totalSeconds = if (millis <= 0L) 0L else ceil(millis / 1000.0).toLong()
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

fun encodeTimings(timings: List<Long>): String = timings.joinToString(",")

fun decodeTimings(raw: String?): List<Long> {
    if (raw.isNullOrBlank()) return TimerUiState.DEFAULT_CUSTOM_TIMINGS
    val parsed = raw.split(",").mapNotNull { it.trim().toLongOrNull() }
    return if (parsed.size >= 2 && parsed.size % 2 == 0) {
        parsed
    } else {
        TimerUiState.DEFAULT_CUSTOM_TIMINGS
    }
}
