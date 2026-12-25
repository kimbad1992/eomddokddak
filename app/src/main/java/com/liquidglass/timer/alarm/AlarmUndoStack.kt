package com.liquidglass.timer.alarm

/**
 * Immutable LIFO stack holding recently deleted alarms so users can undo
 * multiple deletions one by one or restore all at once before the toast expires.
 */
data class AlarmUndoToastState(
    val deletedAlarms: List<AlarmItem> = emptyList(),
    val revision: Long = 0L,
    val durationMillis: Long = DEFAULT_UNDO_TIMEOUT_MS
) {
    val isVisible: Boolean
        get() = deletedAlarms.isNotEmpty()

    val count: Int
        get() = deletedAlarms.size

    val latestDeleted: AlarmItem?
        get() = deletedAlarms.lastOrNull()

    fun push(alarm: AlarmItem, maxItems: Int = MAX_STACK_SIZE): AlarmUndoToastState {
        val deduped = deletedAlarms.filterNot { it.id == alarm.id }
        val appended = deduped + alarm
        val trimmed = if (appended.size > maxItems) appended.takeLast(maxItems) else appended
        return copy(
            deletedAlarms = trimmed,
            revision = revision + 1L
        )
    }

    /**
     * Pushes a multi-select deletion batch onto the LIFO undo stack in one revision bump,
     * expanding capacity automatically if the batch itself exceeds [maxItems] so every
     * deleted alarm in the selection can always be restored cleanly.
     */
    fun pushAll(alarms: List<AlarmItem>, maxItems: Int = MAX_STACK_SIZE): AlarmUndoToastState {
        if (alarms.isEmpty()) return this
        val distinctBatch = linkedMapOf<Long, AlarmItem>()
        for (alarm in alarms) {
            distinctBatch[alarm.id] = alarm
        }
        val batchList = distinctBatch.values.toList()
        val batchIds = distinctBatch.keys
        val effectiveLimit = maxOf(maxItems, batchList.size)
        val combined = deletedAlarms.filterNot { it.id in batchIds } + batchList
        val trimmed = if (combined.size > effectiveLimit) combined.takeLast(effectiveLimit) else combined
        return copy(
            deletedAlarms = trimmed,
            revision = revision + 1L
        )
    }

    fun popLatest(): Pair<AlarmItem?, AlarmUndoToastState> {
        val last = deletedAlarms.lastOrNull() ?: return null to this
        val remaining = deletedAlarms.dropLast(1)
        return last to copy(
            deletedAlarms = remaining,
            revision = revision + 1L
        )
    }

    fun popAll(): Pair<List<AlarmItem>, AlarmUndoToastState> {
        if (deletedAlarms.isEmpty()) return emptyList<AlarmItem>() to this
        return deletedAlarms.asReversed() to copy(
            deletedAlarms = emptyList(),
            revision = revision + 1L
        )
    }

    fun removeById(alarmId: Long): AlarmUndoToastState {
        if (deletedAlarms.none { it.id == alarmId }) return this
        return copy(
            deletedAlarms = deletedAlarms.filterNot { it.id == alarmId },
            revision = revision + 1L
        )
    }

    fun clear(): AlarmUndoToastState {
        if (deletedAlarms.isEmpty()) return this
        return copy(
            deletedAlarms = emptyList(),
            revision = revision + 1L
        )
    }

    companion object {
        const val DEFAULT_UNDO_TIMEOUT_MS = 7_000L
        const val MAX_STACK_SIZE = 50
    }
}

/**
 * Focus signal emitted whenever alarms are restored via undo so the list
 * can smoothly scroll into view and highlight the restored card(s).
 */
data class RestoredAlarmFocus(
    val alarmId: Long,
    val token: Long
)
