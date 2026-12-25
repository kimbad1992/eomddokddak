package com.liquidglass.timer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.glassomui.LocalGlassomPalette

/**
 * Soft mist fade at a scroll edge: dissolves the backdrop into transparency so
 * content sliding under a fixed header/footer does not get a hard cut.
 * Pass-through for pointer input (plain Box with no clickable modifier).
 */
@Composable
fun ScrollEdgeFade(
    modifier: Modifier = Modifier,
    height: Dp = 44.dp,
    atTop: Boolean = true
) {
    val palette = LocalGlassomPalette.current
    val backdropFade = remember(palette.backdrop, atTop) {
        Brush.verticalGradient(
            colors = if (atTop) {
                listOf(
                    palette.backdrop.copy(alpha = 0.85f),
                    palette.backdrop.copy(alpha = 0f)
                )
            } else {
                listOf(
                    palette.backdrop.copy(alpha = 0f),
                    palette.backdrop.copy(alpha = 0.85f)
                )
            }
        )
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(backdropFade)
    )
}
