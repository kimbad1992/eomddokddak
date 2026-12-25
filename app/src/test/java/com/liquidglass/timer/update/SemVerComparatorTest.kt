package com.liquidglass.timer.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class SemVerComparatorTest {

    @Test
    fun minorAndMajorUpdatesDetectedAsNewer() {
        assertTrue(SemVerComparator.isNewerVersion("v1.1.0", "1.0.0"))
        assertTrue(SemVerComparator.isNewerVersion("V2.0", "1.9.9"))
        assertTrue(SemVerComparator.isNewerVersion("1.0.10", "1.0.2"))
        assertTrue(SemVerComparator.isNewerVersion("v1.0.1", "1.0.0"))
    }

    @Test
    fun sameOrOlderVersionsNotNewer() {
        assertFalse(SemVerComparator.isNewerVersion("v1.0.0", "1.0.0"))
        assertFalse(SemVerComparator.isNewerVersion("1.0", "1.0.0"))
        assertFalse(SemVerComparator.isNewerVersion("v0.9.9", "1.0.0"))
        assertFalse(SemVerComparator.isNewerVersion("v1.0.2", "1.0.10"))
    }

    @Test
    fun finalReleaseBeatsPreReleaseOfSameBaseVersion() {
        assertTrue(SemVerComparator.isNewerVersion("v1.0.0", "1.0.0-rc1"))
        assertFalse(SemVerComparator.isNewerVersion("v1.0.0-rc1", "1.0.0"))
        assertFalse(SemVerComparator.isNewerVersion("v1.0.0-beta2", "1.0.0-beta1"))
        assertTrue(SemVerComparator.isNewerVersion("v1.1.0-beta1", "1.0.0"))
    }

    @Test
    fun blankOrInvalidTagsHandledSafely() {
        assertFalse(SemVerComparator.isNewerVersion("", "1.0.0"))
        assertFalse(SemVerComparator.isNewerVersion("release-notes", "1.0.0"))
        val parsed = SemVerComparator.parse("  v1.2.3-rc1  ")
        assertEquals(listOf(1, 2, 3), parsed.parts)
        assertTrue(parsed.isPreRelease)
    }

    @Test
    fun formatReleaseDate_convertsIsoUtcToLocalDateAndHandlesInvalidInputs() {
        val seoul = ZoneId.of("Asia/Seoul")
        // 2026-12-25T15:48:30Z == 2026-12-26 00:48:30 KST
        assertEquals("2026.12.26", AppUpdateManager.formatReleaseDate("2026-12-25T15:48:30Z", seoul))
        assertEquals("", AppUpdateManager.formatReleaseDate("   ", seoul))
        assertEquals("2026.12.25", AppUpdateManager.formatReleaseDate("2026-12-25", seoul))
    }
}
