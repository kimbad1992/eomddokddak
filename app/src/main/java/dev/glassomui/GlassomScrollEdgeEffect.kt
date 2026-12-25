package dev.glassomui

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RenderEffect as ComposeRenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Unified 4-edge progressive optical blur + smooth alpha dissolve shader (API 33+ AGSL RenderEffect).
 * Supports both vertical (top/bottom) and horizontal (start/end) scrollable viewports:
 * - Center pixels bypass blur completely (1:1 crisp pass-through).
 * - Clipped scroll edges progressively soften via a 17-tap concentric Gaussian disc kernel while
 *   fading strictly to 0 alpha at the exact boundary, eliminating hard cut lines and edge bleed.
 */
private const val SCROLL_EDGE_BLUR_FADE_AGSL = """
uniform shader content;
uniform float2 resolution;
uniform float topFadePx;
uniform float bottomFadePx;
uniform float startFadePx;
uniform float endFadePx;
uniform float maxBlurPx;

half4 safeSample(float2 p) {
    if (p.x < 0.0 || p.x > resolution.x || p.y < 0.0 || p.y > resolution.y) {
        return half4(0.0);
    }
    return content.eval(p);
}

half4 sampleDiscBlur(float2 pos, float radius) {
    if (radius < 0.35) {
        return safeSample(pos);
    }
    float r1 = radius * 0.45;
    float r2 = radius;
    float d1 = r1 * 0.70710678;
    float d2 = r2 * 0.70710678;

    half4 acc = safeSample(pos) * 0.16;

    // Inner ring (8 taps * 0.065 = 0.52)
    acc += safeSample(pos + float2( r1, 0.0)) * 0.065;
    acc += safeSample(pos + float2(-r1, 0.0)) * 0.065;
    acc += safeSample(pos + float2(0.0,  r1)) * 0.065;
    acc += safeSample(pos + float2(0.0, -r1)) * 0.065;
    acc += safeSample(pos + float2( d1,  d1)) * 0.065;
    acc += safeSample(pos + float2(-d1,  d1)) * 0.065;
    acc += safeSample(pos + float2( d1, -d1)) * 0.065;
    acc += safeSample(pos + float2(-d1, -d1)) * 0.065;

    // Outer ring (8 taps * 0.040 = 0.32)
    acc += safeSample(pos + float2( r2, 0.0)) * 0.040;
    acc += safeSample(pos + float2(-r2, 0.0)) * 0.040;
    acc += safeSample(pos + float2(0.0,  r2)) * 0.040;
    acc += safeSample(pos + float2(0.0, -r2)) * 0.040;
    acc += safeSample(pos + float2( d2,  d2)) * 0.040;
    acc += safeSample(pos + float2(-d2,  d2)) * 0.040;
    acc += safeSample(pos + float2( d2, -d2)) * 0.040;
    acc += safeSample(pos + float2(-d2, -d2)) * 0.040;

    return acc;
}

half4 main(float2 pos) {
    if (pos.x < 0.0 || pos.x > resolution.x || pos.y < 0.0 || pos.y > resolution.y) {
        return half4(0.0);
    }
    float s = 1.0;
    if (topFadePx > 0.5 && pos.y < topFadePx) {
        float t = clamp(pos.y / topFadePx, 0.0, 1.0);
        s = min(s, t * t * (3.0 - 2.0 * t));
    }
    if (bottomFadePx > 0.5 && pos.y > resolution.y - bottomFadePx) {
        float t = clamp((resolution.y - pos.y) / bottomFadePx, 0.0, 1.0);
        s = min(s, t * t * (3.0 - 2.0 * t));
    }
    if (startFadePx > 0.5 && pos.x < startFadePx) {
        float t = clamp(pos.x / startFadePx, 0.0, 1.0);
        s = min(s, t * t * (3.0 - 2.0 * t));
    }
    if (endFadePx > 0.5 && pos.x > resolution.x - endFadePx) {
        float t = clamp((resolution.x - pos.x) / endFadePx, 0.0, 1.0);
        s = min(s, t * t * (3.0 - 2.0 * t));
    }
    if (s >= 0.999) {
        return content.eval(pos);
    }
    float alpha = s * (0.35 + 0.65 * s);
    float blurRadius = (1.0 - s) * maxBlurPx;
    half4 blurred = sampleDiscBlur(pos, blurRadius);
    return blurred * half(alpha);
}
"""

