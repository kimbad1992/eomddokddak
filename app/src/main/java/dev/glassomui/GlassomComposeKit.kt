package dev.glassomui

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * GlassomUI 4.2.0 Official Jetpack Compose Design System Kit.
 *
 * Assembly-First Lock:
 * - Wrap every screen in [GlassomBackdrop]. It automatically creates and binds [GlassomScene]
 *   (sharp, mist, 9.5dp Layer 2 frosted, illumination) and [GlassOptics] (API 33+ AGSL RuntimeShader).
 * - 2-Tier Optical Layering is automatic via [LocalGlassomLayerDepth]: Layer 1 base cards remain
 *   crystal-clear (22%), while top-most overlapping sheets ([GlassomSheet]) and nested controls on
 *   cards automatically elevate to silky frosted glass (+10..22%).
 * - Dew uses edge refraction, neutral highlights and white control thumbs.
 * - Tactile uses raised controls, spectral edges and a short refractive wake under the pointer.
 * - Prism controls: [GlassomSwitch] (Prism Day/Night Eclipse capsule + spring-stretch
 *   crystal thumb), [GlassomSlider] (zero-allocation analytical vector rail + crystal lens),
 *   [GlassomPillNav] / [GlassomSegment] (Prism Role.SELECTION crystal lens), and Optical Tinted Liquid
 *   Glass on [GlassomButtonVariant.Primary] & selected [GlassomChoicePill].
 */

/** Allowed Brand Accent Slots (the ONLY color overrides permitted by GlassomUI). */
@Immutable
data class GlassomBrandSlots(
    val accentLight: Color? = null,
    val accentDark: Color? = null,
    val progressLight: Color? = null,
    val progressDark: Color? = null,
)

@Immutable
data class GlassomPalette(
    val isDark: Boolean,
    val ink: Color,
    val muted: Color,
    val accent: Color,
    val progress: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val highlight: Color,
    val tonal: Color,
    val border: Color,
    val paper: Color,
    val pageInk: Color,
    val backdrop: Color,
    val chart1: Color,
    val chart2: Color,
    val chart3: Color,
) {
    companion object {
        fun of(darkTheme: Boolean, brand: GlassomBrandSlots = GlassomBrandSlots()): GlassomPalette =
            if (darkTheme) {
                GlassomPalette(
                    isDark = true,
                    ink = Color(GlassomTokens.Dark.INK),
                    muted = Color(GlassomTokens.Dark.MUTED),
                    accent = brand.accentDark ?: Color(GlassomTokens.Dark.ACCENT),
                    progress = brand.progressDark ?: Color(GlassomTokens.Dark.PROGRESS),
                    success = Color(GlassomTokens.Dark.SUCCESS),
                    warning = Color(GlassomTokens.Dark.WARNING),
                    danger = Color(GlassomTokens.Dark.DANGER),
                    highlight = Color(GlassomTokens.Dark.HIGHLIGHT),
                    tonal = Color(GlassomTokens.Dark.TONAL),
                    border = Color(GlassomTokens.Dark.BORDER),
                    paper = Color(GlassomTokens.Dark.PAPER),
                    pageInk = Color(GlassomTokens.Dark.PAGE_INK),
                    backdrop = Color(GlassomTokens.Dark.BACKDROP),
                    chart1 = Color(GlassomTokens.Dark.CHART_1),
                    chart2 = Color(GlassomTokens.Dark.CHART_2),
                    chart3 = Color(GlassomTokens.Dark.CHART_3),
                )
            } else {
                GlassomPalette(
                    isDark = false,
                    ink = Color(GlassomTokens.Light.INK),
                    muted = Color(GlassomTokens.Light.MUTED),
                    accent = brand.accentLight ?: Color(GlassomTokens.Light.ACCENT),
                    progress = brand.progressLight ?: Color(GlassomTokens.Light.PROGRESS),
                    success = Color(GlassomTokens.Light.SUCCESS),
                    warning = Color(GlassomTokens.Light.WARNING),
                    danger = Color(GlassomTokens.Light.DANGER),
                    highlight = Color(GlassomTokens.Light.HIGHLIGHT),
                    tonal = Color(GlassomTokens.Light.TONAL),
                    border = Color(GlassomTokens.Light.BORDER),
                    paper = Color(GlassomTokens.Light.PAPER),
                    pageInk = Color(GlassomTokens.Light.PAGE_INK),
                    backdrop = Color(GlassomTokens.Light.BACKDROP),
                    chart1 = Color(GlassomTokens.Light.CHART_1),
                    chart2 = Color(GlassomTokens.Light.CHART_2),
                    chart3 = Color(GlassomTokens.Light.CHART_3),
                )
            }
    }
}

enum class GlassStyle(val defaultOpacity: Int, internal val material: GlassOptics.Material) {
    Prism(GlassomTokens.Optics.APP_OPACITY, GlassOptics.Material.PRISM),
    Dew(GlassomTokens.Optics.DEFAULT_OPACITY, GlassOptics.Material.DEW),
    Tactile(GlassomTokens.Optics.DEFAULT_OPACITY, GlassOptics.Material.TACTILE);

    companion object {
        val Default: GlassStyle = entries.first { it.material == GlassOptics.DEFAULT_MATERIAL }
    }
}

private fun GlassomPalette.tactile(brand: GlassomBrandSlots) = copy(
    ink = Color(if (isDark) GlassomTokens.Tactile.DARK_INK else GlassomTokens.Tactile.LIGHT_INK),
    muted = Color(if (isDark) GlassomTokens.Tactile.DARK_MUTED else GlassomTokens.Tactile.LIGHT_MUTED),
    accent = if (isDark) brand.accentDark ?: Color(GlassomTokens.Tactile.DARK_ACCENT)
        else brand.accentLight ?: Color(GlassomTokens.Tactile.LIGHT_ACCENT),
    progress = if (isDark) brand.progressDark ?: Color(GlassomTokens.Tactile.DARK_PROGRESS)
        else brand.progressLight ?: Color(GlassomTokens.Tactile.LIGHT_PROGRESS),
    paper = Color(if (isDark) GlassomTokens.Tactile.DARK_PAPER else GlassomTokens.Tactile.LIGHT_PAPER),
)

// Only the draw pass observes the animation. Compose's duration scale controls the clock.
private class TactileWave {
    private val phase = Animatable(1f)
    private val hit = GlassOptics.Ripple()
    var job: Job? = null

    suspend fun start(x: Float, y: Float, duration: Int) {
        hit.x = x.coerceIn(0f, 1f)
        hit.y = y.coerceIn(0f, 1f)
        phase.snapTo(0f)
        phase.animateTo(1f, tween(duration, easing = LinearEasing))
    }

    fun read(): GlassOptics.Ripple {
        hit.progress = phase.value
        return hit
    }
}

// A single moving lens observes the latest position. Changes only invalidate drawing.
private class TactileFlow {
    private val lens = GlassOptics.Ripple()
    private var position by mutableStateOf(Offset.Zero)
    private var strength by mutableFloatStateOf(0f)
    var target = Offset.Zero
    var job: Job? = null

