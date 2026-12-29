package com.liquidglass.timer.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WakePhotoGalleryMathTest {

    @Test
    fun swipeNavigationAdvancesAndClampsAtEnds() {
        assertEquals(1, WakePhotoGalleryMath.swipeTarget(0, 3, -120f, 80f))
        assertEquals(0, WakePhotoGalleryMath.swipeTarget(1, 3, 120f, 80f))
        assertEquals(1, WakePhotoGalleryMath.swipeTarget(1, 3, 20f, 80f))
        assertEquals(2, WakePhotoGalleryMath.swipeTarget(2, 3, -500f, 80f))
        assertEquals(0, WakePhotoGalleryMath.nextIndex(0, 3, -1))
        assertEquals(0, WakePhotoGalleryMath.nextIndex(0, 0, 1))
    }

    @Test
    fun fittedSizeAndPanClampingPreserveOriginalAspect() {
        val (w, h) = WakePhotoGalleryMath.fittedSize(4000, 3000, 1080f, 2400f)
        assertEquals(1080f, w, 0.01f)
        assertEquals(810f, h, 0.01f)

        assertEquals(0f, WakePhotoGalleryMath.clampPanX(30f, 1f, 1080f, 1080f), 0.001f)
        assertEquals(540f, WakePhotoGalleryMath.clampPanX(9999f, 2f, 1080f, 1080f), 0.001f)
        assertEquals(-675f, WakePhotoGalleryMath.clampPanY(-9999f, 3f, 810f, 1080f), 0.001f)
    }

    @Test
    fun samplingCapsMemoryAndCoversRequestedSize() {
        val sample = WakePhotoGalleryMath.calculateInSampleSize(4000, 3000, 1080, 2400, 2048)
        assertEquals(2, sample)
        assertTrue(4000 / sample <= 2048 && 3000 / sample <= 2048)
        assertEquals(1, WakePhotoGalleryMath.calculateInSampleSize(640, 480, 1080, 2400, 2048))
        assertEquals(1, WakePhotoGalleryMath.calculateInSampleSize(0, 0, 100, 100, 2048))
        assertEquals(5f, WakePhotoGalleryMath.clampScale(99f))
        assertEquals(1f, WakePhotoGalleryMath.clampScale(0.2f))
    }
}
