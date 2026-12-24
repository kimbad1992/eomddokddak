package com.liquidglass.timer.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.liquidglass.timer.ui.theme.LiquidColors
import com.liquidglass.timer.ui.theme.LocalLiquidAccent

/**
 * Adaptive surface supporting both multi-layered Liquid Glass themes and
 * flat architectural Minimalist Monochrome (Dark / Light) themes.
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 28.dp,
    accentColor: Color = Color.Transparent,
    isActive: Boolean = false,
    luminousFill: Boolean = false,
    showAmbientGlow: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit
) {
    val shape: Shape = RoundedCornerShape(cornerRadius)
    val themeAccent = LocalLiquidAccent.current
    val isMinimal = themeAccent.isMinimal
    val isLight = themeAccent.isLight

    val animatedTopTint by animateColorAsState(
        targetValue = when {
            luminousFill && isActive && accentColor != Color.Transparent ->
                if (isMinimal) accentColor else accentColor.copy(alpha = 0.90f)
            isMinimal && isActive && accentColor != Color.Transparent ->
                if (isLight) Color(0xFFECEEF2) else Color(0xFF1F1F24)
            isActive && accentColor != Color.Transparent -> accentColor.copy(alpha = 0.24f)
            else -> themeAccent.cardGlassTop
        },
        animationSpec = tween(300),
        label = "glass_top_tint"
    )

    val animatedBottomTint by animateColorAsState(
        targetValue = when {
            luminousFill && isActive && accentColor != Color.Transparent ->
                if (isMinimal) accentColor else themeAccent.secondary.copy(alpha = 0.92f)
            isMinimal -> animatedTopTint
            else -> themeAccent.cardGlassBottom
        },
        animationSpec = tween(300),
        label = "glass_bottom_tint"
    )

    val animatedBorderStart by animateColorAsState(
        targetValue = when {
            isMinimal && luminousFill && isActive -> accentColor
            isMinimal && isActive -> themeAccent.primary.copy(alpha = if (isLight) 0.45f else 0.55f)
            isMinimal -> themeAccent.cardRimTint
            luminousFill && isActive && accentColor != Color.Transparent -> Color.White.copy(alpha = 0.72f)
            isActive && accentColor != Color.Transparent -> accentColor.copy(alpha = 0.68f)
            else -> themeAccent.cardRimTint
        },
        animationSpec = tween(300),
        label = "glass_border_start"
    )

    val animatedBorderEnd by animateColorAsState(
        targetValue = when {
            isMinimal -> animatedBorderStart
            isActive && accentColor != Color.Transparent -> accentColor.copy(alpha = 0.24f)
            else -> LiquidColors.GlassBorderSoft
        },
        animationSpec = tween(300),
        label = "glass_border_end"
    )

    val glowAlpha by animateFloatAsState(
        targetValue = if (!isMinimal && showAmbientGlow && isActive && accentColor != Color.Transparent) {
            if (luminousFill) 0.15f else 0.09f
        } else {
            0f
        },
        animationSpec = tween(300),
        label = "glass_glow_alpha"
    )

    val glassFillBrush = when {
        isMinimal -> Brush.verticalGradient(listOf(animatedTopTint, animatedTopTint))
        luminousFill && isActive -> Brush.horizontalGradient(listOf(animatedTopTint, animatedBottomTint))
        else -> Brush.linearGradient(
            colors = listOf(animatedTopTint, animatedBottomTint, Color(0x0DFFFFFF)),
            start = Offset.Zero,
            end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
        )
    }

    val glassBorderBrush = if (isMinimal) {
        Brush.verticalGradient(listOf(animatedBorderStart, animatedBorderEnd))
    } else {
        Brush.linearGradient(
            colors = listOf(
                animatedBorderStart,
                Color.White.copy(alpha = if (luminousFill && isActive) 0.36f else 0.18f),
                Color.White.copy(alpha = 0.05f),
                animatedBorderEnd
            ),
            start = Offset.Zero,
            end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
        )
    }

    Box(
        modifier = modifier
            .drawBehind {
                if (glowAlpha > 0.01f) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val radius = (size.maxDimension * 0.56f).coerceAtLeast(1f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accentColor.copy(alpha = glowAlpha),
                                accentColor.copy(alpha = glowAlpha * 0.30f),
                                Color.Transparent
                            ),
                            center = center,
                            radius = radius
                        ),
                        radius = radius,
                        center = center
                    )
                }
            }
            .clip(shape)
            .background(brush = glassFillBrush, shape = shape)
            .drawWithContent {
                drawContent()
                if (!isMinimal) {
                    val sheenHeight = (size.height * 0.38f).coerceAtMost(38.dp.toPx())
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(
                                    alpha = when {
                                        luminousFill && isActive -> 0.24f
                                        isActive -> 0.13f
                                        else -> 0.09f
                                    }
                                ),
                                Color.Transparent
                            ),
                            startY = 0f,
                            endY = sheenHeight
                        ),
                        topLeft = Offset(1.dp.toPx(), 1.dp.toPx()),
                        size = Size(
                            width = (size.width - 2.dp.toPx()).coerceAtLeast(0f),
                            height = sheenHeight
                        ),
                        cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx())
                    )
                }
            }
            .border(width = 1.dp, brush = glassBorderBrush, shape = shape)
            .padding(contentPadding),
        contentAlignment = contentAlignment,
        content = content
    )
}

@Composable
fun LiquidGlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    cornerRadius: Dp = 26.dp,
    accentColor: Color = Color.Transparent,
    isActive: Boolean = false,
    luminousFill: Boolean = false,
    showAmbientGlow: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.96f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "glass_press_scale"
    )

    val alpha = if (enabled) 1f else 0.42f

    LiquidGlassSurface(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        cornerRadius = cornerRadius,
        accentColor = accentColor,
        isActive = isActive,
        luminousFill = luminousFill,
        showAmbientGlow = showAmbientGlow,
        contentPadding = contentPadding,
        content = content
    )
}