    suspend fun follow(start: Offset, width: Float, height: Float, scale: MotionDurationScale?) {
        var fast = start
        var slow = start
        var last = 0L
        try {
            do {
                val now = withFrameNanos { it }
                val speed = scale?.scaleFactor ?: 1f
                if (speed <= 0f) break
                val dt = if (last == 0L) 16f else (now - last) / 1_000_000f
                last = now
                val step = dt.coerceIn(0f, 64f) / (42f * speed)
                val decay = exp(-step)
                // Exact integration of two low-pass filters, also used by the web renderer.
                slow = target + (slow - target + (fast - target) * step) * decay
                fast = target + (fast - target) * decay
                val lag = fast - slow
                val distance = hypot(lag.x * width, lag.y * height)
                position = slow
                strength += (distance / hypot(distance, 24f) - strength) * (1f - exp(-step * .6f))
            } while (strength > .001f || (target - slow).getDistanceSquared() > 1e-9f)
        } finally {
            strength = 0f
        }
    }

    fun read(): GlassOptics.Ripple? {
        if (strength == 0f) return null
        lens.x = position.x
        lens.y = position.y
        lens.progress = 1f - strength
        return lens
    }
}

private fun Modifier.tactileInput(press: TactileWave, wake: TactileFlow) = pointerInput(press, wake) {
    coroutineScope {
        val scale = coroutineContext[MotionDurationScale]
        awaitPointerEventScope {
            while (true) {
                // Observe before descendants handle the gesture. Never consume input or block scrolling.
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pointer = event.changes.firstOrNull() ?: continue
                val down = event.type == PointerEventType.Press
                if (!down && (event.type != PointerEventType.Move || pointer.position == pointer.previousPosition)) continue
                if (size.width == 0 || size.height == 0) continue
                val x = pointer.position.x / size.width
                val y = pointer.position.y / size.height
                if (x !in 0f..1f || y !in 0f..1f) continue
                if (down) {
                    val duration = (minOf(size.width, size.height) * 3.2f / density).toInt().coerceIn(380, 780)
                    press.job?.cancel()
                    press.job = launch { press.start(x, y, duration) }
                } else {
                    wake.target = Offset(x, y)
                    if (wake.job?.isActive != true) {
                        val prev = pointer.previousPosition
                        val start = Offset((prev.x / size.width).coerceIn(0f, 1f), (prev.y / size.height).coerceIn(0f, 1f))
                        val w = size.width / density
                        val h = size.height / density
                        wake.job = launch { wake.follow(start, w, h, scale) }
                    }
                }
            }
        }
    }
}

@Stable
class GlassomBackdropState(
    private val density: Float,
) {
    private val opticsSlots = arrayOf(GlassOptics(density), GlassOptics(density))
    private var activeSlot = 0

    var optics by mutableStateOf(opticsSlots[0])
        internal set
    var scene by mutableStateOf(GlassomScene(density))
        internal set
    var previousOptics by mutableStateOf<GlassOptics?>(null)
        internal set
    var previousScene by mutableStateOf<GlassomScene?>(null)
        internal set
    var previousDarkTheme by mutableStateOf(true)
        internal set
    var previousReduceTransparency by mutableStateOf(false)
        internal set
    var transitionProgress by mutableFloatStateOf(1f)
        internal set

    var darkTheme by mutableStateOf(true)
    var glassStyle by mutableStateOf(GlassStyle.Default)
    var opacityPercent by mutableIntStateOf(GlassStyle.Default.defaultOpacity)
    var highContrast by mutableStateOf(false)
    var reduceTransparency by mutableStateOf(false)
    var rootOrigin by mutableStateOf(Offset.Zero)
    var sceneRevision by mutableIntStateOf(0)

    internal fun createEmptyScene(): GlassomScene = GlassomScene(density)

    internal fun promoteNextScene(
        nextScene: GlassomScene,
        nextDarkTheme: Boolean,
        nextReduceTransparency: Boolean,
        animate: Boolean,
    ) {
        // A newer request supersedes an in-flight crossfade; release its old scene
        // before reusing the alternate optics slot.
        previousScene?.release()
        previousScene = null
        previousOptics = null
        transitionProgress = 1f

        val nextSlot = 1 - activeSlot
        val nextOptics = opticsSlots[nextSlot]
        nextScene.bindTo(nextOptics)
        if (animate && scene.isReady) {
            previousScene = scene
            previousOptics = optics
            previousDarkTheme = darkTheme
            previousReduceTransparency = reduceTransparency
            transitionProgress = 0f
        } else {
            scene.release()
            transitionProgress = 1f
        }
        activeSlot = nextSlot
        optics = nextOptics
        scene = nextScene
        darkTheme = nextDarkTheme
        reduceTransparency = nextReduceTransparency
        sceneRevision++
    }

    internal fun finishTransition() {
        transitionProgress = 1f
        previousScene?.release()
        previousScene = null
        previousOptics = null
    }

    internal fun releaseAll() {
        previousScene?.release()
        previousScene = null
        previousOptics = null
        scene.release()
    }
}

val LocalGlassomPalette = compositionLocalOf { GlassomPalette.of(darkTheme = true) }
val LocalGlassomBackdrop = compositionLocalOf<GlassomBackdropState?> { null }
/** Automatic glass nesting depth: 0 = Layer 1 crystal clear, 1+ = Layer 2 top-most frosted elevation. */
val LocalGlassomLayerDepth = compositionLocalOf { 0 }

@Composable
private fun rememberAnimatedGlassomPalette(
    darkTheme: Boolean,
    brand: GlassomBrandSlots,
    glassStyle: GlassStyle,
): GlassomPalette {
    val target = remember(darkTheme, brand, glassStyle) {
        val base = GlassomPalette.of(darkTheme, brand)
        if (glassStyle == GlassStyle.Tactile) base.tactile(brand) else base
    }
    val spec = remember { tween<Color>(durationMillis = 420, easing = FastOutSlowInEasing) }

    val ink by animateColorAsState(target.ink, spec, label = "gp_ink")
    val muted by animateColorAsState(target.muted, spec, label = "gp_muted")
    val accent by animateColorAsState(target.accent, spec, label = "gp_accent")
    val progress by animateColorAsState(target.progress, spec, label = "gp_progress")
    val success by animateColorAsState(target.success, spec, label = "gp_success")
    val warning by animateColorAsState(target.warning, spec, label = "gp_warning")
    val danger by animateColorAsState(target.danger, spec, label = "gp_danger")
    val highlight by animateColorAsState(target.highlight, spec, label = "gp_highlight")
    val tonal by animateColorAsState(target.tonal, spec, label = "gp_tonal")
    val border by animateColorAsState(target.border, spec, label = "gp_border")
    val paper by animateColorAsState(target.paper, spec, label = "gp_paper")
    val pageInk by animateColorAsState(target.pageInk, spec, label = "gp_pageInk")
    val backdrop by animateColorAsState(target.backdrop, spec, label = "gp_backdrop")
    val chart1 by animateColorAsState(target.chart1, spec, label = "gp_chart1")
    val chart2 by animateColorAsState(target.chart2, spec, label = "gp_chart2")
    val chart3 by animateColorAsState(target.chart3, spec, label = "gp_chart3")

    return GlassomPalette(
        isDark = darkTheme,
        ink = ink,
        muted = muted,
        accent = accent,
        progress = progress,
        success = success,
        warning = warning,
        danger = danger,
        highlight = highlight,
        tonal = tonal,
        border = border,
        paper = paper,
        pageInk = pageInk,
        backdrop = backdrop,
        chart1 = chart1,
        chart2 = chart2,
        chart3 = chart3,
    )
}

