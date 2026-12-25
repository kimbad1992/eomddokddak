package com.liquidglass.timer.model

import com.liquidglass.timer.alert.AlertController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerStateTest {

    @Test
    fun configuredDurationMillis_calculatesHoursMinutesSeconds() {
        val state = TimerUiState(selectedHours = 1, selectedMinutes = 2, selectedSeconds = 30)
        assertEquals(3_750_000L, state.configuredDurationMillis)
        assertTrue(state.canStart)
    }

    @Test
    fun canStart_isFalseWhenDurationIsZeroInIdle() {
        val state = TimerUiState(selectedHours = 0, selectedMinutes = 0, selectedSeconds = 0)
        assertFalse(state.canStart)
    }

    @Test
    fun vibrationStrengthLabel_reflectsIntensityBuckets() {
        assertEquals("매우 약함 (20%)", TimerUiState(vibrationIntensity = 20).vibrationStrengthLabel)
        assertEquals("보통 (60%)", TimerUiState(vibrationIntensity = 60).vibrationStrengthLabel)
        assertEquals("강함 (80%)", TimerUiState(vibrationIntensity = 80).vibrationStrengthLabel)
        assertEquals("최대 (100%)", TimerUiState(vibrationIntensity = 100).vibrationStrengthLabel)
    }

    @Test
    fun vibrationPattern_fromIdFallsBackToRhythm() {
        assertEquals(VibrationPattern.HEARTBEAT, VibrationPattern.fromId("heartbeat"))
        assertEquals(VibrationPattern.CONTINUOUS, VibrationPattern.fromId("continuous"))
        assertEquals(VibrationPattern.CUSTOM, VibrationPattern.fromId("custom"))
        assertEquals(VibrationPattern.RHYTHM, VibrationPattern.fromId("unknown"))
        assertEquals(VibrationPattern.RHYTHM, VibrationPattern.fromId(null))
    }

    @Test
    fun customTimings_encodeDecodeAndBuildWaveform() {
        val sample = listOf(0L, 90L, 100L, 90L, 260L, 380L)
        val encoded = encodeTimings(sample)
        assertEquals(sample, decodeTimings(encoded))
        assertEquals(TimerUiState.DEFAULT_CUSTOM_TIMINGS, decodeTimings("bad"))

        val (loopTimings, loopAmps) = AlertController.buildCustomWaveform(sample, 200, looping = true)
        assertEquals(7, loopTimings.size)
        assertEquals(480L, loopTimings.last())
        assertEquals(0, loopAmps[0])
        assertEquals(200, loopAmps[1])
        assertEquals(0, loopAmps[6])
    }

    @Test
    fun minimalistThemes_haveExpectedFlags() {
        assertTrue(LiquidThemePalette.MINIMAL_DARK.isMinimal)
        assertFalse(LiquidThemePalette.MINIMAL_DARK.isLight)
        assertTrue(LiquidThemePalette.MINIMAL_LIGHT.isMinimal)
        assertTrue(LiquidThemePalette.MINIMAL_LIGHT.isLight)
    }

    @Test
    fun percentToAmplitude_clampsWithinValidHardwareBounds() {
        assertEquals(26, AlertController.percentToAmplitude(0))
        assertEquals(26, AlertController.percentToAmplitude(10))
        assertEquals(128, AlertController.percentToAmplitude(50))
        assertEquals(255, AlertController.percentToAmplitude(100))
        assertEquals(255, AlertController.percentToAmplitude(150))
    }

    @Test
    fun themePalette_fromIdFallsBackToCrystalLight() {
        assertEquals(LiquidThemePalette.CRYSTAL_DARK, LiquidThemePalette.fromId("crystal_dark"))
        assertEquals(LiquidThemePalette.HYPER_SUNSET, LiquidThemePalette.fromId("hyper_sunset"))
        assertEquals(LiquidThemePalette.SAKURA_ROSE, LiquidThemePalette.fromId("sakura_rose"))
        assertEquals(LiquidThemePalette.CRYSTAL_LIGHT, LiquidThemePalette.fromId("unknown"))
        assertEquals(LiquidThemePalette.CRYSTAL_LIGHT, LiquidThemePalette.fromId(null))
    }

    @Test
    fun formatMillisToClock_roundsUpSubSecondRemainder() {
        assertEquals("00:00", formatMillisToClock(0L))
        assertEquals("00:01", formatMillisToClock(10L))
        assertEquals("00:01", formatMillisToClock(1_000L))
        assertEquals("03:42", formatMillisToClock(222_000L))
        assertEquals("01:05:09", formatMillisToClock(3_909_000L))
    }

    @Test
    fun progressAndElapsedPercent_stayClamped() {
        val quarterLeft = TimerUiState(totalDurationMillis = 10_000L, remainingMillis = 2_500L)
        assertEquals(0.25f, quarterLeft.progress, 0.001f)
        assertEquals(75, quarterLeft.elapsedProgressPercent)

        val zeroTotal = TimerUiState(totalDurationMillis = 0L, remainingMillis = 5_000L)
        assertEquals(0f, zeroTotal.progress, 0.001f)
        assertEquals(100, zeroTotal.elapsedProgressPercent)
    }

    @Test
    fun normalizeWearableRepeatSeconds_acceptsConfiguredOptionsAndFallsBackCleanly() {
        assertEquals(0, TimerUiState.normalizeWearableRepeatSeconds(0))
        assertEquals(3, TimerUiState.normalizeWearableRepeatSeconds(3))
        assertEquals(5, TimerUiState.normalizeWearableRepeatSeconds(5))
        assertEquals(10, TimerUiState.normalizeWearableRepeatSeconds(10))
        assertEquals(15, TimerUiState.normalizeWearableRepeatSeconds(15))
        assertEquals(TimerUiState.DEFAULT_WEARABLE_REPEAT_SECONDS, TimerUiState.normalizeWearableRepeatSeconds(99))
        assertEquals(TimerUiState.DEFAULT_WEARABLE_REPEAT_SECONDS, TimerUiState.normalizeWearableRepeatSeconds(-1))
    }
}
