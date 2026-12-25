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

    @Test
    fun soundVolumeAndLoudnessBoostMathScalesMonotonically() {
        assertEquals(10, AlarmAudioUtils.clampSoundVolumePercent(0))
        assertEquals(200, AlarmAudioUtils.clampSoundVolumePercent(350))

        assertFalse(AlarmAudioUtils.isVolumeBoosted(100))
        assertTrue(AlarmAudioUtils.isVolumeBoosted(105))

        val gain10 = AlarmAudioUtils.computePlayerLinearGain(10)
        val gain50 = AlarmAudioUtils.computePlayerLinearGain(50)
        val gain100 = AlarmAudioUtils.computePlayerLinearGain(100)
        val gain200 = AlarmAudioUtils.computePlayerLinearGain(200)
        assertTrue(gain10 < gain50)
        assertTrue(gain50 < gain100)
        assertEquals(1.0f, gain100, 0.0001f)
        assertEquals(1.0f, gain200, 0.0001f)

        assertEquals(0, AlarmAudioUtils.computeBoostMillibels(50))
        assertEquals(0, AlarmAudioUtils.computeBoostMillibels(100))
        assertEquals(750, AlarmAudioUtils.computeBoostMillibels(150))
        assertEquals(1500, AlarmAudioUtils.computeBoostMillibels(200))
        assertEquals("+7.5 dB", AlarmAudioUtils.formatBoostDecibels(150))
        assertEquals("+15 dB", AlarmAudioUtils.formatBoostDecibels(200))
    }

    @Test
    fun builtInAlarmSoundsIncludeAllFourTracks() {
        assertEquals(4, BuiltInAlarmSound.entries.size)
        assertEquals(BuiltInAlarmSound.HORN_WAKEUP, BuiltInAlarmSound.fromUri("builtin://alarm_1"))
        assertEquals(BuiltInAlarmSound.ROOSTER_WAKEUP, BuiltInAlarmSound.fromUri("builtin://alarm_2"))
        assertEquals(BuiltInAlarmSound.TTORI_WAKEUP, BuiltInAlarmSound.fromUri("builtin://alarm_3"))
        assertEquals(BuiltInAlarmSound.COOKIE_SONG, BuiltInAlarmSound.fromUri("builtin://alarm_4"))
    }

    @Test
    fun savedAlarmSoundLibraryDeduplicatesSeedsAndRoundTripsCodec() {
        val existingAlarms = listOf(
            AlarmItem(id = 1L, hour = 7, minute = 0, soundUri = BuiltInAlarmSound.TTORI_WAKEUP.uriString, soundTitle = "또리"),
            AlarmItem(id = 2L, hour = 8, minute = 0, soundUri = "file:///data/alarm_1.mp3", soundTitle = "아침 재즈"),
            AlarmItem(id = 3L, hour = 9, minute = 0, soundUri = "file:///data/alarm_1.mp3", soundTitle = "아침 재즈")
        )
        var list = SavedAlarmSoundLibrary.seedFromAlarms(emptyList(), existingAlarms)
        assertEquals(1, list.size)
        assertEquals("file:///data/alarm_1.mp3", list[0].uriString)

        // Built-in sounds are ignored by reusable saved list
        list = SavedAlarmSoundLibrary.record(list, BuiltInAlarmSound.COOKIE_SONG.uriString, "쿠키송", 100L)
        assertEquals(1, list.size)

        // Newly chosen track moves to front, escaping pipe/backslash cleanly
        list = SavedAlarmSoundLibrary.record(list, "content://media/audio/42", "곡 | A\\B", 200L)
        assertEquals(2, list.size)
        assertEquals("content://media/audio/42", list[0].uriString)

        val decoded = SavedAlarmSoundCodec.decode(SavedAlarmSoundCodec.encode(list))
        assertEquals(list, decoded)

        val removed = SavedAlarmSoundLibrary.remove(decoded, "file:///data/alarm_1.mp3")
        assertEquals(1, removed.size)
        assertEquals("content://media/audio/42", removed[0].uriString)
    }
}
