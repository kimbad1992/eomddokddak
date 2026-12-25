package com.liquidglass.timer.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.glassomui.GlassomBadge
import dev.glassomui.GlassomBadgeTone
import dev.glassomui.GlassomButton
import dev.glassomui.GlassomButtonVariant
import dev.glassomui.GlassomCard
import dev.glassomui.GlassomTokens
import dev.glassomui.LocalGlassomPalette
import java.util.Locale
import kotlin.math.abs

/**
 * Pure Kotlin helper for inline numeric time field sanitization and clamping.
 */
object TimeInputParser {
    fun sanitizeDigits(raw: String): String = raw.filter(Char::isDigit).take(2)

    fun parseClamped(raw: String, maxValue: Int): Int? {
        val digits = sanitizeDigits(raw)
        if (digits.isEmpty()) return null
        return digits.toIntOrNull()?.coerceIn(0, maxValue)
    }

    fun formatTwoDigits(value: Int): String = String.format(Locale.US, "%02d", value.coerceAtLeast(0))
}

/**
 * Three-column GlassomUI 3.4.0 drum wheel picker (Hours / Minutes / Seconds) wrapped in a
 * single-level [GlassomCard] with tap-to-type inline numeric keyboard input.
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
    val palette = LocalGlassomPalette.current
    val view = LocalView.current
    val keyboardController = LocalSoftwareKeyboardController.current

    var isKeyboardMode by remember { mutableStateOf(false) }
    var focusTarget by remember { mutableIntStateOf(1) }

    var hourField by remember {
        mutableStateOf(TextFieldValue(TimeInputParser.formatTwoDigits(hours), TextRange(2)))
    }
    var minuteField by remember {
        mutableStateOf(TextFieldValue(TimeInputParser.formatTwoDigits(minutes), TextRange(2)))
    }
    var secondField by remember {
        mutableStateOf(TextFieldValue(TimeInputParser.formatTwoDigits(seconds), TextRange(2)))
    }

    val hourFocus = remember { FocusRequester() }
    val minuteFocus = remember { FocusRequester() }
    val secondFocus = remember { FocusRequester() }

    LaunchedEffect(hours, minutes, seconds, isKeyboardMode) {
        if (!isKeyboardMode) {
            hourField = TextFieldValue(TimeInputParser.formatTwoDigits(hours), TextRange(2))
            minuteField = TextFieldValue(TimeInputParser.formatTwoDigits(minutes), TextRange(2))
            secondField = TextFieldValue(TimeInputParser.formatTwoDigits(seconds), TextRange(2))
        } else {
            if (hourField.text.isNotEmpty() && TimeInputParser.parseClamped(hourField.text, 23) != hours) {
                val formatted = TimeInputParser.formatTwoDigits(hours)
                hourField = TextFieldValue(formatted, TextRange(formatted.length))
            }
            if (minuteField.text.isNotEmpty() && TimeInputParser.parseClamped(minuteField.text, 59) != minutes) {
                val formatted = TimeInputParser.formatTwoDigits(minutes)
                minuteField = TextFieldValue(formatted, TextRange(formatted.length))
            }
            if (secondField.text.isNotEmpty() && TimeInputParser.parseClamped(secondField.text, 59) != seconds) {
                val formatted = TimeInputParser.formatTwoDigits(seconds)
                secondField = TextFieldValue(formatted, TextRange(formatted.length))
            }
        }
    }

    LaunchedEffect(isKeyboardMode, focusTarget) {
        if (isKeyboardMode) {
            when (focusTarget) {
                0 -> hourFocus.requestFocus()
                1 -> minuteFocus.requestFocus()
                else -> secondFocus.requestFocus()
            }
            keyboardController?.show()
        }
    }

    fun enterKeyboardMode(fieldIndex: Int) {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        hourField = TextFieldValue(
            TimeInputParser.formatTwoDigits(hours),
            if (fieldIndex == 0) TextRange(0, 2) else TextRange(2)
        )
        minuteField = TextFieldValue(
            TimeInputParser.formatTwoDigits(minutes),
            if (fieldIndex == 1) TextRange(0, 2) else TextRange(2)
        )
        secondField = TextFieldValue(
            TimeInputParser.formatTwoDigits(seconds),
            if (fieldIndex == 2) TextRange(0, 2) else TextRange(2)
        )
        focusTarget = fieldIndex
        isKeyboardMode = true
    }

    fun commitAndCloseKeyboard() {
        TimeInputParser.parseClamped(hourField.text, 23)?.let(onHoursChange)
        TimeInputParser.parseClamped(minuteField.text, 59)?.let(onMinutesChange)
        TimeInputParser.parseClamped(secondField.text, 59)?.let(onSecondsChange)
        keyboardController?.hide()
        isKeyboardMode = false
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
    }

    GlassomCard(
        modifier = modifier,
        compact = true,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) {
        AnimatedContent(
            targetState = isKeyboardMode,
            transitionSpec = { fadeIn(tween(180)).togetherWith(fadeOut(tween(140))) },
            label = "timer_picker_mode"
        ) { editing ->
            if (!editing) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        // Borderless tonal highlight pill per GlassomUI 3.4.0 (no nested outlined boxes)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 24.dp)
                                .height(54.dp)
                                .clip(RoundedCornerShape(GlassomTokens.RadiusDp.CONTROL.dp))
                                .background(palette.tonal)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { enterKeyboardMode(1) }
                        )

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
                                onSelectedTap = { enterKeyboardMode(0) },
                                modifier = Modifier.weight(1f)
                            )

                            Text(
                                text = ":",
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.Light
                                ),
                                color = palette.muted,
                                modifier = Modifier.padding(top = 24.dp)
                            )

                            CircularWheelColumn(
                                label = "분",
                                range = 0..59,
                                value = minutes,
                                onValueChange = onMinutesChange,
                                onSelectedTap = { enterKeyboardMode(1) },
                                modifier = Modifier.weight(1f)
                            )

                            Text(
                                text = ":",
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.Light
                                ),
                                color = palette.muted,
                                modifier = Modifier.padding(top = 24.dp)
                            )

                            CircularWheelColumn(
                                label = "초",
                                range = 0..59,
                                value = seconds,
                                onValueChange = onSecondsChange,
                                onSelectedTap = { enterKeyboardMode(2) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    GlassomButton(
                        text = "숫자 직접 입력",
                        onClick = { enterKeyboardMode(1) },
                        variant = GlassomButtonVariant.Ghost,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Keyboard,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.Keyboard,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "타이머 직접 입력",
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.ink
                            )
                        }
                        GlassomButton(
                            text = "완료",
                            onClick = { commitAndCloseKeyboard() },
                            variant = GlassomButtonVariant.Primary,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = "입력 완료",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        InlineNumericTimeBox(
                            label = "시간",
                            value = hourField,
                            maxValue = 23,
                            focusRequester = hourFocus,
                            imeAction = ImeAction.Next,
                            onValueChange = { next ->
                                if (next.text == hourField.text) {
                                    hourField = next
                                    return@InlineNumericTimeBox
                                }
                                val prevLen = hourField.text.length
                                val sanitized = TimeInputParser.sanitizeDigits(next.text)
                                val parsed = TimeInputParser.parseClamped(sanitized, 23)
                                val display = if (parsed != null && sanitized.toIntOrNull() != parsed) {
                                    TimeInputParser.formatTwoDigits(parsed)
                                } else {
                                    sanitized
                                }
                                hourField = next.copy(text = display, selection = TextRange(display.length))
                                if (parsed != null) onHoursChange(parsed)
                                if (prevLen < 2 && display.length == 2) minuteFocus.requestFocus()
                            },
                            onImeAction = { minuteFocus.requestFocus() },
                            modifier = Modifier.weight(1f)
                        )

                        Text(
                            text = ":",
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Light
                            ),
                            color = palette.muted,
                            modifier = Modifier.padding(top = 22.dp, start = 4.dp, end = 4.dp)
                        )

                        InlineNumericTimeBox(
                            label = "분",
                            value = minuteField,
                            maxValue = 59,
                            focusRequester = minuteFocus,
                            imeAction = ImeAction.Next,
                            onValueChange = { next ->
                                if (next.text == minuteField.text) {
                                    minuteField = next
                                    return@InlineNumericTimeBox
                                }
                                val prevLen = minuteField.text.length
                                val sanitized = TimeInputParser.sanitizeDigits(next.text)
                                val parsed = TimeInputParser.parseClamped(sanitized, 59)
                                val display = if (parsed != null && sanitized.toIntOrNull() != parsed) {
                                    TimeInputParser.formatTwoDigits(parsed)
                                } else {
                                    sanitized
                                }
                                minuteField = next.copy(text = display, selection = TextRange(display.length))
                                if (parsed != null) onMinutesChange(parsed)
                                if (prevLen < 2 && display.length == 2) secondFocus.requestFocus()
                            },
                            onImeAction = { secondFocus.requestFocus() },
                            modifier = Modifier.weight(1f)
                        )

                        Text(
                            text = ":",
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Light
                            ),
                            color = palette.muted,
                            modifier = Modifier.padding(top = 22.dp, start = 4.dp, end = 4.dp)
                        )

                        InlineNumericTimeBox(
                            label = "초",
                            value = secondField,
                            maxValue = 59,
                            focusRequester = secondFocus,
                            imeAction = ImeAction.Done,
                            onValueChange = { next ->
                                if (next.text == secondField.text) {
                                    secondField = next
                                    return@InlineNumericTimeBox
                                }
                                val sanitized = TimeInputParser.sanitizeDigits(next.text)
                                val parsed = TimeInputParser.parseClamped(sanitized, 59)
                                val display = if (parsed != null && sanitized.toIntOrNull() != parsed) {
                                    TimeInputParser.formatTwoDigits(parsed)
                                } else {
                                    sanitized
                                }
                                secondField = next.copy(text = display, selection = TextRange(display.length))
                                if (parsed != null) onSecondsChange(parsed)
                            },
                            onImeAction = { commitAndCloseKeyboard() },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Text(
                        text = "두 자리 입력 시 다음 칸으로 자동 이동",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                        color = palette.muted.copy(alpha = 0.82f)
                    )
                }
            }
        }
    }
}

/**
 * Two-column borderless drum wheel picker (Hour 0..23 : Minute 0..59) placed directly inside
 * [GlassomSheet] (1-level sheet architecture: zero nested card outlines, subtle `palette.tonal`
 * selection highlight, and tap-to-type inline numeric keyboard input).
 */
