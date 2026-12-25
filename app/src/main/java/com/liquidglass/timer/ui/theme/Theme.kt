package com.liquidglass.timer.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.liquidglass.timer.model.LiquidThemePalette
import dev.glassomui.GlassomBrandSlots
import dev.glassomui.GlassomPalette
import dev.glassomui.GlassomScene
import dev.glassomui.GlassomTokens

/**
 * Maps each user-selectable palette strictly to official GlassomUI 3.4.0 primitives:
 * `darkTheme`, `GlassomScene.Preset`, `reduceTransparency`, and allowed `GlassomBrandSlots`.
 */
@Immutable
data class GlassomThemeSpec(
    val darkTheme: Boolean,
    val preset: GlassomScene.Preset,
    val brand: GlassomBrandSlots,
    val reduceTransparency: Boolean
)

fun LiquidThemePalette.toGlassomThemeSpec(): GlassomThemeSpec = when (this) {
    LiquidThemePalette.CRYSTAL_LIGHT -> GlassomThemeSpec(
        darkTheme = false,
        preset = GlassomScene.Preset.CRYSTAL,
        brand = GlassomBrandSlots(),
        reduceTransparency = false
    )
    LiquidThemePalette.CRYSTAL_DARK -> GlassomThemeSpec(
        darkTheme = true,
        preset = GlassomScene.Preset.AZURE,
        brand = GlassomBrandSlots(),
        reduceTransparency = false
    )
    LiquidThemePalette.AURORA_CYAN -> GlassomThemeSpec(
        darkTheme = true,
        preset = GlassomScene.Preset.AZURE,
        brand = GlassomBrandSlots(
            accentDark = Color(0xFF9DFCEB),
            progressDark = Color(0xFF38F9D7)
        ),
        reduceTransparency = false
    )
    LiquidThemePalette.HYPER_SUNSET -> GlassomThemeSpec(
        darkTheme = true,
        preset = GlassomScene.Preset.PASTEL,
        brand = GlassomBrandSlots(
            accentDark = Color(0xFFFFD0BD),
            progressDark = Color(0xFFFF8256)
        ),
        reduceTransparency = false
    )
    LiquidThemePalette.EMERALD_MINT -> GlassomThemeSpec(
        darkTheme = true,
        preset = GlassomScene.Preset.GRAPHITE,
        brand = GlassomBrandSlots(
            accentDark = Color(0xFFA7FCE0),
            progressDark = Color(0xFF34F5A6)
        ),
        reduceTransparency = false
    )
    LiquidThemePalette.SAKURA_ROSE -> GlassomThemeSpec(
        darkTheme = true,
        preset = GlassomScene.Preset.PASTEL,
        brand = GlassomBrandSlots(
            accentDark = Color(0xFFFFCBE8),
            progressDark = Color(0xFFFF79C6)
        ),
        reduceTransparency = false
    )
    LiquidThemePalette.SAPPHIRE_ICE -> GlassomThemeSpec(
        darkTheme = true,
        preset = GlassomScene.Preset.AZURE,
        brand = GlassomBrandSlots(
            accentDark = Color(0xFFC4E0FF),
            progressDark = Color(0xFF6CB2FF)
        ),
        reduceTransparency = false
    )
    LiquidThemePalette.MINIMAL_DARK -> GlassomThemeSpec(
        darkTheme = true,
        preset = GlassomScene.Preset.GRAPHITE,
        brand = GlassomBrandSlots(
            accentDark = Color(GlassomTokens.Dark.INK),
            progressDark = Color(GlassomTokens.Dark.MUTED)
        ),
        reduceTransparency = true
    )
    LiquidThemePalette.MINIMAL_LIGHT -> GlassomThemeSpec(
        darkTheme = false,
        preset = GlassomScene.Preset.GRAPHITE,
        brand = GlassomBrandSlots(
            accentLight = Color(GlassomTokens.Light.INK),
            progressLight = Color(GlassomTokens.Light.INK)
        ),
        reduceTransparency = true
    )
}

private val GlassomAppTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Light,
        fontSize = 54.sp,
        lineHeight = 60.sp,
        letterSpacing = (-1.5).sp,
        fontFeatureSettings = "tnum"
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.4).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 17.sp
    )
)

@Composable
fun LiquidGlassTimerTheme(
    palette: LiquidThemePalette = LiquidThemePalette.CRYSTAL_LIGHT,
    content: @Composable () -> Unit
) {
    val spec = palette.toGlassomThemeSpec()
    val gp = GlassomPalette.of(darkTheme = spec.darkTheme, brand = spec.brand)
    val onProgress = if (gp.isDark) Color(GlassomTokens.Light.INK) else Color(GlassomTokens.Dark.INK)

    val colorScheme = if (gp.isDark) {
        darkColorScheme(
            primary = gp.progress,
            onPrimary = onProgress,
            secondary = gp.accent,
            onSecondary = onProgress,
            background = gp.backdrop,
            onBackground = gp.ink,
            surface = gp.paper,
            onSurface = gp.ink,
            error = gp.danger
        )
    } else {
        lightColorScheme(
            primary = gp.progress,
            onPrimary = onProgress,
            secondary = gp.accent,
            onSecondary = onProgress,
            background = gp.backdrop,
            onBackground = gp.ink,
            surface = gp.paper,
            onSurface = gp.ink,
            error = gp.danger
        )
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = GlassomAppTypography,
        content = content
    )
}
