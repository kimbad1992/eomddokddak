package com.liquidglass.timer.ui.components

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure layout/gesture math for the full-screen wake-photo gallery viewer.
 * Kept free of Android classes so navigation, clamping and sampling are unit-testable.
 */
object WakePhotoGalleryMath {
    const val MIN_SCALE = 1f
    const val MAX_SCALE = 5f
    const val DEFAULT_MAX_DECODE_DIMENSION = 2048

    fun clampScale(scale: Float): Float =
        if (!scale.isFinite()) MIN_SCALE else scale.coerceIn(MIN_SCALE, MAX_SCALE)

    fun nextIndex(current: Int, count: Int, direction: Int): Int {
        if (count <= 0) return 0
        val next = current + direction
        return next.coerceIn(0, count - 1)
    }

    /** Returns the photo index for a horizontal swipe: left/negative delta -> next, right -> previous. */
    fun swipeTarget(current: Int, count: Int, deltaX: Float, threshold: Float): Int {
        if (abs(deltaX) < threshold) return current
        return nextIndex(current, count, if (deltaX < 0f) 1 else -1)
    }

    /** Fits an image inside the container preserving its original aspect ratio. */
    fun fittedSize(imageWidth: Int, imageHeight: Int, containerWidth: Float, containerHeight: Float): Pair<Float, Float> {
        if (imageWidth <= 0 || imageHeight <= 0 || containerWidth <= 0f || containerHeight <= 0f) {
            return 0f to 0f
        }
        val scale = min(containerWidth / imageWidth, containerHeight / imageHeight)
        return imageWidth * scale to imageHeight * scale
    }

    fun clampPanX(offsetX: Float, scale: Float, fittedWidth: Float, containerWidth: Float): Float {
        val maxPan = max(0f, (fittedWidth * scale - containerWidth) * 0.5f)
        return if (!offsetX.isFinite()) 0f else offsetX.coerceIn(-maxPan, maxPan)
    }

    fun clampPanY(offsetY: Float, scale: Float, fittedHeight: Float, containerHeight: Float): Float {
        val maxPan = max(0f, (fittedHeight * scale - containerHeight) * 0.5f)
        return if (!offsetY.isFinite()) 0f else offsetY.coerceIn(-maxPan, maxPan)
    }

    /**
     * Chooses a power-of-two BitmapFactory inSampleSize that still covers the requested
     * display size and never exceeds [maxDimension] on the long edge (memory guard).
     */
    fun calculateInSampleSize(
        sourceWidth: Int,
        sourceHeight: Int,
        reqWidth: Int,
        reqHeight: Int,
        maxDimension: Int = DEFAULT_MAX_DECODE_DIMENSION
    ): Int {
        if (sourceWidth <= 0 || sourceHeight <= 0) return 1
        val safeReqW = reqWidth.coerceAtLeast(1).coerceAtMost(maxDimension)
        val safeReqH = reqHeight.coerceAtLeast(1).coerceAtMost(maxDimension)
        var sample = 1
        while (sourceWidth / (sample * 2) >= safeReqW && sourceHeight / (sample * 2) >= safeReqH) {
            sample *= 2
        }
        val cap = maxDimension.coerceAtLeast(1)
        while (max(sourceWidth / sample, sourceHeight / sample) > cap) {
            sample *= 2
        }
        return sample
    }
}
