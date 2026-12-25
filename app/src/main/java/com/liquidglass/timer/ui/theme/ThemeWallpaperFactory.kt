package com.liquidglass.timer.ui.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.liquidglass.timer.model.LiquidThemePalette

/**
 * Generates calibrated optical light-field wallpapers for themes whose atmosphere goes beyond
 * GlassomUI's built-in CRYSTAL/AZURE presets, feeding directly into [dev.glassomui.GlassomBackdrop]'s
 * official `wallpaper` pipeline so `GlassomScene.buildFromBitmap` computes real coordinate-matched
 * `sharp`, `mist (2.35dp)`, and `illumination (5.2dp)` BitmapShaders for theme-authentic AGSL
 * Snell refraction and TIR rim waveguides.
 */
object ThemeWallpaperFactory {

    private const val WALLPAPER_W = 720
    private const val WALLPAPER_H = 1560

    fun createWallpaper(palette: LiquidThemePalette): Bitmap? {
        return when (palette) {
            // Crystal Light uses official built-in GlassomScene.Preset.CRYSTAL
            LiquidThemePalette.CRYSTAL_LIGHT -> null

            // Smoked obsidian & cool titanium-silver architectural refraction field
            // (deep dark glass with crisp silver caustics — distinct from flat Mono Black
            // and from saturated neon/sapphire palettes).
            LiquidThemePalette.CRYSTAL_DARK -> buildDarkGlassField()

            LiquidThemePalette.AURORA_CYAN -> buildLightField(
                baseColors = intArrayOf(
                    rgb(3, 24, 38),
                    rgb(6, 78, 94),
                    rgb(12, 138, 132),
                    rgb(15, 62, 92)
                ),
                orb1 = OrbSpec(0.18f, 0.16f, 0.68f, argb(220, 56, 249, 215), argb(0, 56, 249, 215)),
                orb2 = OrbSpec(0.86f, 0.38f, 0.64f, argb(215, 45, 212, 191), argb(0, 45, 212, 191)),
                orb3 = OrbSpec(0.38f, 0.80f, 0.70f, argb(195, 14, 165, 233), argb(0, 14, 165, 233)),
                ribbonColors = intArrayOf(
                    argb(0, 45, 212, 191),
                    argb(120, 56, 249, 215),
                    argb(210, 190, 255, 244),
                    argb(125, 34, 211, 238),
                    argb(0, 6, 182, 212)
                )
            )

            LiquidThemePalette.HYPER_SUNSET -> buildLightField(
                baseColors = intArrayOf(
                    rgb(38, 11, 28),
                    rgb(124, 29, 53),
                    rgb(194, 65, 12),
                    rgb(92, 24, 54)
                ),
                orb1 = OrbSpec(0.18f, 0.18f, 0.66f, argb(225, 255, 159, 67), argb(0, 255, 159, 67)),
                orb2 = OrbSpec(0.86f, 0.36f, 0.62f, argb(220, 255, 107, 129), argb(0, 255, 107, 129)),
                orb3 = OrbSpec(0.42f, 0.78f, 0.68f, argb(200, 245, 158, 11), argb(0, 245, 158, 11)),
                ribbonColors = intArrayOf(
                    argb(0, 251, 146, 60),
                    argb(135, 255, 130, 86),
                    argb(215, 255, 224, 178),
                    argb(135, 244, 63, 94),
                    argb(0, 190, 24, 93)
                )
            )

            LiquidThemePalette.EMERALD_MINT -> buildLightField(
                baseColors = intArrayOf(
                    rgb(4, 28, 22),
                    rgb(6, 95, 70),
                    rgb(16, 152, 108),
                    rgb(8, 58, 48)
                ),
                orb1 = OrbSpec(0.20f, 0.18f, 0.66f, argb(220, 52, 245, 166), argb(0, 52, 245, 166)),
                orb2 = OrbSpec(0.84f, 0.36f, 0.60f, argb(205, 110, 231, 183), argb(0, 110, 231, 183)),
                orb3 = OrbSpec(0.44f, 0.78f, 0.66f, argb(190, 16, 185, 129), argb(0, 16, 185, 129)),
                ribbonColors = intArrayOf(
                    argb(0, 16, 185, 129),
                    argb(130, 52, 245, 166),
                    argb(215, 209, 250, 229),
                    argb(120, 20, 184, 166),
                    argb(0, 5, 150, 105)
                )
            )

            LiquidThemePalette.SAKURA_ROSE -> buildLightField(
                baseColors = intArrayOf(
                    rgb(44, 10, 36),
                    rgb(131, 24, 67),
                    rgb(190, 48, 116),
                    rgb(88, 22, 74)
                ),
                orb1 = OrbSpec(0.18f, 0.18f, 0.66f, argb(225, 255, 166, 214), argb(0, 255, 166, 214)),
                orb2 = OrbSpec(0.86f, 0.36f, 0.62f, argb(220, 244, 114, 182), argb(0, 244, 114, 182)),
                orb3 = OrbSpec(0.44f, 0.78f, 0.68f, argb(195, 232, 121, 249), argb(0, 232, 121, 249)),
                ribbonColors = intArrayOf(
                    argb(0, 244, 114, 182),
                    argb(135, 255, 121, 198),
                    argb(220, 255, 226, 242),
                    argb(135, 217, 70, 239),
                    argb(0, 162, 28, 175)
                )
            )

            LiquidThemePalette.SAPPHIRE_ICE -> buildLightField(
                baseColors = intArrayOf(
                    rgb(6, 18, 52),
                    rgb(23, 58, 138),
                    rgb(37, 99, 235),
                    rgb(14, 42, 98)
                ),
                orb1 = OrbSpec(0.18f, 0.16f, 0.66f, argb(225, 125, 211, 252), argb(0, 125, 211, 252)),
                orb2 = OrbSpec(0.84f, 0.38f, 0.60f, argb(215, 96, 165, 250), argb(0, 96, 165, 250)),
                orb3 = OrbSpec(0.45f, 0.78f, 0.66f, argb(195, 56, 189, 248), argb(0, 56, 189, 248)),
                ribbonColors = intArrayOf(
                    argb(0, 59, 130, 246),
                    argb(130, 96, 165, 250),
                    argb(225, 224, 242, 254),
                    argb(130, 56, 189, 248),
                    argb(0, 37, 99, 235)
                )
            )

            LiquidThemePalette.MINIMAL_DARK -> buildMonochrome(
                baseColors = intArrayOf(
                    rgb(10, 12, 17),
                    rgb(22, 26, 35),
                    rgb(14, 17, 24)
                ),
                glowColor = argb(42, 210, 220, 235)
            )

            LiquidThemePalette.MINIMAL_LIGHT -> buildMonochrome(
                baseColors = intArrayOf(
                    rgb(244, 246, 250),
                    rgb(228, 234, 243),
                    rgb(246, 248, 252)
                ),
                glowColor = argb(110, 255, 255, 255)
            )
        }
    }

