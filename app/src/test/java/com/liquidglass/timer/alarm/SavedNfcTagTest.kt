package com.liquidglass.timer.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedNfcTagTest {

    @Test
    fun duplicateUidUpdatesExistingNameInsteadOfAddingEntry() {
        val (first, created) = SavedNfcTagLibrary.upsert(emptyList(), " 04:aa:bb:cc ", "현관문", 100L)
        assertEquals(1, first.size)
        assertNotNull(created)
        assertEquals("04:AA:BB:CC", created?.uid)
        assertEquals("현관문", created?.name)

        val (second, updated) = SavedNfcTagLibrary.upsert(first, "04:AA:BB:CC", "집 현관", 200L)
        assertEquals(1, second.size)
        assertEquals("집 현관", updated?.name)
        assertEquals(100L, updated?.addedAtMillis)

        val (third, added) = SavedNfcTagLibrary.upsert(second, "05:11:22:33", "침대 옆", 300L)
        assertEquals(2, third.size)
        assertEquals("침대 옆", added?.name)
        assertEquals("침대 옆", third.first().name)
    }

    @Test
    fun renameAndDeleteAreCaseInsensitiveAndRejectBlankUid() {
        val tags = listOf(
            SavedNfcTag("04:AA:BB:CC", "현관문", 1L),
            SavedNfcTag("05:11:22:33", "침대 옆", 2L)
        )
        val renamed = SavedNfcTagLibrary.rename(tags, "04:aa:bb:cc", "아파트 현관")
        assertEquals("아파트 현관", SavedNfcTagLibrary.find(renamed, "04:AA:BB:CC")?.name)
        assertEquals(2, renamed.size)
        assertEquals(2, SavedNfcTagLibrary.rename(tags, "  ", "무시").size)

        val removed = SavedNfcTagLibrary.remove(renamed, "05:11:22:33")
        assertEquals(1, removed.size)
        assertNull(SavedNfcTagLibrary.find(removed, "05:11:22:33"))
        assertTrue(SavedNfcTagLibrary.normalizeUid("").isEmpty())
    }

    @Test
    fun moreThanThirtyTwoTagsArePreservedWithoutSilentTruncation() {
        var tags = emptyList<SavedNfcTag>()
        repeat(40) { index ->
            val (next, created) = SavedNfcTagLibrary.upsert(
                existing = tags,
                uid = "04:00:00:00:${index.toString(16).padStart(2, '0').uppercase()}",
                name = "태그 $index",
                nowMillis = index.toLong()
            )
            tags = next
            assertNotNull(created)
        }
        assertEquals(40, tags.size)

        val (updated, renamed) = SavedNfcTagLibrary.upsert(tags, tags.last().uid, "마지막 이름 변경", 999L)
        assertEquals(40, updated.size)
        assertEquals("마지막 이름 변경", renamed?.name)
        assertEquals("마지막 이름 변경", SavedNfcTagLibrary.find(updated, tags.last().uid)?.name)

        val decoded = SavedNfcTagCodec.decode(SavedNfcTagCodec.encode(updated))
        assertEquals(40, decoded.size)
        assertEquals(updated.map { it.uid }.toSet(), decoded.map { it.uid }.toSet())
        assertEquals("마지막 이름 변경", SavedNfcTagLibrary.find(decoded, tags.last().uid)?.name)
    }

    @Test
    fun codecRoundTripsNamesWithSpecialCharactersAndSkipsDuplicates() {
        val tags = listOf(
            SavedNfcTag("04:AA:BB:CC", "현관|문\\이름\n줄", 123L),
            SavedNfcTag("05:11:22:33", "", 0L)
        )
        val encoded = SavedNfcTagCodec.encode(tags)
        val decoded = SavedNfcTagCodec.decode(encoded)
        assertEquals(2, decoded.size)
        assertEquals("현관|문\\이름\n줄", decoded[0].name)
        assertEquals("NFC 태그 2233", decoded[1].name)
        assertTrue(encoded.startsWith("nfc1|"))

        val withDuplicate = encoded + "\n" + SavedNfcTagCodec.encode(tags.take(1))
        assertEquals(2, SavedNfcTagCodec.decode(withDuplicate).size)
        assertTrue(SavedNfcTagCodec.decode("garbage|line").isEmpty())
    }
}
