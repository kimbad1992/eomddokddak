package com.liquidglass.timer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.timer.model.LiquidThemePalette
import com.liquidglass.timer.ui.theme.toGlassomThemeSpec
import dev.glassomui.GlassomPalette
import dev.glassomui.GlassomTokens
import dev.glassomui.LocalGlassomPalette
import dev.glassomui.glassomChoiceSurface

@Composable
internal fun ThemeChoices(selected: LiquidThemePalette, onSelect: (LiquidThemePalette) -> Unit) {
    val palette = LocalGlassomPalette.current
    val measurer = rememberTextMeasurer()
    val labels = LiquidThemePalette.entries
    val style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold)
    val nameWidth = with(LocalDensity.current) {
        remember(measurer) {
            labels.maxOf { measurer.measure(it.displayName, style, softWrap = false).size.width }
        }.toDp()
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 6.dp
        val available = (maxWidth - gap * 2) / 3
        val stacked = available < nameWidth + 32.dp
        val columns = when {
            available >= nameWidth + 8.dp -> 3
            (maxWidth - gap) / 2 >= nameWidth + 8.dp -> 2
            else -> 1
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            labels.chunked(columns).forEach { line ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    line.forEach { theme ->
                        val active = theme == selected
                        val foreground = when {
                            !active -> palette.ink
                            palette.isDark -> Color(GlassomTokens.Light.INK)
                            else -> Color.White
                        }
                        Box(
                            modifier = Modifier.weight(1f)
                                .heightIn(min = GlassomTokens.SpacingDp.TOUCH_MIN.dp)
                                .glassomChoiceSurface(active)
                                .clip(CircleShape)
                                .selectable(active, role = Role.RadioButton) { onSelect(theme) }
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val label: @Composable () -> Unit = {
                                ThemeSample(theme, active)
                                Text(theme.displayName, style = style, color = foreground,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold)
                            }
                            if (stacked) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)) { label() }
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)) { label() }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeSample(theme: LiquidThemePalette, selected: Boolean) {
    // Use representative wallpaper tones without allocating nine full-size bitmaps.
    val brush = remember(theme) {
        val base = when (theme) {
            LiquidThemePalette.CRYSTAL_LIGHT -> Color(0xFFE6DCFF)
            LiquidThemePalette.CRYSTAL_DARK -> Color(0xFF1A2130)
            LiquidThemePalette.AURORA_CYAN -> Color(0xFF064E5E)
            LiquidThemePalette.HYPER_SUNSET -> Color(0xFF7C1D35)
            LiquidThemePalette.EMERALD_MINT -> Color(0xFF065F46)
            LiquidThemePalette.SAKURA_ROSE -> Color(0xFF831843)
            LiquidThemePalette.SAPPHIRE_ICE -> Color(0xFF173A8A)
            LiquidThemePalette.MINIMAL_DARK -> Color(0xFF161A23)
            LiquidThemePalette.MINIMAL_LIGHT -> Color(0xFFE4EAF3)
        }
        val spec = theme.toGlassomThemeSpec()
        val accent = GlassomPalette.of(spec.darkTheme, spec.brand).progress
        Brush.linearGradient(0f to base, 0.52f to base, 0.54f to accent, 1f to accent)
    }
    Box(
        Modifier.size(19.dp).background(brush, CircleShape)
            .border(1.dp, LocalGlassomPalette.current.ink.copy(alpha = 0.18f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Icon(Icons.Outlined.Check, null, tint = Color.White,
                modifier = Modifier.size(16.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape))
        }
    }
}