@Composable
fun LiquidHourMinutePicker(
    hour: Int,
    minute: Int,
    onHourChange: (Int) -> Unit,
    onMinuteChange: (Int) -> Unit,
    onKeyboardModeChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassomPalette.current
    val view = LocalView.current
    val keyboardController = LocalSoftwareKeyboardController.current

    var isKeyboardMode by remember { mutableStateOf(false) }
    var focusTarget by remember { mutableIntStateOf(0) }

    LaunchedEffect(isKeyboardMode) {
        onKeyboardModeChange(isKeyboardMode)
    }

    DisposableEffect(Unit) {
        onDispose { onKeyboardModeChange(false) }
    }

    var hourField by remember {
        mutableStateOf(TextFieldValue(TimeInputParser.formatTwoDigits(hour), TextRange(2)))
    }
    var minuteField by remember {
        mutableStateOf(TextFieldValue(TimeInputParser.formatTwoDigits(minute), TextRange(2)))
    }

    val hourFocus = remember { FocusRequester() }
    val minuteFocus = remember { FocusRequester() }

    LaunchedEffect(hour, minute, isKeyboardMode) {
        if (!isKeyboardMode) {
            hourField = TextFieldValue(TimeInputParser.formatTwoDigits(hour), TextRange(2))
            minuteField = TextFieldValue(TimeInputParser.formatTwoDigits(minute), TextRange(2))
        }
    }

    LaunchedEffect(isKeyboardMode, focusTarget) {
        if (isKeyboardMode) {
            if (focusTarget == 0) hourFocus.requestFocus() else minuteFocus.requestFocus()
            keyboardController?.show()
        }
    }

    fun enterKeyboardMode(fieldIndex: Int) {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        hourField = TextFieldValue(
            TimeInputParser.formatTwoDigits(hour),
            if (fieldIndex == 0) TextRange(0, 2) else TextRange(2)
        )
        minuteField = TextFieldValue(
            TimeInputParser.formatTwoDigits(minute),
            if (fieldIndex == 1) TextRange(0, 2) else TextRange(2)
        )
        focusTarget = fieldIndex
        isKeyboardMode = true
    }

    fun commitAndCloseKeyboard() {
        TimeInputParser.parseClamped(hourField.text, 23)?.let(onHourChange)
        TimeInputParser.parseClamped(minuteField.text, 59)?.let(onMinuteChange)
        keyboardController?.hide()
        isKeyboardMode = false
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
    }

    AnimatedContent(
        targetState = isKeyboardMode,
        transitionSpec = { fadeIn(tween(180)).togetherWith(fadeOut(tween(140))) },
        modifier = modifier.fillMaxWidth(),
        label = "alarm_picker_mode"
    ) { editing ->
        if (!editing) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    // Subtle borderless tonal selection bar (no solid outline inside sheet)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp)
                            .height(54.dp)
                            .clip(RoundedCornerShape(GlassomTokens.RadiusDp.CONTROL.dp))
                            .background(palette.tonal)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { enterKeyboardMode(0) }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularWheelColumn(
                            label = "시",
                            range = 0..23,
                            value = hour,
                            onValueChange = onHourChange,
                            onSelectedTap = { enterKeyboardMode(0) },
                            modifier = Modifier.weight(1f)
                        )

                        Text(
                            text = ":",
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Light
                            ),
                            color = palette.muted,
                            modifier = Modifier.padding(top = 24.dp)
                        )

                        CircularWheelColumn(
                            label = "분",
                            range = 0..59,
                            value = minute,
                            onValueChange = onMinuteChange,
                            onSelectedTap = { enterKeyboardMode(1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                GlassomButton(
                    text = "시각 탭해 직접 입력",
                    onClick = { enterKeyboardMode(0) },
                    variant = GlassomButtonVariant.Ghost,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Keyboard,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
            }
        } else {
            val periodText = if (hour < 12) "오전" else "오후"
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Keyboard,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "시각 입력",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.ink
                        )
                        GlassomBadge(
                            text = periodText,
                            tone = GlassomBadgeTone.Accent
                        )
                    }
                    GlassomButton(
                        text = "완료",
                        onClick = { commitAndCloseKeyboard() },
                        variant = GlassomButtonVariant.Primary,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = "입력 완료",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    InlineNumericTimeBox(
                        label = "시",
                        value = hourField,
                        maxValue = 23,
                        focusRequester = hourFocus,
                        imeAction = ImeAction.Next,
                        onValueChange = { next ->
                            if (next.text == hourField.text) {
                                hourField = next
                                return@InlineNumericTimeBox
                            }
                            val prevLen = hourField.text.length
                            val sanitized = TimeInputParser.sanitizeDigits(next.text)
                            val parsed = TimeInputParser.parseClamped(sanitized, 23)
                            val display = if (parsed != null && sanitized.toIntOrNull() != parsed) {
                                TimeInputParser.formatTwoDigits(parsed)
                            } else {
                                sanitized
                            }
                            hourField = next.copy(text = display, selection = TextRange(display.length))
                            if (parsed != null) onHourChange(parsed)
                            if (prevLen < 2 && display.length == 2) minuteFocus.requestFocus()
                        },
                        onImeAction = { minuteFocus.requestFocus() },
                        modifier = Modifier.weight(1f)
                    )

                    Text(
                        text = ":",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Light
                        ),
                        color = palette.muted,
                        modifier = Modifier.padding(top = 22.dp, start = 10.dp, end = 10.dp)
                    )

                    InlineNumericTimeBox(
                        label = "분",
                        value = minuteField,
                        maxValue = 59,
                        focusRequester = minuteFocus,
                        imeAction = ImeAction.Done,
                        onValueChange = { next ->
                            if (next.text == minuteField.text) {
                                minuteField = next
                                return@InlineNumericTimeBox
                            }
                            val sanitized = TimeInputParser.sanitizeDigits(next.text)
                            val parsed = TimeInputParser.parseClamped(sanitized, 59)
                            val display = if (parsed != null && sanitized.toIntOrNull() != parsed) {
                                TimeInputParser.formatTwoDigits(parsed)
                            } else {
                                sanitized
                            }
                            minuteField = next.copy(text = display, selection = TextRange(display.length))
                            if (parsed != null) onMinuteChange(parsed)
                        },
                        onImeAction = { commitAndCloseKeyboard() },
                        modifier = Modifier.weight(1f)
                    )
                }

                Text(
                    text = "24시간제 표기 · 두 자리 입력 시 자동 이동",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                    color = palette.muted.copy(alpha = 0.82f)
                )
            }
        }
    }
}

