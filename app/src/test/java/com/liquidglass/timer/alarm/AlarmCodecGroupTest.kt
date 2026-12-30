package com.liquidglass.timer.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmCodecGroupTest {

    @Test
    fun groupedAlarmRoundTripsThroughCurrentCodec() {
        val alarm = AlarmItem(
            id = 101L,
            hour = 7,
            minute = 5,
            label = "출근",
            soundVolumePercent = 165,
            groupId = 1001L,
            groupName = "평일 기상",
            scheduledTriggerEpochMillis = 1_800_000_000_000L,
            deleteAfterRing = true,
            memo = "약 먹기\n여권|충전기\\챙기기"
        )
        val encoded = AlarmCodec.encode(listOf(alarm))
        val decoded = AlarmCodec.decode(encoded)

        assertEquals(1, decoded.size)
        assertEquals(1001L, decoded[0].groupId)
        assertEquals("평일 기상", decoded[0].groupName)
        assertEquals("출근", decoded[0].label)
        assertEquals(165, decoded[0].soundVolumePercent)
        assertEquals(1_800_000_000_000L, decoded[0].scheduledTriggerEpochMillis)
        assertEquals(true, decoded[0].deleteAfterRing)
        assertEquals("약 먹기\n여권|충전기\\챙기기", decoded[0].memo)
        assertTrue(encoded.startsWith("v10|"))
    }

    @Test
    fun legacyMissionOffsetsMigrateOnceToFixedLocalTime() {
        val original = AlarmItem(
            id = 91, hour = 23, minute = 50, missionType = AlarmMissionType.MATH,
            deadlineMinuteOfDay = 10, activeDeadlineEpochMillis = 1_800_000_000_000L,
            soundVolumePercent = 135, groupName = "야간", groupId = 2, memo = "약 챙기기"
        )
        val fields = AlarmCodec.encode(listOf(original)).split('|').toMutableList()
        fields[0] = "v8"
        fields[19] = "20"
        val v8 = AlarmCodec.decode(fields.joinToString("|")).single()
        assertEquals(original, v8)
        assertEquals("다음 날 오전 12:10", v8.formattedDeadlineClock)
        assertEquals(v8, AlarmCodec.decode(AlarmCodec.encode(listOf(v8))).single())
        fields[0] = "v2"
        assertEquals(10, AlarmCodec.decode(fields.take(26).joinToString("|")).single().deadlineMinuteOfDay)
        fields[18] = "0"
        val off = AlarmCodec.decode(fields.joinToString("|")).single()
        assertEquals(null, off.deadlineMinuteOfDay)
        assertEquals(null, off.activeDeadlineEpochMillis)
    }

    @Test
    fun legacyV7LineDecodesWithDefaultSoundVolume100() {
        val v7Line = listOf(
            "v7", "112", "7", "15", "기상", "1", "", "1", "", "기상 나팔", "1", "85",
            "rhythm", "", "5", "", "3", "0", "0", "15", "", "slide", "20", "2", "", "",
            "0", "0", "", "0", "", "1800000000000", "1", "약 챙기기"
        ).joinToString("|")
        val decoded = AlarmCodec.decode(v7Line).single()
        assertEquals(112L, decoded.id)
        assertEquals(true, decoded.deleteAfterRing)
        assertEquals("약 챙기기", decoded.memo)
        assertEquals(AlarmItem.DEFAULT_SOUND_VOLUME_PERCENT, decoded.soundVolumePercent)
    }

    @Test
    fun repeatingAlarmNeverPersistsDeleteAfterRingAndLegacyV6DecodesCleanly() {
        val repeating = AlarmItem(
            id = 110L,
            hour = 8,
            minute = 0,
            repeatDays = setOf(1, 2, 3),
            deleteAfterRing = true,
            memo = "회의 자료"
        )
        val decodedRepeating = AlarmCodec.decode(AlarmCodec.encode(listOf(repeating))).single()
        assertEquals(false, decodedRepeating.deleteAfterRing)
        assertEquals("회의 자료", decodedRepeating.memo)

        val v6Line = listOf(
            "v6", "111", "7", "30", "출근", "1", "", "1", "", "기상 나팔", "1", "85",
            "rhythm", "", "5", "", "3", "0", "0", "15", "", "slide", "20", "2", "", "",
            "0", "0", "", "0", "", "1800000000000"
        ).joinToString("|")
        val decodedV6 = AlarmCodec.decode(v6Line).single()
        assertEquals(111L, decodedV6.id)
        assertEquals(1_800_000_000_000L, decodedV6.scheduledTriggerEpochMillis)
        assertEquals(false, decodedV6.deleteAfterRing)
        assertEquals("", decodedV6.memo)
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
