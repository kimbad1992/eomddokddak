package com.liquidglass.timer.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.glassomui.GlassomRow
import dev.glassomui.GlassomTokens
import dev.glassomui.LocalGlassomPalette

/** Long values go below the label so they don't push the title or action off screen. */
@Composable
internal fun SummaryRow(
    label: String,
    icon: ImageVector,
    value: String = "",
    showDivider: Boolean = false,
    enabled: Boolean = true,
    expanded: Boolean? = null,
    onClick: () -> Unit
) {
    val palette = LocalGlassomPalette.current
    val measure = rememberTextMeasurer()
    val valueStyle = MaterialTheme.typography.labelMedium
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val totalTextWidth = measure.measure(label, TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold)).size.width +
            measure.measure(value, valueStyle).size.width
        val below = totalTextWidth > constraints.maxWidth - with(LocalDensity.current) { 78.dp.roundToPx() }
        Row(
            modifier = Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(GlassomTokens.RadiusDp.CONTROL.dp))
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .semantics {
                    if (expanded != null) stateDescription = if (expanded) "펼쳐짐" else "접힘"
                },
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = palette.accent, modifier = Modifier.size(20.dp))
            GlassomRow(
                label = label,
                labelMaxLines = 2,
                subtitle = value.takeIf { below && it.isNotEmpty() },
                subtitleMaxLines = Int.MAX_VALUE,
                showDivider = showDivider
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (!below && value.isNotEmpty()) {
                        Text(value, style = valueStyle, color = palette.muted)
                    }
                    if (expanded != null) {
                        ExpandArrow(expanded)
                    } else {
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null,
                            tint = palette.muted, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}
