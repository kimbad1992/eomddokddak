package com.liquidglass.timer.alert

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.liquidglass.timer.model.TimerUiState
import com.liquidglass.timer.model.VibrationPattern
import kotlin.math.roundToInt

/**
 * Vibration-only haptic alarm controller tuned for Xiaomi's X-axis linear motor,
 * supporting amplitude scaling (10% - 100%), built-in patterns, live touch-hold
 * custom recording, and custom waveform playback.
 */
class AlertController(context: Context) {
    private val appContext = context.applicationContext

    private val vibrator: Vibrator? by lazy {
        val manager = appContext.getSystemService(VibratorManager::class.java)
        manager?.defaultVibrator
    }

    @Synchronized
    fun startAlarmVibration(
        intensityPercent: Int,
        pattern: VibrationPattern,
        customTimings: List<Long> = TimerUiState.DEFAULT_CUSTOM_TIMINGS
    ) {
        stopAll()
        vibrateWaveform(
            looping = true,
            intensityPercent = intensityPercent,
            pattern = pattern,
            customTimings = customTimings
        )
    }

    @Synchronized
    fun playPreview(
        intensityPercent: Int,
        pattern: VibrationPattern,
        customTimings: List<Long> = TimerUiState.DEFAULT_CUSTOM_TIMINGS
    ) {
        stopAll()
        vibrateWaveform(
            looping = false,
            intensityPercent = intensityPercent,
            pattern = pattern,
            customTimings = customTimings
        )
    }

    /**
     * Plays a continuous live vibration while the user holds down on the
     * Touch Vibration Customizer pad; release calls [stopAll].
     */
    @Synchronized
    fun startLiveTouchHold(intensityPercent: Int) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        val amplitude = percentToAmplitude(intensityPercent)
        val effect = if (v.hasAmplitudeControl()) {
            VibrationEffect.createOneShot(5_000L, amplitude)
        } else {
            VibrationEffect.createOneShot(5_000L, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        vibrateWithAlarmAttributes(v, effect)
    }

    @Synchronized
    fun playStrengthSample(intensityPercent: Int) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return

        val amplitude = percentToAmplitude(intensityPercent)
        val effect = if (v.hasAmplitudeControl()) {
            VibrationEffect.createOneShot(65L, amplitude)
        } else {
            val scaledDuration = (25L + (intensityPercent * 0.7f)).roundToInt().toLong()
            VibrationEffect.createOneShot(scaledDuration, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        vibrateWithAlarmAttributes(v, effect)
    }

    @Synchronized
    fun stopAll() {
        try {
            vibrator?.cancel()
        } catch (_: Exception) {
        }
    }

    private fun vibrateWaveform(
        looping: Boolean,
        intensityPercent: Int,
        pattern: VibrationPattern,
        customTimings: List<Long>
    ) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return

        val peak = percentToAmplitude(intensityPercent)
        val soft = (peak * 0.72f).roundToInt().coerceIn(20, 255)
        val repeatIndex = if (looping) 0 else -1

        val (timings, amplitudes) = when (pattern) {
            VibrationPattern.RHYTHM -> {
                if (looping) {
                    longArrayOf(0L, 260L, 120L, 260L, 120L, 480L, 500L) to
                        intArrayOf(0, soft, 0, soft, 0, peak, 0)
                } else {
                    longArrayOf(0L, 190L, 95L, 280L) to
                        intArrayOf(0, soft, 0, peak)
                }
            }
            VibrationPattern.HEARTBEAT -> {
                if (looping) {
                    longArrayOf(0L, 130L, 90L, 210L, 520L) to
                        intArrayOf(0, soft, 0, peak, 0)
                } else {
                    longArrayOf(0L, 130L, 90L, 210L, 220L, 130L, 90L, 210L) to
                        intArrayOf(0, soft, 0, peak, 0, soft, 0, peak)
                }
            }
            VibrationPattern.CONTINUOUS -> {
                if (looping) {
                    longArrayOf(0L, 700L, 180L) to
                        intArrayOf(0, peak, 0)
                } else {
                    longArrayOf(0L, 650L) to
                        intArrayOf(0, peak)
                }
            }
            VibrationPattern.CUSTOM -> buildCustomWaveform(customTimings, peak, looping)
        }

        val effect = if (v.hasAmplitudeControl()) {
            VibrationEffect.createWaveform(timings, amplitudes, repeatIndex)
        } else {
            VibrationEffect.createWaveform(timings, repeatIndex)
        }

        vibrateWithAlarmAttributes(v, effect)
    }

    private fun vibrateWithAlarmAttributes(v: Vibrator, effect: VibrationEffect) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val attrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_ALARM)
                    .build()
                v.vibrate(effect, attrs)
            } else {
                @Suppress("DEPRECATION")
                val audioAttrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                @Suppress("DEPRECATION")
                v.vibrate(effect, audioAttrs)
            }
        } catch (_: Exception) {
        }
    }

    companion object {
        fun percentToAmplitude(intensityPercent: Int): Int {
            val clamped = intensityPercent.coerceIn(10, 100)
            return ((clamped / 100f) * 255f).roundToInt().coerceIn(26, 255)
        }

        /**
         * Converts alternating [off, on, off, on, ...] custom timings into valid
         * Android waveform timing & amplitude arrays. When looping, appends a 480ms
         * breathing gap before repeating.
         */
        fun buildCustomWaveform(
            rawTimings: List<Long>,
            amplitude: Int,
            looping: Boolean
        ): Pair<LongArray, IntArray> {
            val safe = if (rawTimings.size >= 2 && rawTimings.size % 2 == 0) {
                rawTimings
            } else {
                TimerUiState.DEFAULT_CUSTOM_TIMINGS
            }

            val finalTimings = if (looping) {
                // Append trailing pause (even index = off) before wrapping to index 0
                val list = safe.toMutableList()
                list.add(480L)
                list.toLongArray()
            } else {
                safe.toLongArray()
            }

            val amplitudes = IntArray(finalTimings.size) { index ->
                if (index % 2 == 1) amplitude else 0
            }
            return finalTimings to amplitudes
        }
    }
}
