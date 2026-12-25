package com.liquidglass.timer.ui.glass

import com.liquidglass.timer.model.LiquidThemePalette
import com.liquidglass.timer.model.TimerUiState
import com.liquidglass.timer.ui.theme.toGlassomThemeSpec
import dev.glassomui.GlassomScene
import dev.glassomui.GlassomTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassReadabilityMathTest {

    @Test
    fun canonicalGlassomTokensV400Synced() {
        assertEquals("4.0.0", GlassomTokens.VERSION)
        assertEquals(50, GlassomTokens.Optics.DEFAULT_OPACITY)
        assertEquals(22, GlassomTokens.Optics.APP_OPACITY)
        assertEquals(2.35f, GlassomTokens.Optics.SOFT_BLUR_DP, 0.001f)
        assertEquals(9.5f, GlassomTokens.Optics.FROSTED_BLUR_DP, 0.001f)
        assertEquals(5.2f, GlassomTokens.Optics.LIGHT_BLUR_DP, 0.001f)
        assertEquals(22, GlassomTokens.Optics.LAYER2_OPACITY_BOOST)
        assertEquals(10, GlassomTokens.Optics.LAYER2_NESTED_BOOST)
        assertEquals(0.5f, GlassomTokens.Optics.LAYER2_NESTED_FROST, 0.001f)
        assertEquals(6.2f, GlassomTokens.Optics.SLIDER_TRACK_DP, 0.001f)
        assertEquals(60f, GlassomTokens.Optics.SWITCH_CAPSULE_W_DP, 0.001f)
        assertEquals(31f, GlassomTokens.Optics.SWITCH_CAPSULE_H_DP, 0.001f)
        assertEquals(28f, GlassomTokens.RadiusDp.CARD, 0.001f)
        assertEquals(24f, GlassomTokens.RadiusDp.CARD_COMPACT, 0.001f)
        assertEquals(32f, GlassomTokens.RadiusDp.SHEET, 0.001f)
        assertEquals(44f, GlassomTokens.SpacingDp.TOUCH_MIN, 0.001f)
        assertEquals(20f, GlassomTokens.ElevationDp.SHEET, 0.001f)
    }

    @Test
    fun themeSpecsMapStrictlyToOfficialGlassomPresetsAndFlags() {
        val lightSpec = LiquidThemePalette.CRYSTAL_LIGHT.toGlassomThemeSpec()
        assertFalse(lightSpec.darkTheme)
        assertEquals(GlassomScene.Preset.CRYSTAL, lightSpec.preset)
        assertFalse(lightSpec.reduceTransparency)

        val darkSpec = LiquidThemePalette.CRYSTAL_DARK.toGlassomThemeSpec()
        assertTrue(darkSpec.darkTheme)
        assertEquals(GlassomScene.Preset.GRAPHITE, darkSpec.preset)
        assertFalse(darkSpec.reduceTransparency)

        val minDark = LiquidThemePalette.MINIMAL_DARK.toGlassomThemeSpec()
        assertTrue(minDark.darkTheme)
        assertFalse(minDark.reduceTransparency)
        assertEquals(GlassomScene.Preset.GRAPHITE, minDark.preset)
        assertNotEquals(darkSpec.brand, minDark.brand)

        val minLight = LiquidThemePalette.MINIMAL_LIGHT.toGlassomThemeSpec()
        assertFalse(minLight.darkTheme)
        assertFalse(minLight.reduceTransparency)
        assertEquals(GlassomScene.Preset.GRAPHITE, minLight.preset)
    }

    @Test
    fun allPalettesPermitPrismAndDewOptics() {
        LiquidThemePalette.entries.forEach { theme ->
            val spec = theme.toGlassomThemeSpec()
            assertFalse(theme.displayName, spec.reduceTransparency)
            assertEquals(!theme.isLight, spec.darkTheme)
        }
    }

    @Test
    fun crystalThemesAndDefaultAppOpacityConfigured() {
        val defaultState = TimerUiState()
        assertEquals(GlassomTokens.Optics.APP_OPACITY, defaultState.glassOpacity)
        assertEquals(22, defaultState.glassOpacity)
        assertEquals(LiquidThemePalette.CRYSTAL_LIGHT, defaultState.themePalette)
    }
}
