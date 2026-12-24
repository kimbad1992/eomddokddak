package com.liquidglass.timer.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmAudioUtilsTest {

    @Test
    fun cleanAudioDisplayNameStripsAudioExtensionsSafely() {
        assertEquals("아이유 - 좋은 날", AlarmAudioUtils.cleanAudioDisplayName("아이유 - 좋은 날.mp3"))
        assertEquals("No.1 - 보아", AlarmAudioUtils.cleanAudioDisplayName("No.1 - 보아.FLAC"))
        assertEquals("Morning Jazz", AlarmAudioUtils.cleanAudioDisplayName("  Morning Jazz.m4a  "))
        assertEquals("내 음악", AlarmAudioUtils.cleanAudioDisplayName("   "))
        assertEquals("내 음악", AlarmAudioUtils.cleanAudioDisplayName(null))
        assertEquals("unknown.xyz", AlarmAudioUtils.cleanAudioDisplayName("unknown.xyz"))
    }

    @Test
    fun formatMediaTimeFormatsMinutesAndSeconds() {
        assertEquals("0:00", AlarmAudioUtils.formatMediaTime(0L))
        assertEquals("0:06", AlarmAudioUtils.formatMediaTime(6_400L))
        assertEquals("1:05", AlarmAudioUtils.formatMediaTime(65_000L))
        assertEquals("4:02", AlarmAudioUtils.formatMediaTime(242_900L))
    }

    @Test
    fun clampClipRangeEnforcesBoundsAndMinimumSpan() {
        // Full track when end == 0
        assertEquals(0L to 180_000L, AlarmAudioUtils.clampClipRange(0L, 0L, 180_000L))
        assertFalse(AlarmAudioUtils.isClipTrimmed(0L, 0L, 180_000L))

        // Valid chorus loop 0:42 ~ 1:12
        assertEquals(42_000L to 72_000L, AlarmAudioUtils.clampClipRange(42_000L, 72_000L, 180_000L))
        assertTrue(AlarmAudioUtils.isClipTrimmed(42_000L, 72_000L, 180_000L))

        // Minimum 1-second span when end < start + 1000
        assertEquals(10_000L to 11_000L, AlarmAudioUtils.clampClipRange(10_000L, 10_200L, 180_000L))

        // Start past end clamped safely
        assertEquals(179_000L to 180_000L, AlarmAudioUtils.clampClipRange(200_000L, 210_000L, 180_000L))
    }

    @Test
    fun codecV3RoundTripsBuiltInAudioAndLoopClipRange() {
        val alarm = AlarmItem(
            id = 777L,
            hour = 6,
            minute = 30,
            label = "기상 음악",
            soundEnabled = true,
            soundUri = BuiltInAlarmSound.HORN_WAKEUP.uriString,
            soundTitle = "아이유 | 좋은 날",
            soundStartMs = 42_000L,
            soundEndMs = 72_000L
        )
        val encoded = AlarmCodec.encode(listOf(alarm))
        val decoded = AlarmCodec.decode(encoded)
        assertEquals(1, decoded.size)
        assertEquals(BuiltInAlarmSound.HORN_WAKEUP.uriString, decoded[0].soundUri)
        assertEquals("아이유 | 좋은 날", decoded[0].soundTitle)
        assertEquals(42_000L, decoded[0].soundStartMs)
        assertEquals(72_000L, decoded[0].soundEndMs)
        assertEquals("0:42~1:12", decoded[0].soundClipLabel)
    }
}
