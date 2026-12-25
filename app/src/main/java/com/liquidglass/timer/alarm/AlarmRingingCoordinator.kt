package com.liquidglass.timer.alarm

/**
 * Pure-Kotlin deterministic state machine driving [AlarmForegroundService].
 *
 * Encapsulates all concurrency-sensitive and edge-case policies so they can be
 * exhaustively unit-tested on JVM without Android framework dependencies:
 * - Smart overlapping alarm queue with deadline & unattended-timeout preemption
 * - Atomic A -> B alarm handoff (never dropping activeRinging to null when another alarm waits)
 * - Real-time deadline escalation while an alarm is still ringing
 * - Auto-timeout policy (1x automatic snooze when available, else missed-alarm log & notification)
 * - Camera capture watchdog so activity death mid-capture never leaves a stuck silent alarm
 */
class AlarmRingingCoordinator(
    private val autoSilenceTimeoutMs: Long = DEFAULT_AUTO_SILENCE_TIMEOUT_MS,
    private val unattendedPreemptMs: Long = DEFAULT_UNATTENDED_PREEMPT_MS,
    private val captureWatchdogMs: Long = DEFAULT_CAPTURE_WATCHDOG_MS,
    private val deadlineToleranceMs: Long = DEFAULT_DEADLINE_TOLERANCE_MS,
    private val repeatMinRescheduleGapMs: Long = DEFAULT_REPEAT_RESCHEDULE_GAP_MS
) {

    data class PendingAlarmTrigger(
        val alarmId: Long,
        val isSnooze: Boolean,
        val isDeadlineFlag: Boolean,
        val originallyFiredAtMillis: Long
    )

    enum class DismissReason {
        USER,
        AUTO_TIMEOUT,
        PREEMPTED_MISSED,
        EXTERNAL_CANCEL,
        CAPTURE_WATCHDOG
    }

    sealed interface Effect {
        data class CancelSnoozeNotification(val alarmId: Long) : Effect
        data class CancelSnoozeScheduleAndNotif(val alarmId: Long) : Effect
        data class DisableOneShotAlarm(val alarmId: Long) : Effect
        data class DeleteOneShotAlarm(val alarmId: Long) : Effect
        data class PersistRuntimeState(
            val alarmId: Long,
            val snoozeUntilEpochMillis: Long?,
            val snoozeUsedCount: Int,
            val activeDeadlineEpochMillis: Long?,
            val firstTriggeredEpochMillis: Long?,
            val preserveFirstTriggered: Boolean = false
        ) : Effect

        data class ScheduleRepeatingPrimary(
            val alarmId: Long,
            val minTriggerAfterMillis: Long
        ) : Effect

        data class ScheduleSnooze(
            val alarmId: Long,
            val snoozeTriggerMillis: Long,
            val isDeadlineTrigger: Boolean
        ) : Effect

        data class PostSnoozeNotification(
            val alarmId: Long,
            val snoozeTriggerMillis: Long
        ) : Effect

        data class RecordWakeLog(
            val alarm: AlarmItem,
            val scheduledTimeMillis: Long,
            val dismissedTimeMillis: Long,
            val snoozeCount: Int,
            val dismissedViaEmergency: Boolean,
            val isTestSimulation: Boolean,
            val missedByTimeout: Boolean,
            val photoPath: String?,
            val providedLogId: Long
        ) : Effect

        data class PostMissedAlarmNotification(
            val alarm: AlarmItem,
            val missedAtMillis: Long
        ) : Effect

        data class StartRinging(
            val active: ActiveRingingAlarm,
            val launchActivity: Boolean
        ) : Effect

        data class UpdateRinging(val active: ActiveRingingAlarm) : Effect
        data object SilenceAudioAndVibration : Effect
        data class ArmAutoSilence(val alarmId: Long, val timeoutMs: Long) : Effect
        data class ArmDeadlineWatch(val alarmId: Long, val deadlineEpochMillis: Long) : Effect
        data class ArmCaptureWatchdog(val alarmId: Long, val timeoutMs: Long) : Effect
        data object CancelTimers : Effect
        data object ClearActiveAndStopService : Effect
    }

    var active: ActiveRingingAlarm? = null
        private set

    var isCapturingDismiss: Boolean = false
        private set

    private var lastMissionInteractionMillis: Long? = null
    private val pendingQueue = ArrayDeque<PendingAlarmTrigger>()

    val activeAlarmId: Long
        get() = active?.alarm?.id ?: -1L

    val activeIsTest: Boolean
        get() = active?.isTestSimulation == true

    val queuedAlarmIds: List<Long>
        get() = pendingQueue.map { it.alarmId }

    fun onTrigger(
        loaded: AlarmItem?,
        alarmId: Long,
        isSnooze: Boolean,
        isDeadlineFlag: Boolean,
        isTest: Boolean,
        nowMillis: Long,
        lookupAlarm: (Long) -> AlarmItem?
    ): List<Effect> {
        if (loaded == null || (!isTest && !loaded.enabled)) {
            return if (active == null) listOf(Effect.ClearActiveAndStopService) else emptyList()
        }

        val current = active
        if (current != null) {
            // 1. Same alarm triggered again: escalate to deadline if flagged, else ignore duplicate
            if (loaded.id == current.alarm.id && isTest == current.isTestSimulation) {
                if (isDeadlineFlag && !current.isDeadlineReached) {
                    val escalated = current.copy(isDeadlineReached = true)
                    active = escalated
                    return listOf(Effect.UpdateRinging(escalated))
                }
                return emptyList()
            }

            // 2. Test simulation must never interrupt a real ringing alarm
            if (isTest && !current.isTestSimulation) {
                return emptyList()
            }

            // 3. Real alarm cleanly preempts a test simulation
            if (!isTest && current.isTestSimulation) {
                val effects = mutableListOf<Effect>(Effect.CancelTimers, Effect.SilenceAudioAndVibration)
                active = null
                isCapturingDismiss = false
                lastMissionInteractionMillis = null
                effects += activateAlarm(
                    alarm = loaded,
                    isSnooze = isSnooze,
                    isDeadlineFlag = isDeadlineFlag,
                    isTest = false,
                    originallyFiredAtMillis = nowMillis,
                    nowMillis = nowMillis
                )
                return effects
            }

            // 4. Real alarm B arrived while real alarm A is still active
            val incomingIsDeadline = isDeadlineFlag || (
                loaded.deadlineEnabled &&
                    loaded.activeDeadlineEpochMillis != null &&
                    nowMillis >= loaded.activeDeadlineEpochMillis - deadlineToleranceMs
                )
            val lastActivity = maxOf(current.triggeredAtMillis, lastMissionInteractionMillis ?: 0L)
            val currentIsUnattended = !isCapturingDismiss && (nowMillis - lastActivity >= unattendedPreemptMs)
            val shouldPreempt = !isCapturingDismiss && (
                (incomingIsDeadline && !current.isDeadlineReached) || currentIsUnattended
                )

            if (shouldPreempt) {
                val effects = mutableListOf<Effect>()
                effects += resolveCurrentForPreemption(current, nowMillis, lookupAlarm)
                effects += activateAlarm(
                    alarm = loaded,
                    isSnooze = isSnooze,
                    isDeadlineFlag = isDeadlineFlag,
                    isTest = false,
                    originallyFiredAtMillis = nowMillis,
                    nowMillis = nowMillis
                )
                return effects
            }

            // Otherwise enqueue B cleanly and show queued count on A
            val effects = mutableListOf<Effect>()
            val existingIdx = pendingQueue.indexOfFirst { it.alarmId == loaded.id }
            if (existingIdx >= 0) {
                val existing = pendingQueue[existingIdx]
                pendingQueue[existingIdx] = existing.copy(
                    isSnooze = existing.isSnooze || isSnooze,
                    isDeadlineFlag = existing.isDeadlineFlag || isDeadlineFlag
                )
            } else {
                pendingQueue.addLast(
                    PendingAlarmTrigger(
                        alarmId = loaded.id,
                        isSnooze = isSnooze,
                        isDeadlineFlag = isDeadlineFlag,
                        originallyFiredAtMillis = nowMillis
                    )
                )
                // Safeguard next repeating trigger right away in case OS kills process while queued
                if (loaded.isRepeating && loaded.enabled && !isSnooze) {
                    effects += Effect.ScheduleRepeatingPrimary(
                        alarmId = loaded.id,
                        minTriggerAfterMillis = nowMillis + repeatMinRescheduleGapMs
                    )
                }
            }
            val updatedActive = current.copy(queuedCount = pendingQueue.size)
            active = updatedActive
            effects += Effect.UpdateRinging(updatedActive)
            return effects
        }

        return activateAlarm(
            alarm = loaded,
            isSnooze = isSnooze,
            isDeadlineFlag = isDeadlineFlag,
            isTest = isTest,
            originallyFiredAtMillis = nowMillis,
            nowMillis = nowMillis
        )
    }

    fun onMissionActivity(nowMillis: Long) {
        if (active != null) {
            lastMissionInteractionMillis = nowMillis
        }
    }

    fun onDeadlineReachedTick(alarmId: Long, nowMillis: Long): List<Effect> {
        val current = active ?: return emptyList()
        if (current.alarm.id != alarmId || current.isTestSimulation || current.isDeadlineReached) {
            return emptyList()
        }
        val deadline = current.alarm.activeDeadlineEpochMillis ?: return emptyList()
        if (nowMillis < deadline - deadlineToleranceMs) return emptyList()
        val escalated = current.copy(isDeadlineReached = true)
        active = escalated
        return listOf(Effect.UpdateRinging(escalated))
    }

    fun onSilenceForCapture(alarmId: Long): List<Effect> {
        val current = active ?: return emptyList()
        if (alarmId != -1L && current.alarm.id != alarmId) return emptyList()
        isCapturingDismiss = true
        return listOf(
            Effect.SilenceAudioAndVibration,
            Effect.ArmCaptureWatchdog(current.alarm.id, captureWatchdogMs)
        )
    }

    fun onCaptureWatchdogTimeout(
        alarmId: Long,
        nowMillis: Long,
        lookupAlarm: (Long) -> AlarmItem?
    ): List<Effect> {
        val current = active ?: return emptyList()
        if (current.alarm.id != alarmId || !isCapturingDismiss) return emptyList()
        return onDismiss(
            alarmId = alarmId,
            nowMillis = nowMillis,
            photoPath = null,
            dismissedViaEmergency = false,
            providedLogId = -1L,
            reason = DismissReason.CAPTURE_WATCHDOG,
            lookupAlarm = lookupAlarm
        )
    }

    fun onDismiss(
        alarmId: Long,
        nowMillis: Long,
        photoPath: String? = null,
        dismissedViaEmergency: Boolean = false,
        providedLogId: Long = -1L,
        reason: DismissReason = DismissReason.USER,
        lookupAlarm: (Long) -> AlarmItem?
    ): List<Effect> {
        val current = active
        if (current == null) {
            pendingQueue.removeAll { it.alarmId == alarmId }
            return listOf(Effect.ClearActiveAndStopService)
        }

        // If targeting a queued (non-active) alarm, remove from queue and refresh badge
        if (alarmId != -1L && alarmId != current.alarm.id) {
            val removed = pendingQueue.removeAll { it.alarmId == alarmId }
            return if (removed) {
                val updated = current.copy(queuedCount = pendingQueue.size)
                active = updated
                listOf(Effect.UpdateRinging(updated))
            } else {
                emptyList()
            }
        }

        val effects = mutableListOf<Effect>(Effect.CancelTimers, Effect.SilenceAudioAndVibration)
        val latestAlarm = lookupAlarm(current.alarm.id) ?: current.alarm
        val wasTest = current.isTestSimulation
        val isMissed = reason == DismissReason.AUTO_TIMEOUT || reason == DismissReason.PREEMPTED_MISSED

        if (reason != DismissReason.EXTERNAL_CANCEL) {
            val scheduledMs = current.episodeFirstTriggeredMillis
            val snoozeCount = if (wasTest) current.alarm.snoozeUsedCount else latestAlarm.snoozeUsedCount
            effects += Effect.RecordWakeLog(
                alarm = latestAlarm,
                scheduledTimeMillis = scheduledMs,
                dismissedTimeMillis = nowMillis,
                snoozeCount = snoozeCount,
                dismissedViaEmergency = dismissedViaEmergency,
                isTestSimulation = wasTest,
                missedByTimeout = isMissed,
                photoPath = photoPath?.takeIf { it.isNotBlank() },
                providedLogId = providedLogId
            )
        }

        if (isMissed && !wasTest) {
            effects += Effect.PostMissedAlarmNotification(
                alarm = latestAlarm,
                missedAtMillis = current.triggeredAtMillis
            )
        }

        if (!wasTest) {
            effects += finalizeNonTestAlarmOnDismiss(
                alarm = latestAlarm,
                nowMillis = nowMillis,
                isMissed = isMissed || reason == DismissReason.EXTERNAL_CANCEL
            )
        }

        active = null
        isCapturingDismiss = false
        lastMissionInteractionMillis = null

        effects += promoteNextPendingOrStop(nowMillis, lookupAlarm)
        return effects
    }

    fun onSnooze(
        alarmId: Long,
        nowMillis: Long,
        lookupAlarm: (Long) -> AlarmItem?
    ): List<Effect> {
        val current = active ?: return emptyList()
        if (alarmId != -1L && alarmId != current.alarm.id) return emptyList()
        if (!current.canSnooze) return emptyList()

        val effects = mutableListOf<Effect>(Effect.CancelTimers, Effect.SilenceAudioAndVibration)
        if (current.isTestSimulation) {
            active = null
            isCapturingDismiss = false
            lastMissionInteractionMillis = null
            effects += promoteNextPendingOrStop(nowMillis, lookupAlarm)
            return effects
        }

        val latestAlarm = lookupAlarm(current.alarm.id) ?: current.alarm
        if (latestAlarm.snoozeMinutes <= 0) {
            return onDismiss(
                alarmId = current.alarm.id,
                nowMillis = nowMillis,
                reason = DismissReason.USER,
                lookupAlarm = lookupAlarm
            )
        }

        effects += applySnoozeToAlarm(latestAlarm, nowMillis)
        active = null
        isCapturingDismiss = false
        lastMissionInteractionMillis = null

        effects += promoteNextPendingOrStop(nowMillis, lookupAlarm)
        return effects
    }

    fun onAutoSilenceTimeout(
        alarmId: Long,
        nowMillis: Long,
        lookupAlarm: (Long) -> AlarmItem?
    ): List<Effect> {
        val current = active ?: return emptyList()
        if (current.alarm.id != alarmId) return emptyList()

        if (isCapturingDismiss) {
            return onDismiss(
                alarmId = alarmId,
                nowMillis = nowMillis,
                reason = DismissReason.CAPTURE_WATCHDOG,
                lookupAlarm = lookupAlarm
            )
        }

        // Recommended policy: auto-snooze at most once (prevents infinite ringing on unlimited snooze)
        val latestSnoozeUsed = (lookupAlarm(alarmId) ?: current.alarm).snoozeUsedCount
        if (!current.isTestSimulation && current.canSnooze && latestSnoozeUsed < MAX_AUTO_SNOOZES_PER_EPISODE) {
            return onSnooze(alarmId = alarmId, nowMillis = nowMillis, lookupAlarm = lookupAlarm)
        }

        return onDismiss(
            alarmId = alarmId,
            nowMillis = nowMillis,
            reason = DismissReason.AUTO_TIMEOUT,
            lookupAlarm = lookupAlarm
        )
    }

    fun onExternalCancelOrDelete(
        alarmId: Long,
        nowMillis: Long,
        lookupAlarm: (Long) -> AlarmItem?
    ): List<Effect> {
        if (alarmId == -1L) return emptyList()
        val current = active
        if (current != null && current.alarm.id == alarmId) {
            return onDismiss(
                alarmId = alarmId,
                nowMillis = nowMillis,
                reason = DismissReason.EXTERNAL_CANCEL,
                lookupAlarm = lookupAlarm
            )
        }
        val removed = pendingQueue.removeAll { it.alarmId == alarmId }
        return if (removed && current != null) {
            val updated = current.copy(queuedCount = pendingQueue.size)
            active = updated
            listOf(Effect.UpdateRinging(updated))
        } else {
            emptyList()
        }
    }

    fun clearAll() {
        active = null
        isCapturingDismiss = false
        lastMissionInteractionMillis = null
        pendingQueue.clear()
    }

    private fun resolveCurrentForPreemption(
        current: ActiveRingingAlarm,
        nowMillis: Long,
        lookupAlarm: (Long) -> AlarmItem?
    ): List<Effect> {
        val effects = mutableListOf<Effect>(Effect.CancelTimers, Effect.SilenceAudioAndVibration)
        val latestAlarm = lookupAlarm(current.alarm.id) ?: current.alarm

        if (!current.isTestSimulation &&
            current.canSnooze &&
            latestAlarm.snoozeMinutes > 0 &&
            latestAlarm.snoozeUsedCount < MAX_AUTO_SNOOZES_PER_EPISODE
        ) {
            effects += applySnoozeToAlarm(latestAlarm, nowMillis)
        } else {
            effects += Effect.RecordWakeLog(
                alarm = latestAlarm,
                scheduledTimeMillis = current.episodeFirstTriggeredMillis,
                dismissedTimeMillis = nowMillis,
                snoozeCount = latestAlarm.snoozeUsedCount,
                dismissedViaEmergency = false,
                isTestSimulation = current.isTestSimulation,
                missedByTimeout = true,
                photoPath = null,
                providedLogId = -1L
            )
            if (!current.isTestSimulation) {
                effects += Effect.PostMissedAlarmNotification(
                    alarm = latestAlarm,
                    missedAtMillis = current.triggeredAtMillis
                )
                effects += finalizeNonTestAlarmOnDismiss(latestAlarm, nowMillis, isMissed = true)
            }
        }

        active = null
        isCapturingDismiss = false
        lastMissionInteractionMillis = null
        return effects
    }

    private fun applySnoozeToAlarm(alarm: AlarmItem, nowMillis: Long): List<Effect> {
        val (snoozeTriggerMillis, willHitDeadline) = AlarmScheduleCalculator.computeSnoozeTrigger(
            nowMillis = nowMillis,
            snoozeMinutes = alarm.snoozeMinutes,
            deadlineEnabled = alarm.deadlineEnabled,
            activeDeadlineEpochMillis = alarm.activeDeadlineEpochMillis
        )
        val nextSnoozeUsed = alarm.snoozeUsedCount + 1
        return listOf(
            Effect.PersistRuntimeState(
                alarmId = alarm.id,
                snoozeUntilEpochMillis = snoozeTriggerMillis,
                snoozeUsedCount = nextSnoozeUsed,
                activeDeadlineEpochMillis = alarm.activeDeadlineEpochMillis,
                firstTriggeredEpochMillis = null,
                preserveFirstTriggered = true
            ),
            Effect.ScheduleSnooze(
                alarmId = alarm.id,
                snoozeTriggerMillis = snoozeTriggerMillis,
                isDeadlineTrigger = willHitDeadline
            ),
            Effect.PostSnoozeNotification(
                alarmId = alarm.id,
                snoozeTriggerMillis = snoozeTriggerMillis
            )
        )
    }

    private fun finalizeNonTestAlarmOnDismiss(
        alarm: AlarmItem,
        nowMillis: Long,
        isMissed: Boolean
    ): List<Effect> {
        val effects = mutableListOf<Effect>(Effect.CancelSnoozeScheduleAndNotif(alarm.id))
        if (!alarm.isRepeating) {
            if (alarm.shouldDeleteAfterRing && !isMissed) {
                effects += Effect.DeleteOneShotAlarm(alarm.id)
            } else {
                effects += Effect.DisableOneShotAlarm(alarm.id)
            }
        } else {
            effects += Effect.PersistRuntimeState(
                alarmId = alarm.id,
                snoozeUntilEpochMillis = null,
                snoozeUsedCount = 0,
                activeDeadlineEpochMillis = null,
                firstTriggeredEpochMillis = null
            )
            if (alarm.enabled) {
                effects += Effect.ScheduleRepeatingPrimary(
                    alarmId = alarm.id,
                    minTriggerAfterMillis = nowMillis + repeatMinRescheduleGapMs
                )
            }
        }
        return effects
    }

    private fun promoteNextPendingOrStop(
        nowMillis: Long,
        lookupAlarm: (Long) -> AlarmItem?
    ): List<Effect> {
        while (pendingQueue.isNotEmpty()) {
            val next = pendingQueue.removeFirst()
            val nextAlarm = lookupAlarm(next.alarmId)
            if (nextAlarm != null && nextAlarm.enabled) {
                return activateAlarm(
                    alarm = nextAlarm,
                    isSnooze = next.isSnooze,
                    isDeadlineFlag = next.isDeadlineFlag,
                    isTest = false,
                    originallyFiredAtMillis = next.originallyFiredAtMillis,
                    nowMillis = nowMillis
                )
            }
        }
        return listOf(Effect.ClearActiveAndStopService)
    }

    private fun activateAlarm(
        alarm: AlarmItem,
        isSnooze: Boolean,
        isDeadlineFlag: Boolean,
        isTest: Boolean,
        originallyFiredAtMillis: Long,
        nowMillis: Long
    ): List<Effect> {
        val effects = mutableListOf<Effect>()

        val effectiveAlarm = if (isTest) {
            alarm
        } else {
            effects += Effect.CancelSnoozeNotification(alarm.id)
            val deadlineEpoch = when {
                !alarm.deadlineEnabled -> null
                isSnooze && alarm.activeDeadlineEpochMillis != null -> alarm.activeDeadlineEpochMillis
                else -> originallyFiredAtMillis + (alarm.deadlineOffsetMinutes * 60_000L)
            }
            val firstTriggered = if (isSnooze) {
                alarm.firstTriggeredEpochMillis ?: originallyFiredAtMillis
            } else {
                originallyFiredAtMillis
            }
            val snoozeUsed = if (isSnooze) alarm.snoozeUsedCount else 0
            effects += Effect.PersistRuntimeState(
                alarmId = alarm.id,
                snoozeUntilEpochMillis = null,
                snoozeUsedCount = snoozeUsed,
                activeDeadlineEpochMillis = deadlineEpoch,
                firstTriggeredEpochMillis = firstTriggered
            )
            if (alarm.isRepeating && alarm.enabled && !isSnooze) {
                effects += Effect.ScheduleRepeatingPrimary(
                    alarmId = alarm.id,
                    minTriggerAfterMillis = maxOf(nowMillis, originallyFiredAtMillis) + repeatMinRescheduleGapMs
                )
            }
            alarm.copy(
                snoozeUntilEpochMillis = null,
                snoozeUsedCount = snoozeUsed,
                activeDeadlineEpochMillis = deadlineEpoch,
                firstTriggeredEpochMillis = firstTriggered
            )
        }

        val deadlineReached = isDeadlineFlag || (
            effectiveAlarm.deadlineEnabled &&
                effectiveAlarm.activeDeadlineEpochMillis != null &&
                nowMillis >= effectiveAlarm.activeDeadlineEpochMillis - deadlineToleranceMs
            )

        val episodeStart = if (isTest) nowMillis else (effectiveAlarm.firstTriggeredEpochMillis ?: originallyFiredAtMillis)
        val ringing = ActiveRingingAlarm(
            alarm = effectiveAlarm,
            triggeredAtMillis = nowMillis,
            episodeFirstTriggeredMillis = episodeStart,
            isFromSnooze = isSnooze,
            isDeadlineReached = deadlineReached,
            isTestSimulation = isTest,
            missionQuietUntilEpochMillis = null,
            queuedCount = pendingQueue.size
        )
        active = ringing
        isCapturingDismiss = false
        lastMissionInteractionMillis = null

        effects += Effect.StartRinging(active = ringing, launchActivity = true)
        effects += Effect.ArmAutoSilence(alarmId = effectiveAlarm.id, timeoutMs = autoSilenceTimeoutMs)

        val watchDeadline = effectiveAlarm.activeDeadlineEpochMillis
        if (!isTest && !deadlineReached && watchDeadline != null && watchDeadline > nowMillis) {
            effects += Effect.ArmDeadlineWatch(alarmId = effectiveAlarm.id, deadlineEpochMillis = watchDeadline)
        }

        return effects
    }

    companion object {
        const val DEFAULT_AUTO_SILENCE_TIMEOUT_MS = 15 * 60_000L
        const val DEFAULT_UNATTENDED_PREEMPT_MS = 3 * 60_000L
        const val DEFAULT_CAPTURE_WATCHDOG_MS = 4_000L
        const val DEFAULT_DEADLINE_TOLERANCE_MS = 3_000L
        const val DEFAULT_REPEAT_RESCHEDULE_GAP_MS = 61_000L
        const val MAX_AUTO_SNOOZES_PER_EPISODE = 1
    }
}
