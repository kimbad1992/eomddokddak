package com.liquidglass.timer.alarm

import java.util.Locale
import kotlin.random.Random

/**
 * Pure + thin Android helpers for the per-alarm "랜덤" sound mode.
 * The alarm stores a stable sentinel URI/title; the actual track is resolved only when
 * a ring starts from the live list of built-in tracks and playable saved user sounds.
 */
object AlarmRandomSound {
    const val RANDOM_URI = "random://alarm"
    const val RANDOM_TITLE = "랜덤"

    data class Candidate(val uriString: String, val title: String)

    fun isRandomUri(uriString: String?): Boolean =
        uriString?.trim()?.equals(RANDOM_URI, ignoreCase = true) == true

    /**
     * Cheap shape validation only: rejects blanks, random/built-in sentinels, and strings
     * without a valid URI scheme. Never opens content providers or files.
     */
    fun isUsableSavedUriShape(uriString: String?): Boolean {
        val trimmed = uriString?.trim().orEmpty()
        if (trimmed.isEmpty() || isRandomUri(trimmed) || BuiltInAlarmSound.fromUri(trimmed) != null) return false
        val marker = trimmed.indexOf("://")
        if (marker <= 0) return false
        val scheme = trimmed.substring(0, marker).lowercase(Locale.US)
        if (scheme.any { !(it.isLetterOrDigit() || it == '+' || it == '-' || it == '.') }) return false
        val remainder = trimmed.substring(marker + 3)
        if (remainder.isBlank()) return false
        if (scheme == "file") {
            val path = remainder.substringBefore('?').substringBefore('#')
            if (path.isBlank() || path == "/") return false
        }
        return true
    }

    /**
     * Builds the current playable candidate list: every built-in track first, then
     * playable saved user sounds in their existing order, deduplicated by URI.
     * Unplayable/blank/random sentinel entries are excluded.
     */
    fun collectCandidates(
        savedSounds: List<SavedAlarmSound>,
        isBuiltInPlayable: (BuiltInAlarmSound) -> Boolean = { true },
        isPlayable: (String) -> Boolean
    ): List<Candidate> {
        val seen = LinkedHashSet<String>()
        val result = ArrayList<Candidate>()
        for (builtIn in BuiltInAlarmSound.entries) {
            if (!isBuiltInPlayable(builtIn)) continue
            if (seen.add(builtIn.uriString)) {
                result.add(Candidate(builtIn.uriString, builtIn.displayName))
            }
        }
        for (saved in savedSounds) {
            val uri = saved.uriString.trim()
            if (uri.isEmpty() || isRandomUri(uri) || BuiltInAlarmSound.fromUri(uri) != null) continue
            if (uri in seen || !isPlayable(uri)) continue
            seen.add(uri)
            result.add(Candidate(uri, saved.title.trim().ifBlank { "내 알람음" }))
        }
        return result
    }

    fun pick(candidates: List<Candidate>, random: Random = Random.Default): Candidate? =
        if (candidates.isEmpty()) null else candidates[random.nextInt(candidates.size)]

    /** Selects one likely-playable track now, or falls back to the built-in wake horn. */
    fun choose(
        savedSounds: List<SavedAlarmSound>,
        isBuiltInPlayable: (BuiltInAlarmSound) -> Boolean = { true },
        isPlayable: (String) -> Boolean,
        random: Random = Random.Default
    ): Candidate {
        val candidates = collectCandidates(savedSounds, isBuiltInPlayable, isPlayable)
        return pick(candidates, random) ?: Candidate(
            BuiltInAlarmSound.HORN_WAKEUP.uriString,
            BuiltInAlarmSound.HORN_WAKEUP.displayName
        )
    }

    /**
     * Resolves one random candidate without opening raw resources, files, or content
     * providers on the alarm-start path. Built-in tracks are always candidates; saved
     * sounds are filtered only for duplicate/invalid shapes and obviously missing local
     * files. If the chosen URI later fails to prepare, AlarmSoundController's existing
     * fallback chain plays the default wake horn safely.
     */
    fun resolve(
        savedSounds: List<SavedAlarmSound>,
        random: Random = Random.Default
    ): Candidate {
        return choose(
            savedSounds = savedSounds,
            isBuiltInPlayable = { true },
            isPlayable = { uri ->
                isUsableSavedUriShape(uri) && AlarmMediaHelper.isLocalFilePresentIfFileUri(uri)
            },
            random = random
        )
    }
}
