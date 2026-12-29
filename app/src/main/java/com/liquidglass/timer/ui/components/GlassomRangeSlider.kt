package com.liquidglass.timer.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * App-level alias for the official GlassomUI 4.2.0 dual-handle [dev.glassomui.GlassomRangeSlider].
 * Keeps A-B audio loop call sites stable while rendering with the active Prism, Dew, or Tactile material.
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
    dev.glassomui.GlassomRangeSlider(
        startValue = startValue,
        endValue = endValue,
        valueRange = valueRange,
        onRangeChange = onRangeChange,
        modifier = modifier,
        minSpan = minSpan,
        enabled = enabled,
    )
}
