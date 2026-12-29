package com.liquidglass.timer.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.provider.Settings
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.liquidglass.timer.alarm.AlarmItem
import com.liquidglass.timer.alarm.mission.MathMissionGenerator
import com.liquidglass.timer.alarm.mission.MemoryMissionGenerator
import com.liquidglass.timer.alarm.mission.NfcMissionHelper
import com.liquidglass.timer.alarm.mission.ShakeMissionTracker
import com.liquidglass.timer.alarm.mission.StepMissionTracker
import dev.glassomui.GlassOptics
import dev.glassomui.GlassomButton
import dev.glassomui.GlassomButtonVariant
import dev.glassomui.GlassomCard
import dev.glassomui.GlassomInputPill
import dev.glassomui.GlassomSheet
import dev.glassomui.GlassomTokens
import dev.glassomui.LocalGlassomPalette
import dev.glassomui.glassomPane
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
    val palette = LocalGlassomPalette.current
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
            if (activity != null) NfcMissionHelper.disableReaderMode(activity)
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
                val ringColor = if (feedbackIsError) palette.danger else palette.progress
                for (i in 0 until 2) {
                    val p = (radarPhase + i * 0.5f) % 1f
                    drawCircle(
                        color = ringColor.copy(alpha = (1f - p) * 0.45f),
                        radius = maxR * (0.35f + 0.65f * p),
                        center = center,
                        style = Stroke(width = 2.5.dp.toPx())
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(96.dp)
                    .glassomPane(radiusDp = GlassomTokens.RadiusDp.PILL.dp, role = GlassOptics.Role.PANE)
                    .clip(CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Nfc,
                    contentDescription = "NFC 태그 스캔",
                    tint = if (feedbackIsError) palette.danger else palette.progress,
                    modifier = Modifier.size(44.dp)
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
            color = palette.ink,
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
            color = if (feedbackIsError) palette.danger else palette.muted,
            textAlign = TextAlign.Center
        )

        if (!nfcSupported || isTestSimulation) {
            Spacer(modifier = Modifier.height(14.dp))
            GlassomButton(
                text = "NFC 태그 인식 시뮬레이션 (테스트)",
                onClick = {
                    onUserActive()
                    view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    onMissionCompleted()
                },
                variant = GlassomButtonVariant.Primary
            )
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
    val context = LocalContext.current
    val view = LocalView.current
    val safeTarget = targetSteps.coerceAtLeast(5)

    var steps by remember { mutableIntStateOf(0) }
    var completed by remember { mutableStateOf(false) }
    var sensorUnavailable by remember { mutableStateOf(false) }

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
        val tracker = StepMissionTracker(context) { addSteps(1) }
        sensorUnavailable = !tracker.start()
        onDispose { tracker.stop() }
    }

    SensorProgressMissionBody(
        current = steps,
        target = safeTarget,
        unitLabel = "걸음",
        instruction = if (sensorUnavailable) {
            "걸음 센서를 사용할 수 없습니다 · 하단 비상 해제를 이용하세요"
        } else {
            "자리에서 일어나 걸으면 해제됩니다"
        },
        icon = Icons.AutoMirrored.Outlined.DirectionsWalk,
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
    var sensorUnavailable by remember { mutableStateOf(false) }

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
        val tracker = ShakeMissionTracker(context) { addShakes(1) }
        sensorUnavailable = !tracker.start()
        onDispose { tracker.stop() }
    }

    SensorProgressMissionBody(
        current = shakes,
        target = safeTarget,
        unitLabel = "회",
        instruction = if (sensorUnavailable) {
            "가속도 센서를 사용할 수 없습니다 · 하단 비상 해제를 이용하세요"
        } else {
            "휴대폰을 힘껏 흔들어 해제하세요"
        },
        icon = Icons.Outlined.Vibration,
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
    icon: ImageVector,
    showSimulateButton: Boolean,
    simulateLabel: String,
    onSimulateClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassomPalette.current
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
            modifier = Modifier
                .size(204.dp)
                .glassomPane(radiusDp = GlassomTokens.RadiusDp.PILL.dp, role = GlassOptics.Role.PANE)
                .clip(CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 12.dp.toPx()
                val inset = stroke / 2f + 10.dp.toPx()
                val d = size.minDimension - inset * 2f
                val arcSize = Size(d, d)
                val topLeft = Offset(inset, inset)

                drawArc(
                    color = palette.border,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )

                if (progress > 0.005f) {
                    drawArc(
                        color = palette.progress,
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
                    tint = palette.progress,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "$current / $target",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 32.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = palette.ink
                )
                Text(
                    text = unitLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.muted
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = instruction,
            style = MaterialTheme.typography.titleMedium,
            color = palette.ink,
            textAlign = TextAlign.Center
        )

        if (showSimulateButton) {
            Spacer(modifier = Modifier.height(12.dp))
            GlassomButton(
                text = simulateLabel,
                onClick = onSimulateClick,
                variant = GlassomButtonVariant.Primary
            )
        }
    }
}

/** 4. Math Problem Mission with 44dp+ Lockscreen Keypad */
@Composable
fun MathMissionPanel(
    alarm: AlarmItem,
    onUserActive: () -> Unit,
    onMissionCompleted: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassomPalette.current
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
            color = palette.accent
        )
        Spacer(modifier = Modifier.height(8.dp))

        GlassomCard(compact = true) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "${problem.expression} =",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum"
                    ),
                    color = palette.ink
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
                    color = if (wrongFlash) palette.danger else palette.progress
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("DEL", "0", "OK")
        )
        // Keypad inside GlassomCard so LocalGlassomLayerDepth > 0 and Default
        // keys take the optical glassomPane path (Layer 2 nested frost).
        GlassomCard(
            compact = true,
            contentPadding = PaddingValues(12.dp)
        ) {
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
                        GlassomButton(
                            text = if (isOk) "확인" else if (isDel) "지움" else key,
                            onClick = {
                                onUserActive()
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                when {
                                    isOk -> submitAnswer()
                                    isDel -> if (input.isNotEmpty()) input = input.dropLast(1)
                                    else -> if (input.length < 5) input += key
                                }
                            },
                            variant = if (isOk) GlassomButtonVariant.Primary else GlassomButtonVariant.Default,
                            modifier = Modifier.weight(1f).height(50.dp),
                            leadingIcon = when {
                                isDel -> {
                                    {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.Backspace,
                                            contentDescription = "지우기",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                isOk -> {
                                    {
                                        Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = "확인",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                else -> null
                            }
                        )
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
    val palette = LocalGlassomPalette.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    val totalRounds = remember(alarm.missionDifficulty) {
        MemoryMissionGenerator.roundCount(alarm.missionDifficulty)
    }
    var roundIndex by remember { mutableIntStateOf(0) }
    var attemptSeed by remember { mutableIntStateOf(0) }
    val currentRound by remember(roundIndex, attemptSeed, alarm.missionDifficulty) {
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
            color = palette.accent
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = when {
                wrongTile != null -> "틀렸어요! 새 패턴을 기억하세요"
                isMemorizePhase -> "반짝이는 타일 위치를 기억하세요!"
                else -> "기억한 타일을 모두 누르세요 (${matchedTiles.size}/${currentRound.targetIndices.size})"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (wrongTile != null) palette.danger else palette.muted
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

                        val tileShape = RoundedCornerShape(GlassomTokens.RadiusDp.CONTROL.dp)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(tileShape)
                                .background(
                                    when {
                                        isWrong -> palette.danger
                                        lit -> palette.progress
                                        else -> palette.tonal
                                    }
                                )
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
                                }
                        )
                    }
                }
            }
        }
    }
}

