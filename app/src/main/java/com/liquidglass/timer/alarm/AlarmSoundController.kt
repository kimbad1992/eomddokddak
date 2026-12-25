package com.liquidglass.timer.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Plays built-in raw alarm audio, system ringtones, or user-selected local music files
 * over AudioAttributes.USAGE_ALARM with per-alarm volume (10..100%), digital loudness
 * boost (105..200%, up to +15 dB via [LoudnessEnhancer]), temporary STREAM_ALARM ceiling
 * management with automatic restore on stop, gentle fade-in, and optional A-B segment looping.
 */
class AlarmSoundController(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager: AudioManager? = appContext.getSystemService(AudioManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var mediaPlayer: MediaPlayer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var toneGenerator: ToneGenerator? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var fadeJob: Job? = null
    private var loopMonitorJob: Job? = null
    private var toneLoopJob: Job? = null
    private var isLoopingPlayback: Boolean = false
    private var fallbackActive: Boolean = false
    private var currentVolumePercent: Int = AlarmItem.DEFAULT_SOUND_VOLUME_PERCENT
    private var isMissionDucked: Boolean = false
    private var savedStreamAlarmVolume: Int? = null
    private var appliedStreamAlarmVolume: Int? = null

    @Synchronized
    fun startAlarmSound(
        soundUriString: String?,
        startMs: Long = 0L,
        endMs: Long = 0L,
        volumePercent: Int = AlarmItem.DEFAULT_SOUND_VOLUME_PERCENT,
        gentleFadeIn: Boolean = true
    ) {
        stop()
        playInternal(
            soundUriString = soundUriString,
            startMs = startMs,
            endMs = endMs,
            volumePercent = volumePercent,
            looping = true,
            gentleFadeIn = gentleFadeIn
        )
    }

    @Synchronized
    fun playPreview(
        soundUriString: String?,
        startMs: Long = 0L,
        endMs: Long = 0L,
        volumePercent: Int = AlarmItem.DEFAULT_SOUND_VOLUME_PERCENT
    ) {
        stop()
        // Loop during editor preview so the user can hear the exact A-B loop transition & volume/boost
        playInternal(
            soundUriString = soundUriString,
            startMs = startMs,
            endMs = endMs,
            volumePercent = volumePercent,
            looping = true,
            gentleFadeIn = false
        )
    }

    /** Updates playback volume and loudness boost live while previewing or ringing. */
    @Synchronized
    fun updateLiveVolume(volumePercent: Int) {
        currentVolumePercent = AlarmAudioUtils.clampSoundVolumePercent(volumePercent)
        if (isMissionDucked) return
        fadeJob?.cancel()
        fadeJob = null
        val player = mediaPlayer ?: return
        val gain = AlarmAudioUtils.computePlayerLinearGain(currentVolumePercent)
        val boostMb = AlarmAudioUtils.computeBoostMillibels(currentVolumePercent)
        runCatching { player.setVolume(gain, gain) }
        applyLoudnessBoost(player, boostMb)
    }

    @Synchronized
    fun setMissionDucked(ducked: Boolean) {
        isMissionDucked = ducked
        fadeJob?.cancel()
        fadeJob = null
        val player = mediaPlayer ?: return
        if (ducked) {
            runCatching { player.setVolume(0.06f, 0.06f) }
            applyLoudnessBoost(player, 0)
        } else {
            val gain = AlarmAudioUtils.computePlayerLinearGain(currentVolumePercent)
            val boostMb = AlarmAudioUtils.computeBoostMillibels(currentVolumePercent)
            runCatching {
                player.setVolume(gain, gain)
                if (!player.isPlaying) {
                    player.start()
                }
            }
            applyLoudnessBoost(player, boostMb)
        }
    }

    @Synchronized
    fun stop() {
        fadeJob?.cancel()
        fadeJob = null
        loopMonitorJob?.cancel()
        loopMonitorJob = null
        toneLoopJob?.cancel()
        toneLoopJob = null
        isLoopingPlayback = false
        fallbackActive = false
        isMissionDucked = false

        releaseLoudnessEnhancer()

        mediaPlayer?.let { player ->
            try {
                if (player.isPlaying) {
                    player.stop()
                }
            } catch (_: Exception) {
            }
            try {
                player.release()
            } catch (_: Exception) {
            }
        }
        mediaPlayer = null

        toneGenerator?.let { generator ->
            try {
                generator.stopTone()
                generator.release()
            } catch (_: Exception) {
            }
        }
        toneGenerator = null
        restoreAlarmStreamVolume()
        abandonAlarmAudioFocus()
    }

    @Synchronized
    fun release() {
        stop()
        scope.cancel()
    }

    private fun releaseLoudnessEnhancer() {
        loudnessEnhancer?.let { enhancer ->
            runCatching { enhancer.enabled = false }
            runCatching { enhancer.release() }
        }
        loudnessEnhancer = null
    }

    private fun applyLoudnessBoost(player: MediaPlayer, boostMillibels: Int) {
        if (boostMillibels <= 0) {
            loudnessEnhancer?.let { enhancer ->
                runCatching {
                    enhancer.setTargetGain(0)
                    enhancer.enabled = false
                }
            }
            return
        }
        val enhancer = loudnessEnhancer ?: runCatching {
            val sessionId = player.audioSessionId
            if (sessionId != 0) LoudnessEnhancer(sessionId) else null
        }.getOrNull()?.also { loudnessEnhancer = it } ?: return

        runCatching {
            enhancer.setTargetGain(boostMillibels)
            enhancer.enabled = true
        }
    }

    /**
     * Raises STREAM_ALARM to its full ceiling during active alarm/preview playback so the
     * per-alarm 10%..200% slider produces predictable, full-range loudness regardless of
     * a low system alarm volume. Restored automatically in [stop].
     */
    private fun applyAlarmStreamVolumeCeiling() {
        val manager = audioManager ?: return
        runCatching {
            val maxVol = manager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            if (maxVol <= 0) return
            val currentVol = manager.getStreamVolume(AudioManager.STREAM_ALARM)
            if (savedStreamAlarmVolume == null) {
                savedStreamAlarmVolume = currentVol
            }
            if (currentVol != maxVol) {
                manager.setStreamVolume(AudioManager.STREAM_ALARM, maxVol, 0)
            }
            appliedStreamAlarmVolume = maxVol
        }
    }

    private fun restoreAlarmStreamVolume() {
        val manager = audioManager ?: return
        val saved = savedStreamAlarmVolume ?: return
        val applied = appliedStreamAlarmVolume
        savedStreamAlarmVolume = null
        appliedStreamAlarmVolume = null
        runCatching {
            // Respect user's manual physical volume key adjustments made during playback
            if (applied == null || manager.getStreamVolume(AudioManager.STREAM_ALARM) == applied) {
                manager.setStreamVolume(AudioManager.STREAM_ALARM, saved, 0)
            }
        }
    }

    private fun requestAlarmAudioFocus() {
        val manager = audioManager ?: return
        abandonAlarmAudioFocus()
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener { /* Keep alarm audible on USAGE_ALARM without crashing */ }
            .build()
        runCatching {
            manager.requestAudioFocus(request)
            audioFocusRequest = request
        }
    }

    private fun abandonAlarmAudioFocus() {
        val manager = audioManager ?: return
        val existing = audioFocusRequest ?: return
        audioFocusRequest = null
        runCatching { manager.abandonAudioFocusRequest(existing) }
    }

    private sealed interface AudioCandidate {
        data class BuiltIn(val sound: BuiltInAlarmSound) : AudioCandidate
        data class ExternalUri(val uri: Uri) : AudioCandidate
    }

    private fun playInternal(
        soundUriString: String?,
        startMs: Long,
        endMs: Long,
        volumePercent: Int,
        looping: Boolean,
        gentleFadeIn: Boolean
    ) {
        isLoopingPlayback = looping
        isMissionDucked = false
        currentVolumePercent = AlarmAudioUtils.clampSoundVolumePercent(volumePercent)

        val candidates = buildList {
            val builtIn = BuiltInAlarmSound.fromUri(soundUriString)
            if (builtIn != null) {
                add(AudioCandidate.BuiltIn(builtIn))
            } else if (!soundUriString.isNullOrBlank()) {
                runCatching { Uri.parse(soundUriString) }.getOrNull()?.let {
                    add(AudioCandidate.ExternalUri(it))
                }
            }
            // Fallbacks if primary URI cannot be opened
            add(AudioCandidate.BuiltIn(BuiltInAlarmSound.HORN_WAKEUP))
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)?.let { add(AudioCandidate.ExternalUri(it)) }
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)?.let { add(AudioCandidate.ExternalUri(it)) }
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)?.let { add(AudioCandidate.ExternalUri(it)) }
        }

        requestAlarmAudioFocus()
        applyAlarmStreamVolumeCeiling()

        val targetGain = AlarmAudioUtils.computePlayerLinearGain(currentVolumePercent)
        val targetBoostMb = AlarmAudioUtils.computeBoostMillibels(currentVolumePercent)

        for ((index, candidate) in candidates.withIndex()) {
            val isPrimary = index == 0
            var createdPlayer: MediaPlayer? = null
            try {
                val player = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    when (candidate) {
                        is AudioCandidate.BuiltIn -> {
                            appContext.resources.openRawResourceFd(candidate.sound.rawResId).use { afd ->
                                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                            }
                        }
                        is AudioCandidate.ExternalUri -> {
                            val uri = candidate.uri
                            if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                                setDataSource(uri.path)
                            } else {
                                setDataSource(appContext, uri)
                            }
                        }
                    }
                    prepare()
                }
                createdPlayer = player

                val durationMs = player.duration.toLong().coerceAtLeast(0L)
                val useSegmentClip = isPrimary &&
                    durationMs > AlarmAudioUtils.MIN_CLIP_DURATION_MS &&
                    AlarmAudioUtils.isClipTrimmed(startMs, endMs, durationMs)

                val (clipStart, clipEnd) = if (useSegmentClip) {
                    AlarmAudioUtils.clampClipRange(startMs, endMs, durationMs)
                } else {
                    0L to durationMs
                }

                player.isLooping = looping && !useSegmentClip
                if (useSegmentClip && clipStart > 0L) {
                    player.seekTo(clipStart, MediaPlayer.SEEK_CLOSEST)
                }

                if (gentleFadeIn) {
                    val initialGain = (targetGain * 0.25f).coerceAtLeast(0.03f)
                    player.setVolume(initialGain, initialGain)
                    applyLoudnessBoost(player, 0)
                } else {
                    player.setVolume(targetGain, targetGain)
                    applyLoudnessBoost(player, targetBoostMb)
                }

                player.setOnErrorListener { mp, _, _ ->
                    synchronized(this@AlarmSoundController) {
                        if (mediaPlayer === mp) {
                            handleMidPlaybackError()
                        }
                    }
                    true
                }

                if (useSegmentClip && looping) {
                    player.setOnCompletionListener { mp ->
                        synchronized(this@AlarmSoundController) {
                            if (mediaPlayer === mp) {
                                runCatching {
                                    mp.seekTo(clipStart, MediaPlayer.SEEK_CLOSEST)
                                    mp.start()
                                }
                            }
                        }
                    }
                }

                player.start()
                mediaPlayer = player
                createdPlayer = null

                if (gentleFadeIn) {
                    startVolumeRamp(player, targetGain, targetBoostMb)
                }

                if (useSegmentClip && looping) {
                    startSegmentLoopMonitor(player, clipStart, clipEnd)
                }
                return
            } catch (_: Exception) {
                releaseLoudnessEnhancer()
                runCatching { createdPlayer?.release() }
                createdPlayer = null
                mediaPlayer = null
                requestAlarmAudioFocus()
                applyAlarmStreamVolumeCeiling()
            }
        }

        // Last-resort fallback tone (loops continuously for active alarms so it never goes silent)
        startLoopingFallbackTone(looping)
    }

    @Synchronized
    private fun handleMidPlaybackError() {
        val shouldLoop = isLoopingPlayback
        val targetVol = currentVolumePercent
        if (!fallbackActive) {
            stop()
            fallbackActive = true
            isLoopingPlayback = shouldLoop
            playInternal(
                soundUriString = BuiltInAlarmSound.HORN_WAKEUP.uriString,
                startMs = 0L,
                endMs = 0L,
                volumePercent = targetVol,
                looping = shouldLoop,
                gentleFadeIn = false
            )
        } else {
            stop()
            isLoopingPlayback = shouldLoop
            applyAlarmStreamVolumeCeiling()
            startLoopingFallbackTone(shouldLoop)
        }
    }

    private fun startLoopingFallbackTone(looping: Boolean) {
        toneLoopJob?.cancel()
        toneLoopJob = null
        try {
            val toneVol = ((currentVolumePercent.coerceIn(10, 100)) * 0.95f).roundToInt().coerceIn(20, 100)
            val generator = ToneGenerator(AudioManager.STREAM_ALARM, toneVol)
            toneGenerator = generator
            if (!looping) {
                generator.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 800)
                return
            }
            toneLoopJob = scope.launch {
                while (isActive) {
                    val activeGen = synchronized(this@AlarmSoundController) { toneGenerator }
                    if (activeGen !== generator) break
                    runCatching {
                        generator.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 1_400)
                    }
                    delay(1_850L)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun startSegmentLoopMonitor(
        targetPlayer: MediaPlayer,
        clipStartMs: Long,
        clipEndMs: Long
    ) {
        loopMonitorJob?.cancel()
        loopMonitorJob = scope.launch {
            while (isActive) {
                delay(75L)
                synchronized(this@AlarmSoundController) {
                    if (mediaPlayer !== targetPlayer) return@launch
                    runCatching {
                        val pos = targetPlayer.currentPosition.toLong()
                        if (pos >= clipEndMs - 65L || pos < clipStartMs - 250L) {
                            targetPlayer.seekTo(clipStartMs, MediaPlayer.SEEK_CLOSEST)
                            if (!targetPlayer.isPlaying) {
                                targetPlayer.start()
                            }
                        }
                    }
                }
            }
        }
    }

    private fun startVolumeRamp(
        targetPlayer: MediaPlayer,
        targetGain: Float,
        targetBoostMb: Int
    ) {
        fadeJob?.cancel()
        fadeJob = scope.launch {
            val steps = 15
            for (step in 1..steps) {
                if (!isActive) break
                delay(200L)
                val progress = step / steps.toFloat()
                val gain = (targetGain * (0.25f + 0.75f * progress)).coerceIn(0.03f, 1.0f)
                val boostMb = (targetBoostMb * progress).roundToInt().coerceIn(0, targetBoostMb)
                synchronized(this@AlarmSoundController) {
                    if (mediaPlayer === targetPlayer && !isMissionDucked) {
                        runCatching { targetPlayer.setVolume(gain, gain) }
                        if (targetBoostMb > 0) {
                            applyLoudnessBoost(targetPlayer, boostMb)
                        }
                    } else {
                        return@launch
                    }
                }
            }
        }
    }
}
