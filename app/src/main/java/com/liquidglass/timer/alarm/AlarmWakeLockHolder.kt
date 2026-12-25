package com.liquidglass.timer.alarm

import android.content.Context
import android.os.PowerManager

/**
 * Process-wide handoff PARTIAL_WAKE_LOCK bridging the gap between
 * [AlarmReceiver.onReceive] returning and [AlarmForegroundService.onStartCommand]
 * acquiring its own ringing wake lock, preventing CPU re-sleep in Doze / HyperOS.
 */
object AlarmWakeLockHolder {

    private const val HANDOFF_TAG = "Eomddokddak::AlarmHandoffWakeLock"
    private const val HANDOFF_TIMEOUT_MS = 20_000L

    @Volatile
    private var handoffLock: PowerManager.WakeLock? = null

    @Synchronized
    fun acquireHandoff(context: Context) {
        try {
            val pm = context.applicationContext.getSystemService(PowerManager::class.java) ?: return
            val existing = handoffLock
            val lock = existing ?: pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, HANDOFF_TAG).apply {
                setReferenceCounted(false)
                handoffLock = this
            }
            lock.acquire(HANDOFF_TIMEOUT_MS)
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun releaseHandoff() {
        try {
            handoffLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {
        }
        handoffLock = null
    }
}
