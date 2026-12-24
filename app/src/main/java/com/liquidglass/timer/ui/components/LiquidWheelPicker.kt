package com.liquidglass.timer.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.timer.ui.theme.LiquidColors
import com.liquidglass.timer.ui.theme.LocalLiquidAccent
import java.util.Locale
import kotlin.math.abs

/**
 * Three-column Liquid Glass drum wheel picker (Hours / Minutes / Seconds)
 * with circular wrap-around scrolling, snap physics, and tactile haptic ticks.
 */
@Composable
fun LiquidDurationPicker(
    hours: Int,
    minutes: Int,
    seconds: Int,
    onHoursChange: (Int) -> Unit,
    onMinutesChange: (Int) -> Unit,
    onSecondsChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    LiquidGlassSurface(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 32.dp,
        showAmbientGlow = false,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp)
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            // Center optical glass lens highlight bar
            val accent = LocalLiquidAccent.current
            LiquidGlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp)
                    .height(54.dp),
                cornerRadius = 18.dp,
                accentColor = accent.primary,
                isActive = true,
                showAmbientGlow = false
            ) {}

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularWheelColumn(
                    label = "시간",
                    range = 0..23,
                    value = hours,
                    onValueChange = onHoursChange,
                    modifier = Modifier.weight(1f)
                )

                Text(
                    text = ":",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Light
                    ),
                    color = accent.textSecondary.copy(alpha = 0.85f),
                    modifier = Modifier.padding(top = 24.dp)
                )

                CircularWheelColumn(
                    label = "분",
                    range = 0..59,
                    value = minutes,
                    onValueChange = onMinutesChange,
                    modifier = Modifier.weight(1f)
                )

                Text(
                    text = ":",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Light
                    ),
                    color = accent.textSecondary.copy(alpha = 0.85f),
                    modifier = Modifier.padding(top = 24.dp)
                )

                CircularWheelColumn(
                    label = "초",
                    range = 0..59,
                    value = seconds,
                    onValueChange = onSecondsChange,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * Two-column Liquid Glass drum wheel picker (Hour 0..23 : Minute 0..59)
 * reused by the Alarm Editor for consistent tactile circular scrolling.
 */
@Composable
fun LiquidHourMinutePicker(
    hour: Int,
    minute: Int,
    onHourChange: (Int) -> Unit,
    onMinuteChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalLiquidAccent.current
    LiquidGlassSurface(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 28.dp,
        showAmbientGlow = false,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            LiquidGlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp)
                    .height(54.dp),
                cornerRadius = 18.dp,
                accentColor = accent.primary,
                isActive = true,
                showAmbientGlow = false
            ) {}

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularWheelColumn(
                    label = if (hour < 12) "시 (오전)" else "시 (오후)",
                    range = 0..23,
                    value = hour,
                    onValueChange = onHourChange,
                    modifier = Modifier.weight(1f)
                )

                Text(
                    text = ":",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Light
                    ),
                    color = accent.textSecondary.copy(alpha = 0.85f),
                    modifier = Modifier.padding(top = 24.dp)
                )

                CircularWheelColumn(
                    label = "분",
                    range = 0..59,
                    value = minute,
                    onValueChange = onMinuteChange,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun CircularWheelColumn(
    label: String,
    range: IntRange,
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val items = remember(range) { range.toList() }
    val itemCount = items.size
    val totalSlots = remember(itemCount) { itemCount * 400 }
    val middleBase = remember(itemCount, totalSlots) {
        (totalSlots / 2) - ((totalSlots / 2) % itemCount)
    }

    val itemHeight = 54.dp
    val initialSlot = remember(range) {
        middleBase + (value - range.first).coerceIn(0, itemCount - 1)
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialSlot)
    val flingBehavior = rememberSnapFlingBehavior(lazyListState = listState)
    val view = LocalView.current
    val currentValue by rememberUpdatedState(value)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    var isProgrammaticScroll by remember { mutableStateOf(false) }

    val centeredSlot by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val visible = layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) {
                listState.firstVisibleItemIndex.coerceIn(0, totalSlots - 1)
            } else {
                val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
                visible.minByOrNull { item ->
                    abs((item.offset + item.size / 2) - viewportCenter)
                }?.index?.coerceIn(0, totalSlots - 1) ?: initialSlot
            }
        }
    }

    // Report user scroll changes with crisp haptic tick
    LaunchedEffect(centeredSlot) {
        if (isProgrammaticScroll) return@LaunchedEffect
        val valueIndex = ((centeredSlot % itemCount) + itemCount) % itemCount
        val newValue = items[valueIndex]
        if (newValue != currentValue) {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            currentOnValueChange(newValue)
        }
    }

    // Smoothly animate shortest circular distance when external preset or tap updates value
    LaunchedEffect(value) {
        val currentValIdx = ((centeredSlot % itemCount) + itemCount) % itemCount
        val targetValIdx = (value - range.first).coerceIn(0, itemCount - 1)
        if (targetValIdx != currentValIdx) {
            var delta = targetValIdx - currentValIdx
            if (delta > itemCount / 2) delta -= itemCount
            if (delta < -itemCount / 2) delta += itemCount
            val targetSlot = (centeredSlot + delta).coerceIn(0, totalSlots - 1)

            isProgrammaticScroll = true
            try {
                listState.animateScrollToItem(targetSlot)
            } finally {
                isProgrammaticScroll = false
            }
        }
    }

    val accent = LocalLiquidAccent.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = accent.textSecondary
        )
        Spacer(modifier = Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .height(itemHeight * 3)
                .width(78.dp),
            contentAlignment = Alignment.Center
        ) {
            LazyColumn(
                state = listState,
                flingBehavior = flingBehavior,
                contentPadding = PaddingValues(vertical = itemHeight),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxSize()
            ) {
                items(totalSlots) { slot ->
                    val valueIndex = ((slot % itemCount) + itemCount) % itemCount
                    val itemValue = items[valueIndex]
                    val distance = abs(slot - centeredSlot)
                    val isSelected = distance == 0

                    Box(
                        modifier = Modifier
                            .height(itemHeight)
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                if (itemValue != currentValue) {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    currentOnValueChange(itemValue)
                                }
                            }
                            .graphicsLayer {
                                val scale = when (distance) {
                                    0 -> 1.0f
                                    1 -> 0.80f
                                    else -> 0.65f
                                }
                                scaleX = scale
                                scaleY = scale
                                alpha = when (distance) {
                                    0 -> 1.0f
                                    1 -> 0.48f
                                    else -> 0.18f
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = String.format(Locale.US, "%02d", itemValue),
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontSize = if (isSelected) 34.sp else 28.sp,
                                fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Light,
                                fontFeatureSettings = "tnum"
                            ),
                            color = if (isSelected) {
                                accent.textPrimary
                            } else {
                                accent.textSecondary
                            }
                        )
                    }
                }
            }
        }
    }
}
