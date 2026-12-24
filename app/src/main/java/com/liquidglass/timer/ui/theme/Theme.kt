package com.liquidglass.timer.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.liquidglass.timer.model.LiquidThemePalette

object LiquidColors {
    val DeepVoid = Color(0xFF04060D)
    val AlarmCoral = Color(0xFFFF5D8F)
    val AlarmAmber = Color(0xFFFFA94D)

    val TextPrimary = Color(0xFFF6FAFF)
    val TextSecondary = Color(0xFFB8C7E0)
    val TextMuted = Color(0xFF7283A3)

    val GlassBorderSoft = Color(0x1EFFFFFF)
}

@Immutable
data class LiquidAccentPalette(
    val palette: LiquidThemePalette,
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val canvasTop: Color,
    val canvasBottom: Color,
    val cardGlassTop: Color,
    val cardGlassBottom: Color,
    val cardRimTint: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val onPrimary: Color,
    val isMinimal: Boolean,
    val isLight: Boolean
)

fun LiquidThemePalette.toAccentPalette(): LiquidAccentPalette = when (this) {
    LiquidThemePalette.AURORA_CYAN -> LiquidAccentPalette(
        palette = this,
        primary = Color(0xFF38F9D7),
        secondary = Color(0xFF4FACFE),
        tertiary = Color(0xFFA855F7),
        canvasTop = Color(0xFF040B16),
        canvasBottom = Color(0xFF071A2C),
        cardGlassTop = Color(0x282CE6D8),
        cardGlassBottom = Color(0x160E2744),
        cardRimTint = Color(0x7038F9D7),
        textPrimary = Color(0xFFF6FAFF),
        textSecondary = Color(0xFFB8C7E0),
        textMuted = Color(0xFF7283A3),
        onPrimary = Color(0xFF04060D),
        isMinimal = false,
        isLight = false
    )
    LiquidThemePalette.HYPER_SUNSET -> LiquidAccentPalette(
        palette = this,
        primary = Color(0xFFFF8256),
        secondary = Color(0xFFFFB74D),
        tertiary = Color(0xFFFF4D8D),
        canvasTop = Color(0xFF16070B),
        canvasBottom = Color(0xFF28100D),
        cardGlassTop = Color(0x2EFF7E57),
        cardGlassBottom = Color(0x1A361217),
        cardRimTint = Color(0x75FF9B6A),
        textPrimary = Color(0xFFFFF8F5),
        textSecondary = Color(0xFFE5C2BA),
        textMuted = Color(0xFFA27C78),
        onPrimary = Color(0xFF1A0709),
        isMinimal = false,
        isLight = false
    )
    LiquidThemePalette.EMERALD_MINT -> LiquidAccentPalette(
        palette = this,
        primary = Color(0xFF34F5A6),
        secondary = Color(0xFF14B8A6),
        tertiary = Color(0xFF38BDF8),
        canvasTop = Color(0xFF03120D),
        canvasBottom = Color(0xFF07261E),
        cardGlassTop = Color(0x2B2BE89D),
        cardGlassBottom = Color(0x180B2E24),
        cardRimTint = Color(0x7034F5A6),
        textPrimary = Color(0xFFF4FFF9),
        textSecondary = Color(0xFFB4D8CB),
        textMuted = Color(0xFF6B9688),
        onPrimary = Color(0xFF03120D),
        isMinimal = false,
        isLight = false
    )
    LiquidThemePalette.SAKURA_ROSE -> LiquidAccentPalette(
        palette = this,
        primary = Color(0xFFFF79C6),
        secondary = Color(0xFFC084FC),
        tertiary = Color(0xFF7B9CFF),
        canvasTop = Color(0xFF150819),
        canvasBottom = Color(0xFF27102F),
        cardGlassTop = Color(0x2DFF79C6),
        cardGlassBottom = Color(0x1A31123B),
        cardRimTint = Color(0x75FF8ED1),
        textPrimary = Color(0xFFFFF7FC),
        textSecondary = Color(0xFFDDC0DB),
        textMuted = Color(0xFF97799B),
        onPrimary = Color(0xFF18081C),
        isMinimal = false,
        isLight = false
    )
    LiquidThemePalette.SAPPHIRE_ICE -> LiquidAccentPalette(
        palette = this,
        primary = Color(0xFF6CB2FF),
        secondary = Color(0xFFA5D8FF),
        tertiary = Color(0xFF818CF8),
        canvasTop = Color(0xFF050B1C),
        canvasBottom = Color(0xFF0E1F42),
        cardGlassTop = Color(0x2C6CB2FF),
        cardGlassBottom = Color(0x1A10244D),
        cardRimTint = Color(0x7588C5FF),
        textPrimary = Color(0xFFF5F9FF),
        textSecondary = Color(0xFFBACAE6),
        textMuted = Color(0xFF7385AA),
        onPrimary = Color(0xFF050B1C),
        isMinimal = false,
        isLight = false
    )
    LiquidThemePalette.MINIMAL_DARK -> LiquidAccentPalette(
        palette = this,
        primary = Color(0xFFFFFFFF),
        secondary = Color(0xFFD4D4D8),
        tertiary = Color(0xFFA1A1AA),
        canvasTop = Color(0xFF000000),
        canvasBottom = Color(0xFF000000),
        cardGlassTop = Color(0xFF121215),
        cardGlassBottom = Color(0xFF121215),
        cardRimTint = Color(0xFF27272A),
        textPrimary = Color(0xFFFAFAFA),
        textSecondary = Color(0xFFA1A1AA),
        textMuted = Color(0xFF63636B),
        onPrimary = Color(0xFF09090B),
        isMinimal = true,
        isLight = false
    )
    LiquidThemePalette.MINIMAL_LIGHT -> LiquidAccentPalette(
        palette = this,
        primary = Color(0xFF14161B),
        secondary = Color(0xFF2E323D),
        tertiary = Color(0xFF525866),
        canvasTop = Color(0xFFF4F5F7),
        canvasBottom = Color(0xFFF4F5F7),
        cardGlassTop = Color(0xFFFFFFFF),
        cardGlassBottom = Color(0xFFFFFFFF),
        cardRimTint = Color(0xFFDFE3EA),
        textPrimary = Color(0xFF111318),
        textSecondary = Color(0xFF525866),
        textMuted = Color(0xFF8B92A1),
        onPrimary = Color(0xFFFFFFFF),
        isMinimal = true,
        isLight = true
    )
}