    private data class OrbSpec(
        val cxFrac: Float,
        val cyFrac: Float,
        val rFrac: Float,
        val centerColor: Int,
        val edgeColor: Int
    )

    private fun buildDarkGlassField(): Bitmap {
        val w = WALLPAPER_W
        val h = WALLPAPER_H
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        // Deep smoked obsidian slate base
        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(
                    rgb(6, 8, 12),
                    rgb(15, 19, 27),
                    rgb(25, 31, 43),
                    rgb(9, 12, 18)
                ),
                floatArrayOf(0f, 0.34f, 0.68f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), basePaint)

        // Cool platinum / moonlit-steel ambient light plumes (low saturation, high optical contrast)
        drawOrb(canvas, w, h, OrbSpec(0.16f, 0.14f, 0.64f, argb(148, 194, 210, 232), argb(0, 194, 210, 232)))
        drawOrb(canvas, w, h, OrbSpec(0.88f, 0.42f, 0.60f, argb(118, 138, 156, 182), argb(0, 138, 156, 182)))
        drawOrb(canvas, w, h, OrbSpec(0.30f, 0.84f, 0.66f, argb(104, 114, 132, 156), argb(0, 114, 132, 156)))

        // Primary diagonal architectural smoked-glass prism beam for unmistakable Snell refraction
        val primaryBeam = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, h * 0.60f, w.toFloat(), h * 0.22f,
                intArrayOf(
                    argb(0, 148, 166, 192),
                    argb(56, 176, 194, 218),
                    argb(138, 236, 244, 254),
                    argb(50, 146, 164, 190),
                    argb(0, 108, 124, 148)
                ),
                floatArrayOf(0f, 0.34f, 0.50f, 0.66f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.save()
        canvas.rotate(-20f, w * 0.5f, h * 0.42f)
        canvas.drawRect(-w * 0.2f, h * 0.33f, w * 1.2f, h * 0.50f, primaryBeam)
        canvas.restore()

        // Fine specular bevel highlight slicing diagonally across the smoked plane
        val bevelHighlight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, h * 0.38f, w.toFloat(), h * 0.38f,
                intArrayOf(
                    argb(0, 226, 236, 250),
                    argb(85, 226, 236, 250),
                    argb(150, 244, 248, 255),
                    argb(70, 198, 214, 236),
                    argb(0, 160, 178, 204)
                ),
                floatArrayOf(0f, 0.25f, 0.52f, 0.78f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.save()
        canvas.rotate(-20f, w * 0.5f, h * 0.42f)
        canvas.drawRect(-w * 0.2f, h * 0.405f, w * 1.2f, h * 0.422f, bevelHighlight)
        canvas.restore()

        // Secondary cross-cut facet in the lower viewport so bottom dock & cards shimmer cleanly
        val lowerFacet = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, h * 0.66f, w.toFloat(), h * 0.88f,
                intArrayOf(
                    argb(0, 134, 152, 178),
                    argb(66, 186, 202, 224),
                    argb(0, 108, 124, 148)
                ),
                floatArrayOf(0f, 0.50f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.save()
        canvas.rotate(16f, w * 0.5f, h * 0.76f)
        canvas.drawRect(-w * 0.2f, h * 0.70f, w * 1.2f, h * 0.82f, lowerFacet)
        canvas.restore()

        return bmp
    }

    private fun buildLightField(
        baseColors: IntArray,
        orb1: OrbSpec,
        orb2: OrbSpec,
        orb3: OrbSpec,
        ribbonColors: IntArray
    ): Bitmap {
        val w = WALLPAPER_W
        val h = WALLPAPER_H
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), baseColors, null, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), basePaint)

