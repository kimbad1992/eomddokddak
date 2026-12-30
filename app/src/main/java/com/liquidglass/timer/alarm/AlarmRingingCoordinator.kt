package com.liquidglass.timer.alarm

/**
 * Pure-Kotlin deterministic state machine driving [AlarmForegroundService].
 *
 * Encapsulates all concurrency-sensitive and edge-case policies so they can be
 * exhaustively unit-tested on JVM without Android framework dependencies:
 * - Smart overlapping alarm queue with deadline & unattended-timeout preemption
 * - Atomic A -> B alarm handoff (never dropping activeRinging to null when another alarm waits)
 * - Real-time deadline escalation while an alarm is still ringing
 * - One automatic snooze, then a missed event or a mandatory final ring with retries
 * - Camera capture watchdog so activity death mid-capture never leaves a stuck silent alarm
 */
class AlarmRingingCoordinator(
    private val autoSilenceTimeoutMs: Long = DEFAULT_AUTO_SILENCE_TIMEOUT_MS,
    private val unattendedPreemptMs: Long = DEFAULT_UNATTENDED_PREEMPT_MS,
    private val captureWatchdogMs: Long = DEFAULT_CAPTURE_WATCHDOG_MS,
    private val zoneId: java.time.ZoneId = java.time.ZoneId.systemDefault(),
    private val repeatMinRescheduleGapMs: Long = DEFAULT_REPEAT_RESCHEDULE_GAP_MS
) {

    data class PendingAlarmTrigger(
        val alarmId: Long,
        val isSnooze: Boolean,
        val isDeadlineFlag: Boolean,
        val originallyFiredAtMillis: Long
    )

    enum class DismissInput { SLIDE, MISSION, EMERGENCY }

    enum class DismissReason {
        USER,
        AUTO_TIMEOUT,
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
            val snoozeTriggerMillis: Long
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

    private var captureInput: DismissInput? = null
    val isCapturingDismiss: Boolean get() = captureInput != null

    private var lastMissionInteractionMillis: Long? = null
    private var deadlineFinalRingStartedAtMillis: Long? = null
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

        val primary = if (isSnooze) loaded.firstTriggeredEpochMillis else loaded.scheduledTriggerEpochMillis
        val scheduled = primary?.takeIf { it <= nowMillis } ?: nowMillis
        val current = active
        if (current != null) {
            // 1. Same alarm triggered again: escalate to deadline if flagged, else ignore duplicate
            if (loaded.id == current.alarm.id && isTest == current.isTestSimulation) {
                return if (isDeadlineFlag) onDeadlineReachedTick(alarmId, nowMillis) else emptyList()
            }

            // 2. Test simulation must never interrupt a real ringing alarm
            if (isTest && !current.isTestSimulation) {
                return emptyList()
            }

            // 3. Real alarm cleanly preempts a test simulation
            if (!isTest && current.isTestSimulation) {
                val effects = mutableListOf<Effect>(Effect.CancelTimers, Effect.SilenceAudioAndVibration)
                active = null
                captureInput = null
                lastMissionInteractionMillis = null
                effects += activateAlarm(
                    alarm = loaded,
                    isSnooze = isSnooze,
                    isDeadlineFlag = isDeadlineFlag,
                    isTest = false,
                    originallyFiredAtMillis = scheduled,
                    nowMillis = nowMillis
                )
                return effects
            }

            // 4. Real alarm B arrived while real alarm A is still active
            val limit = loaded.activeDeadlineEpochMillis
                ?: AlarmScheduleCalculator.deadlineEpoch(loaded, scheduled, zoneId)
            val incomingIsDeadline = isDeadlineFlag || (limit != null && nowMillis >= limit)
            val lastActivity = maxOf(current.triggeredAtMillis, lastMissionInteractionMillis ?: 0L)
            val currentIsUnattended = !isCapturingDismiss && (nowMillis - lastActivity >= unattendedPreemptMs)
            val shouldPreempt = !isCapturingDismiss && (
                !current.isDeadlineReached && (incomingIsDeadline || currentIsUnattended)
                )

            if (shouldPreempt) {
                val effects = mutableListOf<Effect>()
                pendingQueue.removeAll { it.alarmId == loaded.id }
                effects += resolveCurrentForPreemption(current, nowMillis, lookupAlarm)
                effects += activateAlarm(
                    alarm = loaded,
                    isSnooze = isSnooze,
                    isDeadlineFlag = isDeadlineFlag,
                    isTest = false,
                    originallyFiredAtMillis = scheduled,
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
                        originallyFiredAtMillis = scheduled
                    )
                )
                if (loaded.missionType.requiresMissionUi) {
                    // A queued mission is already in progress, even before it gets the screen.
                    effects += Effect.PersistRuntimeState(loaded.id, null, loaded.snoozeUsedCount, limit, scheduled)
                }
                // Safeguard next repeating trigger right away in case OS kills process while queued
                if (loaded.isRepeating && loaded.enabled && !isSnooze) {
                    effects += Effect.ScheduleRepeatingPrimary(
                        alarmId = loaded.id,
                        minTriggerAfterMillis = nowMillis + repeatMinRescheduleGapMs
                    )
                }
            }
            val updatedActive = current.copy(queuedCount = pendingQueue.size, queuedIds = queuedAlarmIds.toSet())
            active = updatedActive
            effects += Effect.UpdateRinging(updatedActive)
            return effects
        }

        return activateAlarm(
            alarm = loaded,
            isSnooze = isSnooze,
            isDeadlineFlag = isDeadlineFlag,
            isTest = isTest,
            originallyFiredAtMillis = scheduled,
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
        if (nowMillis < deadline || isCapturingDismiss) return emptyList()
        val escalated = current.copy(isDeadlineReached = true, missionQuietUntilEpochMillis = null)
        active = escalated
        deadlineFinalRingStartedAtMillis = nowMillis
        // The final ring gets a fresh 15 minutes, even when a previous timer expires at the limit.
        return listOf(Effect.UpdateRinging(escalated), Effect.ArmAutoSilence(alarmId, autoSilenceTimeoutMs))
    }

    fun onSilenceForCapture(alarmId: Long, input: DismissInput = DismissInput.SLIDE): List<Effect> {
        val current = active ?: return emptyList()
        if (alarmId != current.alarm.id || isCapturingDismiss) return emptyList()
        when (input) {
            DismissInput.SLIDE -> if (current.isMissionRequiredNow) return emptyList()
            DismissInput.MISSION, DismissInput.EMERGENCY -> if (!current.isMissionRequiredNow) return emptyList()
        }
        captureInput = input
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
            providedLogId = -1L,
            reason = DismissReason.CAPTURE_WATCHDOG,
            lookupAlarm = lookupAlarm
        )
    }

    fun onDismiss(
        alarmId: Long,
        nowMillis: Long,
        photoPath: String? = null,
        providedLogId: Long = -1L,
        reason: DismissReason = DismissReason.USER,
        lookupAlarm: (Long) -> AlarmItem?
    ): List<Effect> {
        val current = active ?: return listOf(Effect.ClearActiveAndStopService)
        if (alarmId != current.alarm.id) return emptyList()
        if (reason == DismissReason.CAPTURE_WATCHDOG && !isCapturingDismiss) return emptyList()
        if (current.isMissionRequiredNow) {
            when (reason) {
                DismissReason.USER, DismissReason.CAPTURE_WATCHDOG ->
                    if (captureInput != DismissInput.MISSION && captureInput != DismissInput.EMERGENCY) return emptyList()
                DismissReason.EXTERNAL_CANCEL -> if (!current.isTestSimulation) return emptyList()
                DismissReason.AUTO_TIMEOUT -> if (!current.isTestSimulation && current.alarm.deadlineEnabled) return emptyList()
            }
        }

        val effects = mutableListOf<Effect>(Effect.CancelTimers, Effect.SilenceAudioAndVibration)
        val latestAlarm = lookupAlarm(current.alarm.id) ?: current.alarm
        val wasTest = current.isTestSimulation
        val isMissed = reason == DismissReason.AUTO_TIMEOUT

        if (reason != DismissReason.EXTERNAL_CANCEL) {
            val scheduledMs = current.episodeFirstTriggeredMillis
            val snoozeCount = if (wasTest) current.alarm.snoozeUsedCount else latestAlarm.snoozeUsedCount
            effects += Effect.RecordWakeLog(
                alarm = latestAlarm,
                scheduledTimeMillis = scheduledMs,
                dismissedTimeMillis = nowMillis,
                snoozeCount = snoozeCount,
                dismissedViaEmergency = captureInput == DismissInput.EMERGENCY,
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
        captureInput = null
        lastMissionInteractionMillis = null
        deadlineFinalRingStartedAtMillis = null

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
        if (isCapturingDismiss || !current.canSnooze) return emptyList()
        val deadline = current.alarm.activeDeadlineEpochMillis
        if (!current.isTestSimulation && deadline != null && nowMillis >= deadline) {
            return onDeadlineReachedTick(current.alarm.id, nowMillis)
        }

        val effects = mutableListOf<Effect>(Effect.CancelTimers, Effect.SilenceAudioAndVibration)
        if (current.isTestSimulation) {
            active = null
            captureInput = null
            lastMissionInteractionMillis = null
            deadlineFinalRingStartedAtMillis = null
            effects += promoteNextPendingOrStop(nowMillis, lookupAlarm)
            return effects
        }

        effects += applySnoozeToAlarm(current.alarm, nowMillis)
        active = null
        captureInput = null
        lastMissionInteractionMillis = null
        deadlineFinalRingStartedAtMillis = null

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

        val alarm = current.alarm
        val limit = alarm.activeDeadlineEpochMillis
        if (!current.isTestSimulation && limit != null) {
            if (current.isDeadlineReached) {
                val finalRingStartedAt = deadlineFinalRingStartedAtMillis ?: current.triggeredAtMillis
                val finalRingTimeoutAt = finalRingStartedAt + autoSilenceTimeoutMs
                if (nowMillis < finalRingTimeoutAt) {
                    // A stale pre-deadline or duplicate timeout must never cut the fresh final ring short.
                    return listOf(
                        Effect.ArmAutoSilence(
                            alarmId = alarmId,
                            timeoutMs = (finalRingTimeoutAt - nowMillis).coerceAtLeast(1L)
                        )
                    )
                }
                val effects = mutableListOf<Effect>(Effect.CancelTimers, Effect.SilenceAudioAndVibration)
                effects += waitForDeadlineOrRetry(alarm, nowMillis)
                active = null
                captureInput = null
                lastMissionInteractionMillis = null
                deadlineFinalRingStartedAtMillis = null
                effects += promoteNextPendingOrStop(nowMillis, lookupAlarm)
                return effects
            }
            if (nowMillis >= limit) {
                return onDeadlineReachedTick(alarmId, nowMillis)
            }
            // A mission alarm with a fixed deadline must keep ringing until the deadline.
            // Never auto-snooze or wait silently before the deadline.
            return listOf(Effect.ArmAutoSilence(alarmId = alarmId, timeoutMs = autoSilenceTimeoutMs))
        }
        if (!current.isTestSimulation &&
            current.canSnooze && alarm.snoozeUsedCount < MAX_AUTO_SNOOZES_PER_EPISODE
        ) {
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
        if (lookupAlarm(alarmId)?.hasMissionInProgress == true) return emptyList()
        val removed = pendingQueue.removeAll { it.alarmId == alarmId }
        return if (removed && current != null) {
            val updated = current.copy(queuedCount = pendingQueue.size, queuedIds = queuedAlarmIds.toSet())
            active = updated
            listOf(Effect.UpdateRinging(updated))
        } else {
            emptyList()
        }
    }

    fun clearAll() {
        active = null
        captureInput = null
        lastMissionInteractionMillis = null
        deadlineFinalRingStartedAtMillis = null
        pendingQueue.clear()
    }

    private fun resolveCurrentForPreemption(
        current: ActiveRingingAlarm,
        nowMillis: Long,
        lookupAlarm: (Long) -> AlarmItem?
    ): List<Effect> {
        val effects = mutableListOf<Effect>(Effect.CancelTimers, Effect.SilenceAudioAndVibration)
        val latestAlarm = lookupAlarm(current.alarm.id) ?: current.alarm

        val deadline = current.alarm.activeDeadlineEpochMillis
        val missionDeadline = if (current.alarm.deadlineEnabled) {
            deadline ?: AlarmScheduleCalculator.deadlineEpoch(
                current.alarm,
                current.episodeFirstTriggeredMillis,
                zoneId
            )
        } else {
            null
        }
        if (!current.isTestSimulation && current.alarm.deadlineEnabled && missionDeadline != null) {
            // Keep the unresolved deadline mission queued exactly once at the front without
            // auto-snoozing it or leaving it silent until its deadline. Its original first
            // trigger, fixed deadline, and next-repeat guard are preserved by resume.
            val firstTriggered = current.alarm.firstTriggeredEpochMillis ?: current.episodeFirstTriggeredMillis
            pendingQueue.removeAll { it.alarmId == current.alarm.id }
            pendingQueue.addFirst(
                PendingAlarmTrigger(
                    alarmId = current.alarm.id,
                    isSnooze = true,
                    isDeadlineFlag = current.isDeadlineReached,
                    originallyFiredAtMillis = firstTriggered
                )
            )
            effects += Effect.PersistRuntimeState(
                alarmId = current.alarm.id,
                snoozeUntilEpochMillis = null,
                snoozeUsedCount = current.alarm.snoozeUsedCount,
                activeDeadlineEpochMillis = missionDeadline,
                firstTriggeredEpochMillis = firstTriggered
            )
        } else if (current.canSnooze && current.alarm.snoozeUsedCount < MAX_AUTO_SNOOZES_PER_EPISODE &&
            (deadline == null || nowMillis < deadline)
        ) {
            effects += applySnoozeToAlarm(current.alarm, nowMillis)
        } else if (deadline != null) {
            effects += waitForDeadlineOrRetry(current.alarm, nowMillis)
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
        captureInput = null
        lastMissionInteractionMillis = null
        deadlineFinalRingStartedAtMillis = null
        return effects
    }

    private fun applySnoozeToAlarm(alarm: AlarmItem, nowMillis: Long): List<Effect> {
        val (trigger, _) = AlarmScheduleCalculator.computeSnoozeTrigger(
            nowMillis, alarm.snoozeMinutes, alarm.deadlineEnabled, alarm.activeDeadlineEpochMillis
        )
        return scheduleFollowUp(alarm, trigger, alarm.snoozeUsedCount + 1)
    }

    private fun waitForDeadlineOrRetry(alarm: AlarmItem, nowMillis: Long): List<Effect> {
        val limit = requireNotNull(alarm.activeDeadlineEpochMillis)
        val at = if (nowMillis < limit) limit else nowMillis + RETRY_PAUSE_MS
        return scheduleFollowUp(alarm, at, alarm.snoozeUsedCount)
    }

    private fun scheduleFollowUp(alarm: AlarmItem, at: Long, count: Int): List<Effect> {
        val deadline = alarm.activeDeadlineEpochMillis
        return listOf(
            Effect.PersistRuntimeState(alarm.id, at, count, deadline, alarm.firstTriggeredEpochMillis),
            Effect.ScheduleSnooze(alarm.id, at),
            Effect.PostSnoozeNotification(alarm.id, at)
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
            val deadlineEpoch = if (alarm.deadlineEnabled && isSnooze && alarm.activeDeadlineEpochMillis != null) {
                alarm.activeDeadlineEpochMillis
            } else {
                AlarmScheduleCalculator.deadlineEpoch(alarm, originallyFiredAtMillis, zoneId)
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

        val deadlineReached = effectiveAlarm.deadlineEnabled &&
            (isDeadlineFlag || (effectiveAlarm.activeDeadlineEpochMillis?.let { nowMillis >= it } == true))

        val episodeStart = if (isTest) nowMillis else (effectiveAlarm.firstTriggeredEpochMillis ?: originallyFiredAtMillis)
        val ringing = ActiveRingingAlarm(
            alarm = effectiveAlarm,
            triggeredAtMillis = nowMillis,
            episodeFirstTriggeredMillis = episodeStart,
            isFromSnooze = isSnooze,
            isDeadlineReached = deadlineReached,
            isTestSimulation = isTest,
            missionQuietUntilEpochMillis = null,
            queuedCount = pendingQueue.size,
            queuedIds = queuedAlarmIds.toSet()
        )
        active = ringing
        captureInput = null
        lastMissionInteractionMillis = null
        deadlineFinalRingStartedAtMillis = if (deadlineReached) nowMillis else null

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
        const val RETRY_PAUSE_MS = 5 * 60_000L
        const val DEFAULT_REPEAT_RESCHEDULE_GAP_MS = 61_000L
        const val MAX_AUTO_SNOOZES_PER_EPISODE = 1
    }
}
