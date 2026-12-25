package com.liquidglass.timer.data

import android.content.Context
import android.os.UserManager
import com.liquidglass.timer.model.LiquidThemePalette
import com.liquidglass.timer.model.TimerStatus
import com.liquidglass.timer.model.TimerUiState
import com.liquidglass.timer.model.VibrationPattern
import dev.glassomui.GlassStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Process-wide singleton holding the single source of truth for timer state across
 * the main screen, Xiaomi rear display, and Foreground Service / Hyper Island.
 */
object TimerRepository {
    private val _state = MutableStateFlow(TimerUiState())
    val state: StateFlow<TimerUiState> = _state.asStateFlow()

    @Volatile
    private var prefs: TimerPreferences? = null

    fun initialize(context: Context) {
        if (prefs != null) return
        val unlocked = runCatching {
            context.applicationContext.getSystemService(UserManager::class.java)?.isUserUnlocked != false
        }.getOrDefault(true)
        if (!unlocked) return
        val loaded = runCatching { TimerPreferences(context) }.getOrNull() ?: return
        prefs = loaded
        val initialDuration = ((loaded.lastHours * 3600L) +
            (loaded.lastMinutes * 60L) +
            loaded.lastSeconds) * 1000L

        _state.update { current ->
            if (current.status == TimerStatus.IDLE) {
                current.copy(
                    selectedHours = loaded.lastHours,
                    selectedMinutes = loaded.lastMinutes,
                    selectedSeconds = loaded.lastSeconds,
                    totalDurationMillis = initialDuration,
                    remainingMillis = initialDuration,
                    vibrationIntensity = loaded.vibrationIntensity,
                    vibrationPattern = loaded.vibrationPattern,
                    customVibrationTimings = loaded.customVibrationTimings,
                    themePalette = loaded.themePalette,
                    glassStyle = loaded.glassStyle,
                    glassOpacity = loaded.glassOpacity,
                    rearDisplayEnabled = loaded.rearDisplayEnabled,
                    wearableBridgeEnabled = loaded.wearableBridgeEnabled,
                    wearableRepeatIntervalSeconds = loaded.wearableRepeatIntervalSeconds
                )
            } else {
                current.copy(
                    vibrationIntensity = loaded.vibrationIntensity,
                    vibrationPattern = loaded.vibrationPattern,
                    customVibrationTimings = loaded.customVibrationTimings,
                    themePalette = loaded.themePalette,
                    glassStyle = loaded.glassStyle,
                    glassOpacity = loaded.glassOpacity,
                    rearDisplayEnabled = loaded.rearDisplayEnabled,
                    wearableBridgeEnabled = loaded.wearableBridgeEnabled,
                    wearableRepeatIntervalSeconds = loaded.wearableRepeatIntervalSeconds
                )
            }
        }
    }

    fun updateDuration(hours: Int, minutes: Int, seconds: Int) {
        val h = hours.coerceIn(0, 23)
        val m = minutes.coerceIn(0, 59)
        val s = seconds.coerceIn(0, 59)
        prefs?.let {
            it.lastHours = h
            it.lastMinutes = m
            it.lastSeconds = s
        }
        val durationMillis = ((h * 3600L) + (m * 60L) + s) * 1000L
        _state.update { current ->
            if (current.status == TimerStatus.IDLE) {
                current.copy(
                    selectedHours = h,
                    selectedMinutes = m,
                    selectedSeconds = s,
                    totalDurationMillis = durationMillis,
                    remainingMillis = durationMillis,
                    expectedEndTimeMillis = null
                )
            } else {
                current
            }
        }
    }

    fun setVibrationIntensity(intensityPercent: Int) {
        val clamped = intensityPercent.coerceIn(10, 100)
        prefs?.vibrationIntensity = clamped
        _state.update { it.copy(vibrationIntensity = clamped) }
    }

    fun setVibrationPattern(pattern: VibrationPattern) {
        prefs?.vibrationPattern = pattern
        _state.update { it.copy(vibrationPattern = pattern) }
    }

    fun setCustomVibrationTimings(timings: List<Long>) {
        if (timings.size < 2 || timings.size % 2 != 0) return
        prefs?.customVibrationTimings = timings
        prefs?.vibrationPattern = VibrationPattern.CUSTOM
        _state.update {
            it.copy(
                customVibrationTimings = timings,
                vibrationPattern = VibrationPattern.CUSTOM
            )
        }
    }

    fun setThemePalette(palette: LiquidThemePalette) {
        prefs?.themePalette = palette
        _state.update { it.copy(themePalette = palette) }
    }

    fun setGlassStyle(style: GlassStyle) {
        val settings = prefs ?: return
        settings.glassStyle = style
        val opacity = settings.glassOpacity
        _state.update { it.copy(glassStyle = style, glassOpacity = opacity) }
    }

    fun setGlassOpacity(opacityPercent: Int) {
        val clamped = opacityPercent.coerceIn(0, 100)
        prefs?.glassOpacity = clamped
        _state.update { it.copy(glassOpacity = clamped) }
    }

    fun setRearDisplayEnabled(enabled: Boolean) {
        prefs?.rearDisplayEnabled = enabled
        _state.update { it.copy(rearDisplayEnabled = enabled) }
    }

    fun setWearableBridgeEnabled(enabled: Boolean) {
        prefs?.wearableBridgeEnabled = enabled
        _state.update { it.copy(wearableBridgeEnabled = enabled) }
    }

    fun setWearableRepeatIntervalSeconds(seconds: Int) {
        val normalized = TimerUiState.normalizeWearableRepeatSeconds(seconds)
        prefs?.wearableRepeatIntervalSeconds = normalized
        _state.update { it.copy(wearableRepeatIntervalSeconds = normalized) }
    }

    fun setTestingVibration(testing: Boolean) {
        _state.update { it.copy(isTestingVibration = testing) }
    }

    fun markRunning(totalMillis: Long, remainingMillis: Long, expectedEndEpochMillis: Long) {
        _state.update {
            it.copy(
                totalDurationMillis = totalMillis,
                remainingMillis = remainingMillis,
                status = TimerStatus.RUNNING,
                expectedEndTimeMillis = expectedEndEpochMillis
            )
        }
    }

    fun updateRemaining(remainingMillis: Long, expectedEndEpochMillis: Long) {
        _state.update {
            it.copy(
                remainingMillis = remainingMillis.coerceAtLeast(0L),
                expectedEndTimeMillis = expectedEndEpochMillis
            )
        }
    }

    fun markPaused(remainingMillis: Long) {
        _state.update {
            it.copy(
                remainingMillis = remainingMillis.coerceAtLeast(0L),
                status = TimerStatus.PAUSED,
                expectedEndTimeMillis = null
            )
        }
    }

    fun markFinished() {
        _state.update {
            it.copy(
                remainingMillis = 0L,
                status = TimerStatus.FINISHED,
                expectedEndTimeMillis = null
            )
        }
    }

    fun markIdle() {
        _state.update { current ->
            val configured = current.configuredDurationMillis
            current.copy(
                totalDurationMillis = configured,
                remainingMillis = configured,
                status = TimerStatus.IDLE,
                expectedEndTimeMillis = null
            )
        }
    }
}