/**
 * Root backdrop container that renders the graded optical scene and automatically supplies live
 * AGSL refraction to every descendant GlassomUI component, with smooth synchronized crossfade
 * transitions whenever the theme, wallpaper, style, or optical preset changes.
 */
@Composable
fun GlassomBackdrop(
    modifier: Modifier = Modifier,
    darkTheme: Boolean = true,
    glassStyle: GlassStyle = GlassStyle.Default,
    opacityPercent: Int = glassStyle.defaultOpacity,
    wallpaper: Bitmap? = null,
    preset: GlassomScene.Preset = GlassomScene.Preset.AZURE,
    brand: GlassomBrandSlots = GlassomBrandSlots(),
    highContrast: Boolean = false,
    reduceTransparency: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current.density
    val state = remember(density) { GlassomBackdropState(density) }
    var sizePx by remember { mutableStateOf(Pair(0, 0)) }
    val lastBuiltSize = remember { arrayOf(Pair(0, 0)) }
    val transitionAnim = remember { Animatable(1f) }

    state.glassStyle = glassStyle
    state.opacityPercent = opacityPercent.coerceIn(0, 100)
    state.highContrast = highContrast
    if (state.sceneRevision == 0) {
        state.darkTheme = darkTheme
        state.reduceTransparency = reduceTransparency
    }

    // Each request owns its mailbox. Even if a previous build finishes just as a
    // new request arrives, its result cannot be published by this composition.
    val builder = remember { Mutex() }
    val pending = remember(state, sizePx, darkTheme, wallpaper, preset, reduceTransparency) {
        mutableStateOf<GlassomScene?>(null)
    }
    // A replacement may leave composition between completion on Main and
    // publication in SideEffect. Release only the unpublished, private scene.
    DisposableEffect(pending) {
        onDispose { pending.value?.release() }
    }
    val completed = pending.value

    LaunchedEffect(pending) {
        val (w, h) = sizePx
        if (w <= 0 || h <= 0) return@LaunchedEffect
        // Bound peak working memory during rapid photo/theme/size changes.
        builder.withLock {
            val nextScene = state.createEmptyScene()
            try {
                withContext(Dispatchers.Default) {
                    if (wallpaper != null && !wallpaper.isRecycled) {
                        nextScene.buildFromBitmap(w, h, wallpaper, !darkTheme)
                    } else {
                        nextScene.buildPreset(w, h, preset, !darkTheme)
                    }
                }
                ensureActive()
                pending.value = nextScene
            } finally {
                if (pending.value !== nextScene) nextScene.release()
            }
        }
    }

    // Install the prepared scene on the UI thread after a successful composition,
    // before drawing, keeping the previous scene alive only for the crossfade.
    if (completed != null) SideEffect {
        val isResize = lastBuiltSize[0] != Pair(0, 0) && lastBuiltSize[0] != sizePx
        val shouldAnimate = state.scene.isReady && !isResize
        state.promoteNextScene(
            nextScene = completed,
            nextDarkTheme = darkTheme,
            nextReduceTransparency = reduceTransparency,
            animate = shouldAnimate,
        )
        lastBuiltSize[0] = sizePx
        pending.value = null
    }

    LaunchedEffect(state.sceneRevision) {
        if (state.transitionProgress < 0.999f) {
            transitionAnim.snapTo(state.transitionProgress)
            transitionAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 460, easing = FastOutSlowInEasing),
            ) {
                state.transitionProgress = value
            }
            state.finishTransition()
        }
    }

    DisposableEffect(state) {
        onDispose { state.releaseAll() }
    }

    val palette = rememberAnimatedGlassomPalette(
        darkTheme = darkTheme,
        brand = brand,
        glassStyle = glassStyle,
    )

    CompositionLocalProvider(
        LocalGlassomPalette provides palette,
        LocalGlassomBackdrop provides state,
        LocalGlassomLayerDepth provides 0,
        LocalContentColor provides palette.ink,
    ) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(palette.backdrop)
                .onSizeChanged { sizePx = Pair(it.width, it.height) }
                .onGloballyPositioned { state.rootOrigin = it.positionInRoot() }
                .drawBehind {
                    @Suppress("UNUSED_VARIABLE")
                    val rev = state.sceneRevision
                    val progress = state.transitionProgress
                    val prev = state.previousScene
                    drawIntoCanvas { canvas ->
                        val nc = canvas.nativeCanvas
                        if (prev != null && prev.isReady && progress < 0.999f) {
                            prev.drawBackdrop(nc)
                            state.scene.drawBackdrop(nc, progress)
                        } else {
                            state.scene.drawBackdrop(nc)
                        }
                    }
                },
            content = content,
        )
    }
}

/**
 * Binds real hardware-accelerated GlassOptics AGSL refraction to any GlassomUI surface.
 * Automatically promotes nested panes ([LocalGlassomLayerDepth] > 0) to Layer 2 frosted glass
 * unless [frostLevel] is explicitly overridden, and supports Optical Tinted Liquid Glass via
 * [tintColor] + [tintAlpha].
 */
