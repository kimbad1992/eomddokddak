package com.liquidglass.timer.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import com.liquidglass.timer.R

// Scope the display font to time values. GlassomUI labels retain their own typography.
internal val ClockDigits = TextStyle(
    fontFamily = FontFamily(
        Font(R.font.barlow_regular, FontWeight.Normal),
        Font(R.font.barlow_semibold, FontWeight.SemiBold)
    ),
    fontWeight = FontWeight.SemiBold,
    fontFeatureSettings = "tnum",
    letterSpacing = (-0.025).em,
    lineHeight = 1.12.em
)
