package com.liquidglass.timer.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.timer.model.VibrationPattern
import dev.glassomui.GlassomChoicePill

@Composable
internal fun VibrationPatternChoices(
    selected: VibrationPattern,
    onSelect: (VibrationPattern) -> Unit
) {
    val measurer = rememberTextMeasurer()
    val choices = VibrationPattern.entries
    val gap = 6.dp
    // Measure the selected label so changing patterns never forces another row.
    val widths = with(LocalDensity.current) {
        choices.associateWith {
            val text = measurer.measure(it.displayName, TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold))
            (text.size.width.toDp() + 18.dp).coerceAtLeast(44.dp)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = when {
            maxWidth >= widths.values.reduce { a, b -> a + b } + gap * 3 -> 4
            maxWidth >= widths.values.max() * 2 + gap -> 2
            else -> 1
        }
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            choices.chunked(columns).forEach { line ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    line.forEach { pattern ->
                        GlassomChoicePill(
                            text = pattern.displayName,
                            selected = selected == pattern,
                            onClick = { onSelect(pattern) },
                            compact = true,
                            modifier = Modifier.weight(if (columns == 4) widths.getValue(pattern).value else 1f)
                        )
                    }
                }
            }
        }
    }
}
