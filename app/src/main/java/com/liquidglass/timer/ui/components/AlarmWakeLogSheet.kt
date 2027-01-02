package com.liquidglass.timer.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.NoPhotography
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.liquidglass.timer.alarm.AlarmLogCalculator
import com.liquidglass.timer.alarm.AlarmLogEntry
import com.liquidglass.timer.alarm.AlarmScheduleCalculator
import dev.glassomui.GlassomBadge
import dev.glassomui.GlassomBadgeTone
import dev.glassomui.GlassomButton
import dev.glassomui.GlassomButtonVariant
import dev.glassomui.GlassomIconButton
import dev.glassomui.GlassomSheet
import dev.glassomui.GlassomTokens
import dev.glassomui.LocalGlassomPalette
import dev.glassomui.glassomPane
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

/**
 * GlassomUI 4.2.0 Alarm Wake-Up Log Sheet (`GlassomSheet`, Layer 2 frosted glass):
 * Displays every dismissed alarm's snooze count, total delay minutes, exact wake clock,
 * cleared mission, and the front-camera wake-up verification photo.
 *
 * Tapping a photo opens the gallery-style full-screen viewer outside the sheet with
 * original-aspect fit, pinch zoom/pan, previous/next swipe, and Back/Close returning
 * to the preserved list scroll position.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlarmWakeLogSheet(
    visible: Boolean,
    logs: List<AlarmLogEntry>,
    cameraGranted: Boolean,
    onRequestCameraPermission: () -> Unit,
    onDeleteLog: (Long) -> Unit,
    onClearAllLogs: () -> Unit,
    onDismiss: () -> Unit,
    unreadLogIds: Set<Long> = emptySet()
) {
    val palette = LocalGlassomPalette.current
    val view = LocalView.current
    var viewerLogId by remember(visible) { mutableStateOf<Long?>(null) }
    val photoEntries = remember(logs) { logs.filter { !it.photoPath.isNullOrBlank() } }

    LaunchedEffect(visible) {
        if (!visible) viewerLogId = null
    }
    LaunchedEffect(photoEntries, viewerLogId) {
        val openId = viewerLogId ?: return@LaunchedEffect
        if (photoEntries.none { it.id == openId }) viewerLogId = null
    }

    Box(modifier = Modifier.fillMaxSize()) {
        GlassomSheet(
            visible = visible,
            title = "알람 기상 로그",
            maxHeightFraction = 0.58f,
            onDismiss = {
                viewerLogId = null
                onDismiss()
            },
            closeIcon = {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "닫기",
                    modifier = Modifier.size(22.dp)
                )
            },
            footer = if (logs.isNotEmpty()) {
                {
                    GlassomButton(
                        text = "로그 전체 삭제",
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                            viewerLogId = null
                            onClearAllLogs()
                        },
                        variant = GlassomButtonVariant.Default,
                        fullWidth = true,
                        modifier = Modifier.clip(CircleShape),
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "전체 삭제",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    )
                }
            } else {
                null
            }
        ) {
            // Camera Permission Prompt Strip when not granted
            if (!cameraGranted) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(GlassomTokens.RadiusDp.CONTROL.dp))
                        .glassomPane(radiusDp = GlassomTokens.RadiusDp.CONTROL.dp)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "알람 해제 시 전면 카메라 기상 인증 사진이 자동 기록됩니다",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.ink
                    )
                    GlassomButton(
                        text = "카메라 권한 허용",
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onRequestCameraPermission()
                        },
                        variant = GlassomButtonVariant.Primary,
                        modifier = Modifier.clip(CircleShape),
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.CameraAlt,
                                contentDescription = "카메라 권한 허용",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    )
                }
            }

            if (logs.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = null,
                        tint = palette.muted,
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        text = "아직 기록된 기상 로그가 없습니다",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.ink
                    )
                    Text(
                        text = "알람을 해제하면 스누즈 횟수·지연 분·기상 시각과 전면 카메라 사진이 자동 저장됩니다",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.muted
                    )
                }
            } else {
                // Aggregate Summary Strip
                val avgDelayMin = remember(logs) {
                    if (logs.isEmpty()) 0 else logs.map { it.delayMinutes }.average().toInt()
                }
                val onTimeCount = remember(logs) { logs.count { it.isOnTime } }

                val summaryScroll = rememberScrollState()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScrollEdgeBlurFade(
                            scrollState = summaryScroll,
                            startFadeWidth = 18.dp,
                            endFadeWidth = 24.dp,
                            maxBlur = 2.5.dp
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(summaryScroll),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlassomBadge(text = "총 ${logs.size}건", tone = GlassomBadgeTone.Accent)
                        GlassomBadge(text = "정시 기상 ${onTimeCount}회", tone = GlassomBadgeTone.Success)
                        GlassomBadge(
                            text = "평균 지연 ${avgDelayMin}분",
                            tone = if (avgDelayMin == 0) GlassomBadgeTone.Neutral else GlassomBadgeTone.Warning
                        )
                    }
                }

                logs.forEachIndexed { index, entry ->
                    if (index > 0) {
                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(palette.border))
                    }
                    WakeLogEntryRow(
                        entry = entry,
                        isUnread = entry.id in unreadLogIds,
                        onTapPhoto = {
                            if (!entry.photoPath.isNullOrBlank()) {
                                viewerLogId = entry.id
                            }
                        },
                        onDelete = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            if (viewerLogId == entry.id) viewerLogId = null
                            onDeleteLog(entry.id)
                        }
                    )
                }
            }
        }

        val openViewerId = viewerLogId
        if (visible && openViewerId != null && photoEntries.isNotEmpty()) {
            WakePhotoFullscreenViewer(
                entries = photoEntries,
                currentId = openViewerId,
                onNavigate = { nextId -> viewerLogId = nextId },
                onClose = { viewerLogId = null }
            )
        }
    }
}

private sealed interface WakePhotoLoadState {
    data object Loading : WakePhotoLoadState
    data object Missing : WakePhotoLoadState
    data class Ready(val bitmap: Bitmap, val width: Int, val height: Int) : WakePhotoLoadState
}

private fun loadWakePhoto(path: String?, reqWidth: Int, reqHeight: Int): WakePhotoLoadState {
    if (path.isNullOrBlank()) return WakePhotoLoadState.Missing
    val file = File(path)
    if (!file.exists() || !file.isFile || file.length() <= 0L) return WakePhotoLoadState.Missing
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    runCatching { BitmapFactory.decodeFile(file.absolutePath, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return WakePhotoLoadState.Missing
    val sample = WakePhotoGalleryMath.calculateInSampleSize(
        sourceWidth = bounds.outWidth,
        sourceHeight = bounds.outHeight,
        reqWidth = reqWidth.coerceAtLeast(1),
        reqHeight = reqHeight.coerceAtLeast(1)
    )
    val options = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.RGB_565
    }
    val bitmap = runCatching { BitmapFactory.decodeFile(file.absolutePath, options) }.getOrNull()
        ?: return WakePhotoLoadState.Missing
    return WakePhotoLoadState.Ready(bitmap, bitmap.width, bitmap.height)
}

/**
 * Full-screen gallery-style viewer rendered above the sheet without removing the sheet,
 * so the wake log list scroll state is preserved when closing.
 */
