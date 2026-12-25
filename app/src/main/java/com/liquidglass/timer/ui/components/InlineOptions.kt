package com.liquidglass.timer.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.glassomui.LocalGlassomPalette

@Composable
internal fun ExpandArrow(expanded: Boolean, size: Dp = 20.dp) {
    val angle by animateFloatAsState(if (expanded) 180f else 0f, tween(210), label = "expand_arrow")
    Icon(Icons.Outlined.ExpandMore, null, tint = LocalGlassomPalette.current.muted,
        modifier = Modifier.size(size).rotate(angle))
}

/** Reveal controls below their own header and keep the first choices clear of the fixed footer. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun InlineOptions(
    expanded: Boolean,
    top: Dp = 6.dp,
    bottom: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val state = remember { MutableTransitionState(false) }
    state.targetState = expanded
    val requester = remember { BringIntoViewRequester() }
    val density = LocalDensity.current
    AnimatedVisibility(
        visibleState = state,
        enter = expandVertically(tween(240), expandFrom = Alignment.Top) + fadeIn(tween(180)),
        exit = shrinkVertically(tween(190), shrinkTowards = Alignment.Top) + fadeOut(tween(130))
    ) {
        val height = remember { mutableIntStateOf(0) }
        Column(
            modifier = Modifier.fillMaxWidth()
                .bringIntoViewRequester(requester)
                .onSizeChanged { height.intValue = it.height }
                .padding(top = top, bottom = bottom),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
        LaunchedEffect(state.isIdle, expanded) {
            if (expanded && state.isIdle) {
                val bounds = with(density) {
                    Rect(0f, -60.dp.toPx(), 1f, minOf(240.dp.toPx(), height.intValue.toFloat()) + 22.dp.toPx())
                }
                requester.bringIntoView(bounds)
            }
        }
    }
}
