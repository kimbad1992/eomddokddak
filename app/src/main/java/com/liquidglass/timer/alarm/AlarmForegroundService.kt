package com.liquidglass.timer.alarm

import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.liquidglass.timer.alert.AlertController
import com.liquidglass.timer.data.TimerRepository
import com.liquidglass.timer.rear.RearDisplayController
import com.liquidglass.timer.service.WearableNotificationBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Direct-Boot-aware foreground service driving active alarm ringing:
 * - Serialized on Main.immediate via [AlarmRingingCoordinator] (zero data races)
 * - Smart overlapping alarm queue with deadline & unattended preemption
 * - Real-time deadline escalation while ringing + camera capture watchdog
 * - Auto-timeout policy (1x automatic snooze when available, else missed-alarm notification & log)
 * - Strict Android 12+ startForeground compliance on every startForegroundService path
 */
class AlarmForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val coordinator = AlarmRingingCoordinator()

    private var autoSilenceJob: Job? = null
    private var missionQuietJob: Job? = null
    private var deadlineWatchJob: Job? = null
    private var captureWatchdogJob: Job? = null
    private var wearablePulseJob: Job? = null

    private lateinit var notificationManager: NotificationManager
    private lateinit var alertController: AlertController
    private lateinit var soundController: AlarmSoundController
    private var wakeLock: PowerManager.WakeLock? = null
    private var isForegroundStarted: Boolean = false
    private var lastWearableDeadlineNotified: Boolean = false
    private var lastWearableQueuedCount: Int = 0
    private var activeRandomKey: Pair<Long, Long>? = null
    private var activeRandomUri: String? = null
    private var wearablePulseEpisodeStartElapsedMs: Long = 0L
    private var wearablePulseCounter: Int = 0
    private var wearableLastShownElapsedSec: Long = 0L

    override fun onCreate() {
        super.onCreate()
        TimerRepository.initialize(this)
        AlarmRepository.initialize(this)
        notificationManager = getSystemService(NotificationManager::class.java)
        alertController = AlertController(this)
        soundController = AlarmSoundController(this)
        AlarmNotificationHelper.ensureChannels(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val startedAsForegroundAction = action == ACTION_TRIGGER_ALARM

        when (action) {
            ACTION_TRIGGER_ALARM -> {
                val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L)
                val isTest = intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_TEST, false)
                val kind = AlarmTriggerKind.entries.firstOrNull { it.name == intent.getStringExtra(AlarmScheduler.EXTRA_TRIGGER_KIND) }
                val expected = intent.getLongExtra(AlarmScheduler.EXTRA_EXPECTED_AT, -1L)
                val resume = intent.getLongExtra(AlarmScheduler.EXTRA_RESUME_EPISODE, -1L)
                val loaded = AlarmRepository.getById(alarmId)?.takeIf { alarm ->
                    when {
                        isTest -> !alarm.hasMissionInProgress
                        kind != null -> alarm.expectsTrigger(kind, expected)
                        resume >= 0L -> alarm.hasMissionInProgress && (alarm.firstTriggeredEpochMillis ?: 0L) == resume
                        else -> !alarm.missionType.requiresMissionUi
                    }
                }
                val isSnooze = when (kind) {
                    AlarmTriggerKind.PRIMARY -> false
                    AlarmTriggerKind.DEADLINE -> loaded?.hasMissionInProgress == true
                    AlarmTriggerKind.SNOOZE, AlarmTriggerKind.RETRY -> true
                    null -> intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_SNOOZE, false)
                }
                val isDeadline = kind == AlarmTriggerKind.DEADLINE || kind == AlarmTriggerKind.RETRY ||
                    intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_DEADLINE, false)
                val effects = coordinator.onTrigger(
                    loaded = loaded,
                    alarmId = alarmId,
                    isSnooze = isSnooze,
                    isDeadlineFlag = isDeadline,
                    isTest = isTest,
                    nowMillis = System.currentTimeMillis(),
                    lookupAlarm = AlarmRepository::getById
                )
                executeEffects(effects, ensureForegroundBeforeStop = startedAsForegroundAction)
                AlarmWakeLockHolder.releaseHandoff()
                // Always satisfy Android 12+ startForeground contract if startForegroundService was used
                if (!isForegroundStarted && coordinator.active == null) {
                    startForegroundCompat(AlarmNotificationHelper.buildCleanupNotification(this))
                    stopSelfSafely()
                }
            }

            ACTION_MISSION_ACTIVITY -> {
                handleMissionQuietPing()
            }

            ACTION_SILENCE_FOR_CAPTURE -> {
                val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, coordinator.activeAlarmId)
                val input = AlarmRingingCoordinator.DismissInput.entries.firstOrNull {
                    it.name == intent.getStringExtra(EXTRA_DISMISS_INPUT)
                } ?: AlarmRingingCoordinator.DismissInput.SLIDE
                val effects = if (intent.getLongExtra(EXTRA_RING, -1L) == coordinator.active?.triggeredAtMillis) {
                    coordinator.onSilenceForCapture(alarmId, input)
                } else emptyList()
                executeEffects(effects, ensureForegroundBeforeStop = false)
            }

            ACTION_DISMISS -> {
                val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, coordinator.activeAlarmId)
                val photoPath = intent.getStringExtra(EXTRA_PHOTO_PATH)
                if (intent.hasExtra(EXTRA_RING) &&
                    intent.getLongExtra(EXTRA_RING, -1L) != coordinator.active?.triggeredAtMillis
                ) return START_NOT_STICKY
                val providedLogId = intent.getLongExtra(EXTRA_LOG_ID, -1L)
                val effects = coordinator.onDismiss(
                    alarmId = alarmId,
                    nowMillis = System.currentTimeMillis(),
                    photoPath = photoPath,
                    providedLogId = providedLogId,
                    reason = AlarmRingingCoordinator.DismissReason.USER,
                    lookupAlarm = AlarmRepository::getById
                )
                executeEffects(effects, ensureForegroundBeforeStop = false)
            }

            ACTION_CANCEL_EXTERNAL -> {
                val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L)
                val effects = coordinator.onExternalCancelOrDelete(
                    alarmId = alarmId,
                    nowMillis = System.currentTimeMillis(),
                    lookupAlarm = AlarmRepository::getById
                )
                executeEffects(effects, ensureForegroundBeforeStop = false)
            }

            ACTION_SNOOZE -> {
                val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, coordinator.activeAlarmId)
                val effects = coordinator.onSnooze(
                    alarmId = alarmId,
                    nowMillis = System.currentTimeMillis(),
                    lookupAlarm = AlarmRepository::getById
                )
                executeEffects(effects, ensureForegroundBeforeStop = false)
            }

            ACTION_CANCEL_SNOOZE -> {
                val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L)
                if (alarmId != -1L) {
                    AlarmScheduler.cancelSnoozeAndReschedule(this, alarmId)
                }
                if (coordinator.active == null) {
                    stopSelfSafely()
                }
            }

            else -> {
                if (coordinator.active == null) {
                    if (!isForegroundStarted) {
                        runCatching { startForegroundCompat(AlarmNotificationHelper.buildCleanupNotification(this)) }
                    }
                    stopSelfSafely()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun executeEffects(
        effects: List<AlarmRingingCoordinator.Effect>,
        ensureForegroundBeforeStop: Boolean
    ) {
        for (effect in effects) {
            when (effect) {
                is AlarmRingingCoordinator.Effect.CancelSnoozeNotification -> {
                    AlarmNotificationHelper.cancelSnoozeNotification(this, effect.alarmId)
                    AlarmScheduler.cancelWait(this, effect.alarmId)
                }

                is AlarmRingingCoordinator.Effect.CancelSnoozeScheduleAndNotif -> {
                    AlarmNotificationHelper.cancelSnoozeNotification(this, effect.alarmId)
                    AlarmScheduler.cancelFollowUps(this, effect.alarmId)
                }

                is AlarmRingingCoordinator.Effect.DisableOneShotAlarm -> {
                    AlarmRepository.setEnabled(effect.alarmId, false, synchronous = true)
                    AlarmScheduler.cancelAllForAlarm(this, effect.alarmId)
                }

                is AlarmRingingCoordinator.Effect.DeleteOneShotAlarm -> {
                    AlarmRepository.delete(effect.alarmId, synchronous = true)
                    AlarmScheduler.cancelAllForAlarm(this, effect.alarmId)
                }

                is AlarmRingingCoordinator.Effect.PersistRuntimeState -> {
                    AlarmRepository.updateRuntimeState(
                        alarmId = effect.alarmId,
                        snoozeUntilEpochMillis = effect.snoozeUntilEpochMillis,
                        snoozeUsedCount = effect.snoozeUsedCount,
                        activeDeadlineEpochMillis = effect.activeDeadlineEpochMillis,
                        firstTriggeredEpochMillis = effect.firstTriggeredEpochMillis,
                        preserveFirstTriggered = effect.preserveFirstTriggered,
                        synchronous = true
                    )
                }

                is AlarmRingingCoordinator.Effect.ScheduleRepeatingPrimary -> {
                    val alarm = AlarmRepository.getById(effect.alarmId)
                    if (alarm != null && alarm.enabled) {
                        AlarmScheduler.schedulePrimary(
                            context = this,
                            alarm = alarm,
                            minTriggerAfterMillis = effect.minTriggerAfterMillis,
                            synchronousStore = true
                        )
                    }
                }

                is AlarmRingingCoordinator.Effect.ScheduleSnooze -> {
                    val alarm = AlarmRepository.getById(effect.alarmId)
                    if (alarm != null) {
                        AlarmScheduler.scheduleEvent(this, alarm.id, effect.snoozeTriggerMillis, alarm.pendingKind)
                    }
                }

                is AlarmRingingCoordinator.Effect.PostSnoozeNotification -> {
                    val alarm = AlarmRepository.getById(effect.alarmId)
                    if (alarm != null) {
                        AlarmNotificationHelper.postSnoozeNotification(this, alarm, effect.snoozeTriggerMillis)
                    }
                }

                is AlarmRingingCoordinator.Effect.RecordWakeLog -> {
                    if (AlarmRepository.isUserUnlocked(this)) {
                        runCatching {
                            val delaySec = AlarmLogCalculator.computeDelaySeconds(
                                effect.scheduledTimeMillis,
                                effect.dismissedTimeMillis
                            )
                            val logId = if (effect.providedLogId > 0L) {
                                effect.providedLogId
                            } else {
                                AlarmRepository.nextLogId(this)
                            }
                            AlarmRepository.addLog(
                                AlarmLogEntry(
                                    id = logId,
                                    alarmId = effect.alarm.id,
                                    alarmLabel = effect.alarm.label.ifBlank {
                                        "${effect.alarm.formattedPeriodKr} ${effect.alarm.formattedTime12} 알람"
                                    },
                                    scheduledTimeMillis = effect.scheduledTimeMillis,
                                    dismissedTimeMillis = effect.dismissedTimeMillis,
                                    snoozeCount = effect.snoozeCount,
                                    delaySeconds = delaySec,
                                    missionType = effect.alarm.missionType,
                                    dismissedViaEmergency = effect.dismissedViaEmergency,
                                    isTestSimulation = effect.isTestSimulation,
                                    photoPath = effect.photoPath,
                                    missedByTimeout = effect.missedByTimeout,
                                    nfcObservation = AlarmRepository.nfcObservationFor(
                                        effect.alarm.id, effect.scheduledTimeMillis
                                    )
                                )
                            )
                        }
                    }
                }

                is AlarmRingingCoordinator.Effect.PostMissedAlarmNotification -> {
                    AlarmNotificationHelper.postMissedAlarmNotification(
                        context = this,
                        alarm = effect.alarm,
                        missedAtMillis = effect.missedAtMillis
                    )
                }

                is AlarmRingingCoordinator.Effect.CancelTimers -> {
                    autoSilenceJob?.cancel()
                    autoSilenceJob = null
                    missionQuietJob?.cancel()
                    missionQuietJob = null
                    deadlineWatchJob?.cancel()
                    deadlineWatchJob = null
                    captureWatchdogJob?.cancel()
                    captureWatchdogJob = null
                    stopWearableRingingPulseLoop(clearNotifications = false)
                }

                is AlarmRingingCoordinator.Effect.SilenceAudioAndVibration -> {
                    soundController.stop()
                    alertController.stopAll()
                    stopWearableRingingPulseLoop(clearNotifications = true)
                }

                is AlarmRingingCoordinator.Effect.StartRinging -> {
                    AlarmRepository.setActiveRinging(effect.active)
                    acquireWakeLock()
                    AlarmWakeLockHolder.releaseHandoff()

                    val notification = AlarmNotificationHelper.buildRingingNotification(this, effect.active)
                    startForegroundCompat(notification)
                    lastWearableDeadlineNotified = effect.active.isDeadlineReached
                    lastWearableQueuedCount = effect.active.queuedCount
                    startWearableRingingPulseLoop(effect.active, resetEpisode = true)
                    startActiveAlertOutput(effect.active)

                    if (effect.launchActivity) {
                        launchRingingActivity()
                    }
                    if (TimerRepository.state.value.rearDisplayEnabled && RearDisplayController.hasRearDisplay(this)) {
                        RearDisplayController.launchOnRearDisplay(this)
                    }
                }

                is AlarmRingingCoordinator.Effect.UpdateRinging -> {
                    AlarmRepository.setActiveRinging(effect.active)
                    val notification = AlarmNotificationHelper.buildRingingNotification(this, effect.active)
                    if (isForegroundStarted) {
                        runCatching {
                            notificationManager.notify(AlarmNotificationHelper.RINGING_NOTIFICATION_ID, notification)
                        }
                    } else {
                        startForegroundCompat(notification)
                    }
                    val escalatedToDeadline = effect.active.isDeadlineReached && !lastWearableDeadlineNotified
                    val queueGrew = effect.active.queuedCount > lastWearableQueuedCount
                    lastWearableDeadlineNotified = effect.active.isDeadlineReached
                    lastWearableQueuedCount = effect.active.queuedCount
                    if (escalatedToDeadline && !coordinator.isCapturingDismiss) {
                        missionQuietJob?.cancel()
                        missionQuietJob = null
                        soundController.setMissionDucked(false)
                        acquireWakeLock()
                        startActiveAlertOutput(effect.active)
                    }
                    if ((escalatedToDeadline || queueGrew) &&
                        !coordinator.isCapturingDismiss &&
                        missionQuietJob?.isActive != true
                    ) {
                        startWearableRingingPulseLoop(effect.active, resetEpisode = false)
                    }
                }

                is AlarmRingingCoordinator.Effect.ArmAutoSilence -> {
                    autoSilenceJob?.cancel()
                    // Keep a wake lock across repeated pre-deadline re-arms so long
                    // deadline windows stay audible even on aggressive doze devices.
                    acquireWakeLock()
                    autoSilenceJob = serviceScope.launch {
                        delay(effect.timeoutMs)
                        val timeoutEffects = coordinator.onAutoSilenceTimeout(
                            alarmId = effect.alarmId,
                            nowMillis = System.currentTimeMillis(),
                            lookupAlarm = AlarmRepository::getById
                        )
                        executeEffects(timeoutEffects, ensureForegroundBeforeStop = false)
                    }
                }

                is AlarmRingingCoordinator.Effect.ArmDeadlineWatch -> {
                    deadlineWatchJob?.cancel()
                    AlarmScheduler.scheduleEvent(this, effect.alarmId, effect.deadlineEpochMillis, AlarmTriggerKind.DEADLINE)
                    val waitMs = (effect.deadlineEpochMillis - System.currentTimeMillis()).coerceAtLeast(1L)
                    deadlineWatchJob = serviceScope.launch {
                        delay(waitMs)
                        val tickEffects = coordinator.onDeadlineReachedTick(
                            alarmId = effect.alarmId,
                            nowMillis = System.currentTimeMillis()
                        )
                        executeEffects(tickEffects, ensureForegroundBeforeStop = false)
                    }
                }

                is AlarmRingingCoordinator.Effect.ArmCaptureWatchdog -> {
                    captureWatchdogJob?.cancel()
                    captureWatchdogJob = serviceScope.launch {
                        delay(effect.timeoutMs)
                        val watchdogEffects = coordinator.onCaptureWatchdogTimeout(
                            alarmId = effect.alarmId,
                            nowMillis = System.currentTimeMillis(),
                            lookupAlarm = AlarmRepository::getById
                        )
                        executeEffects(watchdogEffects, ensureForegroundBeforeStop = false)
                    }
                }

                is AlarmRingingCoordinator.Effect.ClearActiveAndStopService -> {
                    AlarmRepository.setActiveRinging(null)
                    activeRandomKey = null
                    activeRandomUri = null
                    stopWearableRingingPulseLoop(clearNotifications = true)
                    lastWearableDeadlineNotified = false
                    lastWearableQueuedCount = 0
                    wearablePulseEpisodeStartElapsedMs = 0L
                    wearablePulseCounter = 0
                    wearableLastShownElapsedSec = 0L
                    releaseWakeLock()
                    AlarmWakeLockHolder.releaseHandoff()
                    if (ensureForegroundBeforeStop && !isForegroundStarted) {
                        startForegroundCompat(AlarmNotificationHelper.buildCleanupNotification(this))
                    }
                    stopSelfSafely()
                }
            }
        }
    }

    private fun launchRingingActivity() {
        try {
            val ringIntent = Intent(this, AlarmRingingActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                )
            }
            startActivity(ringIntent)
        } catch (_: Exception) {
        }
    }

    /**
     * Ducks alarm volume to whisper level and pauses vibration for 20 seconds while
     * the user is actively completing a wake-up mission. Automatically restores full
     * volume & vibration if the user stops interacting for 20 seconds.
     */
    private fun handleMissionQuietPing() {
        AlarmRepository.activeRinging.value ?: return
        val now = System.currentTimeMillis()
        coordinator.onMissionActivity(now)
        val quietUntil = now + MISSION_QUIET_WINDOW_MS

        soundController.setMissionDucked(true)
        alertController.stopAll()
        stopWearableRingingPulseLoop(clearNotifications = true)
        AlarmRepository.updateMissionQuietUntil(quietUntil)

        missionQuietJob?.cancel()
        missionQuietJob = serviceScope.launch {
            delay(MISSION_QUIET_WINDOW_MS)
            missionQuietJob = null
            val stillRinging = coordinator.active ?: AlarmRepository.activeRinging.value ?: return@launch
            if (coordinator.isCapturingDismiss) return@launch
            AlarmRepository.updateMissionQuietUntil(null)
            soundController.setMissionDucked(false)
            if (stillRinging.alarm.vibrationEnabled) {
                alertController.startAlarmVibration(
                    intensityPercent = stillRinging.alarm.vibrationIntensity,
                    pattern = stillRinging.alarm.vibrationPattern,
                    customTimings = stillRinging.alarm.customVibrationTimings
                )
            }
            startWearableRingingPulseLoop(stillRinging, resetEpisode = false)
        }
    }

    private fun stopWearableRingingPulseLoop(clearNotifications: Boolean) {
        wearablePulseJob?.cancel()
        wearablePulseJob = null
        if (clearNotifications) {
            WearableNotificationBridge.cancelAlarmRingingAlerts(this)
        }
    }

    private fun startWearableRingingPulseLoop(
        initialActive: ActiveRingingAlarm,
        resetEpisode: Boolean
    ) {
        wearablePulseJob?.cancel()
        wearablePulseJob = null
        if (!WearableNotificationBridge.isEnabled()) return

        val nowElapsed = SystemClock.elapsedRealtime()
        if (resetEpisode || wearablePulseEpisodeStartElapsedMs == 0L) {
            wearablePulseEpisodeStartElapsedMs = nowElapsed
            wearablePulseCounter = 0
            wearableLastShownElapsedSec = 0L
        } else {
            wearablePulseCounter += 1
        }

        val initialPulseIndex = wearablePulseCounter
        val initialElapsedMs = if (initialPulseIndex == 0) {
            0L
        } else {
            val rawSec = ((nowElapsed - wearablePulseEpisodeStartElapsedMs) / 1_000L)
                .coerceAtLeast(initialPulseIndex.toLong())
            val monotonicSec = maxOf(rawSec, wearableLastShownElapsedSec + 1L)
            wearableLastShownElapsedSec = monotonicSec
            monotonicSec * 1_000L
        }

        WearableNotificationBridge.postAlarmRingingAlert(
            context = this,
            active = initialActive,
            pulseIndex = initialPulseIndex,
            elapsedMillis = initialElapsedMs,
            cancelPrior = true
        )

        if (WearableNotificationBridge.repeatPulseIntervalMs() <= 0L) return

        val episodeAlarmId = initialActive.alarm.id
        val episodeTriggeredAt = initialActive.triggeredAtMillis

        wearablePulseJob = serviceScope.launch {
            while (isActive) {
                val intervalMs = WearableNotificationBridge.repeatPulseIntervalMs()
                if (intervalMs <= 0L) break
                val waitBeforeCancelMs = (intervalMs - WearableNotificationBridge.CANCEL_BEFORE_REPOST_GAP_MS)
                    .coerceAtLeast(500L)
                delay(waitBeforeCancelMs)

                if (!WearableNotificationBridge.isEnabled()) {
                    WearableNotificationBridge.cancelAlarmRingingAlerts(this@AlarmForegroundService)
                    break
                }
                if (WearableNotificationBridge.repeatPulseIntervalMs() <= 0L) {
                    break
                }
                val current = coordinator.active
                if (current == null ||
                    current.alarm.id != episodeAlarmId ||
                    current.triggeredAtMillis != episodeTriggeredAt ||
                    coordinator.isCapturingDismiss ||
                    missionQuietJob?.isActive == true
                ) {
                    break
                }

                val beforeCancelElapsed = SystemClock.elapsedRealtime()
                if (WearableNotificationBridge.isMissionPromptGraceActive(beforeCancelElapsed)) {
                    delay(WearableNotificationBridge.CANCEL_BEFORE_REPOST_GAP_MS)
                    continue
                }

                WearableNotificationBridge.cancelAlarmRingingAlerts(this@AlarmForegroundService)
                delay(WearableNotificationBridge.CANCEL_BEFORE_REPOST_GAP_MS)

                if (!WearableNotificationBridge.isEnabled()) break
                val latest = coordinator.active
                if (latest == null ||
                    latest.alarm.id != episodeAlarmId ||
                    latest.triggeredAtMillis != episodeTriggeredAt ||
                    coordinator.isCapturingDismiss ||
                    missionQuietJob?.isActive == true
                ) {
                    break
                }

                val postElapsed = SystemClock.elapsedRealtime()
                if (WearableNotificationBridge.isMissionPromptGraceActive(postElapsed)) {
                    continue
                }

                wearablePulseCounter += 1
                val rawSec = ((postElapsed - wearablePulseEpisodeStartElapsedMs) / 1_000L)
                    .coerceAtLeast(wearablePulseCounter.toLong())
                val monotonicSec = maxOf(rawSec, wearableLastShownElapsedSec + 1L)
                wearableLastShownElapsedSec = monotonicSec

                WearableNotificationBridge.postAlarmRingingAlert(
                    context = this@AlarmForegroundService,
                    active = latest,
                    pulseIndex = wearablePulseCounter,
                    elapsedMillis = monotonicSec * 1_000L,
                    cancelPrior = false
                )
            }
        }
    }

    private fun startActiveAlertOutput(active: ActiveRingingAlarm) {
        val alarm = active.alarm
        if (alarm.soundEnabled) {
            val resolvedUri = if (alarm.isRandomSound) {
                // Keep one random pick fixed for the entire ring episode (including
                // deadline re-entry/restart of output), but re-roll on the next ring/snooze.
                val ringKey = alarm.id to active.triggeredAtMillis
                if (activeRandomKey == ringKey && activeRandomUri != null) {
                    activeRandomUri!!
                } else {
                    val picked = AlarmRandomSound.resolve(AlarmRepository.savedSounds.value)
                    activeRandomKey = ringKey
                    activeRandomUri = picked.uriString
                    picked.uriString
                }
            } else {
                activeRandomKey = null
                activeRandomUri = null
                alarm.soundUri
            }
            soundController.startAlarmSound(
                soundUriString = resolvedUri,
                startMs = if (alarm.isRandomSound) 0L else alarm.soundStartMs,
                endMs = if (alarm.isRandomSound) 0L else alarm.soundEndMs,
                volumePercent = alarm.soundVolumePercent,
                gentleFadeIn = true
            )
        } else {
            activeRandomKey = null
            activeRandomUri = null
            soundController.stop()
        }

        if (alarm.vibrationEnabled) {
            alertController.startAlarmVibration(
                intensityPercent = alarm.vibrationIntensity,
                pattern = alarm.vibrationPattern,
                customTimings = alarm.customVibrationTimings
            )
        } else {
            alertController.stopAll()
        }
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                AlarmNotificationHelper.RINGING_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(AlarmNotificationHelper.RINGING_NOTIFICATION_ID, notification)
        }
        isForegroundStarted = true
    }

    private fun stopSelfSafely() {
        isForegroundStarted = false
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        runCatching { notificationManager.cancel(AlarmNotificationHelper.RINGING_NOTIFICATION_ID) }
        stopSelf()
    }

    private fun acquireWakeLock() {
        releaseWakeLock()
        try {
            val pm = getSystemService(PowerManager::class.java)
            wakeLock = pm?.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "Eomddokddak::AlarmRingingWakeLock"
            )?.apply {
                setReferenceCounted(false)
                acquire(AlarmRingingCoordinator.DEFAULT_AUTO_SILENCE_TIMEOUT_MS + 30_000L)
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {
        }
        wakeLock = null
    }

    override fun onDestroy() {
        autoSilenceJob?.cancel()
        missionQuietJob?.cancel()
        deadlineWatchJob?.cancel()
        captureWatchdogJob?.cancel()
        stopWearableRingingPulseLoop(clearNotifications = true)
        coordinator.clearAll()
        AlarmRepository.setActiveRinging(null)
        soundController.release()
        alertController.stopAll()
        releaseWakeLock()
        AlarmWakeLockHolder.releaseHandoff()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_TRIGGER_ALARM = "com.liquidglass.timer.alarm.ACTION_TRIGGER"
        const val ACTION_MISSION_ACTIVITY = "com.liquidglass.timer.alarm.ACTION_MISSION_ACTIVITY"
        const val ACTION_SILENCE_FOR_CAPTURE = "com.liquidglass.timer.alarm.ACTION_SILENCE_FOR_CAPTURE"
        const val ACTION_DISMISS = "com.liquidglass.timer.alarm.ACTION_DISMISS"
        const val ACTION_CANCEL_EXTERNAL = "com.liquidglass.timer.alarm.ACTION_CANCEL_EXTERNAL"
        const val ACTION_SNOOZE = "com.liquidglass.timer.alarm.ACTION_SNOOZE"
        const val ACTION_CANCEL_SNOOZE = "com.liquidglass.timer.alarm.ACTION_CANCEL_SNOOZE"

        const val EXTRA_PHOTO_PATH = "extra_wake_photo_path"
        private const val EXTRA_DISMISS_INPUT = "dismiss_input"
        private const val EXTRA_RING = "ring_started_at"
        const val EXTRA_LOG_ID = "extra_wake_log_id"

        private const val MISSION_QUIET_WINDOW_MS = 20_000L

        fun snoozeNotificationId(alarmId: Long): Int = AlarmNotificationHelper.snoozeNotificationId(alarmId)

        fun sendAction(
            context: Context,
            action: String,
            alarmId: Long,
            photoPath: String? = null,
            input: AlarmRingingCoordinator.DismissInput? = null,
            ringStartedAt: Long? = null,
            logId: Long = -1L
        ): Boolean {
            val intent = Intent(context, AlarmForegroundService::class.java).apply {
                this.action = action
                putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
                if (!photoPath.isNullOrBlank()) putExtra(EXTRA_PHOTO_PATH, photoPath)
                if (input != null) putExtra(EXTRA_DISMISS_INPUT, input.name)
                if (ringStartedAt != null) putExtra(EXTRA_RING, ringStartedAt)
                if (logId > 0L) putExtra(EXTRA_LOG_ID, logId)
            }
            return if (action == ACTION_TRIGGER_ALARM) {
                runCatching { ContextCompat.startForegroundService(context, intent) }.isSuccess
            } else {
                runCatching { context.startService(intent) != null }.getOrDefault(false)
            }
        }

        fun launchTestRing(
            context: Context,
            alarmId: Long,
            simulateDeadline: Boolean
        ) {
            val intent = Intent(context, AlarmForegroundService::class.java).apply {
                action = ACTION_TRIGGER_ALARM
                putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
                putExtra(AlarmScheduler.EXTRA_IS_DEADLINE, simulateDeadline)
                putExtra(AlarmScheduler.EXTRA_IS_TEST, true)
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
