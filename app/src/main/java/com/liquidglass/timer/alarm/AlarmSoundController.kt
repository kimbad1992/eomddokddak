package com.liquidglass.timer.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Plays built-in raw alarm audio, system ringtones, or user-selected local music files
 * over AudioAttributes.USAGE_ALARM with gentle fade-in and optional A-B segment
 * infinite looping until the alarm is dismissed.
 */
class AlarmSoundController(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager: AudioManager? = appContext.getSystemService(AudioManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var mediaPlayer: MediaPlayer? = null
    private var toneGenerator: ToneGenerator? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var fadeJob: Job? = null
    private var loopMonitorJob: Job? = null

    @Synchronized
    fun startAlarmSound(
        soundUriString: String?,
        startMs: Long = 0L,
        endMs: Long = 0L,
        gentleFadeIn: Boolean = true
    ) {
        stop()
        playInternal(
            soundUriString = soundUriString,
            startMs = startMs,
            endMs = endMs,
            looping = true,
            gentleFadeIn = gentleFadeIn
        )
    }

    @Synchronized
    fun playPreview(
        soundUriString: String?,
        startMs: Long = 0L,
        endMs: Long = 0L
    ) {
        stop()
        // Loop during editor preview so the user can hear the exact A-B loop transition
        playInternal(
            soundUriString = soundUriString,
            startMs = startMs,
            endMs = endMs,
            looping = true,
            gentleFadeIn = false
        )
    }

    @Synchronized
    fun setMissionDucked(ducked: Boolean) {
        fadeJob?.cancel()
        fadeJob = null
        val vol = if (ducked) 0.06f else 1.0f
        mediaPlayer?.let { player ->
            runCatching {
                if (player.isPlaying) {
                    player.setVolume(vol, vol)
                }
            }
        }
    }

    @Synchronized
    fun stop() {
        fadeJob?.cancel()
        fadeJob = null
        loopMonitorJob?.cancel()
        loopMonitorJob = null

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
        abandonAlarmAudioFocus()
    }

    @Synchronized
    fun release() {
        stop()
        scope.cancel()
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
        looping: Boolean,
        gentleFadeIn: Boolean
    ) {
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
                    player.setVolume(0.25f, 0.25f)
                } else {
                    player.setVolume(1.0f, 1.0f)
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
                    startVolumeRamp(player)
                }
                if (useSegmentClip && looping) {
                    startSegmentLoopMonitor(player, clipStart, clipEnd)
                }
                return
            } catch (_: Exception) {
                runCatching { createdPlayer?.release() }
                createdPlayer = null
                stop()
                requestAlarmAudioFocus()
            }
        }

        // Last-resort fallback tone
        try {
            val generator = ToneGenerator(AudioManager.STREAM_ALARM, 90)
            generator.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, if (looping) 1_500 else 800)
            toneGenerator = generator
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

    private fun startVolumeRamp(targetPlayer: MediaPlayer) {
        fadeJob?.cancel()
        fadeJob = scope.launch {
            val steps = 15
            for (step in 1..steps) {
                if (!isActive) break
                delay(200L)
                val vol = 0.25f + (0.75f * step / steps)
                synchronized(this@AlarmSoundController) {
                    if (mediaPlayer === targetPlayer) {
                        runCatching { targetPlayer.setVolume(vol, vol) }
                    } else {
                        return@launch
                    }
                }
            }
        }
    }
}