@Composable
private fun InlineNumericTimeBox(
    label: String,
    value: TextFieldValue,
    maxValue: Int,
    focusRequester: FocusRequester,
    imeAction: ImeAction,
    onValueChange: (TextFieldValue) -> Unit,
    onImeAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassomPalette.current
    var isFocused by remember { mutableStateOf(false) }
    val boxShape = RoundedCornerShape(GlassomTokens.RadiusDp.CONTROL.dp)

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (isFocused) palette.accent else palette.muted
        )
        Spacer(modifier = Modifier.height(6.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .clip(boxShape)
                .background(if (isFocused) palette.progress.copy(alpha = 0.16f) else palette.tonal),
            contentAlignment = Alignment.Center
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 34.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                    textAlign = TextAlign.Center,
                    color = palette.ink
                ),
                cursorBrush = SolidColor(palette.progress),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = imeAction
                ),
                keyboardActions = KeyboardActions(
                    onNext = { onImeAction() },
                    onDone = { onImeAction() }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged { focusState ->
                        val becameFocused = focusState.isFocused && !isFocused
                        isFocused = focusState.isFocused
                        if (becameFocused && value.text.isNotEmpty()) {
                            onValueChange(value.copy(selection = TextRange(0, value.text.length)))
                        } else if (!focusState.isFocused && value.text.isNotEmpty()) {
                            val clamped = TimeInputParser.parseClamped(value.text, maxValue)
                            val padded = if (clamped != null) TimeInputParser.formatTwoDigits(clamped) else value.text
                            val collapsed = TextRange(padded.length)
                            if (padded != value.text || value.selection != collapsed) {
                                onValueChange(TextFieldValue(padded, collapsed))
                            }
                        }
                    },
                decorationBox = { innerTextField ->
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (value.text.isEmpty()) {
                            Text(
                                text = "00",
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontSize = 34.sp,
                                    fontWeight = FontWeight.Light,
                                    fontFeatureSettings = "tnum",
                                    textAlign = TextAlign.Center
                                ),
                                color = palette.muted.copy(alpha = 0.55f)
                            )
                        }
                        innerTextField()
                    }
                }
            )
        }
    }
}

@Composable
private fun CircularWheelColumn(
    label: String,
    range: IntRange,
    value: Int,
    onValueChange: (Int) -> Unit,
    onSelectedTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassomPalette.current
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
    val currentOnSelectedTap by rememberUpdatedState(onSelectedTap)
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

    LaunchedEffect(centeredSlot) {
        if (isProgrammaticScroll) return@LaunchedEffect
        val valueIndex = ((centeredSlot % itemCount) + itemCount) % itemCount
        val newValue = items[valueIndex]
        if (newValue != currentValue) {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            currentOnValueChange(newValue)
        }
    }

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

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = palette.muted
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
                                if (isSelected) {
                                    currentOnSelectedTap()
                                } else if (itemValue != currentValue) {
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
                            text = TimeInputParser.formatTwoDigits(itemValue),
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontSize = if (isSelected) 34.sp else 28.sp,
                                fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Light,
                                fontFeatureSettings = "tnum"
                            ),
                            color = if (isSelected) palette.ink else palette.muted
                        )
                    }
                }
            }
        }
    }
}
