package com.liquidglass.timer.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.glassomui.glassomHorizontalEdgeFade
import dev.glassomui.glassomScrollEdgeFade

/**
 * Progressive optical blur + alpha fade for vertical and horizontal scrollable areas.
 * Replaces legacy flat-tint overlay strips that left visible cut lines.
 */
fun Modifier.scrollEdgeBlurFade(
    scrollState: ScrollState,
    topFadeHeight: Dp = 32.dp,
    bottomFadeHeight: Dp = 36.dp,
    maxBlur: Dp = 4.5.dp,
): Modifier = glassomScrollEdgeFade(
    scrollState = scrollState,
    topFadeHeight = topFadeHeight,
    bottomFadeHeight = bottomFadeHeight,
    maxBlur = maxBlur,
)

fun Modifier.scrollEdgeBlurFade(
    lazyListState: LazyListState,
    topFadeHeight: Dp = 36.dp,
    bottomFadeHeight: Dp = 40.dp,
    maxBlur: Dp = 4.5.dp,
): Modifier = glassomScrollEdgeFade(
    lazyListState = lazyListState,
    topFadeHeight = topFadeHeight,
    bottomFadeHeight = bottomFadeHeight,
    maxBlur = maxBlur,
)

fun Modifier.horizontalScrollEdgeBlurFade(
    scrollState: ScrollState,
    startFadeWidth: Dp = 22.dp,
    endFadeWidth: Dp = 28.dp,
    maxBlur: Dp = 3.dp,
): Modifier = glassomHorizontalEdgeFade(
    scrollState = scrollState,
    startFadeWidth = startFadeWidth,
    endFadeWidth = endFadeWidth,
    maxBlur = maxBlur,
)

fun Modifier.horizontalScrollEdgeBlurFade(
    lazyListState: LazyListState,
    startFadeWidth: Dp = 28.dp,
    endFadeWidth: Dp = 34.dp,
    maxBlur: Dp = 3.5.dp,
): Modifier = glassomHorizontalEdgeFade(
    lazyListState = lazyListState,
    startFadeWidth = startFadeWidth,
    endFadeWidth = endFadeWidth,
    maxBlur = maxBlur,
)