        drawOrb(canvas, w, h, orb1)
        drawOrb(canvas, w, h, orb2)
        drawOrb(canvas, w, h, orb3)

        val ribbonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, h * 0.62f, w.toFloat(), h * 0.22f,
                ribbonColors,
                floatArrayOf(0f, 0.36f, 0.50f, 0.64f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.save()
        canvas.rotate(-18f, w * 0.5f, h * 0.45f)
        canvas.drawRect(-w * 0.2f, h * 0.36f, w * 1.2f, h * 0.54f, ribbonPaint)
        canvas.restore()

        return bmp
    }

    private fun buildMonochrome(
        baseColors: IntArray,
        glowColor: Int
    ): Bitmap {
        val w = WALLPAPER_W
        val h = WALLPAPER_H
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), baseColors, null, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), basePaint)

        val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.25f, h * 0.22f, w * 0.72f,
                glowColor,
                argb(0, 0, 0, 0),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(w * 0.25f, h * 0.22f, w * 0.72f, orbPaint)

        return bmp
    }

    private fun drawOrb(canvas: Canvas, w: Int, h: Int, orb: OrbSpec) {
        val cx = w * orb.cxFrac
        val cy = h * orb.cyFrac
        val r = (w * orb.rFrac).coerceAtLeast(1f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(cx, cy, r, orb.centerColor, orb.edgeColor, Shader.TileMode.CLAMP)
        }
        canvas.drawCircle(cx, cy, r, paint)
    }

    private fun rgb(r: Int, g: Int, b: Int): Int = AndroidColor.rgb(r, g, b)
    private fun argb(a: Int, r: Int, g: Int, b: Int): Int = AndroidColor.argb(a, r, g, b)
}

@Composable
fun rememberThemeWallpaper(palette: LiquidThemePalette): Bitmap? {
    // Allow ART to reclaim superseded wallpapers safely once async scene crossfades finish.
    return remember(palette) { ThemeWallpaperFactory.createWallpaper(palette) }
}
