package com.liquidglass.timer.ui.components

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import kotlin.math.roundToInt

// The font's line box includes ascenders and descenders. Use one stable ink
// center per typeface and size so changing digits never shifts the baseline.
@Composable
internal fun rememberInkCenter(style: TextStyle, sample: String = "0"): Float {
    val face by LocalFontFamilyResolver.current.resolve(
        fontFamily = style.fontFamily,
        fontWeight = style.fontWeight ?: FontWeight.Normal
    )
    val size = with(LocalDensity.current) { style.fontSize.toPx() }
    return remember(face, size, sample) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = face as Typeface
            textSize = size
        }
        val bounds = Rect()
        paint.getTextBounds(sample, 0, sample.length, bounds)
        bounds.exactCenterY()
    }
}

internal fun Modifier.centerInk(centerFromBaseline: Float) = layout { measurable, constraints ->
    val text = measurable.measure(constraints)
    val baseline = text[FirstBaseline]
    val y = if (baseline == AlignmentLine.Unspecified) 0
        else (text.height / 2f - baseline - centerFromBaseline).roundToInt()
    layout(text.width, text.height) { text.placeRelative(0, y) }
}

/** Visually centers a single-line label alongside a different font or size. */
@Composable
internal fun CenteredText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    sample: String = text
) {
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = 1,
        modifier = modifier.centerInk(rememberInkCenter(style, sample))
    )
}
