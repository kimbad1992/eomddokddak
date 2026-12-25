package com.liquidglass.timer.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.timer.alarm.AlarmUndoToastState
import dev.glassomui.GlassOptics
import dev.glassomui.GlassomTokens
import dev.glassomui.LocalGlassomBackdrop
import dev.glassomui.LocalGlassomLayerDepth
import dev.glassomui.LocalGlassomPalette
import dev.glassomui.glassomPane
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Dedicated GlassomUI 4.0.0 multi-undo toast for deleted alarms.
 * Renders with real Layer-2 frosted AGSL refraction inside [dev.glassomui.GlassomBackdrop],
 * displays how many alarms can be undone, supports sequential one-by-one undo or restore-all,
 * swipe-to-dismiss, and a smooth countdown bar that resets on each delete/undo action.
 */
@Composable
fun GlassomUndoDeleteToast(
    state: AlarmUndoToastState,
    onUndoLatest: () -> Unit,
    onUndoAll: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassomPalette.current
    val backdrop = LocalGlassomBackdrop.current
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    // Retain the last non-empty snapshot so exit animation never flashes empty text.
    var renderedState by remember { mutableStateOf(state) }
    if (state.isVisible) {
        renderedState = state
    }

    val dragOffsetX = remember { Animatable(0f) }
    val countdown = remember { Animatable(1f) }
    val dismissThresholdPx = with(density) { 92.dp.toPx() }

    LaunchedEffect(state.isVisible) {
        if (state.isVisible) {
            dragOffsetX.snapTo(0f)
        }
    }

    LaunchedEffect(state.revision, state.isVisible) {
        if (state.isVisible) {
            countdown.snapTo(1f)
            countdown.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = state.durationMillis.toInt().coerceAtLeast(500),
                    easing = LinearEasing
                )
            )
        }
    }

    val toastOpacity = ((backdrop?.opacityPercent ?: GlassomTokens.Optics.APP_OPACITY) +
        GlassomTokens.Optics.LAYER2_OPACITY_BOOST).coerceAtMost(84)
    val toastRadius = 26.dp
    val toastShape = RoundedCornerShape(toastRadius)

    AnimatedVisibility(
        visible = state.isVisible,
        enter = fadeIn(tween(200, easing = FastOutSlowInEasing)) +
            slideInVertically(
                initialOffsetY = { (it * 0.45f).roundToInt() },
                animationSpec = tween(250, easing = FastOutSlowInEasing)
            ) +
            scaleIn(
                initialScale = 0.95f,
                animationSpec = tween(240, easing = FastOutSlowInEasing)
            ),
        exit = fadeOut(tween(170, easing = FastOutSlowInEasing)) +
            slideOutVertically(
                targetOffsetY = { (it * 0.40f).roundToInt() },
                animationSpec = tween(180, easing = FastOutSlowInEasing)
            ) +
            scaleOut(
                targetScale = 0.95f,
                animationSpec = tween(180, easing = FastOutSlowInEasing)
            ),
        modifier = modifier
    ) {
        val current = renderedState
        val latest = current.latestDeleted
        val count = current.count
        val dragFraction = (abs(dragOffsetX.value) / (dismissThresholdPx * 2.2f)).coerceIn(0f, 1f)

        CompositionLocalProvider(LocalGlassomLayerDepth provides 1) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(dragOffsetX.value.roundToInt(), 0) }
                    .graphicsLayer { alpha = (1f - dragFraction * 0.7f).coerceIn(0.25f, 1f) }
                    .pointerInput(dismissThresholdPx) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                scope.launch {
                                    if (abs(dragOffsetX.value) >= dismissThresholdPx) {
                                        onDismiss()
                                    } else {
                                        dragOffsetX.animateTo(
                                            targetValue = 0f,
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                                stiffness = Spring.StiffnessMedium
                                            )
                                        )
                                    }
                                }
                            },
                            onDragCancel = {
                                scope.launch {
                                    dragOffsetX.animateTo(0f, spring(stiffness = Spring.StiffnessMedium))
                                }
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                scope.launch {
                                    dragOffsetX.snapTo(dragOffsetX.value + dragAmount)
                                }
                            }
                        )
                    }
                    .glassomPane(
                        radiusDp = toastRadius,
                        role = GlassOptics.Role.DOCK,
                        opacityOverride = toastOpacity,
                        includeDarkTint = false,
                        frostLevel = GlassomTokens.Optics.LAYER2_FROST_STRENGTH
                    )
                    .clip(toastShape)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 10.dp, top = 11.dp, bottom = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Leading icon / multi-undo counter disc
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(
                                if (count > 1) palette.progress.copy(alpha = 0.22f)
                                else palette.tonal
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedContent(
                            targetState = count,
                            transitionSpec = {
                                (fadeIn(tween(180)) + slideInVertically { -it / 2 })
                                    .togetherWith(fadeOut(tween(140)) + slideOutVertically { it / 2 })
                            },
                            label = "undo_count_badge"
                        ) { displayedCount ->
                            if (displayedCount > 1) {
                                Text(
                                    text = "$displayedCount",
                                    color = palette.accent,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Undo,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    // Deleted alarm title & latest alarm summary
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Text(
                            text = if (count > 1) "알람 ${count}개 삭제됨" else "알람 삭제됨",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = palette.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (latest != null) {
                            val timeText = "${latest.formattedPeriodKr} ${latest.formattedTime12}"
                            val labelPart = if (latest.label.isNotBlank()) " · ${latest.label}" else ""
                            val detailText = if (count > 1) "최근 $timeText$labelPart" else "$timeText$labelPart"
                            AnimatedContent(
                                targetState = detailText,
                                transitionSpec = { fadeIn(tween(180)).togetherWith(fadeOut(tween(120))) },
                                label = "undo_detail_text"
                            ) { text ->
                                Text(
                                    text = text,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Undo controls
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (count >= 2) {
                            GlassomToastActionPill(
                                text = "모두",
                                primary = false,
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                    onUndoAll()
                                }
                            )
                        }

                        GlassomToastActionPill(
                            text = "되돌리기",
                            primary = true,
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                onUndoLatest()
                            }
                        )

                        if (count == 1) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(palette.tonal)
                                    .clickable(role = Role.Button) {
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        onDismiss()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "닫기",
                                    tint = palette.muted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                // Slim Glassom countdown rail at bottom of toast
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(palette.border.copy(alpha = 0.22f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(countdown.value.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(palette.progress.copy(alpha = 0.88f))
                    )
                }
            }
        }
    }
}

/**
 * Compact floating GlassomUI status toast for transient non-blocking feedback
 * (replaces inline badges that shifted the alarm list layout).
 */
@Composable
fun GlassomStatusToast(
    message: String?,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassomPalette.current
    val backdrop = LocalGlassomBackdrop.current
    var renderedMessage by remember { mutableStateOf("") }
    if (!message.isNullOrBlank()) {
        renderedMessage = message
    }

    val toastOpacity = ((backdrop?.opacityPercent ?: GlassomTokens.Optics.APP_OPACITY) +
        GlassomTokens.Optics.LAYER2_OPACITY_BOOST).coerceAtMost(84)

    AnimatedVisibility(
        visible = !message.isNullOrBlank(),
        enter = fadeIn(tween(180)) +
            slideInVertically(initialOffsetY = { (it * 0.4f).roundToInt() }, animationSpec = tween(220)),
        exit = fadeOut(tween(160)) +
            slideOutVertically(targetOffsetY = { (it * 0.35f).roundToInt() }, animationSpec = tween(160)),
        modifier = modifier
    ) {
        CompositionLocalProvider(LocalGlassomLayerDepth provides 1) {
            Row(
                modifier = Modifier
                    .glassomPane(
                        radiusDp = GlassomTokens.RadiusDp.PILL.dp,
                        role = GlassOptics.Role.DOCK,
                        opacityOverride = toastOpacity,
                        includeDarkTint = false,
                        frostLevel = GlassomTokens.Optics.LAYER2_FROST_STRENGTH
                    )
                    .clip(CircleShape)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = renderedMessage,
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun GlassomToastActionPill(
    text: String,
    primary: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalGlassomPalette.current
    val backdrop = LocalGlassomBackdrop.current
    val opticalReady = backdrop != null && !backdrop.reduceTransparency
    val fgColor = if (primary) {
        if (palette.isDark) Color(0xFF041427) else Color.White
    } else {
        palette.ink
    }
    val bgModifier = when {
        primary && opticalReady -> Modifier.glassomPane(
            radiusDp = GlassomTokens.RadiusDp.PILL.dp,
            role = GlassOptics.Role.PANE,
            opacityOverride = 26,
            includeDarkTint = false,
            frostLevel = 0.55f,
            tintColor = palette.progress,
            tintAlpha = 0.78f
        )
        primary -> Modifier.background(palette.progress, CircleShape)
        opticalReady -> Modifier.glassomPane(
            radiusDp = GlassomTokens.RadiusDp.PILL.dp,
            role = GlassOptics.Role.PANE,
            includeDarkTint = false
        )
        else -> Modifier.background(palette.tonal, CircleShape)
    }

    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 40.dp)
            .then(bgModifier)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = if (primary) 14.dp else 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(LocalContentColor provides fgColor) {
            Text(
                text = text,
                color = fgColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}
