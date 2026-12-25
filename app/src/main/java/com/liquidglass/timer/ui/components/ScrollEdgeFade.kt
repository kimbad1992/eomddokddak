package com.liquidglass.timer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.glassomui.LocalGlassomPalette

/**
 * Mist fade at a scroll edge. Alpha is 0 at the scroll side and grows
 * smoothly (three stops, no hard step) toward the fixed area, so the strip's
 * visible edge dissolves instead of drawing a straight cut line. Callers
 * offset the strip a few dp into the padding gap next to the fixed area so
 * the strongest-alpha edge hides behind the fixed surface.
 * Pass-through for pointer input (plain Box with no clickable modifier).
 */
@Composable
fun ScrollEdgeFade(
    modifier: Modifier = Modifier,
    height: Dp = 64.dp,
    atTop: Boolean = true
) {
    val palette = LocalGlassomPalette.current
    val stops: List<Pair<Float, Color>> = if (atTop) {
        listOf(
            0f to palette.backdrop.copy(alpha = 0.55f),
            0.4f to palette.backdrop.copy(alpha = 0.28f),
            1f to palette.backdrop.copy(alpha = 0f)
        )
    } else {
        listOf(
            0f to palette.backdrop.copy(alpha = 0f),
            0.6f to palette.backdrop.copy(alpha = 0.28f),
            1f to palette.backdrop.copy(alpha = 0.55f)
        )
    }
    val backdropFade = remember(palette.backdrop, atTop) {
        Brush.verticalGradient(colors = stops.map { it.second })
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(backdropFade)
    )
}
