package com.liquidglass.timer.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FrontCameraOpticsPolicyTest {

    private fun camera(
        id: String,
        front: Boolean = true,
        sensorW: Float = 5.6f,
        sensorH: Float = 4.2f,
        focal: Float = 2.5f,
        arrayW: Int = 4000,
        arrayH: Int = 3000,
        minZoom: Float = 1f
    ) = FrontCameraDescriptor(
        cameraId = id,
        isFront = front,
        sensorWidthMm = sensorW,
        sensorHeightMm = sensorH,
        minFocalLengthMm = focal,
        activeArrayWidth = arrayW,
        activeArrayHeight = arrayH,
        minZoomRatio = minZoom
    )

    @Test
    fun widerSensorFocalOrSubUnitZoomWinsAmongFrontCameras() {
        val normal = camera("front-normal", focal = 2.8f, minZoom = 1f)
        val wide = camera("front-wide", focal = 1.8f, minZoom = 1f)
        val ultraWide = camera("front-ultra", focal = 2.8f, minZoom = 0.6f)
        val back = camera("back-main", front = false, focal = 1.2f)

        val selected = FrontCameraOpticsPolicy.selectCamera(listOf(normal, wide, ultraWide, back))
        assertNotNull(selected)
        assertEquals("front-ultra", selected!!.descriptor.cameraId)
        assertEquals(0.6f, selected.zoomRatio)
        assertTrue(selected.effectiveFovDegrees!! >
            FrontCameraOpticsPolicy.effectiveFovDegrees(normal)!!)
    }

    @Test
    fun nonFrontOnlyReturnsNullAndStandardFallbackUsesFirstFrontAt1x() {
        val back = camera("back-0", front = false)
        assertNull(FrontCameraOpticsPolicy.selectCamera(listOf(back)))
        assertNull(FrontCameraOpticsPolicy.selectStandardFallback(listOf(back)))
        assertNull(FrontCameraOpticsPolicy.selectCamera(emptyList()))
        assertNull(FrontCameraOpticsPolicy.selectStandardFallback(emptyList()))

        val fronts = listOf(
            camera("front-a", focal = 2.8f, minZoom = 0.6f),
            camera("front-b", focal = 1.6f, minZoom = 1f)
        )
        val standard = FrontCameraOpticsPolicy.selectStandardFallback(fronts)
        assertEquals("front-a", standard?.descriptor?.cameraId)
        assertEquals(1f, standard?.zoomRatio)
    }

    @Test
    fun tiesAndMissingSensorInfoPreferSmallerSupportedZoom() {
        val sameFovNormal = camera("normal", focal = 2.5f, minZoom = 1f)
        val sameFovWide = camera("wide", focal = 2.5f, minZoom = 0.55f)
        assertEquals(
            "wide",
            FrontCameraOpticsPolicy.selectCamera(listOf(sameFovNormal, sameFovWide))?.descriptor?.cameraId
        )

        val noMetaNormal = camera(
            "no-meta-normal",
            sensorW = 0f,
            sensorH = 0f,
            focal = 0f,
            arrayW = 0,
            arrayH = 0,
            minZoom = 1f
        )
        val noMetaWide = camera(
            "no-meta-wide",
            sensorW = 0f,
            sensorH = 0f,
            focal = 0f,
            arrayW = 0,
            arrayH = 0,
            minZoom = 0.6f
        )
        val chosen = FrontCameraOpticsPolicy.selectCamera(listOf(noMetaNormal, noMetaWide))
        assertEquals("no-meta-wide", chosen?.descriptor?.cameraId)
        assertEquals(0.6f, chosen?.zoomRatio)
        assertNull(chosen?.effectiveFovDegrees)
    }

    @Test
    fun jpegSizeMatchesSensorAspectBeforeCompactLongEdgePreference() {
        val sizes = listOf(
            1920 to 1080,
            1280 to 960,
            800 to 600,
            640 to 480,
            720 to 720
        )
        assertEquals(800 to 600, FrontCameraOpticsPolicy.selectJpegSize(sizes, 4f / 3f))
        assertEquals(1920 to 1080, FrontCameraOpticsPolicy.selectJpegSize(sizes, 16f / 9f))
        assertEquals(640 to 480, FrontCameraOpticsPolicy.selectJpegSize(emptyList(), 4f / 3f))
    }

    @Test
    fun tinyAspectDifferenceNeverPrefersLargeOriginalOverScreenSize() {
        val sizes = listOf(
            4000 to 2998,
            800 to 600,
            640 to 480
        )
        // 4000x2998 is microscopically closer to 1.334 than 800x600, but both are
        // inside the aspect tolerance; the compact 800x600 must win.
        assertEquals(800 to 600, FrontCameraOpticsPolicy.selectJpegSize(sizes, 1.334f))
    }
}