/** 5-Second Continuous Hold Emergency Bypass Safety Hatch (48dp >= 44dp) */
@Composable
fun EmergencyBypassHoldButton(
    onEmergencyDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassomPalette.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    var isHolding by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .glassomPane(radiusDp = GlassomTokens.RadiusDp.PILL.dp, role = GlassOptics.Role.PANE)
            .clip(CircleShape)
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
                    .background(palette.danger.copy(alpha = 0.55f))
            )
        }

        val secondsLeft = ((1f - progress) * 5f).toInt().coerceAtLeast(1)
        Text(
            text = if (isHolding) "비상 해제 중... ${secondsLeft}초 유지" else "비상 해제 (5초 길게 누르기)",
            style = MaterialTheme.typography.labelLarge,
            color = palette.ink
        )
    }
}

/**
 * GlassomUI 3.4.0 NFC Tag Registration Sheet (`GlassomSheet`, Role.DOCK):
 * Scans and binds a specific NFC tag UID without an opaque system Dialog.
 */
@Composable
fun NfcTagRegisterSheet(
    visible: Boolean,
    initialUid: String?,
    initialName: String,
    scrimAlphaScale: Float = 1f,
    onSave: (uid: String?, name: String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalGlassomPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    val activity = remember(context) { context.findActivity() }
    val nfcSupported = remember(context) { NfcMissionHelper.isNfcSupported(context) }
    var nfcEnabled by remember(context) { mutableStateOf(NfcMissionHelper.isNfcEnabled(context)) }

    LaunchedEffect(visible) {
        if (visible) nfcEnabled = NfcMissionHelper.isNfcEnabled(context)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (visible) nfcEnabled = NfcMissionHelper.isNfcEnabled(context)
    }

    var scannedUid by remember(initialUid, visible) { mutableStateOf(initialUid) }
    var tagName by remember(initialName, visible) { mutableStateOf(initialName) }

    DisposableEffect(activity, visible, nfcSupported, nfcEnabled) {
        if (visible && activity != null && nfcSupported && nfcEnabled) {
            NfcMissionHelper.enableReaderMode(activity) { uid ->
                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                scannedUid = uid
                if (tagName.isBlank()) tagName = "내 NFC 태그"
            }
        }
        onDispose {
            if (activity != null) NfcMissionHelper.disableReaderMode(activity)
        }
    }

    GlassomSheet(
        visible = visible,
        title = "NFC 태그 등록",
        maxHeightFraction = 0.62f,
        scrimAlphaScale = scrimAlphaScale,
        onDismiss = onDismiss,
        closeIcon = {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = "닫기",
                modifier = Modifier.size(22.dp)
            )
        },
        footer = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlassomButton(
                    text = "아무 태그 허용",
                    onClick = { onSave(null, "") },
                    variant = GlassomButtonVariant.Default,
                    modifier = Modifier.weight(1f)
                )

                GlassomButton(
                    text = "태그 저장",
                    onClick = { onSave(scannedUid, tagName.trim()) },
                    enabled = scannedUid != null,
                    variant = GlassomButtonVariant.Primary,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .glassomPane(
                        radiusDp = GlassomTokens.RadiusDp.PILL.dp,
                        tintColor = palette.progress,
                        tintAlpha = if (scannedUid != null) 0.20f else 0f
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Nfc,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(34.dp)
                )
            }

            Text(
                text = when {
                    scannedUid != null -> "인식된 UID: $scannedUid"
                    !nfcSupported -> "현재 기기(에뮬레이터)는 NFC 하드웨어가 없습니다"
                    !nfcEnabled -> "NFC가 꺼져 있습니다. 시스템 설정에서 NFC를 켜 주세요"
                    else -> "등록할 NFC 태그·교통카드를 휴대폰 뒷면에 대세요"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (scannedUid != null) palette.accent else palette.muted,
                textAlign = TextAlign.Center
            )

            if (!nfcSupported) {
                GlassomButton(
                    text = "가상 NFC 태그 등록 (에뮬레이터용)",
                    onClick = {
                        scannedUid = "04:E0:DD:0C:DA:01"
                        if (tagName.isBlank()) tagName = "화장실 NFC (가상)"
                    },
                    variant = GlassomButtonVariant.Default
                )
            } else if (!nfcEnabled) {
                GlassomButton(
                    text = "NFC 설정 열기",
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS))
                        }
                    },
                    variant = GlassomButtonVariant.Default
                )
            }

            GlassomInputPill(
                value = tagName,
                onValueChange = { if (it.length <= 20) tagName = it },
                placeholder = "태그 별명 (예: 화장실 거울, 현관문)",
            )
        }
    }
}
