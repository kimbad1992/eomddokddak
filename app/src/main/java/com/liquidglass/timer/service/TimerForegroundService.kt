package com.liquidglass.timer.service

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
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.liquidglass.timer.MainActivity
import com.liquidglass.timer.R
import com.liquidglass.timer.alert.AlertController
import com.liquidglass.timer.data.TimerRepository
import com.liquidglass.timer.model.TimerStatus
import com.liquidglass.timer.model.formatMillisToClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class TimerForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var tickJob: Job? = null
    private val wearablePulseLock = Any()
    private var wearablePulseJob: Job? = null
    private var wearablePulseGeneration: Long = 0L

    private lateinit var notificationManager: NotificationManager
    private lateinit var alertController: AlertController
    private var wakeLock: PowerManager.WakeLock? = null

    private var totalDurationMillis: Long = 0L
    private var remainingMillis: Long = 0L
    private var endElapsedRealtime: Long = 0L
    private var endEpochMillis: Long = 0L
    private var lastNotifiedClockText: String = ""

    override fun onCreate() {
        super.onCreate()
        TimerRepository.initialize(this)
        notificationManager = getSystemService(NotificationManager::class.java)
        alertController = AlertController(this)
        createNotificationChannels()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val duration = intent.getLongExtra(EXTRA_DURATION_MILLIS, 0L)
                if (duration > 0L) {
                    startTimer(duration)
                } else {
                    stopSelfSafely()
                }
            }
            ACTION_PAUSE -> pauseTimer()
            ACTION_RESUME -> resumeTimer()
            ACTION_ADD_ONE_MINUTE -> addOneMinute()
            ACTION_RESET, ACTION_STOP_ALARM -> resetTimer()
            ACTION_REFRESH_ALERT -> refreshActiveState()
        }
        return START_NOT_STICKY
    }

    private fun startTimer(durationMillis: Long) {
        alertController.stopAll()
        stopWearableFinishedPulseLoop()
        tickJob?.cancel()

        totalDurationMillis = durationMillis
        remainingMillis = durationMillis
        endElapsedRealtime = SystemClock.elapsedRealtime() + durationMillis
        endEpochMillis = System.currentTimeMillis() + durationMillis
        lastNotifiedClockText = ""

        TimerRepository.markRunning(totalDurationMillis, remainingMillis, endEpochMillis)
        acquireWakeLock(durationMillis + WAKE_LOCK_BUFFER_MS)
        startForegroundCompat(buildLiveNotification(remainingMillis, isPaused = false))
        launchTickLoop()
    }

    private fun pauseTimer() {
        if (TimerRepository.state.value.status != TimerStatus.RUNNING) return
        tickJob?.cancel()
        remainingMillis = (endElapsedRealtime - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        releaseWakeLock()
        TimerRepository.markPaused(remainingMillis)
        notificationManager.notify(
            NOTIFICATION_ID,
            buildLiveNotification(remainingMillis, isPaused = true)
        )
    }

    private fun resumeTimer() {
        val currentState = TimerRepository.state.value
        if (currentState.status != TimerStatus.PAUSED || remainingMillis <= 0L) return

        endElapsedRealtime = SystemClock.elapsedRealtime() + remainingMillis
        endEpochMillis = System.currentTimeMillis() + remainingMillis
        lastNotifiedClockText = ""

        TimerRepository.markRunning(totalDurationMillis, remainingMillis, endEpochMillis)
        acquireWakeLock(remainingMillis + WAKE_LOCK_BUFFER_MS)
        startForegroundCompat(buildLiveNotification(remainingMillis, isPaused = false))
        launchTickLoop()
    }

    private fun addOneMinute() {
        val currentState = TimerRepository.state.value
        when (currentState.status) {
            TimerStatus.RUNNING -> {
                totalDurationMillis += ONE_MINUTE_MS
                endElapsedRealtime += ONE_MINUTE_MS
                endEpochMillis += ONE_MINUTE_MS
                remainingMillis = (endElapsedRealtime - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                TimerRepository.markRunning(totalDurationMillis, remainingMillis, endEpochMillis)
                acquireWakeLock(remainingMillis + WAKE_LOCK_BUFFER_MS)
                notificationManager.notify(
                    NOTIFICATION_ID,
                    buildLiveNotification(remainingMillis, isPaused = false)
                )
            }
            TimerStatus.PAUSED -> {
                totalDurationMillis += ONE_MINUTE_MS
                remainingMillis += ONE_MINUTE_MS
                TimerRepository.markPaused(remainingMillis)
                notificationManager.notify(
                    NOTIFICATION_ID,
                    buildLiveNotification(remainingMillis, isPaused = true)
                )
            }
            TimerStatus.FINISHED -> {
                startTimer(ONE_MINUTE_MS)
            }
            TimerStatus.IDLE -> Unit
        }
    }

    private fun resetTimer() {
        tickJob?.cancel()
        alertController.stopAll()
        stopWearableFinishedPulseLoop()
        releaseWakeLock()
        TimerRepository.markIdle()
        stopSelfSafely()
    }

    private fun refreshActiveState() {
        val current = TimerRepository.state.value
        when (current.status) {
            TimerStatus.FINISHED -> {
                alertController.startAlarmVibration(
                    intensityPercent = current.vibrationIntensity,
                    pattern = current.vibrationPattern,
                    customTimings = current.customVibrationTimings
                )
                notificationManager.notify(NOTIFICATION_ID, buildFinishedNotification())
            }
            TimerStatus.RUNNING -> {
                notificationManager.notify(
                    NOTIFICATION_ID,
                    buildLiveNotification(remainingMillis, isPaused = false)
                )
            }
            TimerStatus.PAUSED -> {
                notificationManager.notify(
                    NOTIFICATION_ID,
                    buildLiveNotification(remainingMillis, isPaused = true)
                )
            }
            TimerStatus.IDLE -> Unit
        }
    }

    private fun launchTickLoop() {
        tickJob?.cancel()
        tickJob = serviceScope.launch {
            while (isActive) {
                val left = (endElapsedRealtime - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                remainingMillis = left
                if (left <= 0L) {
                    onTimerFinished()
                    break
                }
                TimerRepository.updateRemaining(left, endEpochMillis)

                val clockText = formatMillisToClock(left)
                if (clockText != lastNotifiedClockText) {
                    lastNotifiedClockText = clockText
                    notificationManager.notify(
                        NOTIFICATION_ID,
                        buildLiveNotification(left, isPaused = false)
                    )
                }
                delay(TICK_INTERVAL_MS)
            }
        }
    }

    private fun onTimerFinished() {
        remainingMillis = 0L
        TimerRepository.markFinished()

        val current = TimerRepository.state.value
        alertController.startAlarmVibration(
            intensityPercent = current.vibrationIntensity,
            pattern = current.vibrationPattern,
            customTimings = current.customVibrationTimings
        )
        acquireWakeLock(ALARM_WAKE_LOCK_MS)
        startForegroundCompat(buildFinishedNotification())
        startWearableFinishedPulseLoop(current.vibrationStrengthLabel)
    }

    private fun stopWearableFinishedPulseLoop() {
        synchronized(wearablePulseLock) {
            wearablePulseGeneration += 1L
            wearablePulseJob?.cancel()
            wearablePulseJob = null
            WearableNotificationBridge.cancelTimerFinishedAlert(this)
        }
    }

    private fun startWearableFinishedPulseLoop(vibrationLabel: String) {
        val generation: Long
        synchronized(wearablePulseLock) {
            wearablePulseGeneration += 1L
            generation = wearablePulseGeneration
            wearablePulseJob?.cancel()
            wearablePulseJob = null
            if (!WearableNotificationBridge.isEnabled()) return
            WearableNotificationBridge.postTimerFinishedAlert(
                context = this,
                vibrationLabel = vibrationLabel,
                pulseIndex = 0,
                elapsedMillis = 0L,
                cancelPrior = true
            )
        }

        if (WearableNotificationBridge.repeatPulseIntervalMs() <= 0L) return

        val startedElapsedMs = SystemClock.elapsedRealtime()

        val job = serviceScope.launch {
            var pulseIndex = 0
            var lastShownSec = 0L
            while (isActive) {
                val intervalMs = WearableNotificationBridge.repeatPulseIntervalMs()
                if (intervalMs <= 0L) break
                val waitBeforeCancelMs = (intervalMs - WearableNotificationBridge.CANCEL_BEFORE_REPOST_GAP_MS)
                    .coerceAtLeast(500L)
                delay(waitBeforeCancelMs)

                val shouldProceedBeforeCancel = synchronized(wearablePulseLock) {
                    if (generation != wearablePulseGeneration) return@synchronized false
                    val current = TimerRepository.state.value
                    if (!WearableNotificationBridge.isEnabled() || current.status != TimerStatus.FINISHED) {
                        WearableNotificationBridge.cancelTimerFinishedAlert(this@TimerForegroundService)
                        return@synchronized false
                    }
                    if (WearableNotificationBridge.repeatPulseIntervalMs() <= 0L) {
                        return@synchronized false
                    }
                    val elapsedBeforeCancel = SystemClock.elapsedRealtime() - startedElapsedMs
                    if (elapsedBeforeCancel >= WearableNotificationBridge.TIMER_MAX_PULSE_DURATION_MS) {
                        return@synchronized false
                    }
                    WearableNotificationBridge.cancelTimerFinishedAlert(this@TimerForegroundService)
                    true
                }
                if (!shouldProceedBeforeCancel) break

                delay(WearableNotificationBridge.CANCEL_BEFORE_REPOST_GAP_MS)

                val posted = synchronized(wearablePulseLock) {
                    if (generation != wearablePulseGeneration) return@synchronized false
                    val current = TimerRepository.state.value
                    if (!WearableNotificationBridge.isEnabled() || current.status != TimerStatus.FINISHED) {
                        return@synchronized false
                    }
                    val elapsedNow = (SystemClock.elapsedRealtime() - startedElapsedMs).coerceAtLeast(0L)
                    if (elapsedNow >= WearableNotificationBridge.TIMER_MAX_PULSE_DURATION_MS) {
                        return@synchronized false
                    }
                    pulseIndex += 1
                    val rawSec = (elapsedNow / 1_000L).coerceAtLeast(pulseIndex.toLong())
                    val monotonicSec = maxOf(rawSec, lastShownSec + 1L)
                    lastShownSec = monotonicSec
                    WearableNotificationBridge.postTimerFinishedAlert(
                        context = this@TimerForegroundService,
                        vibrationLabel = current.vibrationStrengthLabel,
                        pulseIndex = pulseIndex,
                        elapsedMillis = monotonicSec * 1_000L,
                        cancelPrior = false
                    )
                    true
                }
                if (!posted) break
            }
        }

        synchronized(wearablePulseLock) {
            if (generation == wearablePulseGeneration) {
                wearablePulseJob = job
            } else {
                job.cancel()
            }
        }
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopSelfSafely() {
        stopWearableFinishedPulseLoop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        notificationManager.cancel(NOTIFICATION_ID)
        stopSelf()
    }

    private fun acquireWakeLock(timeoutMs: Long) {
        releaseWakeLock()
        try {
            val powerManager = getSystemService(PowerManager::class.java)
            wakeLock = powerManager?.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "LiquidGlassTimer::CountdownWakeLock"
            )?.apply {
                setReferenceCounted(false)
                acquire(timeoutMs.coerceAtMost(MAX_WAKE_LOCK_MS))
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.let {
                if (it.isHeld) {
                    it.release()
                }
            }
        } catch (_: Exception) {
        }
        wakeLock = null
    }

    private fun createNotificationChannels() {
        // IMPORTANCE_DEFAULT (silent) keeps this channel eligible for both
        // Android 16 Live Updates and Xiaomi Hyper Island promotion.
        val liveIslandChannel = NotificationChannel(
            CHANNEL_LIVE_ISLAND_ID,
            getString(R.string.notification_channel_running),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = getString(R.string.notification_channel_running_desc)
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val finishedChannel = NotificationChannel(
            CHANNEL_FINISHED_ID,
            getString(R.string.notification_channel_finished),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = getString(R.string.notification_channel_finished_desc)
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        notificationManager.createNotificationChannel(liveIslandChannel)
        notificationManager.createNotificationChannel(finishedChannel)
    }

    private fun buildLiveNotification(remaining: Long, isPaused: Boolean): Notification {
        val state = TimerRepository.state.value
        val status = if (isPaused) TimerStatus.PAUSED else TimerStatus.RUNNING
        val clockText = formatMillisToClock(remaining)
        val contentText = if (isPaused) {
            "$clockText · 일시정지됨"
        } else {
            "$clockText 남음 · ${state.headerBadgeLabel}"
        }

        val toggleAction = if (isPaused) {
            TimerNotificationAction(
                iconRes = android.R.drawable.ic_media_play,
                title = "재개",
                intent = servicePendingIntent(ACTION_RESUME, REQ_TOGGLE)
            )
        } else {
            TimerNotificationAction(
                iconRes = android.R.drawable.ic_media_pause,
                title = "일시정지",
                intent = servicePendingIntent(ACTION_PAUSE, REQ_TOGGLE)
            )
        }

        val resetAction = TimerNotificationAction(
            iconRes = android.R.drawable.ic_menu_close_clear_cancel,
            title = "초기화",
            intent = servicePendingIntent(ACTION_RESET, REQ_RESET)
        )

        return HyperIslandHelper.buildTimerNotification(
            context = this,
            channelId = CHANNEL_LIVE_ISLAND_ID,
            title = getString(R.string.app_name),
            contentText = contentText,
            status = status,
            remainingMillis = remaining,
            elapsedProgressPercent = state.elapsedProgressPercent,
            endEpochMillis = if (isPaused) null else endEpochMillis,
            palette = state.themePalette,
            contentIntent = openAppPendingIntent(),
            actions = listOf(toggleAction, resetAction)
        )
    }

    private fun buildFinishedNotification(): Notification {
        val state = TimerRepository.state.value

        val stopAction = TimerNotificationAction(
            iconRes = android.R.drawable.ic_menu_close_clear_cancel,
            title = "진동 끄기",
            intent = broadcastTimerActionIntent(TimerActionReceiver.ACTION_STOP_TIMER, REQ_STOP)
        )

        val addOneMinAction = TimerNotificationAction(
            iconRes = android.R.drawable.ic_input_add,
            title = "+1분",
            intent = broadcastTimerActionIntent(TimerActionReceiver.ACTION_ADD_ONE_MINUTE, REQ_ADD_MIN)
        )

        return HyperIslandHelper.buildTimerNotification(
            context = this,
            channelId = CHANNEL_FINISHED_ID,
            title = "타이머 완료",
            contentText = "설정한 시간이 종료되었습니다 (${state.vibrationStrengthLabel})",
            status = TimerStatus.FINISHED,
            remainingMillis = 0L,
            elapsedProgressPercent = 100,
            endEpochMillis = null,
            palette = state.themePalette,
            contentIntent = openAppPendingIntent(),
            actions = listOf(stopAction, addOneMinAction)
        )
    }

    private fun openAppPendingIntent(): PendingIntent {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            REQ_OPEN_APP,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, TimerForegroundService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun broadcastTimerActionIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, TimerActionReceiver::class.java).setAction(action)
        return PendingIntent.getBroadcast(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    override fun onDestroy() {
        tickJob?.cancel()
        alertController.stopAll()
        stopWearableFinishedPulseLoop()
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.liquidglass.timer.action.START"
        const val ACTION_PAUSE = "com.liquidglass.timer.action.PAUSE"
        const val ACTION_RESUME = "com.liquidglass.timer.action.RESUME"
        const val ACTION_RESET = "com.liquidglass.timer.action.RESET"
        const val ACTION_ADD_ONE_MINUTE = "com.liquidglass.timer.action.ADD_ONE_MINUTE"
        const val ACTION_STOP_ALARM = "com.liquidglass.timer.action.STOP_ALARM"
        const val ACTION_REFRESH_ALERT = "com.liquidglass.timer.action.REFRESH_ALERT"

        const val EXTRA_DURATION_MILLIS = "extra_duration_millis"

        private const val CHANNEL_LIVE_ISLAND_ID = "timer_hyper_island_channel"
        private const val CHANNEL_FINISHED_ID = "timer_finished_channel"
        private const val NOTIFICATION_ID = 1001

        private const val REQ_OPEN_APP = 10
        private const val REQ_TOGGLE = 11
        private const val REQ_RESET = 12
        private const val REQ_STOP = 13
        private const val REQ_ADD_MIN = 14

        private const val TICK_INTERVAL_MS = 50L
        private const val ONE_MINUTE_MS = 60_000L
        private const val WAKE_LOCK_BUFFER_MS = 120_000L
        private const val ALARM_WAKE_LOCK_MS = 5 * 60_000L
        private const val MAX_WAKE_LOCK_MS = 12 * 60 * 60_000L

        fun sendAction(
            context: Context,
            action: String,
            durationMillis: Long? = null,
            useForegroundStart: Boolean = false
        ) {
            val intent = Intent(context, TimerForegroundService::class.java).apply {
                this.action = action
                if (durationMillis != null) {
                    putExtra(EXTRA_DURATION_MILLIS, durationMillis)
                }
            }
            if (useForegroundStart) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
