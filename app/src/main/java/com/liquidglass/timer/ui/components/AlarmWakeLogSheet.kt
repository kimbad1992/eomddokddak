package com.liquidglass.timer.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.NoPhotography
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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

/**
 * GlassomUI 3.5.0 Alarm Wake-Up Log Sheet (`GlassomSheet`, Layer 2 frosted glass):
 * Displays every dismissed alarm's snooze count, total delay minutes, exact wake clock,
 * cleared mission, and the front-camera wake-up verification photo with tap-to-enlarge preview.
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
    var expandedPhotoLog by remember(visible) { mutableStateOf<AlarmLogEntry?>(null) }

    GlassomSheet(
        visible = visible,
        title = "알람 기상 로그",
        maxHeightFraction = 0.58f,
        onDismiss = onDismiss,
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
                        expandedPhotoLog = null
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

        // Expanded Front-Camera Selfie Preview
        val previewEntry = expandedPhotoLog
        if (previewEntry != null && !previewEntry.photoPath.isNullOrBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(GlassomTokens.RadiusDp.CARD_COMPACT.dp))
                    .glassomPane(radiusDp = GlassomTokens.RadiusDp.CARD_COMPACT.dp)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${AlarmLogCalculator.formatExactWakeTime(previewEntry.dismissedTimeMillis)} 기상 인증",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.ink
                    )
                    GlassomButton(
                        text = "접기",
                        onClick = { expandedPhotoLog = null },
                        variant = GlassomButtonVariant.Default
                    )
                }

                WakePhotoImage(
                    photoPath = previewEntry.photoPath,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(4f / 3f)
                        .clip(RoundedCornerShape(GlassomTokens.RadiusDp.CONTROL.dp))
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
                            expandedPhotoLog = if (expandedPhotoLog?.id == entry.id) null else entry
                        }
                    },
                    onDelete = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        if (expandedPhotoLog?.id == entry.id) expandedPhotoLog = null
                        onDeleteLog(entry.id)
                    }
                )
            }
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
    var bitmap by remember(photoPath) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(photoPath) {
        bitmap = withContext(Dispatchers.IO) {
            if (photoPath.isNullOrBlank()) return@withContext null
            val file = File(photoPath)
            if (!file.exists()) return@withContext null
            runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
        }
    }

    val loaded = bitmap
    if (loaded != null) {
        Image(
            bitmap = loaded.asImageBitmap(),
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
                imageVector = Icons.Outlined.CameraAlt,
                contentDescription = null,
                tint = palette.muted,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