fun Modifier.glassomPane(
    radiusDp: Dp = GlassomTokens.RadiusDp.CARD_COMPACT.dp,
    role: GlassOptics.Role = GlassOptics.Role.PANE,
    opacityOverride: Int? = null,
    includeDarkTint: Boolean = true,
    frostLevel: Float? = null,
    tintColor: Color = Color.Transparent,
    tintAlpha: Float = 0f,
): Modifier = composed {
    val state = LocalGlassomBackdrop.current
    val palette = LocalGlassomPalette.current
    val depth = LocalGlassomLayerDepth.current
    val density = LocalDensity.current
    var originInRoot by remember { mutableStateOf(Offset.Zero) }
    val rect = remember { RectF() }
    val interactive = state?.glassStyle == GlassStyle.Tactile && !state.reduceTransparency && !state.highContrast &&
        state.optics.supportsRefraction() && (role == GlassOptics.Role.PANE || role == GlassOptics.Role.DOCK) &&
        (depth == 0 || frostLevel == 1f)
    val press = if (interactive) remember { TactileWave() } else null
    val wake = if (interactive) remember { TactileFlow() } else null

    this
        .then(if (press != null && wake != null) Modifier.tactileInput(press, wake) else Modifier)
        .onGloballyPositioned { coords ->
            if (state != null) {
                originInRoot = coords.positionInRoot() - state.rootOrigin
            }
        }
        .drawBehind {
            val radPx = if (radiusDp >= 500.dp) size.minDimension / 2f else with(density) { radiusDp.toPx() }
            if (state == null || !state.scene.isReady) {
                val fallbackFill = when {
                    tintAlpha > 0.001f -> tintColor.copy(alpha = (tintAlpha * 0.72f).coerceIn(0.18f, 0.78f))
                    state?.glassStyle == GlassStyle.Tactile -> palette.paper.copy(alpha = 0.72f)
                    state?.darkTheme != false -> Color.White.copy(alpha = 0.14f)
                    else -> Color.White.copy(alpha = 0.56f)
                }
                drawRoundRect(
                    color = fallbackFill,
                    cornerRadius = CornerRadius(radPx, radPx),
                )
                return@drawBehind
            }
            // Track the first scene binding even when a control draws before the wallpaper.
            val ready = state.sceneRevision > 0 && state.scene.isReady
            val ox = originInRoot.x
            val oy = originInRoot.y
            rect.set(ox, oy, ox + size.width, oy + size.height)
            val actualRadPx = if (radiusDp >= 500.dp) 0f else radPx
            val dew = state.glassStyle == GlassStyle.Dew && !state.reduceTransparency
            // Dew's resting selection sits on the existing glass. Every pane, including
            // controls inside cards and sheets, samples the scene at its own coordinates.
            if (dew && role == GlassOptics.Role.SELECTION) {
                val fill = Color.Black.copy(alpha = if (state.darkTheme) .27f else .08f)
                val radius = if (actualRadPx > 0f) actualRadPx else size.minDimension / 2f
                drawRoundRect(fill, cornerRadius = CornerRadius(radius))
                return@drawBehind
            }
            val autoNested = frostLevel == null && depth > 0 && role == GlassOptics.Role.PANE && tintAlpha <= 0.001f
            val resolvedFrost = frostLevel ?: if (autoNested) GlassomTokens.Optics.LAYER2_NESTED_FROST else 0f
            val op = if (dew) state.opacityPercent else opacityOverride ?: if (autoNested) {
                (state.opacityPercent + GlassomTokens.Optics.LAYER2_NESTED_BOOST).coerceAtMost(72)
            } else {
                state.opacityPercent
            }

            val material = state.glassStyle.material
            val pressRipple = press?.read()
            val wakeRipple = wake?.read()
            val progress = state.transitionProgress
            val prevOptics = state.previousOptics
            val prevScene = state.previousScene
            val isCrossfading = prevOptics != null && prevScene != null && prevScene.isReady && progress < 0.999f
            val needsReadabilityTint = ready && material == GlassOptics.Material.PRISM && includeDarkTint &&
                resolvedFrost < 0.25f && tintAlpha <= 0.001f &&
                role != GlassOptics.Role.SELECTION && role != GlassOptics.Role.KNOB

            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                nc.save()
                // Translate back to backdrop root coordinates so GlassOptics samples exact pixels
                nc.translate(-ox, -oy)
                if (isCrossfading) {
                    prevOptics!!.draw(
                        nc,
                        rect,
                        actualRadPx,
                        op,
                        resolvedFrost,
                        tintColor.toArgb(),
                        tintAlpha,
                        role,
                        state.highContrast,
                        state.previousReduceTransparency,
                        !state.previousDarkTheme,
                        material,
                        null,
                        null,
                    )
                    if (needsReadabilityTint) {
                        prevScene!!.drawReadabilityTint(nc, rect, actualRadPx, op, state.highContrast)
                    }
                    val alphaInt = (progress * 255f).roundToInt().coerceIn(0, 255)
                    if (alphaInt > 0) {
                        val layerId = nc.saveLayerAlpha(rect, alphaInt)
                        state.optics.draw(
                            nc,
                            rect,
                            actualRadPx,
                            op,
                            resolvedFrost,
                            tintColor.toArgb(),
                            tintAlpha,
                            role,
                            state.highContrast,
                            state.reduceTransparency,
                            !state.darkTheme,
                            material,
                            pressRipple,
                            wakeRipple,
                        )
                        if (needsReadabilityTint) {
                            state.scene.drawReadabilityTint(nc, rect, actualRadPx, op, state.highContrast)
                        }
                        nc.restoreToCount(layerId)
                    }
                } else {
                    state.optics.draw(
                        nc,
                        rect,
                        actualRadPx,
                        op,
                        resolvedFrost,
                        tintColor.toArgb(),
                        tintAlpha,
                        role,
                        state.highContrast,
                        state.reduceTransparency,
                        !state.darkTheme,
                        material,
                        pressRipple,
                        wakeRipple,
                    )
                    if (needsReadabilityTint) {
                        state.scene.drawReadabilityTint(nc, rect, actualRadPx, op, state.highContrast)
                    }
                }
                nc.restore()
            }
        }
}

/** Official Top Bar (.xg-topbar): bold Display title + circular 44dp+ action buttons. */
@Composable
fun GlassomTopBar(
    title: String,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val palette = LocalGlassomPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = GlassomTokens.SpacingDp.PAGE_PAD.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (leading != null) leading()
        Text(
            text = title,
            color = palette.pageInk,
            fontSize = GlassomTokens.TypographySp.DISPLAY.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-1.1).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = actions,
        )
    }
}

/** Official Layer-1 Crystal Glass Card (.xg-card): 24dp mobile / 28dp tablet radius. Promotes nested controls to Layer 2 frosted. */
@Composable
fun GlassomCard(
    modifier: Modifier = Modifier,
    compact: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(GlassomTokens.SpacingDp.CARD_PAD.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val radius = if (compact) GlassomTokens.RadiusDp.CARD_COMPACT.dp else GlassomTokens.RadiusDp.CARD.dp
    val shape = RoundedCornerShape(radius)
    val depth = LocalGlassomLayerDepth.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .glassomPane(radiusDp = radius)
            .clip(shape)
            .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(GlassomTokens.SpacingDp.S3.dp),
    ) {
        CompositionLocalProvider(LocalGlassomLayerDepth provides (depth + 1)) {
            content()
        }
    }
}

/** Official Capsule Hero Status Banner (.xg-hero). */
@Composable
fun GlassomHeroBanner(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    badge: @Composable () -> Unit,
) {
    val palette = LocalGlassomPalette.current
    val depth = LocalGlassomLayerDepth.current
    CompositionLocalProvider(LocalGlassomLayerDepth provides (depth + 1)) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 92.dp)
                .glassomPane(radiusDp = GlassomTokens.RadiusDp.PILL.dp, role = GlassOptics.Role.PANE, frostLevel = 0f)
                .clip(CircleShape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            badge()
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    color = palette.ink,
                    fontSize = GlassomTokens.TypographySp.TITLE.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    color = palette.muted,
                    fontSize = GlassomTokens.TypographySp.CAPTION.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (actionLabel != null && onAction != null) {
                GlassomButton(text = actionLabel, onClick = onAction, variant = GlassomButtonVariant.Default)
            }
        }
    }
}

