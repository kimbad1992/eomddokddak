package com.liquidglass.timer.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmCodecGroupTest {

    @Test
    fun groupedAlarmRoundTripsThroughCodecV6() {
        val alarm = AlarmItem(
            id = 101L,
            hour = 7,
            minute = 5,
            label = "출근",
            groupId = 1001L,
            groupName = "평일 기상",
            scheduledTriggerEpochMillis = 1_800_000_000_000L
        )
        val encoded = AlarmCodec.encode(listOf(alarm))
        val decoded = AlarmCodec.decode(encoded)

        assertEquals(1, decoded.size)
        assertEquals(1001L, decoded[0].groupId)
        assertEquals("평일 기상", decoded[0].groupName)
        assertEquals("출근", decoded[0].label)
        assertEquals(1_800_000_000_000L, decoded[0].scheduledTriggerEpochMillis)
        assertTrue(encoded.startsWith("v6|"))
    }

    @Test
    fun legacyV5LineAndCorruptedLinesDecodeResiliently() {
        val v5Line = listOf(
            "v5", "105", "6", "15", "운동", "1", "1,3,5", "1", "", "기상 나팔", "1", "90",
            "rhythm", "", "5", "", "3", "0", "0", "15", "", "slide", "20", "2", "", "",
            "0", "0", "", "1005", "아침 루틴"
        ).joinToString("|")
        val corrupted = "corrupt|line|missing|fields\nv99|1|2|3|4|5|6|7|8|9|10|11|12|13|14|15\n$v5Line"
        val decoded = AlarmCodec.decode(corrupted)

        assertEquals(1, decoded.size)
        assertEquals(105L, decoded[0].id)
        assertEquals(1005L, decoded[0].groupId)
        assertEquals("아침 루틴", decoded[0].groupName)
        assertEquals(null, decoded[0].scheduledTriggerEpochMillis)
    }

    @Test
    fun ungroupedAlarmDefaultsToGroupZeroAndEmptyName() {
        val alarm = AlarmItem(id = 102L, hour = 8, minute = 0)
        val decoded = AlarmCodec.decode(AlarmCodec.encode(listOf(alarm)))

        assertEquals(1, decoded.size)
        assertEquals(0L, decoded[0].groupId)
        assertEquals("", decoded[0].groupName)
    }

    @Test
    fun legacyV4LineStillDecodesAsUngrouped() {
        // v4 line: 29 fields, no group suffix.
        val v4Line = listOf(
            "v4", "103", "9", "30", "", "1", "", "1", "", "기본 알람음", "1", "85",
            "rhythm", "", "5", "", "3", "0", "0", "15", "", "slide", "20", "2", "", "",
            "0", "0", ""
        ).joinToString("|")
        val decoded = AlarmCodec.decode(v4Line)

        assertEquals(1, decoded.size)
        assertEquals(103L, decoded[0].id)
        assertEquals(9, decoded[0].hour)
        assertEquals(0L, decoded[0].groupId)
        assertEquals("", decoded[0].groupName)
    }

    @Test
    fun groupNameWithPipeAndBackslashEscapesCorrectly() {
        val alarm = AlarmItem(id = 104L, hour = 6, minute = 45, groupId = 1002L, groupName = "A|B\\C")
        val decoded = AlarmCodec.decode(AlarmCodec.encode(listOf(alarm)))

        assertEquals(1, decoded.size)
        assertEquals("A|B\\C", decoded[0].groupName)
    }
}