@Composable
private fun WakePhotoFullscreenViewer(
    entries: List<AlarmLogEntry>,
    currentId: Long,
    onNavigate: (Long) -> Unit,
    onClose: () -> Unit
) {
    val index = entries.indexOfFirst { it.id == currentId }
    if (index < 0) return
    val entry = entries[index]
    val density = LocalDensity.current
    val swipeThreshold = with(density) { 74.dp.toPx() }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var scale by remember(entry.id) { mutableFloatStateOf(1f) }
    var offset by remember(entry.id) { mutableStateOf(Offset.Zero) }
    var loadState by remember(entry.id) { mutableStateOf<WakePhotoLoadState>(WakePhotoLoadState.Loading) }

    BackHandler(onBack = onClose)

    LaunchedEffect(entry.photoPath, containerSize) {
        if (containerSize.width <= 0 || containerSize.height <= 0) return@LaunchedEffect
        loadState = WakePhotoLoadState.Loading
        loadState = withContext(Dispatchers.IO) {
            loadWakePhoto(entry.photoPath, containerSize.width, containerSize.height)
        }
    }

    val ready = loadState as? WakePhotoLoadState.Ready
    val fitWidth: Float
    val fitHeight: Float
    if (ready != null) {
        val fitted = WakePhotoGalleryMath.fittedSize(
            ready.width,
            ready.height,
            containerSize.width.toFloat(),
            containerSize.height.toFloat()
        )
        fitWidth = fitted.first
        fitHeight = fitted.second
    } else {
        fitWidth = 0f
        fitHeight = 0f
    }
    val currentFitWidth by rememberUpdatedState(fitWidth)
    val currentFitHeight by rememberUpdatedState(fitHeight)
    val currentOnNavigate by rememberUpdatedState(onNavigate)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.97f))
            .onSizeChanged { containerSize = it }
            .pointerInput(entry.id, entries) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var swipeDx = 0f
                    var swipeDy = 0f
                    var hadMultiTouch = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        if (pressed.size >= 2) {
                            hadMultiTouch = true
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val newScale = WakePhotoGalleryMath.clampScale(scale * zoomChange)
                            scale = newScale
                            val maxW = containerSize.width.toFloat()
                            val maxH = containerSize.height.toFloat()
                            offset = Offset(
                                WakePhotoGalleryMath.clampPanX(offset.x + panChange.x, newScale, currentFitWidth, maxW),
                                WakePhotoGalleryMath.clampPanY(offset.y + panChange.y, newScale, currentFitHeight, maxH)
                            )
                            pressed.forEach { it.consume() }
                        } else if (!hadMultiTouch) {
                            val change = pressed[0]
                            val delta = change.position - change.previousPosition
                            if (scale > 1.01f) {
                                val maxW = containerSize.width.toFloat()
                                val maxH = containerSize.height.toFloat()
                                offset = Offset(
                                    WakePhotoGalleryMath.clampPanX(offset.x + delta.x, scale, currentFitWidth, maxW),
                                    WakePhotoGalleryMath.clampPanY(offset.y + delta.y, scale, currentFitHeight, maxH)
                                )
                                change.consume()
                            } else {
                                swipeDx += delta.x
                                swipeDy += delta.y
                            }
                        }
                    }
                    if (!hadMultiTouch && scale <= 1.01f &&
                        abs(swipeDx) >= swipeThreshold && abs(swipeDx) > abs(swipeDy) * 1.35f
                    ) {
                        val target = WakePhotoGalleryMath.swipeTarget(index, entries.size, swipeDx, swipeThreshold)
                        if (target != index) {
                            entries.getOrNull(target)?.let { currentOnNavigate(it.id) }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        when (val state = loadState) {
            WakePhotoLoadState.Loading -> {
                Text(
                    text = "사진을 불러오는 중...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.82f)
                )
            }
            WakePhotoLoadState.Missing -> {
                Column(
                    modifier = Modifier.padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.NoPhotography,
                        contentDescription = "사진 없음",
                        tint = Color.White.copy(alpha = 0.78f),
                        modifier = Modifier.size(46.dp)
                    )
                    Text(
                        text = "사진 파일을 찾을 수 없어요",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                    Text(
                        text = "저장 공간에서 사진이 삭제되었거나 읽을 수 없습니다.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.72f),
                        textAlign = TextAlign.Center
                    )
                }
            }
            is WakePhotoLoadState.Ready -> {
                Image(
                    bitmap = state.bitmap.asImageBitmap(),
                    contentDescription = "${AlarmLogCalculator.formatExactWakeTime(entry.dismissedTimeMillis)} 기상 인증 전면 카메라 사진",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                )
            }
        }

        // Top bar: Close + gallery counter + event title
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GlassomIconButton(
                contentDescription = "사진 닫기",
                onClick = onClose
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "사진 닫기",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "${AlarmLogCalculator.formatExactWakeTime(entry.dismissedTimeMillis)} 기상 인증",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${index + 1} / ${entries.size} · ${AlarmLogCalculator.formatLogDate(entry.dismissedTimeMillis)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Previous / Next navigation controls (44dp+ GlassomIconButton)
        if (index > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 8.dp)
            ) {
                GlassomIconButton(
                    contentDescription = "이전 사진",
                    onClick = { entries.getOrNull(index - 1)?.let { onNavigate(it.id) } }
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ChevronLeft,
                        contentDescription = "이전 사진",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
        if (index < entries.size - 1) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 8.dp)
            ) {
                GlassomIconButton(
                    contentDescription = "다음 사진",
                    onClick = { entries.getOrNull(index + 1)?.let { onNavigate(it.id) } }
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = "다음 사진",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }

        // Bottom hint / metadata strip
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "두 손가락으로 확대·이동 · 좌우로 넘겨 사진 이동",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.76f),
                textAlign = TextAlign.Center
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WakeLogEntryRow(
    entry: AlarmLogEntry,
    isUnread: Boolean,
    onTapPhoto: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalGlassomPalette.current
    val hasPhoto = !entry.photoPath.isNullOrBlank()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        // Front-camera wake photo thumbnail (64x64dp >= 44dp touch target)
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(GlassomTokens.RadiusDp.CONTROL.dp))
                .glassomPane(radiusDp = GlassomTokens.RadiusDp.CONTROL.dp)
                .clickable(enabled = hasPhoto, onClick = onTapPhoto),
            contentAlignment = Alignment.Center
        ) {
            if (hasPhoto) {
                WakePhotoImage(
                    photoPath = entry.photoPath,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.NoPhotography,
                    contentDescription = "사진 없음",
                    tint = palette.muted,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = if (entry.missedByTimeout) {
                    "${AlarmLogCalculator.formatExactWakeTime(entry.dismissedTimeMillis)} 미응답"
                } else {
                    "${AlarmLogCalculator.formatExactWakeTime(entry.dismissedTimeMillis)} 기상"
                },
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                ),
                color = if (entry.missedByTimeout) palette.danger else palette.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            val datePart = AlarmLogCalculator.formatLogDate(entry.dismissedTimeMillis)
            val scheduledPart = AlarmScheduleCalculator.formatClockFromEpoch(entry.scheduledTimeMillis)
            val customLabel = entry.alarmLabel.takeIf { it.isNotBlank() && !it.endsWith(" 알람") }
            val metaLine = if (customLabel != null) {
                "$datePart · 예정 $scheduledPart · $customLabel"
            } else {
                "$datePart · 예정 $scheduledPart"
            }
            Text(
                text = metaLine,
                style = MaterialTheme.typography.labelMedium,
                color = palette.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isUnread) {
                    GlassomBadge(text = "새 기록", tone = GlassomBadgeTone.Accent)
                }
                GlassomBadge(
                    text = "스누즈 ${entry.snoozeCount}회",
                    tone = if (entry.snoozeCount == 0) GlassomBadgeTone.Success else GlassomBadgeTone.Warning
                )
                GlassomBadge(
                    text = AlarmLogCalculator.formatDelaySummary(
                        delaySeconds = entry.delaySeconds,
                        snoozeCount = entry.snoozeCount,
                        missedByTimeout = entry.missedByTimeout
                    ),
                    tone = when {
                        entry.missedByTimeout -> GlassomBadgeTone.Danger
                        entry.isOnTime -> GlassomBadgeTone.Success
                        entry.delayMinutes >= 10 -> GlassomBadgeTone.Danger
                        else -> GlassomBadgeTone.Warning
                    }
                )
                if (entry.missionType.requiresMissionUi) {
                    GlassomBadge(
                        text = entry.missionType.shortLabel,
                        tone = GlassomBadgeTone.Accent
                    )
                }
                entry.nfcObservation?.let {
                    GlassomBadge(text = it.label, tone = GlassomBadgeTone.Neutral)
                }
                if (entry.dismissedViaEmergency) {
                    GlassomBadge(text = "비상 해제", tone = GlassomBadgeTone.Danger)
                }
                if (entry.isTestSimulation) {
                    GlassomBadge(text = "체험", tone = GlassomBadgeTone.Neutral)
                }
            }
        }

        GlassomIconButton(
            contentDescription = "기상 로그 삭제",
            onClick = onDelete,
            glassSurface = true
        ) {
            Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = "삭제",
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun WakePhotoImage(
    photoPath: String?,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassomPalette.current
    var state by remember(photoPath) { mutableStateOf<WakePhotoLoadState>(WakePhotoLoadState.Loading) }

    LaunchedEffect(photoPath) {
        state = withContext(Dispatchers.IO) {
            loadWakePhoto(photoPath, 192, 192)
        }
    }

    val loaded = state as? WakePhotoLoadState.Ready
    if (loaded != null) {
        Image(
            bitmap = loaded.bitmap.asImageBitmap(),
            contentDescription = "기상 인증 전면 카메라 사진",
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier.glassomPane(radiusDp = GlassomTokens.RadiusDp.CONTROL.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (state is WakePhotoLoadState.Missing) {
                    Icons.Outlined.NoPhotography
                } else {
                    Icons.Outlined.CameraAlt
                },
                contentDescription = if (state is WakePhotoLoadState.Missing) "사진 없음" else null,
                tint = palette.muted,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
