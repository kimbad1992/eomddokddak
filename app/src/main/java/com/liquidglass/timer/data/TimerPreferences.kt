package com.liquidglass.timer.data

import android.content.Context
import com.liquidglass.timer.model.LiquidThemePalette
import com.liquidglass.timer.model.TimerUiState
import com.liquidglass.timer.model.VibrationPattern
import com.liquidglass.timer.model.decodeTimings
import com.liquidglass.timer.model.encodeTimings
import dev.glassomui.GlassStyle

class TimerPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    var vibrationIntensity: Int
        get() = prefs.getInt(KEY_VIBRATION_INTENSITY, 80).coerceIn(10, 100)
        set(value) = prefs.edit().putInt(KEY_VIBRATION_INTENSITY, value.coerceIn(10, 100)).apply()

    var vibrationPattern: VibrationPattern
        get() = VibrationPattern.fromId(prefs.getString(KEY_VIBRATION_PATTERN, null))
        set(value) = prefs.edit().putString(KEY_VIBRATION_PATTERN, value.id).apply()

    var customVibrationTimings: List<Long>
        get() = decodeTimings(prefs.getString(KEY_CUSTOM_VIBRATION_TIMINGS, null))
        set(value) = prefs.edit().putString(KEY_CUSTOM_VIBRATION_TIMINGS, encodeTimings(value)).apply()

    var themePalette: LiquidThemePalette
        get() = LiquidThemePalette.fromId(prefs.getString(KEY_THEME_PALETTE, null))
        set(value) = prefs.edit().putString(KEY_THEME_PALETTE, value.id).apply()

    var glassStyle: GlassStyle
        get() = GlassStyle.entries.firstOrNull { it.name == prefs.getString("glass_style", null) }
            ?: GlassStyle.Prism
        set(value) = prefs.edit().putString("glass_style", value.name).apply()

    private val opacityKey: String
        get() = when (glassStyle) {
            GlassStyle.Prism -> KEY_GLASS_OPACITY
            GlassStyle.Dew -> KEY_DEW_OPACITY
            GlassStyle.Tactile -> KEY_TACTILE_OPACITY
        }

    var glassOpacity: Int
        get() = prefs.getInt(opacityKey, glassStyle.defaultOpacity).coerceIn(0, 100)
        set(value) = prefs.edit().putInt(opacityKey, value.coerceIn(0, 100)).apply()

    var rearDisplayEnabled: Boolean
        get() = prefs.getBoolean(KEY_REAR_DISPLAY_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_REAR_DISPLAY_ENABLED, value).apply()

    var wearableBridgeEnabled: Boolean
        get() = prefs.getBoolean(KEY_WEARABLE_BRIDGE_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_WEARABLE_BRIDGE_ENABLED, value).apply()

    var wearableRepeatIntervalSeconds: Int
        get() = TimerUiState.normalizeWearableRepeatSeconds(
            prefs.getInt(KEY_WEARABLE_REPEAT_INTERVAL_SEC, TimerUiState.DEFAULT_WEARABLE_REPEAT_SECONDS)
        )
        set(value) = prefs.edit()
            .putInt(KEY_WEARABLE_REPEAT_INTERVAL_SEC, TimerUiState.normalizeWearableRepeatSeconds(value))
            .apply()

    var lastHours: Int
        get() = prefs.getInt(KEY_HOURS, 0).coerceIn(0, 23)
        set(value) = prefs.edit().putInt(KEY_HOURS, value.coerceIn(0, 23)).apply()

    var lastMinutes: Int
        get() = prefs.getInt(KEY_MINUTES, 5).coerceIn(0, 59)
        set(value) = prefs.edit().putInt(KEY_MINUTES, value.coerceIn(0, 59)).apply()

    var lastSeconds: Int
        get() = prefs.getInt(KEY_SECONDS, 0).coerceIn(0, 59)
        set(value) = prefs.edit().putInt(KEY_SECONDS, value.coerceIn(0, 59)).apply()

    companion object {
        private const val PREFS_NAME = "liquid_glass_timer_prefs"
        private const val KEY_VIBRATION_INTENSITY = "vibration_intensity"
        private const val KEY_VIBRATION_PATTERN = "vibration_pattern"
        private const val KEY_CUSTOM_VIBRATION_TIMINGS = "custom_vibration_timings"
        private const val KEY_THEME_PALETTE = "theme_palette"
        private const val KEY_GLASS_OPACITY = "glass_opacity"
        private const val KEY_DEW_OPACITY = "dew_opacity"
        private const val KEY_TACTILE_OPACITY = "tactile_opacity"
        private const val KEY_REAR_DISPLAY_ENABLED = "rear_display_enabled"
        private const val KEY_WEARABLE_BRIDGE_ENABLED = "wearable_bridge_enabled"
        private const val KEY_WEARABLE_REPEAT_INTERVAL_SEC = "wearable_repeat_interval_sec"
        private const val KEY_HOURS = "last_hours"
        private const val KEY_MINUTES = "last_minutes"
        private const val KEY_SECONDS = "last_seconds"
    }
}