val LocalLiquidAccent = staticCompositionLocalOf {
    LiquidThemePalette.AURORA_CYAN.toAccentPalette()
}

private val LiquidTypography = Typography(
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
        lineHeight = 22.sp,
        letterSpacing = 0.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.2.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.3.sp
    )
)

@Composable
fun LiquidGlassTimerTheme(
    palette: LiquidThemePalette = LiquidThemePalette.AURORA_CYAN,
    content: @Composable () -> Unit
) {
    val target = palette.toAccentPalette()
    val animSpec = tween<Color>(durationMillis = 420)

    val primary by animateColorAsState(target.primary, animSpec, label = "theme_primary")
    val secondary by animateColorAsState(target.secondary, animSpec, label = "theme_secondary")
    val tertiary by animateColorAsState(target.tertiary, animSpec, label = "theme_tertiary")
    val canvasTop by animateColorAsState(target.canvasTop, animSpec, label = "theme_canvas_top")
    val canvasBottom by animateColorAsState(target.canvasBottom, animSpec, label = "theme_canvas_bottom")
    val cardGlassTop by animateColorAsState(target.cardGlassTop, animSpec, label = "theme_card_top")
    val cardGlassBottom by animateColorAsState(target.cardGlassBottom, animSpec, label = "theme_card_bottom")
    val cardRimTint by animateColorAsState(target.cardRimTint, animSpec, label = "theme_card_rim")
    val textPrimary by animateColorAsState(target.textPrimary, animSpec, label = "theme_text_primary")
    val textSecondary by animateColorAsState(target.textSecondary, animSpec, label = "theme_text_secondary")
    val textMuted by animateColorAsState(target.textMuted, animSpec, label = "theme_text_muted")
    val onPrimary by animateColorAsState(target.onPrimary, animSpec, label = "theme_on_primary")

    val animatedAccent = LiquidAccentPalette(
        palette = palette,
        primary = primary,
        secondary = secondary,
        tertiary = tertiary,
        canvasTop = canvasTop,
        canvasBottom = canvasBottom,
        cardGlassTop = cardGlassTop,
        cardGlassBottom = cardGlassBottom,
        cardRimTint = cardRimTint,
        textPrimary = textPrimary,
        textSecondary = textSecondary,
        textMuted = textMuted,
        onPrimary = onPrimary,
        isMinimal = target.isMinimal,
        isLight = target.isLight
    )

    val colorScheme = if (target.isLight) {
        lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            secondary = tertiary,
            onSecondary = onPrimary,
            background = canvasTop,
            onBackground = textPrimary,
            surface = cardGlassTop,
            onSurface = textPrimary,
            error = LiquidColors.AlarmCoral
        )
    } else {
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            secondary = tertiary,
            onSecondary = textPrimary,
            tertiary = secondary,
            background = canvasTop,
            onBackground = textPrimary,
            surface = canvasBottom,
            onSurface = textPrimary,
            error = LiquidColors.AlarmCoral
        )
    }

    CompositionLocalProvider(LocalLiquidAccent provides animatedAccent) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = LiquidTypography,
            content = content
        )
    }
}