private class EdgeRenderEffectCache {
    var widthPx: Int = -1
    var heightPx: Int = -1
    var topFadePx: Int = -1
    var bottomFadePx: Int = -1
    var startFadePx: Int = -1
    var endFadePx: Int = -1
    var blurPx: Int = -1
    var effect: ComposeRenderEffect? = null
}

/** Vertical scroll-edge blur + fade for a [ScrollState] column. */
fun Modifier.glassomScrollEdgeFade(
    scrollState: ScrollState,
    topFadeHeight: Dp = 32.dp,
    bottomFadeHeight: Dp = 36.dp,
    maxBlur: Dp = 4.5.dp,
): Modifier = glassomEdgeFadeInternal(
    topMaxDp = topFadeHeight,
    bottomMaxDp = bottomFadeHeight,
    startMaxDp = 0.dp,
    endMaxDp = 0.dp,
    maxBlur = maxBlur,
    topFraction = { fadePx -> scrollBackwardFraction(scrollState, fadePx) },
    bottomFraction = { fadePx -> scrollForwardFraction(scrollState, fadePx) },
    startFraction = { 0f },
    endFraction = { 0f },
)

/** Vertical scroll-edge blur + fade for a [LazyListState] list. */
fun Modifier.glassomScrollEdgeFade(
    lazyListState: LazyListState,
    topFadeHeight: Dp = 36.dp,
    bottomFadeHeight: Dp = 40.dp,
    maxBlur: Dp = 4.5.dp,
): Modifier = glassomEdgeFadeInternal(
    topMaxDp = topFadeHeight,
    bottomMaxDp = bottomFadeHeight,
    startMaxDp = 0.dp,
    endMaxDp = 0.dp,
    maxBlur = maxBlur,
    topFraction = { fadePx -> lazyBackwardFraction(lazyListState, fadePx) },
    bottomFraction = { fadePx -> lazyForwardFraction(lazyListState, fadePx) },
    startFraction = { 0f },
    endFraction = { 0f },
)

/** Horizontal scroll-edge blur + fade for a [ScrollState] row. */
fun Modifier.glassomHorizontalEdgeFade(
    scrollState: ScrollState,
    startFadeWidth: Dp = 24.dp,
    endFadeWidth: Dp = 28.dp,
    maxBlur: Dp = 3.dp,
): Modifier = glassomEdgeFadeInternal(
    topMaxDp = 0.dp,
    bottomMaxDp = 0.dp,
    startMaxDp = startFadeWidth,
    endMaxDp = endFadeWidth,
    maxBlur = maxBlur,
    topFraction = { 0f },
    bottomFraction = { 0f },
    startFraction = { fadePx -> scrollBackwardFraction(scrollState, fadePx) },
    endFraction = { fadePx -> scrollForwardFraction(scrollState, fadePx) },
)

/** Horizontal scroll-edge blur + fade for a [LazyListState] row (e.g. quick-jump chips). */
fun Modifier.glassomHorizontalEdgeFade(
    lazyListState: LazyListState,
    startFadeWidth: Dp = 28.dp,
    endFadeWidth: Dp = 34.dp,
    maxBlur: Dp = 3.5.dp,
): Modifier = glassomEdgeFadeInternal(
    topMaxDp = 0.dp,
    bottomMaxDp = 0.dp,
    startMaxDp = startFadeWidth,
    endMaxDp = endFadeWidth,
    maxBlur = maxBlur,
    topFraction = { 0f },
    bottomFraction = { 0f },
    startFraction = { fadePx -> lazyBackwardFraction(lazyListState, fadePx) },
    endFraction = { fadePx -> lazyForwardFraction(lazyListState, fadePx) },
)

private fun scrollBackwardFraction(scrollState: ScrollState, fadePx: Float): Float {
    val maxVal = scrollState.maxValue
    if (maxVal <= 0 || maxVal == Int.MAX_VALUE || fadePx <= 0f) return 0f
    return (scrollState.value / fadePx).coerceIn(0f, 1f)
}

