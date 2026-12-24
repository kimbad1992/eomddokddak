package com.liquidglass.timer.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.liquidglass.timer.alarm.AlarmItem
import com.liquidglass.timer.alarm.mission.MathMissionGenerator
import com.liquidglass.timer.alarm.mission.MemoryMissionGenerator
import com.liquidglass.timer.alarm.mission.NfcMissionHelper
import com.liquidglass.timer.alarm.mission.ShakeMissionTracker
import com.liquidglass.timer.alarm.mission.StepMissionTracker
import com.liquidglass.timer.ui.theme.LiquidColors
import com.liquidglass.timer.ui.theme.LocalLiquidAccent
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

/** 1. NFC Tag Scan Mission */
@Composable
fun NfcMissionPanel(
    alarm: AlarmItem,
    isTestSimulation: Boolean,
    onUserActive: () -> Unit,
    onMissionCompleted: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalLiquidAccent.current
    val context = LocalContext.current
    val view = LocalView.current
    val activity = remember(context) { context.findActivity() }
    val nfcSupported = remember(context) { NfcMissionHelper.isNfcSupported(context) }
    val nfcEnabled = remember(context) { NfcMissionHelper.isNfcEnabled(context) }

    var feedbackText by remember { mutableStateOf<String?>(null) }
    var feedbackIsError by remember { mutableStateOf(false) }

    val pulseTransition = rememberInfiniteTransition(label = "nfc_radar")
    val radarPhase by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1_600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radar_ring"
    )

    DisposableEffect(activity, alarm.nfcTagUid) {
        if (activity != null && nfcSupported) {
            NfcMissionHelper.enableReaderMode(activity) { scannedUid ->
                onUserActive()
                if (NfcMissionHelper.matchesExpectedUid(scannedUid, alarm.nfcTagUid)) {
                    view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    feedbackIsError = false
                    feedbackText = "NFC 인증 완료!"
                    onMissionCompleted()
                } else {
                    view.performHapticFeedback(HapticFeedbackConstants.REJECT)
                    feedbackIsError = true
                    feedbackText = "등록된 태그가 아닙니다 ($scannedUid)"
                }
            }
        }
        onDispose {
            if (activity != null) {
                NfcMissionHelper.disableReaderMode(activity)
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(196.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxR = size.minDimension * 0.48f
                for (i in 0 until 2) {
                    val p = (radarPhase + i * 0.5f) % 1f
                    drawCircle(
                        color = (if (feedbackIsError) LiquidColors.AlarmCoral else accent.primary)
                            .copy(alpha = (1f - p) * 0.45f),
                        radius = maxR * (0.35f + 0.65f * p),
                        center = center,
                        style = Stroke(width = 2.5.dp.toPx())
                    )
                }
            }

            LiquidGlassSurface(
                modifier = Modifier.size(96.dp),
                cornerRadius = 48.dp,
                accentColor = if (feedbackIsError) LiquidColors.AlarmCoral else accent.primary,
                isActive = true
            ) {
                Icon(
                    imageVector = Icons.Rounded.Nfc,
                    contentDescription = "NFC 태그 스캔",
                    tint = if (feedbackIsError) LiquidColors.AlarmCoral else accent.primary,
                    modifier = Modifier.size(46.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = if (alarm.nfcTagUid.isNullOrBlank()) {
                "아무 NFC 태그나 휴대폰 뒷면에 대세요"
            } else {
                "'${alarm.nfcTagName.ifBlank { alarm.nfcTagUid }}' 태그를 대세요"
            },
            style = MaterialTheme.typography.titleMedium,
            color = accent.textPrimary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(6.dp))

        val statusMsg = when {
            feedbackText != null -> feedbackText!!
            !nfcSupported -> "현재 기기(에뮬레이터)는 NFC 하드웨어가 없습니다"
            !nfcEnabled -> "시스템 설정에서 NFC를 켜 주세요"
            else -> "태그를 인식하면 즉시 알람이 해제됩니다"
        }
        Text(
            text = statusMsg,
            style = MaterialTheme.typography.bodyMedium,
            color = if (feedbackIsError) LiquidColors.AlarmCoral else accent.textSecondary,
            textAlign = TextAlign.Center
        )

        if (!nfcSupported || isTestSimulation) {
            Spacer(modifier = Modifier.height(14.dp))
            LiquidGlassButton(
                onClick = {
                    onUserActive()
                    view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    onMissionCompleted()
                },
                cornerRadius = 22.dp,
                accentColor = accent.primary,
                isActive = true,
                luminousFill = true,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(
                    text = "NFC 태그 인식 시뮬레이션 (테스트)",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = accent.onPrimary
                )
            }
        }
    }
}

/** 2. Walk Steps Mission */
@Composable
fun WalkStepsMissionPanel(
    targetSteps: Int,
    isTestSimulation: Boolean,
    onUserActive: () -> Unit,
    onMissionCompleted: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalLiquidAccent.current
    val context = LocalContext.current
    val view = LocalView.current
    val safeTarget = targetSteps.coerceAtLeast(5)

    var steps by remember { mutableIntStateOf(0) }
    var completed by remember { mutableStateOf(false) }

    fun addSteps(delta: Int) {
        if (completed) return
        val next = (steps + delta).coerceAtMost(safeTarget)
        steps = next
        onUserActive()
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        if (next >= safeTarget) {
            completed = true
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            onMissionCompleted()
        }
    }

    DisposableEffect(context) {
        val tracker = StepMissionTracker(context) {
            addSteps(1)
        }
        tracker.start()
        onDispose { tracker.stop() }
    }

    SensorProgressMissionBody(
        current = steps,
        target = safeTarget,
        unitLabel = "걸음",
        instruction = "자리에서 일어나 걸으면 해제됩니다",
        icon = Icons.AutoMirrored.Rounded.DirectionsWalk,
        showSimulateButton = isTestSimulation,
        simulateLabel = "+5걸음 테스트",
        onSimulateClick = { addSteps(5) },
        modifier = modifier
    )
}

/** 3. Shake Phone Mission */
@Composable
fun ShakeMissionPanel(
    targetShakes: Int,
    isTestSimulation: Boolean,
    onUserActive: () -> Unit,
    onMissionCompleted: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val safeTarget = targetShakes.coerceAtLeast(5)

    var shakes by remember { mutableIntStateOf(0) }
    var completed by remember { mutableStateOf(false) }

    fun addShakes(delta: Int) {
        if (completed) return
        val next = (shakes + delta).coerceAtMost(safeTarget)
        shakes = next
        onUserActive()
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        if (next >= safeTarget) {
            completed = true
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            onMissionCompleted()
        }
    }

    DisposableEffect(context) {
        val tracker = ShakeMissionTracker(context) {
            addShakes(1)
        }
        tracker.start()
        onDispose { tracker.stop() }
    }

    SensorProgressMissionBody(
        current = shakes,
        target = safeTarget,
        unitLabel = "회",
        instruction = "휴대폰을 힘껏 흔들어 해제하세요",
        icon = Icons.Rounded.Vibration,
        showSimulateButton = isTestSimulation,
        simulateLabel = "+5회 테스트",
        onSimulateClick = { addShakes(5) },
        modifier = modifier
    )
}

@Composable
private fun SensorProgressMissionBody(
    current: Int,
    target: Int,
    unitLabel: String,
    instruction: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    showSimulateButton: Boolean,
    simulateLabel: String,
    onSimulateClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalLiquidAccent.current
    val progress by animateFloatAsState(
        targetValue = (current.toFloat() / target.toFloat()).coerceIn(0f, 1f),
        animationSpec = tween(180),
        label = "sensor_mission_progress"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(204.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 12.dp.toPx()
                val inset = stroke / 2f + 6.dp.toPx()
                val d = size.minDimension - inset * 2f
                val arcSize = Size(d, d)
                val topLeft = Offset(inset, inset)
                val center = Offset(size.width / 2f, size.height / 2f)

                drawArc(
                    color = accent.textPrimary.copy(alpha = 0.12f),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )

                if (progress > 0.005f) {
                    drawArc(
                        brush = Brush.sweepGradient(
                            0f to accent.primary,
                            0.5f to accent.secondary,
                            1f to accent.primary,
                            center = center
                        ),
                        startAngle = -90f,
                        sweepAngle = 360f * progress,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent.primary,
                    modifier = Modifier.size(30.dp)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "$current / $target",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 32.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = accent.textPrimary
                )
                Text(
                    text = unitLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = accent.textSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = instruction,
            style = MaterialTheme.typography.titleMedium,
            color = accent.textPrimary,
            textAlign = TextAlign.Center
        )

        if (showSimulateButton) {
            Spacer(modifier = Modifier.height(12.dp))
            LiquidGlassButton(
                onClick = onSimulateClick,
                cornerRadius = 20.dp,
                accentColor = accent.primary,
                isActive = true,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = simulateLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = accent.textPrimary
                )
            }
        }
    }
}

/** 4. Math Problem Mission with Built-in Lockscreen Keypad */
@Composable
fun MathMissionPanel(
    alarm: AlarmItem,
    onUserActive: () -> Unit,
    onMissionCompleted: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalLiquidAccent.current
    val view = LocalView.current

    val problems = remember(alarm.id, alarm.missionDifficulty) {
        MathMissionGenerator.generateSet(alarm.missionDifficulty)
    }
    var currentIndex by remember { mutableIntStateOf(0) }
    var input by remember { mutableStateOf("") }
    var wrongFlash by remember { mutableStateOf(false) }

    val problem = problems[currentIndex.coerceIn(0, problems.lastIndex)]

    LaunchedEffect(wrongFlash) {
        if (wrongFlash) {
            delay(500L)
            wrongFlash = false
        }
    }

    fun submitAnswer() {
        onUserActive()
        val parsed = input.toIntOrNull()
        if (parsed == problem.answer) {
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            input = ""
            if (currentIndex + 1 >= problems.size) {
                onMissionCompleted()
            } else {
                currentIndex += 1
            }
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.REJECT)
            wrongFlash = true
            input = ""
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "수학 미션 · ${currentIndex + 1} / ${problems.size}",
            style = MaterialTheme.typography.labelLarge,
            color = accent.primary
        )
        Spacer(modifier = Modifier.height(8.dp))

        LiquidGlassSurface(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 22.dp,
            accentColor = if (wrongFlash) LiquidColors.AlarmCoral else accent.primary,
            isActive = wrongFlash,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "${problem.expression} =",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum"
                    ),
                    color = accent.textPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = when {
                        wrongFlash -> "다시 계산해 보세요!"
                        input.isEmpty() -> "?"
                        else -> input
                    },
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = if (wrongFlash) LiquidColors.AlarmCoral else accent.primary
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Built-in 4x3 Numeric Keypad
        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("DEL", "0", "OK")
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            rows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    row.forEach { key ->
                        val isOk = key == "OK"
                        val isDel = key == "DEL"
                        LiquidGlassButton(
                            onClick = {
                                onUserActive()
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                when {
                                    isOk -> submitAnswer()
                                    isDel -> if (input.isNotEmpty()) input = input.dropLast(1)
                                    else -> if (input.length < 5) input += key
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            cornerRadius = 16.dp,
                            accentColor = if (isOk) accent.primary else Color.Transparent,
                            isActive = isOk,
                            luminousFill = isOk,
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            when {
                                isDel -> Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                    contentDescription = "지우기",
                                    tint = accent.textSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                isOk -> Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "확인",
                                    tint = accent.onPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                                else -> Text(
                                    text = key,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    color = accent.textPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 5. Memory Tile Grid Mission */
@Composable
fun MemoryMissionPanel(
    alarm: AlarmItem,
    onUserActive: () -> Unit,
    onMissionCompleted: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalLiquidAccent.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    val totalRounds = remember(alarm.missionDifficulty) {
        MemoryMissionGenerator.roundCount(alarm.missionDifficulty)
    }
    var roundIndex by remember { mutableIntStateOf(0) }
    var attemptSeed by remember { mutableIntStateOf(0) }
    var currentRound by remember(roundIndex, attemptSeed, alarm.missionDifficulty) {
        mutableStateOf(MemoryMissionGenerator.generateRound(alarm.missionDifficulty))
    }
    var isMemorizePhase by remember(roundIndex, attemptSeed) { mutableStateOf(true) }
    var matchedTiles by remember(roundIndex, attemptSeed) { mutableStateOf(emptySet<Int>()) }
    var wrongTile by remember(roundIndex, attemptSeed) { mutableStateOf<Int?>(null) }

    LaunchedEffect(roundIndex, attemptSeed) {
        isMemorizePhase = true
        delay(1_600L)
        isMemorizePhase = false
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "기억력 미션 · 라운드 ${roundIndex + 1} / $totalRounds",
            style = MaterialTheme.typography.labelLarge,
            color = accent.primary
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = when {
                wrongTile != null -> "틀렸어요! 새 패턴을 기억하세요"
                isMemorizePhase -> "반짝이는 타일 위치를 기억하세요!"
                else -> "기억한 타일을 모두 누르세요 (${matchedTiles.size}/${currentRound.targetIndices.size})"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (wrongTile != null) LiquidColors.AlarmCoral else accent.textSecondary
        )

        Spacer(modifier = Modifier.height(14.dp))

        val n = currentRound.gridSize
        Column(
            modifier = Modifier.width(if (n == 4) 264.dp else 234.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (row in 0 until n) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (col in 0 until n) {
                        val idx = row * n + col
                        val isTarget = idx in currentRound.targetIndices
                        val isMatched = idx in matchedTiles
                        val isWrong = wrongTile == idx
                        val lit = (isMemorizePhase && isTarget) || isMatched

                        val tileColor = when {
                            isWrong -> LiquidColors.AlarmCoral
                            lit -> accent.primary
                            else -> Color.Transparent
                        }

                        LiquidGlassSurface(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clickable(
                                    enabled = !isMemorizePhase && wrongTile == null && !isMatched,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    onUserActive()
                                    if (isTarget) {
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        val nextMatched = matchedTiles + idx
                                        matchedTiles = nextMatched
                                        if (nextMatched.size >= currentRound.targetIndices.size) {
                                            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                            scope.launch {
                                                delay(300L)
                                                if (roundIndex + 1 >= totalRounds) {
                                                    onMissionCompleted()
                                                } else {
                                                    roundIndex += 1
                                                }
                                            }
                                        }
                                    } else {
                                        view.performHapticFeedback(HapticFeedbackConstants.REJECT)
                                        wrongTile = idx
                                        scope.launch {
                                            delay(650L)
                                            attemptSeed += 1
                                        }
                                    }
                                },
                            cornerRadius = 16.dp,
                            accentColor = tileColor,
                            isActive = lit || isWrong,
                            luminousFill = lit || isWrong
                        ) {}
                    }
                }
            }
        }
    }
}

/** 5-Second Continuous Hold Emergency Bypass Safety Hatch */
@Composable
fun EmergencyBypassHoldButton(
    onEmergencyDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalLiquidAccent.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    var isHolding by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }

    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(shape)
            .background(
                if (accent.isLight) Color.Black.copy(alpha = 0.06f)
                else Color.White.copy(alpha = 0.08f)
            )
            .border(1.dp, accent.textMuted.copy(alpha = 0.35f), shape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    isHolding = true
                    val job = scope.launch {
                        val totalMs = 5_000L
                        val stepMs = 50L
                        var elapsed = 0L
                        var lastSecondTick = 0
                        while (elapsed < totalMs) {
                            delay(stepMs)
                            elapsed += stepMs
                            progress = (elapsed.toFloat() / totalMs).coerceIn(0f, 1f)
                            val sec = (elapsed / 1_000L).toInt()
                            if (sec > lastSecondTick) {
                                lastSecondTick = sec
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                        }
                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        onEmergencyDismiss()
                    }
                    waitForUpOrCancellation()
                    job.cancel()
                    isHolding = false
                    progress = 0f
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (progress > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .fillMaxWidth(progress)
                    .background(LiquidColors.AlarmCoral.copy(alpha = 0.45f))
            )
        }

        val secondsLeft = ((1f - progress) * 5f).toInt().coerceAtLeast(1)
        Text(
            text = if (isHolding) {
                "비상 해제 중... ${secondsLeft}초 유지"
            } else {
                "비상 해제 (5초 길게 누르기)"
            },
            style = MaterialTheme.typography.labelMedium,
            color = if (isHolding) Color.White else accent.textSecondary
        )
    }
}

/** Dialog inside AlarmEditor to scan and bind a specific NFC tag UID */
@Composable
fun NfcTagRegisterDialog(
    initialUid: String?,
    initialName: String,
    onSave: (uid: String?, name: String) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalLiquidAccent.current
    val context = LocalContext.current
    val view = LocalView.current
    val activity = remember(context) { context.findActivity() }
    val nfcSupported = remember(context) { NfcMissionHelper.isNfcSupported(context) }

    var scannedUid by remember { mutableStateOf(initialUid) }
    var tagName by remember { mutableStateOf(initialName) }

    DisposableEffect(activity) {
        if (activity != null && nfcSupported) {
            NfcMissionHelper.enableReaderMode(activity) { uid ->
                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                scannedUid = uid
                if (tagName.isBlank()) {
                    tagName = "내 NFC 태그"
                }
            }
        }
        onDispose {
            if (activity != null) {
                NfcMissionHelper.disableReaderMode(activity)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(
                        if (accent.isLight) accent.cardGlassTop.copy(alpha = 0.97f)
                        else accent.canvasTop.copy(alpha = 0.96f)
                    )
            ) {
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 28.dp,
                    contentPadding = PaddingValues(20.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "NFC 태그 등록",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = accent.textPrimary
                            )
                            LiquidGlassButton(
                                onClick = onDismiss,
                                modifier = Modifier.size(34.dp),
                                cornerRadius = 17.dp,
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "닫기",
                                    tint = accent.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        LiquidGlassSurface(
                            modifier = Modifier.size(80.dp),
                            cornerRadius = 40.dp,
                            accentColor = accent.primary,
                            isActive = scannedUid != null
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Nfc,
                                contentDescription = null,
                                tint = accent.primary,
                                modifier = Modifier.size(38.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = if (scannedUid != null) {
                                "인식된 UID: $scannedUid"
                            } else if (nfcSupported) {
                                "등록할 NFC 태그·교통카드를 휴대폰 뒷면에 대세요"
                            } else {
                                "현재 기기(에뮬레이터)는 NFC 하드웨어가 없습니다"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (scannedUid != null) accent.primary else accent.textSecondary,
                            textAlign = TextAlign.Center
                        )

                        if (!nfcSupported) {
                            Spacer(modifier = Modifier.height(10.dp))
                            LiquidGlassButton(
                                onClick = {
                                    scannedUid = "04:E0:DD:0C:DA:01"
                                    if (tagName.isBlank()) tagName = "화장실 NFC (가상)"
                                },
                                cornerRadius = 18.dp,
                                accentColor = accent.primary,
                                isActive = true,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = "가상 NFC 태그 등록 (에뮬레이터용)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = accent.textPrimary
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        OutlinedTextField(
                            value = tagName,
                            onValueChange = { if (it.length <= 20) tagName = it },
                            singleLine = true,
                            placeholder = {
                                Text(
                                    text = "태그 별명 (예: 화장실 거울, 현관문)",
                                    color = accent.textMuted,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            },
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = accent.textPrimary,
                                unfocusedTextColor = accent.textPrimary,
                                focusedBorderColor = accent.primary,
                                unfocusedBorderColor = accent.cardRimTint,
                                cursorColor = accent.primary
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LiquidGlassButton(
                                onClick = { onSave(null, "") },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp),
                                cornerRadius = 23.dp,
                                contentPadding = PaddingValues(horizontal = 10.dp)
                            ) {
                                Text(
                                    text = "아무 태그 허용",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = accent.textSecondary
                                )
                            }

                            LiquidGlassButton(
                                onClick = { onSave(scannedUid, tagName.trim()) },
                                enabled = scannedUid != null,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp),
                                cornerRadius = 23.dp,
                                accentColor = accent.primary,
                                isActive = scannedUid != null,
                                luminousFill = scannedUid != null,
                                contentPadding = PaddingValues(horizontal = 10.dp)
                            ) {
                                Text(
                                    text = "태그 저장",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = if (scannedUid != null) accent.onPrimary else accent.textMuted
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
