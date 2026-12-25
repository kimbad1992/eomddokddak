package com.liquidglass.timer.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmUndoStackTest {

    private fun sampleAlarm(id: Long, hour: Int = 7, minute: Int = 0, label: String = "알람 $id"): AlarmItem =
        AlarmItem(id = id, hour = hour, minute = minute, label = label)

    @Test
    fun pushAndPopLatestFollowsLifoOrderForMultipleDeletions() {
        val a1 = sampleAlarm(1L, 6, 30)
        val a2 = sampleAlarm(2L, 7, 15)
        val a3 = sampleAlarm(3L, 8, 0)

        var state = AlarmUndoToastState()
        assertFalse(state.isVisible)
        assertEquals(0, state.count)

        state = state.push(a1).push(a2).push(a3)
        assertTrue(state.isVisible)
        assertEquals(3, state.count)
        assertEquals(a3, state.latestDeleted)
        assertEquals(3L, state.revision)

        val (firstRestored, afterFirst) = state.popLatest()
        assertEquals(a3, firstRestored)
        assertEquals(2, afterFirst.count)
        assertEquals(a2, afterFirst.latestDeleted)
        assertTrue(afterFirst.revision > state.revision)

        val (secondRestored, afterSecond) = afterFirst.popLatest()
        assertEquals(a2, secondRestored)
        assertEquals(1, afterSecond.count)
        assertEquals(a1, afterSecond.latestDeleted)

        val (thirdRestored, afterThird) = afterSecond.popLatest()
        assertEquals(a1, thirdRestored)
        assertFalse(afterThird.isVisible)
        assertEquals(0, afterThird.count)
        assertNull(afterThird.latestDeleted)

        val (emptyPop, stillEmpty) = afterThird.popLatest()
        assertNull(emptyPop)
        assertEquals(afterThird, stillEmpty)
    }

    @Test
    fun popAllRestoresMostRecentFirstAndClearsStack() {
        val a1 = sampleAlarm(10L)
        val a2 = sampleAlarm(20L)
        val a3 = sampleAlarm(30L)

        val state = AlarmUndoToastState().push(a1).push(a2).push(a3)
        val (restored, next) = state.popAll()

        assertEquals(listOf(a3, a2, a1), restored)
        assertFalse(next.isVisible)
        assertEquals(0, next.count)
    }

    @Test
    fun pushDeduplicatesSameIdAndRespectsMaxCapacity() {
        var state = AlarmUndoToastState()
        for (i in 1L..5L) {
            state = state.push(sampleAlarm(i), maxItems = 3)
        }
        assertEquals(listOf(3L, 4L, 5L), state.deletedAlarms.map { it.id })

        val updated3 = sampleAlarm(3L, hour = 9, minute = 45)
        state = state.push(updated3, maxItems = 3)
        assertEquals(listOf(4L, 5L, 3L), state.deletedAlarms.map { it.id })
        assertEquals(9, state.latestDeleted?.hour)
    }

    @Test
    fun removeByIdAndClearHandleStateCleanly() {
        val state = AlarmUndoToastState()
            .push(sampleAlarm(1L))
            .push(sampleAlarm(2L))

        val removed = state.removeById(1L)
        assertEquals(listOf(2L), removed.deletedAlarms.map { it.id })

        val cleared = removed.clear()
        assertFalse(cleared.isVisible)
        assertEquals(cleared, cleared.clear())
    }

    @Test
    fun pushAllSupportsMultiSelectDeleteAndFullMultiUndo() {
        val a1 = sampleAlarm(1L, 6, 0)
        val a2 = sampleAlarm(2L, 7, 0)
        val a3 = sampleAlarm(3L, 8, 0)
        val a4 = sampleAlarm(4L, 9, 0)

        // Prior single delete followed by a 3-alarm multi-select delete
        val afterSingle = AlarmUndoToastState().push(a1)
        val afterBatch = afterSingle.pushAll(listOf(a2, a3, a4))

        assertEquals(4, afterBatch.count)
        assertEquals(afterSingle.revision + 1L, afterBatch.revision)
        assertEquals(a4, afterBatch.latestDeleted)

        // One-by-one undo pops LIFO, then popAll restores the remaining alarms
        val (firstPop, afterPop1) = afterBatch.popLatest()
        assertEquals(a4, firstPop)
        assertEquals(3, afterPop1.count)

        val (restoredRest, emptyState) = afterPop1.popAll()
        assertEquals(listOf(a3, a2, a1), restoredRest)
        assertFalse(emptyState.isVisible)

        // Single batch larger than maxItems still retains every alarm in the batch
        val largeBatch = (1L..5L).map { sampleAlarm(it) }
        val retained = AlarmUndoToastState().pushAll(largeBatch, maxItems = 3)
        assertEquals(5, retained.count)
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), retained.deletedAlarms.map { it.id })
    }
}