private fun scrollForwardFraction(scrollState: ScrollState, fadePx: Float): Float {
    val maxVal = scrollState.maxValue
    if (maxVal <= 0 || maxVal == Int.MAX_VALUE || fadePx <= 0f) return 0f
    return ((maxVal - scrollState.value) / fadePx).coerceIn(0f, 1f)
}

private fun lazyBackwardFraction(state: LazyListState, fadePx: Float): Float {
    if (!state.canScrollBackward || fadePx <= 0f) return 0f
    if (state.firstVisibleItemIndex > 0) return 1f
    return (state.firstVisibleItemScrollOffset / fadePx).coerceIn(0f, 1f)
}

private fun lazyForwardFraction(state: LazyListState, fadePx: Float): Float {
    if (!state.canScrollForward || fadePx <= 0f) return 0f
    val info = state.layoutInfo
    val lastVisible = info.visibleItemsInfo.lastOrNull()
    if (lastVisible == null || info.totalItemsCount <= 0) return 0f
    if (lastVisible.index < info.totalItemsCount - 1) return 1f
    val viewportEnd = info.viewportEndOffset - info.afterContentPadding
    val overflowPx = (lastVisible.offset + lastVisible.size) - viewportEnd
    return (overflowPx / fadePx).coerceIn(0f, 1f)
}