enum class GlassomButtonVariant { Default, Primary, Ink, Ghost }

/**
 * Official Locked Pill Button (.xg-btn):
 * - Guaranteed >= 44.dp touch target and full capsule radius.
 * - Primary renders Optical Tinted Liquid Glass (refractive palette.progress + luminous specular rim)
 *   inside [GlassomBackdrop], never arbitrary opaque CSS/Brush gradients.
 * - Default buttons nested inside a card automatically render as Layer 2 silky frosted pills.
 */
@Composable
fun GlassomButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: GlassomButtonVariant = GlassomButtonVariant.Default,
    fullWidth: Boolean = false,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val palette = LocalGlassomPalette.current
    val backdrop = LocalGlassomBackdrop.current
    val depth = LocalGlassomLayerDepth.current
    val opticalReady = backdrop != null && !backdrop.reduceTransparency && enabled
    val bgColor = when (variant) {
        GlassomButtonVariant.Primary -> palette.progress
        GlassomButtonVariant.Ink -> palette.ink
        GlassomButtonVariant.Default -> palette.tonal
        GlassomButtonVariant.Ghost -> Color.Transparent
    }
    val fgColor = when (variant) {
        GlassomButtonVariant.Primary -> if (palette.isDark) Color(0xFF041427) else Color.White
        GlassomButtonVariant.Ink -> if (palette.isDark) Color(0xFF07121E) else Color.White
        GlassomButtonVariant.Default, GlassomButtonVariant.Ghost -> palette.ink
    }
    val minH = GlassomTokens.SpacingDp.TOUCH_MIN.dp
    val surfaceMod = when {
        variant == GlassomButtonVariant.Primary && opticalReady -> Modifier.glassomPane(
            radiusDp = GlassomTokens.RadiusDp.PILL.dp,
            role = GlassOptics.Role.PANE,
            opacityOverride = if (depth > 0) 26 else 18,
            includeDarkTint = false,
            frostLevel = if (depth > 0) 0.55f else 0.14f,
            tintColor = palette.progress,
            tintAlpha = if (depth > 0) 0.78f else 0.72f,
        )
        variant == GlassomButtonVariant.Default && opticalReady -> Modifier.glassomPane(
            radiusDp = GlassomTokens.RadiusDp.PILL.dp,
            role = GlassOptics.Role.PANE,
            includeDarkTint = false,
        )
        else -> Modifier.background(if (enabled) bgColor else bgColor.copy(alpha = 0.45f), CircleShape)
    }
    Row(
        modifier = modifier
            .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier)
            .defaultMinSize(minWidth = minH, minHeight = minH)
            .then(surfaceMod)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides fgColor) {
            if (leadingIcon != null) leadingIcon()
            Text(
                text = text,
                color = fgColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Official Circular Icon Button (.xg-icon-btn): 44dp+ disk with real AGSL spherical refraction. */
@Composable
fun GlassomIconButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = GlassomTokens.SpacingDp.TOUCH_MIN.dp,
    glassSurface: Boolean = true,
    icon: @Composable () -> Unit,
) {
    val palette = LocalGlassomPalette.current
    val safeSize = if (size < GlassomTokens.SpacingDp.TOUCH_MIN.dp) GlassomTokens.SpacingDp.TOUCH_MIN.dp else size
    Box(
        modifier = modifier
            .size(safeSize)
            .then(
                if (glassSurface) Modifier.glassomPane(radiusDp = GlassomTokens.RadiusDp.PILL.dp, role = GlassOptics.Role.PANE)
                else Modifier.background(palette.tonal, CircleShape)
            )
            .clip(CircleShape)
            .semantics { this.contentDescription = contentDescription; this.role = Role.Button }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides palette.ink) { icon() }
    }
}

/**
 * Official Choice Pill for preset durations, repeat days, missions, or filters:
 * Enforces >= 44.dp touch target, Optical Tinted Liquid Glass active state inside [GlassomBackdrop],
 * and refractive neutral glass for the other choices.
 */
