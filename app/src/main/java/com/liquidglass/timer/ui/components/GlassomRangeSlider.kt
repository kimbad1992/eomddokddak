package com.liquidglass.timer.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.glassomui.GlassStyle
import dev.glassomui.drawDewThumb
import dev.glassomui.GlassOptics
import dev.glassomui.GlassomTokens
import dev.glassomui.LocalGlassomBackdrop
import dev.glassomui.LocalGlassomPalette
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Dual-handle GlassomUI 4.0.0 optical range slider (for A–B audio loop selection).
 * Uses GlassomUI 4.0.0 `SLIDER_TRACK_DP` (6.2dp) rail geometry paired with `GlassOptics.Role.KNOB`
 * crystal lens handles for start/end audio segment trimming.
 */
@Composable
fun GlassomRangeSlider(
    startValue: Float,
    endValue: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onRangeChange: (start: Float, end: Float) -> Unit,
    modifier: Modifier = Modifier,
    minSpan: Float = 0f,
    enabled: Boolean = true
) {
    val palette = LocalGlassomPalette.current
    val state = LocalGlassomBackdrop.current
    val density = LocalDensity.current.density
    val knobOptics = remember(density) { GlassOptics(density) }

    val currentStart by rememberUpdatedState(startValue)
    val currentEnd by rememberUpdatedState(endValue)
    val currentOnChange by rememberUpdatedState(onRangeChange)
    val currentRange by rememberUpdatedState(valueRange)
    val currentMinSpan by rememberUpdatedState(minSpan)

    val totalSpan = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-5f)
    val startFraction = ((startValue - valueRange.start) / totalSpan).coerceIn(0f, 1f)
    val endFraction = ((endValue - valueRange.start) / totalSpan).coerceIn(startFraction, 1f)

    val trackBmpHolder = remember { arrayOfNulls<Bitmap>(1) }
    val startKnobRect = remember { RectF() }
    val endKnobRect = remember { RectF() }
    val trackPaint = remember { AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG) }
    var trackOrigin by remember { mutableStateOf(Offset.Zero) }
    val srcRect = remember { Rect() }
    val dstRect = remember { RectF() }
    var activeThumb by remember { mutableIntStateOf(0) } // 1 = start, 2 = end

    DisposableEffect(Unit) {
        onDispose {
            trackBmpHolder[0]?.recycle()
            trackBmpHolder[0] = null
        }
    }

    val dew = state?.glassStyle == GlassStyle.Dew
    val knobWidthDp = if (dew) 37f else 44f
    val knobHeightDp = 30f
    val shadowPadDp = 6f

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
            .onGloballyPositioned { coords ->
                if (state != null) {
                    trackOrigin = coords.positionInRoot() - state.rootOrigin
                }
            }
            .pointerInput(enabled, dew) {
                if (!enabled) return@pointerInput
                detectTapGestures { pos ->
                    val inset = (knobWidthDp * 0.5f + shadowPadDp) * density
                    val spanPx = (size.width - inset * 2f).coerceAtLeast(1f)
                    val rangeLen = (currentRange.endInclusive - currentRange.start).coerceAtLeast(1e-5f)
                    val sX = inset + spanPx * ((currentStart - currentRange.start) / rangeLen)
                    val eX = inset + spanPx * ((currentEnd - currentRange.start) / rangeLen)
                    val picked = if (abs(pos.x - sX) <= abs(pos.x - eX)) 1 else 2
                    val f = ((pos.x - inset) / spanPx).coerceIn(0f, 1f)
                    val v = currentRange.start + f * rangeLen
                    val safeMin = currentMinSpan.coerceIn(0f, rangeLen)
                    if (picked == 1) {
                        currentOnChange(v.coerceIn(currentRange.start, (currentEnd - safeMin).coerceAtLeast(currentRange.start)), currentEnd)
                    } else {
                        currentOnChange(currentStart, v.coerceIn((currentStart + safeMin).coerceAtMost(currentRange.endInclusive), currentRange.endInclusive))
                    }
                }
            }
            .pointerInput(enabled, dew) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { pos ->
                        val inset = (knobWidthDp * 0.5f + shadowPadDp) * density
                        val spanPx = (size.width - inset * 2f).coerceAtLeast(1f)
                        val rangeLen = (currentRange.endInclusive - currentRange.start).coerceAtLeast(1e-5f)
                        val sX = inset + spanPx * ((currentStart - currentRange.start) / rangeLen)
                        val eX = inset + spanPx * ((currentEnd - currentRange.start) / rangeLen)
                        activeThumb = if (abs(pos.x - sX) <= abs(pos.x - eX)) 1 else 2
                    },
                    onDragEnd = { activeThumb = 0 },
                    onDragCancel = { activeThumb = 0 },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        if (activeThumb == 0) return@detectHorizontalDragGestures
                        val inset = (knobWidthDp * 0.5f + shadowPadDp) * density
                        val spanPx = (size.width - inset * 2f).coerceAtLeast(1f)
                        val rangeLen = (currentRange.endInclusive - currentRange.start).coerceAtLeast(1e-5f)
                        val f = ((change.position.x - inset) / spanPx).coerceIn(0f, 1f)
                        val v = currentRange.start + f * rangeLen
                        val safeMin = currentMinSpan.coerceIn(0f, rangeLen)
                        if (activeThumb == 1) {
                            currentOnChange(v.coerceIn(currentRange.start, (currentEnd - safeMin).coerceAtLeast(currentRange.start)), currentEnd)
                        } else {
                            currentOnChange(currentStart, v.coerceIn((currentStart + safeMin).coerceAtMost(currentRange.endInclusive), currentRange.endInclusive))
                        }
                    }
                )
            }
    ) {
        val w = size.width.roundToInt().coerceAtLeast(1)
        val h = size.height.roundToInt().coerceAtLeast(1)
        @Suppress("UNUSED_VARIABLE")
        val sceneRev = state?.sceneRevision ?: 0
        val knobW = knobWidthDp * density
        val knobH = knobHeightDp * density
        val padPx = shadowPadDp * density
        val trackH = GlassomTokens.Optics.SLIDER_TRACK_DP * density
        val cy = h * 0.5f
        val startX = knobW * 0.5f + padPx
        val endX = (w - knobW * 0.5f - padPx).coerceAtLeast(startX + 1f)
        val segStartX = startX + (endX - startX) * startFraction
        val segEndX = startX + (endX - startX) * endFraction

        if (dew) {
            drawLine(palette.ink.copy(alpha = .1f), Offset(startX, cy), Offset(endX, cy), trackH)
            drawLine(palette.progress, Offset(segStartX, cy), Offset(segEndX, cy), trackH)
            drawDewThumb(segStartX)
            drawDewThumb(segEndX)
            return@Canvas
        }
        var bmp = trackBmpHolder[0]
        if (bmp == null || bmp.width != w || bmp.height != h) {
            bmp?.recycle()
            bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            trackBmpHolder[0] = bmp
        }
        val tc = AndroidCanvas(bmp)
        val bgBmp = state?.scene?.backdropBitmap
        if (bgBmp != null && !bgBmp.isRecycled) {
            val ox = trackOrigin.x.roundToInt().coerceIn(0, (bgBmp.width - 1).coerceAtLeast(0))
            val oy = trackOrigin.y.roundToInt().coerceIn(0, (bgBmp.height - 1).coerceAtLeast(0))
            srcRect.set(ox, oy, (ox + w).coerceAtMost(bgBmp.width), (oy + h).coerceAtMost(bgBmp.height))
            dstRect.set(0f, 0f, w.toFloat(), h.toFloat())
            tc.drawBitmap(bgBmp, srcRect, dstRect, null)
        } else {
            tc.drawColor(palette.paper.toArgb())
        }

        val trackColorArgb = palette.ink.copy(alpha = 0.22f).toArgb()
        val progressColorArgb = palette.progress.toArgb()

        trackPaint.color = trackColorArgb
        tc.drawRoundRect(startX, cy - trackH * 0.5f, endX, cy + trackH * 0.5f, trackH * 0.5f, trackH * 0.5f, trackPaint)
        trackPaint.color = progressColorArgb
        tc.drawRoundRect(segStartX, cy - trackH * 0.5f, segEndX.coerceAtLeast(segStartX + trackH), cy + trackH * 0.5f, trackH * 0.5f, trackH * 0.5f, trackPaint)

        val shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        if (Build.VERSION.SDK_INT >= 33) shader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
        knobOptics.setScene(shader, shader, shader)

        val op = state?.opacityPercent ?: GlassomTokens.Optics.APP_OPACITY
        val hc = state?.highContrast ?: false
        val rt = state?.reduceTransparency ?: false
        val darkInk = !palette.isDark

        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            trackPaint.color = trackColorArgb
            nc.drawRoundRect(startX, cy - trackH * 0.5f, endX, cy + trackH * 0.5f, trackH * 0.5f, trackH * 0.5f, trackPaint)
            trackPaint.color = progressColorArgb
            nc.drawRoundRect(segStartX, cy - trackH * 0.5f, segEndX.coerceAtLeast(segStartX + trackH), cy + trackH * 0.5f, trackH * 0.5f, trackH * 0.5f, trackPaint)

            val sKx = (segStartX - knobW * 0.5f).coerceIn(padPx, (w - knobW - padPx).coerceAtLeast(padPx))
            startKnobRect.set(sKx, cy - knobH * 0.5f, sKx + knobW, cy + knobH * 0.5f)
            knobOptics.draw(nc, startKnobRect, 0f, op, GlassOptics.Role.KNOB, hc, rt, darkInk)

            val eKx = (segEndX - knobW * 0.5f).coerceIn(padPx, (w - knobW - padPx).coerceAtLeast(padPx))
            endKnobRect.set(eKx, cy - knobH * 0.5f, eKx + knobW, cy + knobH * 0.5f)
            knobOptics.draw(nc, endKnobRect, 0f, op, GlassOptics.Role.KNOB, hc, rt, darkInk)
        }
    }
}