private fun Modifier.glassomEdgeFadeInternal(
    topMaxDp: Dp,
    bottomMaxDp: Dp,
    startMaxDp: Dp,
    endMaxDp: Dp,
    maxBlur: Dp,
    topFraction: (Float) -> Float,
    bottomFraction: (Float) -> Float,
    startFraction: (Float) -> Float,
    endFraction: (Float) -> Float,
): Modifier = composed {
    val density = LocalDensity.current
    val topMaxPx = with(density) { topMaxDp.toPx() }
    val bottomMaxPx = with(density) { bottomMaxDp.toPx() }
    val startMaxPx = with(density) { startMaxDp.toPx() }
    val endMaxPx = with(density) { endMaxDp.toPx() }
    val blurPx = with(density) { maxBlur.toPx() }

    val agslShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            createEdgeShaderApi33()
        } else {
            null
        }
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && agslShader != null) {
        val cache = remember { EdgeRenderEffectCache() }
        this.graphicsLayer {
            clip = true
            val w = size.width
            val h = size.height
            if (w <= 1f || h <= 1f) {
                renderEffect = null
                return@graphicsLayer
            }
            val vCap = h * 0.42f
            val hCap = w * 0.35f
            val tFade = if (topMaxPx > 0f) (topMaxPx * topFraction(topMaxPx)).coerceAtMost(vCap) else 0f
            val bFade = if (bottomMaxPx > 0f) (bottomMaxPx * bottomFraction(bottomMaxPx)).coerceAtMost(vCap) else 0f
            val sFade = if (startMaxPx > 0f) (startMaxPx * startFraction(startMaxPx)).coerceAtMost(hCap) else 0f
            val eFade = if (endMaxPx > 0f) (endMaxPx * endFraction(endMaxPx)).coerceAtMost(hCap) else 0f

            val tQ = tFade.roundToInt()
            val bQ = bFade.roundToInt()
            val sQ = sFade.roundToInt()
            val eQ = eFade.roundToInt()
            val wQ = w.roundToInt()
            val hQ = h.roundToInt()
            val blurQ = blurPx.roundToInt()

            if (tQ <= 0 && bQ <= 0 && sQ <= 0 && eQ <= 0) {
                renderEffect = null
                return@graphicsLayer
            }

            if (cache.widthPx != wQ ||
                cache.heightPx != hQ ||
                cache.topFadePx != tQ ||
                cache.bottomFadePx != bQ ||
                cache.startFadePx != sQ ||
                cache.endFadePx != eQ ||
                cache.blurPx != blurQ
            ) {
                cache.widthPx = wQ
                cache.heightPx = hQ
                cache.topFadePx = tQ
                cache.bottomFadePx = bQ
                cache.startFadePx = sQ
                cache.endFadePx = eQ
                cache.blurPx = blurQ
                cache.effect = buildEdgeRenderEffectApi33(
                    shader = agslShader,
                    width = w,
                    height = h,
                    topFadePx = tFade,
                    bottomFadePx = bFade,
                    startFadePx = sFade,
                    endFadePx = eFade,
                    maxBlurPx = blurPx,
                )
            }
            renderEffect = cache.effect
        }
    } else {
        this
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithContent {
                drawContent()
                val w = size.width
                val h = size.height
                if (w <= 1f || h <= 1f) return@drawWithContent
                val vCap = h * 0.42f
                val hCap = w * 0.35f
                val tFade = if (topMaxPx > 0f) (topMaxPx * topFraction(topMaxPx)).coerceAtMost(vCap) else 0f
                val bFade = if (bottomMaxPx > 0f) (bottomMaxPx * bottomFraction(bottomMaxPx)).coerceAtMost(vCap) else 0f
                val sFade = if (startMaxPx > 0f) (startMaxPx * startFraction(startMaxPx)).coerceAtMost(hCap) else 0f
                val eFade = if (endMaxPx > 0f) (endMaxPx * endFraction(endMaxPx)).coerceAtMost(hCap) else 0f

                if (tFade > 0.5f) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.00f to Color.Transparent,
                            0.20f to Color.Black.copy(alpha = 0.043f),
                            0.40f to Color.Black.copy(alpha = 0.204f),
                            0.60f to Color.Black.copy(alpha = 0.500f),
                            0.80f to Color.Black.copy(alpha = 0.835f),
                            1.00f to Color.Black,
                            startY = 0f,
                            endY = tFade,
                        ),
                        topLeft = Offset.Zero,
                        size = Size(w, tFade),
                        blendMode = BlendMode.DstIn,
                    )
                }
                if (bFade > 0.5f) {
                    val startY = h - bFade
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.00f to Color.Black,
                            0.20f to Color.Black.copy(alpha = 0.835f),
                            0.40f to Color.Black.copy(alpha = 0.500f),
                            0.60f to Color.Black.copy(alpha = 0.204f),
                            0.80f to Color.Black.copy(alpha = 0.043f),
                            1.00f to Color.Transparent,
                            startY = startY,
                            endY = h,
                        ),
                        topLeft = Offset(0f, startY),
                        size = Size(w, bFade),
                        blendMode = BlendMode.DstIn,
                    )
                }
                if (sFade > 0.5f) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0.00f to Color.Transparent,
                            0.20f to Color.Black.copy(alpha = 0.043f),
                            0.40f to Color.Black.copy(alpha = 0.204f),
                            0.60f to Color.Black.copy(alpha = 0.500f),
                            0.80f to Color.Black.copy(alpha = 0.835f),
                            1.00f to Color.Black,
                            startX = 0f,
                            endX = sFade,
                        ),
                        topLeft = Offset.Zero,
                        size = Size(sFade, h),
                        blendMode = BlendMode.DstIn,
                    )
                }
                if (eFade > 0.5f) {
                    val startX = w - eFade
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0.00f to Color.Black,
                            0.20f to Color.Black.copy(alpha = 0.835f),
                            0.40f to Color.Black.copy(alpha = 0.500f),
                            0.60f to Color.Black.copy(alpha = 0.204f),
                            0.80f to Color.Black.copy(alpha = 0.043f),
                            1.00f to Color.Transparent,
                            startX = startX,
                            endX = w,
                        ),
                        topLeft = Offset(startX, 0f),
                        size = Size(eFade, h),
                        blendMode = BlendMode.DstIn,
                    )
                }
            }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createEdgeShaderApi33(): RuntimeShader? =
    runCatching { RuntimeShader(SCROLL_EDGE_BLUR_FADE_AGSL) }.getOrNull()

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun buildEdgeRenderEffectApi33(
    shader: RuntimeShader,
    width: Float,
    height: Float,
    topFadePx: Float,
    bottomFadePx: Float,
    startFadePx: Float,
    endFadePx: Float,
    maxBlurPx: Float,
): ComposeRenderEffect {
    shader.setFloatUniform("resolution", width, height)
    shader.setFloatUniform("topFadePx", topFadePx)
    shader.setFloatUniform("bottomFadePx", bottomFadePx)
    shader.setFloatUniform("startFadePx", startFadePx)
    shader.setFloatUniform("endFadePx", endFadePx)
    shader.setFloatUniform("maxBlurPx", maxBlurPx)
    return RenderEffect
        .createRuntimeShaderEffect(shader, "content")
        .asComposeRenderEffect()
}
