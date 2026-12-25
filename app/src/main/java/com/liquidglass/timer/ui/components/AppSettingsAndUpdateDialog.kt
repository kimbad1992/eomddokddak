package com.liquidglass.timer.ui.components

import android.content.Intent
import android.net.Uri
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidglass.timer.alarm.AlarmPermissionHelper
import com.liquidglass.timer.alarm.AlarmPermissionStatus
import com.liquidglass.timer.update.AppUpdateManager
import com.liquidglass.timer.update.UpdatePhase
import com.liquidglass.timer.update.UpdateUiState
import dev.glassomui.GlassomBadge
import dev.glassomui.GlassomBadgeTone
import dev.glassomui.GlassomButton
import dev.glassomui.GlassomButtonVariant
import dev.glassomui.GlassomMeter
import dev.glassomui.GlassomRow
import dev.glassomui.GlassomSheet
import dev.glassomui.GlassomSwitch
import dev.glassomui.LocalGlassomPalette
import java.util.Locale

/**
 * Unified GlassomUI 3.5.0 Settings Sheet (`GlassomSheet`, Layer 2 frosted glass):
 * 1. Alarm, Background Wake & Front-Camera Verification Permission Diagnostics
 * 2. GitHub Releases (`kimbad1992/eomddokddak`) Auto-Update Check, Download & Install
 */