@Composable
fun GlassomChoicePill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    circular: Boolean = false,
    compact: Boolean = false,
) {
    val palette = LocalGlassomPalette.current
    val minTouch = GlassomTokens.SpacingDp.TOUCH_MIN.dp
    val fg = if (selected) (if (palette.isDark) Color(0xFF041427) else Color.White) else palette.ink
    Box(
        modifier = modifier
            .then(if (circular) Modifier.size(minTouch) else Modifier.defaultMinSize(minWidth = minTouch, minHeight = minTouch))
            .glassomChoiceSurface(selected)
            .clip(CircleShape)
            .semantics { this.selected = selected; this.role = Role.Tab }
            .clickable(onClick = onClick)
            .padding(horizontal = if (circular) 0.dp else if (compact) 8.dp else 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = if (compact) 13.sp else 14.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Shared surface for a selectable pill, including custom icon-and-label choices. */
fun Modifier.glassomChoiceSurface(selected: Boolean): Modifier = composed {
    val palette = LocalGlassomPalette.current
    val nested = LocalGlassomLayerDepth.current > 0
    val radius = GlassomTokens.RadiusDp.PILL.dp
    when {
        LocalGlassomBackdrop.current?.reduceTransparency != false ->
            background(if (selected) palette.progress else palette.tonal, CircleShape)
        selected -> glassomPane(
            radiusDp = radius,
            opacityOverride = if (nested) 26 else 18,
            includeDarkTint = false,
            frostLevel = if (nested) 0.55f else 0.14f,
            tintColor = palette.progress,
            tintAlpha = 0.78f,
        )
        else -> glassomPane(radiusDp = radius)
    }
}

/** Official Segmented Control (.xg-segment): 44dp+ full capsule with Prism Role.SELECTION crystal lens. */
@Composable
fun GlassomSegment(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onGlassSurface: Boolean = false,
) {
    if (options.isEmpty()) return
    val palette = LocalGlassomPalette.current
    val backdrop = LocalGlassomBackdrop.current
    val safeIdx = selectedIndex.coerceIn(0, options.lastIndex)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .then(
                if (onGlassSurface) Modifier.glassomPane(radiusDp = GlassomTokens.RadiusDp.PILL.dp, role = GlassOptics.Role.PANE, frostLevel = 0f)
                else Modifier.background(palette.tonal, CircleShape)
            )
            .clip(CircleShape)
            .padding(4.dp),
    ) {
        val segW = maxWidth / options.size
        val animIdx by animateFloatAsState(
            targetValue = safeIdx.toFloat(),
            animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
            label = "xg_seg_slide",
        )
        val frac = abs(animIdx - animIdx.roundToInt()) * 2f
        val stretch = sin(frac.coerceIn(0f, 1f) * PI).toFloat() * 8f
        val lensMod = if (backdrop != null && !backdrop.reduceTransparency) {
            Modifier.glassomPane(
                radiusDp = GlassomTokens.RadiusDp.PILL.dp,
                role = GlassOptics.Role.SELECTION,
                includeDarkTint = false,
            )
        } else {
            Modifier.background(if (palette.isDark) palette.highlight else Color.White.copy(alpha = 0.78f), CircleShape)
        }
        Box(
            modifier = Modifier
                .offset(x = (segW * animIdx) - (stretch * 0.5f).dp)
                .width(segW + stretch.dp)
                .fillMaxHeight()
                .then(lensMod)
                .clip(CircleShape),
        )
        Row(modifier = Modifier.fillMaxSize()) {
            options.forEachIndexed { idx, label ->
                val isSel = idx == safeIdx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .semantics { selected = isSel; role = Role.Tab }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelect(idx) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        color = if (isSel) palette.accent else palette.ink,
                        fontSize = 15.sp,
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Official Floating Capsule Navigation Bar (.xg-nav): Layer 1 Role.DOCK glass + Prism Role.SELECTION crystal lens. */
@Composable
fun GlassomPillNav(
    items: List<Pair<String, @Composable () -> Unit>>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val palette = LocalGlassomPalette.current
    val backdrop = LocalGlassomBackdrop.current
    val safeIdx = selectedIndex.coerceIn(0, items.lastIndex)

    BoxWithConstraints(
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .fillMaxWidth()
            .height(68.dp)
            .glassomPane(radiusDp = GlassomTokens.RadiusDp.PILL.dp, role = GlassOptics.Role.DOCK, frostLevel = 0f)
            .clip(CircleShape)
            .padding(6.dp),
    ) {
        val tabW = maxWidth / items.size
        val animIdx by animateFloatAsState(
            targetValue = safeIdx.toFloat(),
            animationSpec = spring(dampingRatio = 0.76f, stiffness = Spring.StiffnessMediumLow),
            label = "xg_nav_slide",
        )
        val frac = abs(animIdx - animIdx.roundToInt()) * 2f
        val stretch = sin(frac.coerceIn(0f, 1f) * PI).toFloat() * 10f
        val lensMod = if (backdrop != null && !backdrop.reduceTransparency) {
            Modifier.glassomPane(
                radiusDp = GlassomTokens.RadiusDp.PILL.dp,
                role = GlassOptics.Role.SELECTION,
                includeDarkTint = false,
            )
        } else {
            Modifier.background(if (palette.isDark) palette.highlight else Color.White.copy(alpha = 0.62f), CircleShape)
        }
        Box(
            modifier = Modifier
                .offset(x = (tabW * animIdx) - (stretch * 0.5f).dp)
                .width(tabW + stretch.dp)
                .fillMaxHeight()
                .then(lensMod)
                .clip(CircleShape),
        )
        Row(modifier = Modifier.fillMaxSize()) {
            items.forEachIndexed { idx, (label, icon) ->
                val isSel = idx == safeIdx
                val fg = if (isSel) palette.accent else palette.ink
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .semantics { selected = isSel; role = Role.Tab }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelect(idx) },
                        )
                        .padding(top = 3.dp, bottom = 1.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                ) {
                    CompositionLocalProvider(LocalContentColor provides fg) { icon() }
                    Text(
                        text = label,
                        color = fg,
                        style = TextStyle(
                            fontSize = 12.sp,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.SemiBold,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Official Quick Control Circular Tile (.xg-quick-btn + .xg-quick-tile). */
@Composable
fun GlassomQuickTile(
    label: String,
    status: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
) {
    val palette = LocalGlassomPalette.current
    Column(
        modifier = modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
            .clip(RoundedCornerShape(22.dp))
            .clickable(role = Role.Switch, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val activeBg = if (palette.isDark) Color.White else palette.accent
        val activeFg = if (palette.isDark) palette.accent else Color.White
        Box(
            modifier = Modifier
                .size(72.dp)
                .then(
                    if (active) Modifier.background(activeBg, CircleShape)
                    else Modifier.glassomPane(radiusDp = GlassomTokens.RadiusDp.PILL.dp, role = GlassOptics.Role.PANE)
                )
                .clip(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            CompositionLocalProvider(LocalContentColor provides if (active) activeFg else palette.ink) {
                icon()
            }
        }
        Text(text = label, color = palette.pageInk, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(text = status, color = palette.muted, fontSize = 13.sp, maxLines = 1)
    }
}

/**
 * Official Prism Analytical Crystal Slider (.xg-opacity-bar / [GlassOptics.drawPrismSlider]):
 * Zero per-frame bitmap allocations — evaluates the thin 6.2dp vector rail directly at the
 * refracted lens coordinate q in AGSL for razor-sharp 120fps crystal refraction.
 */
@Composable
fun GlassomSlider(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..100f,
    valueLabel: String = "${value.roundToInt()}%",
    glassBarContainer: Boolean = true,
) {
    val palette = LocalGlassomPalette.current
    val fraction = ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-5f))
        .coerceIn(0f, 1f)

    val rowMod = if (glassBarContainer) {
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .glassomPane(radiusDp = GlassomTokens.RadiusDp.PILL.dp, role = GlassOptics.Role.PANE, frostLevel = 0f)
            .clip(CircleShape)
            .padding(horizontal = 18.dp)
    } else {
        modifier.fillMaxWidth().height(52.dp)
    }

    Row(
        modifier = rowMod,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            color = palette.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
        GlassomSliderTrack(
            fraction = fraction,
            accentColor = palette.progress,
            darkTheme = palette.isDark,
            onFractionChange = { _, f ->
                onValueChange(valueRange.start + f * (valueRange.endInclusive - valueRange.start))
            },
            modifier = Modifier.weight(1f).height(52.dp).semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(valueRange), valueRange)
                setProgress { requested ->
                    val next = requested.coerceIn(valueRange)
                    if (next != value) onValueChange(next)
                    next != value
                }
            },
        )
        Text(
            text = valueLabel,
            color = palette.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            textAlign = TextAlign.End,
            modifier = Modifier.defaultMinSize(minWidth = 48.dp),
        )
    }
}

/** Two handles share the same optical rail and style as [GlassomSlider]. */
@Composable
fun GlassomRangeSlider(
    startValue: Float,
    endValue: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onRangeChange: (start: Float, end: Float) -> Unit,
    modifier: Modifier = Modifier,
    minSpan: Float = 0f,
    enabled: Boolean = true,
) {
    val palette = LocalGlassomPalette.current
    val span = valueRange.endInclusive - valueRange.start
    require(span > 0f && span.isFinite()) { "valueRange must have a positive finite span" }
    val gap = minSpan.coerceIn(0f, span)
    val start = startValue.coerceIn(valueRange.start, (valueRange.endInclusive - gap).coerceAtLeast(valueRange.start))
    val end = endValue.coerceIn((start + gap).coerceAtMost(valueRange.endInclusive), valueRange.endInclusive)
    GlassomSliderTrack(
        startFraction = (start - valueRange.start) / span,
        fraction = (end - valueRange.start) / span,
        accentColor = palette.progress,
        darkTheme = palette.isDark,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().height(52.dp),
        onFractionChange = { first, fraction ->
            val value = valueRange.start + fraction * span
            if (first) {
                onRangeChange(value.coerceAtMost(end - gap).coerceIn(valueRange), end)
            } else {
                onRangeChange(start, value.coerceAtLeast(start + gap).coerceIn(valueRange))
            }
        },
    )
}

private fun trackFraction(x: Float, width: Int, inset: Float): Float =
    ((x - inset) / (width - 2f * inset).coerceAtLeast(1f)).coerceIn(0f, 1f)

@Composable
private fun GlassomSliderTrack(
    fraction: Float,
    accentColor: Color,
    darkTheme: Boolean,
    onFractionChange: (first: Boolean, fraction: Float) -> Unit,
    modifier: Modifier = Modifier,
    startFraction: Float? = null,
    enabled: Boolean = true,
) {
    val density = LocalDensity.current.density
    val state = LocalGlassomBackdrop.current
    val optics = state?.optics ?: remember(density) { GlassOptics(density) }
    val sliderRect = remember { RectF() }
    val updateFraction by rememberUpdatedState(onFractionChange)
    val midpoint by rememberUpdatedState(startFraction?.let { (it + fraction) / 2f } ?: -1f)
    val inset = 32f * density
    var trackOrigin by remember { mutableStateOf(Offset.Zero) }

    Canvas(
        modifier = modifier
            .onGloballyPositioned { coords ->
                if (state != null) trackOrigin = coords.positionInRoot() - state.rootOrigin
            }
            .pointerInput(enabled, inset) {
                if (!enabled) return@pointerInput
                detectTapGestures { pos ->
                    val tapped = trackFraction(pos.x, size.width, inset)
                    updateFraction(tapped < midpoint, tapped)
                }
            }
            .pointerInput(enabled, inset) {
                if (!enabled) return@pointerInput
                var first = false
                detectHorizontalDragGestures(
                    onDragStart = { first = trackFraction(it.x, size.width, inset) < midpoint },
                ) { change, _ ->
                    change.consume()
                    updateFraction(first, trackFraction(change.position.x, size.width, inset))
                }
            },
    ) {
        @Suppress("UNUSED_VARIABLE")
        val rev = state?.sceneRevision ?: 0
        if (state?.glassStyle == GlassStyle.Dew) {
            val left = minOf(inset, center.x)
            val span = size.width - 2f * left
            val start = left + span * (startFraction ?: 0f)
            val x = left + span * fraction
            val rail = if (darkTheme) Color.White.copy(alpha = .09f) else Color.Black.copy(alpha = .1f)
            drawLine(rail, Offset(left, center.y), Offset(size.width - left, center.y), 6.dp.toPx(), StrokeCap.Round)
            drawLine(accentColor, Offset(start, center.y), Offset(x, center.y), 6.dp.toPx(), StrokeCap.Round)
            if (startFraction != null) drawDewThumb(start)
            drawDewThumb(x)
            return@Canvas
        }
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            val ox = if (state != null) trackOrigin.x else 0f
            val oy = if (state != null) trackOrigin.y else 0f
            sliderRect.set(ox, oy, ox + size.width, oy + size.height)
            nc.save()
            nc.translate(-ox, -oy)
            optics.drawPrismSlider(
                nc,
                sliderRect,
                startFraction ?: -1f,
                fraction,
                accentColor.toArgb(),
                darkTheme,
                state?.highContrast ?: false,
                state?.reduceTransparency ?: false,
            )
            nc.restore()
        }
        if (state?.glassStyle == GlassStyle.Tactile) {
            val grip = if (darkTheme) Color.White.copy(alpha = .76f) else Color.Black.copy(alpha = .66f)
            val left = minOf(inset, center.x)
            fun drawGrip(value: Float) {
                val x = left + (size.width - 2f * left) * value
                val radius = 4.dp.toPx()
                for (i in -1..1) {
                    val tx = x + i * radius
                    drawLine(grip, Offset(tx, center.y - radius), Offset(tx, center.y + radius), 1.5.dp.toPx(), StrokeCap.Round)
                }
            }
            if (startFraction != null) drawGrip(startFraction)
            drawGrip(fraction)
        }
    }
}

/**
 * Official Prism Day/Night Eclipse Crystal Switch ([data-xg-switch]):
 * Translucent sapphire(ON)/clear(OFF) glass capsule with a sliding selection() crystal thumb
 * driven by smooth spring animation and sin(pi * t) liquid stretch — zero opaque white shell.
 */
@Composable
fun GlassomSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalGlassomPalette.current
    val state = LocalGlassomBackdrop.current
    val density = LocalDensity.current.density
    val optics = state?.optics ?: remember(density) { GlassOptics(density) }
    val switchRect = remember { RectF() }
    var switchOrigin by remember { mutableStateOf(Offset.Zero) }
    val pos by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 260f),
        label = "xg_prism_switch",
    )

    Canvas(
        modifier = modifier
            .size(width = 72.dp, height = GlassomTokens.SpacingDp.TOUCH_MIN.dp)
            .onGloballyPositioned { coords ->
                if (state != null) switchOrigin = coords.positionInRoot() - state.rootOrigin
            }
            .toggleable(
                value = checked,
                role = Role.Switch,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onValueChange = onCheckedChange,
            ),
    ) {
        @Suppress("UNUSED_VARIABLE")
        val rev = state?.sceneRevision ?: 0
        if (state?.glassStyle == GlassStyle.Dew) {
            val off = if (palette.isDark) Color(0x4DEBEBF5) else Color(0x4D3C3C43)
            val width = 63.dp.toPx()
            val height = 28.dp.toPx()
            drawRoundRect(if (checked) palette.progress else off,
                Offset(center.x - width / 2, center.y - height / 2), Size(width, height), CornerRadius(height / 2))
            drawDewThumb(center.x + (pos - .5f) * 22.dp.toPx())
            return@Canvas
        }
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            val ox = if (state != null) switchOrigin.x else 0f
            val oy = if (state != null) switchOrigin.y else 0f
            switchRect.set(ox, oy, ox + size.width, oy + size.height)
            nc.save()
            nc.translate(-ox, -oy)
            optics.drawPrismSwitch(
                nc,
                switchRect,
                pos,
                palette.progress.toArgb(),
                palette.isDark,
                state?.highContrast ?: false,
                state?.reduceTransparency ?: false,
            )
            nc.restore()
        }
    }
}

/** Official Pill Text Input (.xg-input-pill): 999dp capsule, >= 48dp height, no harsh square borders. */
@Composable
fun GlassomInputPill(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onGlassSurface: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    val palette = LocalGlassomPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(
                if (onGlassSurface) Modifier.glassomPane(radiusDp = GlassomTokens.RadiusDp.PILL.dp, role = GlassOptics.Role.PANE)
                else Modifier.background(palette.tonal, CircleShape)
            )
            .clip(CircleShape)
            .padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(text = placeholder, color = palette.muted.copy(alpha = 0.78f), fontSize = 15.sp, maxLines = 1)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(color = palette.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium),
                cursorBrush = SolidColor(palette.progress),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (trailing != null) trailing()
    }
}

/**
 * Official Layer-2 Top-Most Overlapping Frosted Modal Sheet (.xg-sheet):
 * Automatically elevates opacity (+22%, e.g. 22% -> 44%) and activates silky 9.5dp frosted glass
 * ONLY on this top-most overlapping sheet while keeping underlying Layer 1 cards crystal-clear.
 */
@Composable
fun GlassomSheet(
    visible: Boolean,
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    maxHeightFraction: Float = 0.62f,
    horizontalPadding: Dp = 20.dp,
    scrimAlphaScale: Float = 1f,
    scrollState: ScrollState = rememberScrollState(),
    headerSubContent: (@Composable ColumnScope.() -> Unit)? = null,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    closeIcon: @Composable () -> Unit = { Text("✕", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalGlassomPalette.current
    val backdrop = LocalGlassomBackdrop.current
    val sheetOpacity = ((backdrop?.opacityPercent ?: GlassomTokens.Optics.APP_OPACITY) +
        GlassomTokens.Optics.LAYER2_OPACITY_BOOST).coerceAtMost(84)
    val baseScrim = Color(GlassomTokens.Scrim.SHEET_BACKDROP)
    val scrimColor = baseScrim.copy(alpha = (baseScrim.alpha * scrimAlphaScale.coerceIn(0f, 1f)))

    val density = LocalDensity.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)),
        exit = fadeOut(animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing)),
        modifier = modifier.fillMaxSize(),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(scrimColor)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = if (isImeVisible) 8.dp else 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            // Expand sheet to use full available viewport above soft keyboard so inputs are never clipped
            val effectiveFraction = if (isImeVisible) {
                maxOf(maxHeightFraction, 0.96f).coerceAtMost(0.98f)
            } else {
                maxHeightFraction.coerceIn(0.35f, 0.92f)
            }
            val targetMax = maxHeight * effectiveFraction
            val maxSheetHeight = targetMax
                .coerceAtLeast(300.dp.coerceAtMost(maxHeight))
                .coerceAtMost(maxHeight)
            val radius = GlassomTokens.RadiusDp.SHEET.dp
            val softHairline = remember(palette.border) {
                Brush.horizontalGradient(
                    0.00f to Color.Transparent,
                    0.10f to palette.border.copy(alpha = 0.55f),
                    0.90f to palette.border.copy(alpha = 0.55f),
                    1.00f to Color.Transparent,
                )
            }

            LaunchedEffect(visible) {
                if (visible) scrollState.scrollTo(0)
            }

            CompositionLocalProvider(LocalGlassomLayerDepth provides 1) {
                Column(
                    modifier = Modifier
                        .animateEnterExit(
                            enter = fadeIn(tween(durationMillis = 220, easing = FastOutSlowInEasing)) +
                                slideInVertically(
                                    initialOffsetY = { (it * 0.08f).roundToInt() },
                                    animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing),
                                ),
                            exit = fadeOut(tween(durationMillis = 140, easing = FastOutSlowInEasing)) +
                                slideOutVertically(
                                    targetOffsetY = { (it * 0.06f).roundToInt() },
                                    animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
                                ),
                        )
                        .fillMaxWidth()
                        .heightIn(max = maxSheetHeight)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        )
                        .glassomPane(
                            radiusDp = radius,
                            role = GlassOptics.Role.DOCK,
                            opacityOverride = sheetOpacity,
                            includeDarkTint = false,
                            frostLevel = GlassomTokens.Optics.LAYER2_FROST_STRENGTH,
                        )
                        .clip(RoundedCornerShape(radius))
                        .padding(horizontal = horizontalPadding, vertical = if (isImeVisible) 14.dp else 18.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = title,
                            color = palette.ink,
                            fontSize = GlassomTokens.TypographySp.TITLE.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 10.dp),
                        )
                        GlassomIconButton(
                            contentDescription = "닫기",
                            onClick = onDismiss,
                            icon = closeIcon,
                        )
                    }

                    if (headerSubContent != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            content = headerSubContent,
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(softHairline),
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .fillMaxWidth()
                            .glassomScrollEdgeFade(
                                scrollState = scrollState,
                                topFadeHeight = 28.dp,
                                bottomFadeHeight = 34.dp,
                                maxBlur = 4.5.dp,
                            ),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(scrollState)
                                .padding(top = 10.dp, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            content = content,
                        )
                    }

                    if (footer != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(softHairline),
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            content = footer,
                        )
                    }
                }
            }
        }
    }
}

