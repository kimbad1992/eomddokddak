package com.liquidglass.timer.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class AlarmRandomSoundTest {

    @Test
    fun candidatesIncludeBuiltInsAndPlayableSavedSoundsOnly() {
        val saved = listOf(
            SavedAlarmSound("file:///music/a.mp3", "노래 A"),
            SavedAlarmSound("file:///missing.mp3", "누락"),
            SavedAlarmSound(AlarmRandomSound.RANDOM_URI, "랜덤"),
            SavedAlarmSound(BuiltInAlarmSound.HORN_WAKEUP.uriString, "중복 내장"),
            SavedAlarmSound("file:///music/a.mp3", "중복 A")
        )
        val candidates = AlarmRandomSound.collectCandidates(
            savedSounds = saved,
            isPlayable = { it == "file:///music/a.mp3" }
        )
        assertEquals(BuiltInAlarmSound.entries.size + 1, candidates.size)
        assertTrue(candidates.any { it.uriString == "file:///music/a.mp3" && it.title == "노래 A" })
        assertFalse(candidates.any { it.uriString == "file:///missing.mp3" })
        assertFalse(candidates.any { it.uriString == AlarmRandomSound.RANDOM_URI })
        assertEquals(BuiltInAlarmSound.entries.size, candidates.count { it.uriString.startsWith("builtin://") })
    }

    @Test
    fun picksFromLiveListDeterministicallyAndFallsBackWhenEmpty() {
        val saved = listOf(SavedAlarmSound("file:///music/b.mp3", "B"))
        val candidates = AlarmRandomSound.collectCandidates(saved, isPlayable = { true })
        val picked = AlarmRandomSound.pick(candidates, Random(7))
        assertNotNull(picked)
        assertTrue(candidates.contains(picked))

        val fallback = AlarmRandomSound.choose(
            savedSounds = saved,
            isBuiltInPlayable = { false },
            isPlayable = { false },
            random = Random(1)
        )
        assertEquals(BuiltInAlarmSound.HORN_WAKEUP.uriString, fallback.uriString)
    }

    @Test
    fun uriShapeRejectsInvalidAndSentinelsWithoutOpeningProviders() {
        assertFalse(AlarmRandomSound.isUsableSavedUriShape(null))
        assertFalse(AlarmRandomSound.isUsableSavedUriShape("  "))
        assertFalse(AlarmRandomSound.isUsableSavedUriShape(AlarmRandomSound.RANDOM_URI))
        assertFalse(AlarmRandomSound.isUsableSavedUriShape(BuiltInAlarmSound.HORN_WAKEUP.uriString))
        assertFalse(AlarmRandomSound.isUsableSavedUriShape("not-a-uri"))
        assertFalse(AlarmRandomSound.isUsableSavedUriShape("file://"))
        assertFalse(AlarmRandomSound.isUsableSavedUriShape("file:///"))
        assertTrue(AlarmRandomSound.isUsableSavedUriShape("file:///storage/music/a.mp3"))
        assertTrue(AlarmRandomSound.isUsableSavedUriShape("content://media/external/audio/media/42"))
    }

    @Test
    fun randomSentinelRoundTripsWithoutOverwritingAndIsNotSavedAsCustomSound() {
        val alarm = AlarmItem(
            id = 7L,
            hour = 6,
            minute = 30,
            soundUri = AlarmRandomSound.RANDOM_URI,
            soundTitle = AlarmRandomSound.RANDOM_TITLE,
            soundVolumePercent = 150
        )
        assertTrue(alarm.isRandomSound)
        assertFalse(SavedAlarmSoundLibrary.isReusableCustomSound(alarm.soundUri))
        val updated = SavedAlarmSoundLibrary.seedFromAlarms(emptyList(), listOf(alarm))
        assertTrue(updated.isEmpty())

        val decoded = AlarmCodec.decode(AlarmCodec.encode(listOf(alarm))).single()
        assertEquals(AlarmRandomSound.RANDOM_URI, decoded.soundUri)
        assertEquals(AlarmRandomSound.RANDOM_TITLE, decoded.soundTitle)
        assertEquals(150, decoded.soundVolumePercent)
        assertTrue(decoded.isRandomSound)
        assertFalse(decoded.hasCustomSoundClip)
    }
}
