package com.liquidglass.timer.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.liquidglass.timer.MainActivity
import com.liquidglass.timer.R
import com.liquidglass.timer.alert.AlertController
import com.liquidglass.timer.data.TimerRepository
import com.liquidglass.timer.rear.RearDisplayController
import com.liquidglass.timer.service.HyperIslandHelper
import com.liquidglass.timer.service.TimerNotificationAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Foreground service driving active alarm ringing:
 * - Independent sound (USAGE_ALARM + fade-in) & vibration (intensity/pattern/custom)
 * - Deadline tracking & snooze count limit enforcement
 * - 20-second quiet/duck window while actively solving a wake-up mission
 * - Lockscreen Full-Screen Intent, Hyper Island card, and Xiaomi Rear Display sync
 */
class AlarmForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var autoSilenceJob: Job? = null
    private var missionQuietJob: Job? = null

    private lateinit var notificationManager: NotificationManager
    private lateinit var alertController: AlertController
    private lateinit var soundController: AlarmSoundController
    private var wakeLock: PowerManager.WakeLock? = null

    private var activeAlarmId: Long = -1L
    private var activeIsTest: Boolean = false
    private val pendingTriggers = ArrayDeque<PendingAlarmTrigger>()

    private data class PendingAlarmTrigger(
        val alarmId: Long,
        val isSnooze: Boolean,
        val isDeadlineFlag: Boolean
    )

    override fun onCreate() {
        super.onCreate()
        TimerRepository.initialize(this)
        AlarmRepository.initialize(this)
        notificationManager = getSystemService(NotificationManager::class.java)
        alertController = AlertController(this)
        soundController = AlarmSoundController(this)
        createNotificationChannels()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TRIGGER_ALARM -> {
                val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L)
                val isSnooze = intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_SNOOZE, false)
                val isDeadline = intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_DEADLINE, false)
                val isTest = intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_TEST, false)
                triggerAlarm(alarmId, isSnooze, isDeadline, isTest)
            }
            ACTION_MISSION_ACTIVITY -> {
                handleMissionQuietPing()
            }
            ACTION_SILENCE_FOR_CAPTURE -> {
                soundController.stop()
                alertController.stopAll()
            }
            ACTION_DISMISS -> {
                val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, activeAlarmId)
                val photoPath = intent.getStringExtra(EXTRA_PHOTO_PATH)
                val viaEmergency = intent.getBooleanExtra(EXTRA_EMERGENCY_DISMISS, false)
                val providedLogId = intent.getLongExtra(EXTRA_LOG_ID, -1L)
                dismissAlarm(
                    alarmId = alarmId,
                    photoPath = photoPath,
                    dismissedViaEmergency = viaEmergency,
                    providedLogId = providedLogId
                )
            }
            ACTION_SNOOZE -> {
                val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, activeAlarmId)
                snoozeAlarm(alarmId)
            }
            ACTION_CANCEL_SNOOZE -> {
                val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L)
                cancelSnoozeOnly(alarmId)
            }
        }
        return START_NOT_STICKY
    }

    private fun triggerAlarm(
        alarmId: Long,
        isSnooze: Boolean,
        isDeadlineFlag: Boolean,
        isTest: Boolean
    ) {
        val loaded = AlarmRepository.getById(alarmId)
        if (loaded == null || (!isTest && !loaded.enabled)) {
            if (activeAlarmId == -1L) {
                // Must call startForeground before stopping when started via startForegroundService
                startForegroundCompat(buildCleanupNotification())
                stopSelfSafely()
            }
            return
        }

        // Prevent simultaneous / overlapping triggers from clobbering an active ringing alarm or mission
        if (activeAlarmId != -1L) {
            if (alarmId == activeAlarmId && isTest == activeIsTest) {
                return
            }
            if (isTest && !activeIsTest) {
                // Never let a test ring interrupt a real ringing alarm
                return
            }
            if (!isTest && !activeIsTest) {
                // Queue the overlapping real alarm so it rings cleanly once the active alarm finishes
                if (pendingTriggers.none { it.alarmId == alarmId }) {
                    pendingTriggers.addLast(
                        PendingAlarmTrigger(
                            alarmId = alarmId,
                            isSnooze = isSnooze,
                            isDeadlineFlag = isDeadlineFlag
                        )
                    )
                }
                return
            }
            // A real alarm preempts a test simulation cleanly
            autoSilenceJob?.cancel()
            missionQuietJob?.cancel()
            soundController.stop()
            alertController.stopAll()
        }

        missionQuietJob?.cancel()
        activeAlarmId = loaded.id
        activeIsTest = isTest

        val now = System.currentTimeMillis()
        val effectiveAlarm = if (isTest) {
            loaded
        } else {
            notificationManager.cancel(snoozeNotificationId(alarmId))
            val deadlineEpoch = when {
                !loaded.deadlineEnabled -> null
                isSnooze && loaded.activeDeadlineEpochMillis != null -> loaded.activeDeadlineEpochMillis
                else -> now + (loaded.deadlineOffsetMinutes * 60_000L)
            }
            val firstTriggered = if (isSnooze) {
                loaded.firstTriggeredEpochMillis ?: now
            } else {
                now
            }
            val updated = AlarmRepository.updateRuntimeState(
                alarmId = alarmId,
                snoozeUntilEpochMillis = null,
                snoozeUsedCount = if (isSnooze) loaded.snoozeUsedCount else 0,
                activeDeadlineEpochMillis = deadlineEpoch,
                firstTriggeredEpochMillis = firstTriggered
            ) ?: loaded

            if (updated.isRepeating && updated.enabled && !isSnooze) {
                // Skip past the current firing minute so early AlarmManager jitter never double-fires
                AlarmScheduler.schedulePrimary(
                    context = this,
                    alarm = updated,
                    minTriggerAfterMillis = now + 61_000L
                )
            }
            updated
        }

        val deadlineReached = isDeadlineFlag || (
            effectiveAlarm.deadlineEnabled &&
                effectiveAlarm.activeDeadlineEpochMillis != null &&
                now >= effectiveAlarm.activeDeadlineEpochMillis - 3_000L
            )

        val episodeStart = if (isTest) now else (effectiveAlarm.firstTriggeredEpochMillis ?: now)
        val activeRinging = ActiveRingingAlarm(
            alarm = effectiveAlarm,
            triggeredAtMillis = now,
            episodeFirstTriggeredMillis = episodeStart,
            isFromSnooze = isSnooze,
            isDeadlineReached = deadlineReached,
            isTestSimulation = isTest,
            missionQuietUntilEpochMillis = null
        )
        AlarmRepository.setActiveRinging(activeRinging)

        acquireWakeLock()

        val notification = buildRingingNotification(activeRinging)
        startForegroundCompat(notification)

        startActiveAlertOutput(effectiveAlarm)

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

        if (TimerRepository.state.value.rearDisplayEnabled && RearDisplayController.hasRearDisplay(this)) {
            RearDisplayController.launchOnRearDisplay(this)
        }

        autoSilenceJob?.cancel()
        autoSilenceJob = serviceScope.launch {
            delay(AUTO_SILENCE_TIMEOUT_MS)
            dismissAlarm(effectiveAlarm.id)
        }
    }

    /**
     * Ducks alarm volume to whisper level and pauses vibration for 20 seconds while
     * the user is actively completing a wake-up mission. Automatically restores full
     * volume & vibration if the user stops interacting for 20 seconds.
     */
    private fun handleMissionQuietPing() {
        val current = AlarmRepository.activeRinging.value ?: return
        val quietUntil = System.currentTimeMillis() + MISSION_QUIET_WINDOW_MS

        soundController.setMissionDucked(true)
        alertController.stopAll()
        AlarmRepository.updateMissionQuietUntil(quietUntil)

        missionQuietJob?.cancel()
        missionQuietJob = serviceScope.launch {
            delay(MISSION_QUIET_WINDOW_MS)
            val stillRinging = AlarmRepository.activeRinging.value ?: return@launch
            AlarmRepository.updateMissionQuietUntil(null)
            soundController.setMissionDucked(false)
            if (stillRinging.alarm.vibrationEnabled) {
                alertController.startAlarmVibration(
                    intensityPercent = stillRinging.alarm.vibrationIntensity,
                    pattern = stillRinging.alarm.vibrationPattern,
                    customTimings = stillRinging.alarm.customVibrationTimings
                )
            }
        }
    }

    private fun startActiveAlertOutput(alarm: AlarmItem) {
        if (alarm.soundEnabled) {
            soundController.startAlarmSound(
                soundUriString = alarm.soundUri,
                startMs = alarm.soundStartMs,
                endMs = alarm.soundEndMs,
                gentleFadeIn = true
            )
        } else {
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

    private fun dismissAlarm(
        alarmId: Long,
        photoPath: String? = null,
        dismissedViaEmergency: Boolean = false,
        providedLogId: Long = -1L
    ) {
        val activeSnapshot = AlarmRepository.activeRinging.value
        // Ignore duplicate dismiss actions after the alarm was already dismissed (prevents duplicate wake logs)
        if (activeAlarmId == -1L && activeSnapshot == null) {
            pendingTriggers.removeAll { it.alarmId == alarmId }
            stopSelfSafely()
            return
        }
        // If dismissing an alarm that is queued (not the currently ringing one), just drop it from the queue
        if (alarmId != -1L && activeAlarmId != -1L && alarmId != activeAlarmId) {
            pendingTriggers.removeAll { it.alarmId == alarmId }
            return
        }

        autoSilenceJob?.cancel()
        missionQuietJob?.cancel()
        soundController.stop()
        alertController.stopAll()
        releaseWakeLock()

        val targetId = if (alarmId != -1L) alarmId else activeAlarmId
        val wasTest = activeIsTest || (activeSnapshot?.isTestSimulation == true)
        val alarm = AlarmRepository.getById(targetId) ?: activeSnapshot?.alarm

        // Record Alarm Wake-Up Log (exact wake clock, snooze count, delay, mission, front-camera photo)
        if (alarm != null) {
            val now = System.currentTimeMillis()
            val scheduledMs = activeSnapshot?.episodeFirstTriggeredMillis
                ?: alarm.firstTriggeredEpochMillis
                ?: activeSnapshot?.triggeredAtMillis
                ?: now
            val snoozeCount = if (wasTest) {
                activeSnapshot?.alarm?.snoozeUsedCount ?: 0
            } else {
                alarm.snoozeUsedCount
            }
            val delaySec = AlarmLogCalculator.computeDelaySeconds(scheduledMs, now)
            val logId = if (providedLogId > 0L) providedLogId else AlarmRepository.nextLogId(this)
            AlarmRepository.addLog(
                AlarmLogEntry(
                    id = logId,
                    alarmId = alarm.id,
                    alarmLabel = alarm.label.ifBlank { "${alarm.formattedPeriodKr} ${alarm.formattedTime12} 알람" },
                    scheduledTimeMillis = scheduledMs,
                    dismissedTimeMillis = now,
                    snoozeCount = snoozeCount,
                    delaySeconds = delaySec,
                    missionType = alarm.missionType,
                    dismissedViaEmergency = dismissedViaEmergency,
                    isTestSimulation = wasTest,
                    photoPath = photoPath?.takeIf { it.isNotBlank() }
                )
            )
        }

        if (!wasTest && alarm != null) {
            notificationManager.cancel(snoozeNotificationId(alarm.id))
            AlarmScheduler.cancelSnooze(this, alarm.id)
            if (!alarm.isRepeating) {
                AlarmRepository.setEnabled(alarm.id, false)
                AlarmScheduler.cancelAllForAlarm(this, alarm.id)
            } else {
                val reset = AlarmRepository.updateRuntimeState(
                    alarmId = alarm.id,
                    snoozeUntilEpochMillis = null,
                    snoozeUsedCount = 0,
                    activeDeadlineEpochMillis = null,
                    firstTriggeredEpochMillis = null
                ) ?: alarm
                if (reset.enabled) {
                    AlarmScheduler.schedulePrimary(
                        context = this,
                        alarm = reset,
                        minTriggerAfterMillis = System.currentTimeMillis() + 61_000L
                    )
                }
            }
        }

        AlarmRepository.setActiveRinging(null)
        activeAlarmId = -1L
        activeIsTest = false
        triggerNextPendingOrStop()
    }

    private fun snoozeAlarm(alarmId: Long) {
        val currentRinging = AlarmRepository.activeRinging.value
        if (activeAlarmId == -1L && currentRinging == null) {
            return
        }
        if (alarmId != -1L && activeAlarmId != -1L && alarmId != activeAlarmId) {
            return
        }
        if (currentRinging != null && !currentRinging.canSnooze) {
            return
        }

        autoSilenceJob?.cancel()
        missionQuietJob?.cancel()
        soundController.stop()
        alertController.stopAll()
        releaseWakeLock()

        if (activeIsTest) {
            AlarmRepository.setActiveRinging(null)
            activeAlarmId = -1L
            activeIsTest = false
            triggerNextPendingOrStop()
            return
        }

        val targetId = if (alarmId != -1L) alarmId else activeAlarmId
        val alarm = AlarmRepository.getById(targetId)
        if (alarm == null || alarm.snoozeMinutes <= 0) {
            dismissAlarm(targetId)
            return
        }

        val now = System.currentTimeMillis()
        val (snoozeTriggerMillis, willHitDeadline) = AlarmScheduleCalculator.computeSnoozeTrigger(
            nowMillis = now,
            snoozeMinutes = alarm.snoozeMinutes,
            deadlineEnabled = alarm.deadlineEnabled,
            activeDeadlineEpochMillis = alarm.activeDeadlineEpochMillis
        )
        val nextSnoozeUsed = alarm.snoozeUsedCount + 1
        val updated = AlarmRepository.updateRuntimeState(
            alarmId = alarm.id,
            snoozeUntilEpochMillis = snoozeTriggerMillis,
            snoozeUsedCount = nextSnoozeUsed,
            activeDeadlineEpochMillis = alarm.activeDeadlineEpochMillis,
            preserveFirstTriggered = true
        ) ?: alarm

        AlarmScheduler.scheduleSnooze(
            context = this,
            alarm = updated,
            snoozeTriggerMillis = snoozeTriggerMillis,
            isDeadlineTrigger = willHitDeadline
        )
        AlarmRepository.setActiveRinging(null)
        activeAlarmId = -1L

        val snoozeNotification = buildSnoozeNotification(updated, snoozeTriggerMillis)
        notificationManager.notify(snoozeNotificationId(updated.id), snoozeNotification)

        triggerNextPendingOrStop()
    }

    private fun triggerNextPendingOrStop() {
        while (pendingTriggers.isNotEmpty()) {
            val next = pendingTriggers.removeFirst()
            val nextAlarm = AlarmRepository.getById(next.alarmId)
            if (nextAlarm != null && nextAlarm.enabled) {
                triggerAlarm(
                    alarmId = next.alarmId,
                    isSnooze = next.isSnooze,
                    isDeadlineFlag = next.isDeadlineFlag,
                    isTest = false
                )
                return
            }
        }
        stopSelfSafely()
    }

    private fun buildCleanupNotification(): Notification {
        return Notification.Builder(this, CHANNEL_ALARM_SNOOZE_ID)
            .setSmallIcon(R.drawable.ic_timer_notification)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("알람 상태 정리 중...")
            .setOngoing(false)
            .build()
    }

    private fun cancelSnoozeOnly(alarmId: Long) {
        if (alarmId == -1L) return
        AlarmScheduler.cancelSnooze(this, alarmId)
        notificationManager.cancel(snoozeNotificationId(alarmId))
        val alarm = AlarmRepository.updateRuntimeState(
            alarmId = alarmId,
            snoozeUntilEpochMillis = null,
            snoozeUsedCount = 0,
            activeDeadlineEpochMillis = null
        )
        if (alarm != null) {
            if (!alarm.isRepeating) {
                AlarmRepository.setEnabled(alarm.id, false)
                AlarmScheduler.cancelAllForAlarm(this, alarm.id)
            } else if (alarm.enabled) {
                AlarmScheduler.schedulePrimary(this, alarm)
            }
        }
        if (activeAlarmId == -1L) {
            stopSelf()
        }
    }

    private fun buildRingingNotification(active: ActiveRingingAlarm): Notification {
        val alarm = active.alarm
        val fullScreenPendingIntent = PendingIntent.getActivity(
            this,
            REQ_RING_ACTIVITY,
            Intent(this, AlarmRingingActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val actions = buildList {
            if (active.isMissionRequiredNow) {
                add(
                    TimerNotificationAction(
                        iconRes = android.R.drawable.ic_lock_idle_alarm,
                        title = "${alarm.missionType.shortLabel} 미션",
                        intent = fullScreenPendingIntent
                    )
                )
            } else {
                add(
                    TimerNotificationAction(
                        iconRes = android.R.drawable.ic_menu_close_clear_cancel,
                        title = "알람 끄기",
                        intent = servicePendingIntent(ACTION_DISMISS, alarm.id, REQ_DISMISS)
                    )
                )
            }

            if (active.canSnooze) {
                add(
                    TimerNotificationAction(
                        iconRes = android.R.drawable.ic_popup_reminder,
                        title = "${alarm.snoozeMinutes}분 뒤",
                        intent = servicePendingIntent(ACTION_SNOOZE, alarm.id, REQ_SNOOZE)
                    )
                )
            }
        }

        return HyperIslandHelper.buildAlarmRingingNotification(
            context = this,
            channelId = CHANNEL_ALARM_RINGING_ID,
            alarm = alarm,
            palette = TimerRepository.state.value.themePalette,
            fullScreenIntent = fullScreenPendingIntent,
            actions = actions
        )
    }

    private fun buildSnoozeNotification(alarm: AlarmItem, snoozeAtMillis: Long): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            REQ_OPEN_APP,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelSnoozeAction = TimerNotificationAction(
            iconRes = android.R.drawable.ic_menu_close_clear_cancel,
            title = "스누즈 해제",
            intent = servicePendingIntent(
                ACTION_CANCEL_SNOOZE,
                alarm.id,
                REQ_CANCEL_SNOOZE + (alarm.id.toInt() and 0xFF)
            )
        )

        return HyperIslandHelper.buildAlarmSnoozeNotification(
            context = this,
            channelId = CHANNEL_ALARM_SNOOZE_ID,
            alarm = alarm,
            snoozeAtMillis = snoozeAtMillis,
            palette = TimerRepository.state.value.themePalette,
            contentIntent = openAppIntent,
            cancelAction = cancelSnoozeAction
        )
    }

    private fun servicePendingIntent(action: String, alarmId: Long, requestCode: Int): PendingIntent {
        val intent = Intent(this, AlarmForegroundService::class.java).apply {
            this.action = action
            putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                RINGING_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(RINGING_NOTIFICATION_ID, notification)
        }
    }

    private fun stopSelfSafely() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        notificationManager.cancel(RINGING_NOTIFICATION_ID)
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
                acquire(AUTO_SILENCE_TIMEOUT_MS + 30_000L)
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

    private fun createNotificationChannels() {
        val ringingChannel = NotificationChannel(
            CHANNEL_ALARM_RINGING_ID,
            getString(R.string.notification_channel_alarm_ringing),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = getString(R.string.notification_channel_alarm_ringing_desc)
            setSound(null, null)
            enableVibration(false)
            setBypassDnd(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val snoozeChannel = NotificationChannel(
            CHANNEL_ALARM_SNOOZE_ID,
            getString(R.string.notification_channel_alarm_snooze),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = getString(R.string.notification_channel_alarm_snooze_desc)
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        notificationManager.createNotificationChannel(ringingChannel)
        notificationManager.createNotificationChannel(snoozeChannel)
    }

    override fun onDestroy() {
        autoSilenceJob?.cancel()
        missionQuietJob?.cancel()
        pendingTriggers.clear()
        soundController.release()
        alertController.stopAll()
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_TRIGGER_ALARM = "com.liquidglass.timer.alarm.ACTION_TRIGGER"
        const val ACTION_MISSION_ACTIVITY = "com.liquidglass.timer.alarm.ACTION_MISSION_ACTIVITY"
        const val ACTION_SILENCE_FOR_CAPTURE = "com.liquidglass.timer.alarm.ACTION_SILENCE_FOR_CAPTURE"
        const val ACTION_DISMISS = "com.liquidglass.timer.alarm.ACTION_DISMISS"
        const val ACTION_SNOOZE = "com.liquidglass.timer.alarm.ACTION_SNOOZE"
        const val ACTION_CANCEL_SNOOZE = "com.liquidglass.timer.alarm.ACTION_CANCEL_SNOOZE"

        const val EXTRA_PHOTO_PATH = "extra_wake_photo_path"
        const val EXTRA_EMERGENCY_DISMISS = "extra_emergency_dismiss"
        const val EXTRA_LOG_ID = "extra_wake_log_id"

        private const val CHANNEL_ALARM_RINGING_ID = "alarm_ringing_channel"
        private const val CHANNEL_ALARM_SNOOZE_ID = "alarm_snooze_channel"
        private const val RINGING_NOTIFICATION_ID = 2001

        private const val REQ_RING_ACTIVITY = 210
        private const val REQ_DISMISS = 211
        private const val REQ_SNOOZE = 212
        private const val REQ_OPEN_APP = 213
        private const val REQ_CANCEL_SNOOZE = 220

        private const val AUTO_SILENCE_TIMEOUT_MS = 15 * 60_000L
        private const val MISSION_QUIET_WINDOW_MS = 20_000L

        fun snoozeNotificationId(alarmId: Long): Int = 2200 + (alarmId.toInt() and 0xFF)

        fun sendAction(
            context: Context,
            action: String,
            alarmId: Long,
            photoPath: String? = null,
            dismissedViaEmergency: Boolean = false,
            logId: Long = -1L
        ) {
            val intent = Intent(context, AlarmForegroundService::class.java).apply {
                this.action = action
                putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
                if (!photoPath.isNullOrBlank()) putExtra(EXTRA_PHOTO_PATH, photoPath)
                if (dismissedViaEmergency) putExtra(EXTRA_EMERGENCY_DISMISS, true)
                if (logId > 0L) putExtra(EXTRA_LOG_ID, logId)
            }
            if (action == ACTION_TRIGGER_ALARM) {
                runCatching { ContextCompat.startForegroundService(context, intent) }
            } else {
                runCatching { context.startService(intent) }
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