@Composable
fun AppSettingsAndUpdateSheet(
    visible: Boolean,
    permissionStatus: AlarmPermissionStatus,
    updateState: UpdateUiState,
    wearableBridgeEnabled: Boolean = true,
    onToggleWearableBridge: (Boolean) -> Unit = {},
    onRequestCameraPermission: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onCheckUpdateNow: () -> Unit,
    onDownloadAndInstall: () -> Unit,
    onInstallDownloaded: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalGlassomPalette.current
    val context = LocalContext.current
    val view = LocalView.current

    GlassomSheet(
        visible = visible,
        title = "권한 점검 · 자동 업데이트",
        maxHeightFraction = 0.58f,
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
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassomButton(
                    text = "업데이트 확인",
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onCheckUpdateNow()
                    },
                    enabled = updateState.phase != UpdatePhase.CHECKING && updateState.phase != UpdatePhase.DOWNLOADING,
                    variant = GlassomButtonVariant.Default,
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "업데이트 확인",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )

                GlassomButton(
                    text = "릴리즈",
                    onClick = {
                        val url = updateState.availableRelease?.htmlUrl
                            ?: "https://github.com/${AppUpdateManager.REPO_OWNER}/${AppUpdateManager.REPO_NAME}/releases"
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    },
                    variant = GlassomButtonVariant.Default,
                    modifier = Modifier.clip(CircleShape),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = "GitHub 릴리즈 열기",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
            }
        }
    ) {
        // Section 1: Alarm, Background Wake & Camera Permissions
        Text(
            text = "필수 권한 점검",
            style = MaterialTheme.typography.titleMedium,
            color = palette.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        if (!permissionStatus.exactAlarmGranted) {
            PermissionRowItem(
                title = "정확한 알람 예약",
                subtitle = "정각 울림 보장을 위해 알람 권한 필요",
                granted = false,
                showDivider = false,
                onAction = { AlarmPermissionHelper.openExactAlarmSettings(context) }
            )
        }

        if (!permissionStatus.notificationsEnabled) {
            PermissionRowItem(
                title = "알림 표시 허용",
                subtitle = "알람·스누즈·놓친 알람 표시에 필수",
                granted = false,
                showDivider = !permissionStatus.exactAlarmGranted,
                onAction = { AlarmPermissionHelper.openAppDetails(context) }
            )
        }

        PermissionRowItem(
            title = "잠금화면 알람",
            subtitle = "잠금·꺼짐 상태에서 알람 화면 표시",
            granted = permissionStatus.fullScreenIntentGranted,
            showDivider = !permissionStatus.exactAlarmGranted || !permissionStatus.notificationsEnabled,
            onAction = { AlarmPermissionHelper.openFullScreenIntentSettings(context) }
        )

        PermissionRowItem(
            title = "다른 앱 위에 표시",
            subtitle = "앱 사용 중에도 알람 화면 최상단 표시",
            granted = permissionStatus.overlayGranted,
            showDivider = true,
            onAction = { AlarmPermissionHelper.openOverlaySettings(context) }
        )

        PermissionRowItem(
            title = "배터리 최적화 제외",
            subtitle = "절전 상태에서도 정시 알람·진동 보장",
            granted = permissionStatus.batteryOptimizationIgnored,
            showDivider = true,
            onAction = { AlarmPermissionHelper.openBatteryOptimizationSettings(context) }
        )

        PermissionRowItem(
            title = "전면 카메라 촬영",
            subtitle = "해제 시 기상 인증 사진 자동 저장",
            granted = permissionStatus.cameraGranted,
            showDivider = true,
            onAction = {
                if (permissionStatus.cameraGranted) {
                    AlarmPermissionHelper.openAppDetails(context)
                } else {
                    onRequestCameraPermission()
                }
            }
        )

        PermissionRowItem(
            title = "알 수 없는 앱 설치",
            subtitle = "GitHub 새 버전 APK 자동 설치",
            granted = permissionStatus.installPackagesGranted,
            showDivider = true,
            onAction = { AlarmPermissionHelper.openUnknownAppSourcesSettings(context) }
        )

        val extraPermScroll = rememberScrollState()
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScrollEdgeBlurFade(extraPermScroll)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(extraPermScroll),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (permissionStatus.isXiaomiHyperOs) {
                    GlassomButton(
                        text = "HyperOS 팝업 권한",
                        onClick = { AlarmPermissionHelper.openHyperOsPopupPermissions(context) },
                        variant = GlassomButtonVariant.Default
                    )
                    GlassomButton(
                        text = "HyperOS 자동 시작",
                        onClick = { AlarmPermissionHelper.openHyperOsAutostartSettings(context) },
                        variant = GlassomButtonVariant.Default
                    )
                }
                GlassomButton(
                    text = "앱 상세 권한",
                    onClick = { AlarmPermissionHelper.openAppDetails(context) },
                    variant = GlassomButtonVariant.Default
                )
            }
        }

        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(palette.border))

        // Section 2: Smart Wearable Notification Pairing
        GlassomRow(
            label = "스마트 웨어러블 알람 페어링",
            subtitle = "밴드·워치로 알람·스누즈·타이머 알림 전달",
            trailing = {
                GlassomSwitch(
                    checked = wearableBridgeEnabled,
                    onCheckedChange = {
                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        onToggleWearableBridge(it)
                    }
                )
            }
        )

        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(palette.border))

        // Section 3: GitHub Releases Auto-Update
        GlassomRow(
            label = "GitHub 자동 업데이트",
            subtitle = "v${updateState.currentVersion} · ${AppUpdateManager.REPO_NAME}",
            trailing = {
                GlassomSwitch(
                    checked = updateState.autoCheckEnabled,
                    onCheckedChange = {
                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        onToggleAutoUpdate(it)
                    }
                )
            }
        )

        when (updateState.phase) {
            UpdatePhase.IDLE -> Unit
            UpdatePhase.CHECKING -> {
                Text("GitHub 릴리즈에서 최신 버전을 확인하고 있습니다...", style = MaterialTheme.typography.bodyMedium, color = palette.muted)
                GlassomMeter(progress = 0.45f)
            }
            UpdatePhase.UP_TO_DATE -> {
                GlassomBadge(
                    text = updateState.message ?: "현재 최신 버전(v${updateState.currentVersion})입니다",
                    tone = GlassomBadgeTone.Success
                )
            }
            UpdatePhase.UPDATE_AVAILABLE -> {
                val rel = updateState.availableRelease
                if (rel != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val sizeMb = if (rel.apkSizeBytes > 0L) {
                            String.format(Locale.US, " · %.1f MB", rel.apkSizeBytes / (1024.0 * 1024.0))
                        } else {
                            ""
                        }
                        GlassomBadge(
                            text = "새 버전 ${rel.tagName} 출시됨$sizeMb",
                            tone = GlassomBadgeTone.Accent
                        )
                        if (rel.releaseNotes.isNotBlank()) {
                            Text(
                                text = rel.releaseNotes,
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.muted,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        GlassomButton(
                            text = "${rel.tagName} 다운로드 및 설치",
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                onDownloadAndInstall()
                            },
                            variant = GlassomButtonVariant.Primary,
                            fullWidth = true,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.CloudDownload,
                                    contentDescription = "다운로드",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        )
                    }
                }
            }
            UpdatePhase.DOWNLOADING -> {
                val pct = (updateState.downloadProgress * 100f).toInt().coerceIn(0, 100)
                Text(
                    text = updateState.message ?: "업데이트 다운로드 중... (${pct}%)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.ink
                )
                GlassomMeter(progress = updateState.downloadProgress.coerceIn(0f, 1f))
            }
            UpdatePhase.READY_TO_INSTALL -> {
                GlassomBadge(
                    text = updateState.message ?: "다운로드 및 SHA-256 무결성 검증 완료",
                    tone = GlassomBadgeTone.Success
                )
                GlassomButton(
                    text = "지금 업데이트 설치",
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        onInstallDownloaded()
                    },
                    variant = GlassomButtonVariant.Primary,
                    fullWidth = true,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.SystemUpdate,
                            contentDescription = "설치",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
            }
            UpdatePhase.ERROR -> {
                GlassomBadge(
                    text = updateState.message ?: "업데이트 확인에 실패했습니다.",
                    tone = GlassomBadgeTone.Danger
                )
            }
        }
    }
}

@Composable
private fun PermissionRowItem(
    title: String,
    subtitle: String,
    granted: Boolean,
    showDivider: Boolean,
    onAction: () -> Unit
) {
    GlassomRow(
        label = title,
        subtitle = subtitle,
        showDivider = showDivider,
        trailing = {
            GlassomButton(
                text = if (granted) "허용됨" else "설정",
                onClick = onAction,
                variant = if (granted) GlassomButtonVariant.Default else GlassomButtonVariant.Primary
            )
        }
    )
}
