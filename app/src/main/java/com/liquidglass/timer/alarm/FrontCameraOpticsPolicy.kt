package com.liquidglass.timer.alarm

import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

/**
 * Pure-Kotlin optical selection helpers for [FrontCameraWakeCapture].
 *
 * Chooses the front camera with the widest effective field of view from Camera2
 * sensor/focal metadata, applies the lowest supported zoom ratio (including < 1.0
 * ultra-wide ratios), and reads lens metadata without assuming a single front lens.
 */
data class FrontCameraDescriptor(
    val cameraId: String,
    val isFront: Boolean,
    val sensorWidthMm: Float?,
    val sensorHeightMm: Float?,
    val minFocalLengthMm: Float?,
    val activeArrayWidth: Int?,
    val activeArrayHeight: Int?,
    val minZoomRatio: Float
) {
    val sensorAspectRatio: Float?
        get() {
            val aw = activeArrayWidth?.takeIf { it > 0 }
            val ah = activeArrayHeight?.takeIf { it > 0 }
            if (aw != null && ah != null) return max(aw, ah).toFloat() / min(aw, ah).toFloat()
            val sw = sensorWidthMm?.takeIf { it > 0f }
            val sh = sensorHeightMm?.takeIf { it > 0f }
            if (sw != null && sh != null) return max(sw, sh) / min(sw, sh)
            return null
        }
}

data class FrontCameraSelection(
    val descriptor: FrontCameraDescriptor,
    val zoomRatio: Float,
    val effectiveFovDegrees: Double?
)

object FrontCameraOpticsPolicy {
    fun baseDiagonalFovDegrees(
        sensorWidthMm: Float?,
        sensorHeightMm: Float?,
        focalLengthMm: Float?
    ): Double? {
        if (sensorWidthMm == null || sensorHeightMm == null || focalLengthMm == null) return null
        if (sensorWidthMm <= 0f || sensorHeightMm <= 0f || focalLengthMm <= 0f) return null
        val diagonal = hypot(sensorWidthMm.toDouble(), sensorHeightMm.toDouble())
        return Math.toDegrees(2.0 * atan(diagonal / (2.0 * focalLengthMm.toDouble())))
    }

    /** A zoom ratio below 1.0 widens the effective field of view; above 1.0 crops. */
    fun effectiveFovDegrees(descriptor: FrontCameraDescriptor): Double? {
        val base = baseDiagonalFovDegrees(
            descriptor.sensorWidthMm,
            descriptor.sensorHeightMm,
            descriptor.minFocalLengthMm
        ) ?: return null
        val zoom = descriptor.minZoomRatio.takeIf { it.isFinite() && it > 0f } ?: 1f
        val half = Math.toRadians(base / 2.0)
        val effectiveHalf = atan(tan(half) / zoom.toDouble())
        return Math.toDegrees(2.0 * effectiveHalf)
    }

    /**
     * Selects a front camera with the widest effective FOV. If no front camera exists,
     * returns null so wake capture exits without a photo instead of silently using the rear camera.
     */
    fun selectCamera(descriptors: List<FrontCameraDescriptor>): FrontCameraSelection? {
        val fronts = descriptors.filter { it.isFront }
        if (fronts.isEmpty()) return null
        val best = fronts.maxWithOrNull(
            compareBy<FrontCameraDescriptor> { effectiveFovDegrees(it) ?: Double.NEGATIVE_INFINITY }
                .thenByDescending {
                    it.minZoomRatio.takeIf { zoom -> zoom.isFinite() && zoom > 0f } ?: Float.MAX_VALUE
                }
        ) ?: return null
        val zoom = best.minZoomRatio.takeIf { it.isFinite() && it > 0f }?.coerceAtLeast(0.01f) ?: 1f
        return FrontCameraSelection(
            descriptor = best,
            zoomRatio = zoom,
            effectiveFovDegrees = effectiveFovDegrees(best)
        )
    }

    /**
     * Standard front fallback used when the widest camera or its minimum zoom fails:
     * first front camera at 1.0x (no ultra-wide zoom). Returns null when no front camera exists.
     */
    fun selectStandardFallback(descriptors: List<FrontCameraDescriptor>): FrontCameraSelection? {
        val standard = descriptors.firstOrNull { it.isFront } ?: return null
        return FrontCameraSelection(
            descriptor = standard,
            zoomRatio = 1f,
            effectiveFovDegrees = baseDiagonalFovDegrees(
                standard.sensorWidthMm,
                standard.sensorHeightMm,
                standard.minFocalLengthMm
            )
        )
    }

    /**
     * Picks a compact JPEG size that matches the sensor aspect ratio to avoid unnecessary
     * vertical/horizontal crop while keeping wake capture fast and small on disk.
     * Aspect matching uses a tolerance bucket first, then screen-friendly long-edge size,
     * so a tiny aspect difference cannot force a full-resolution original.
     */
    fun selectJpegSize(sizes: List<Pair<Int, Int>>, sensorAspectRatio: Float?): Pair<Int, Int> {
        val valid = sizes.filter { it.first > 0 && it.second > 0 }
        if (valid.isEmpty()) return 640 to 480
        val target = sensorAspectRatio?.takeIf { it.isFinite() && it >= 1f } ?: (4f / 3f)
        return valid.minWithOrNull(
            compareBy<Pair<Int, Int>> {
                val aspect = max(it.first, it.second).toFloat() / min(it.first, it.second).toFloat()
                if (abs(aspect - target) <= 0.06f) 0 else 1
            }.thenBy {
                abs(max(it.first, it.second) - 720)
            }.thenBy {
                -max(it.first, it.second)
            }.thenBy {
                val aspect = max(it.first, it.second).toFloat() / min(it.first, it.second).toFloat()
                abs(aspect - target)
            }
        ) ?: (640 to 480)
    }
}