/** Official List Row (.xg-row): minHeight 56dp with 1dp palette.border divider. */
@Composable
fun GlassomRow(
    label: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    showDivider: Boolean = false,
    labelMaxLines: Int = 1,
    subtitleMaxLines: Int = 1,
    trailing: @Composable () -> Unit,
) {
    val palette = LocalGlassomPalette.current
    Column(modifier = modifier.fillMaxWidth()) {
        if (showDivider) {
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(palette.border))
        }
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f).padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = label,
                    color = palette.ink,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = labelMaxLines,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        color = palette.muted,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = subtitleMaxLines,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            trailing()
        }
    }
}

/** Official Progress Meter (.xg-meter): 10dp pill bar filled with solid palette.progress. */
@Composable
fun GlassomMeter(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val palette = LocalGlassomPalette.current
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(CircleShape)
            .background(palette.border),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(clamped)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(palette.progress),
        )
    }
}

enum class GlassomBadgeTone { Neutral, Accent, Success, Warning, Danger }

/** Official Status Badge (.xg-badge). */
@Composable
fun GlassomBadge(
    text: String,
    modifier: Modifier = Modifier,
    tone: GlassomBadgeTone = GlassomBadgeTone.Neutral,
) {
    val palette = LocalGlassomPalette.current
    val fg = when (tone) {
        GlassomBadgeTone.Accent -> palette.accent
        GlassomBadgeTone.Success -> palette.success
        GlassomBadgeTone.Warning -> palette.warning
        GlassomBadgeTone.Danger -> palette.danger
        GlassomBadgeTone.Neutral -> palette.ink
    }
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(palette.tonal)
            .padding(horizontal = 12.dp, vertical = 5.dp),
    ) {
        Text(text = text, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

internal fun DrawScope.drawDewThumb(x: Float) {
    val thumb = Size(37.dp.toPx(), 24.dp.toPx())
    val origin = Offset(x - thumb.width / 2, center.y - thumb.height / 2)
    val radius = CornerRadius(thumb.height / 2)
    drawRoundRect(Color.Black.copy(alpha = .17f), origin + Offset(0f, 1.dp.toPx()), thumb, radius)
    drawRoundRect(Color.White, origin, thumb, radius)
}
