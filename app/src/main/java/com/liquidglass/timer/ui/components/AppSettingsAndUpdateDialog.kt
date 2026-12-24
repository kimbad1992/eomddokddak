package com.liquidglass.timer.ui.components

import android.content.Intent
import android.net.Uri
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.liquidglass.timer.alarm.AlarmPermissionHelper
import com.liquidglass.timer.alarm.AlarmPermissionStatus
import com.liquidglass.timer.ui.theme.LiquidColors
import com.liquidglass.timer.ui.theme.LocalLiquidAccent
import com.liquidglass.timer.update.AppUpdateManager
import com.liquidglass.timer.update.UpdatePhase
import com.liquidglass.timer.update.UpdateUiState
import java.util.Locale

/**
 * Unified Settings Dialog containing:
 * 1. Alarm & Background Wake Permission Diagnostics (Full-Screen Intent, Draw Over Other Apps,
 *    Ignore Battery Optimizations, Unknown App Sources, Xiaomi HyperOS Popup/Autostart)
 * 2. GitHub Releases (`kimbad1992/eomddokddak`) Auto-Update Check, Download & Install
 */
@Composable
fun AppSettingsAndUpdateDialog(
    permissionStatus: AlarmPermissionStatus,
    updateState: UpdateUiState,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onCheckUpdateNow: () -> Unit,
    onDownloadAndInstall: () -> Unit,
    onInstallDownloaded: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalLiquidAccent.current
    val context = LocalContext.current
    val view = LocalView.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 760.dp)
                    .clip(RoundedCornerShape(30.dp))
                    .background(
                        if (accent.isLight) accent.cardGlassTop.copy(alpha = 0.99f)
                        else accent.canvasTop.copy(alpha = 0.985f)
                    )
            ) {
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 30.dp,
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Dialog Header
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "권한 점검 · 자동 업데이트",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = accent.textPrimary
                            )

                            LiquidGlassButton(
                                onClick = onDismiss,
                                modifier = Modifier.size(36.dp),
                                cornerRadius = 18.dp,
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

                        Spacer(modifier = Modifier.height(14.dp))

                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // Section 1: Alarm & Background Wake Permissions
                            LiquidGlassSurface(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 22.dp,
                                contentPadding = PaddingValues(14.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Rounded.Security,
                                            contentDescription = null,
                                            tint = accent.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "알람 · 백그라운드 깨우기 권한",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = accent.textPrimary
                                        )
                                    }

                                    PermissionRowItem(
                                        title = "잠금화면 전체 화면 알람",
                                        subtitle = "화면 꺼짐·잠금 상태에서 즉시 알람 화면 표시",
                                        granted = permissionStatus.fullScreenIntentGranted,
                                        onOpenSettings = { AlarmPermissionHelper.openFullScreenIntentSettings(context) }
                                    )

                                    PermissionRowItem(
                                        title = "다른 앱 위에 표시",
                                        subtitle = "다른 앱 사용 중에도 알람/미션 화면 최상단 표시",
                                        granted = permissionStatus.overlayGranted,
                                        onOpenSettings = { AlarmPermissionHelper.openOverlaySettings(context) }
                                    )

                                    PermissionRowItem(
                                        title = "배터리 최적화 제외 (백그라운드 깨우기)",
                                        subtitle = "장시간 절전(Doze) 중에도 정시 알람·진동 보장",
                                        granted = permissionStatus.batteryOptimizationIgnored,
                                        onOpenSettings = { AlarmPermissionHelper.openBatteryOptimizationSettings(context) }
                                    )

                                    PermissionRowItem(
                                        title = "알 수 없는 앱 설치",
                                        subtitle = "GitHub 릴리즈 새 버전 APK 자동 업데이트 설치",
                                        granted = permissionStatus.installPackagesGranted,
                                        onOpenSettings = { AlarmPermissionHelper.openUnknownAppSourcesSettings(context) }
                                    )

                                    // Xiaomi HyperOS extra popup & autostart shortcut
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        LiquidGlassButton(
                                            onClick = { AlarmPermissionHelper.openHyperOsPopupPermissions(context) },
                                            modifier = Modifier.weight(1f),
                                            cornerRadius = 14.dp,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = if (permissionStatus.isXiaomiHyperOs) {
                                                    "HyperOS 팝업 권한"
                                                } else {
                                                    "앱 상세 권한"
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = accent.textPrimary,
                                                maxLines = 1
                                            )
                                        }

                                        if (permissionStatus.isXiaomiHyperOs) {
                                            LiquidGlassButton(
                                                onClick = { AlarmPermissionHelper.openHyperOsAutostartSettings(context) },
                                                modifier = Modifier.weight(1f),
                                                cornerRadius = 14.dp,
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                                            ) {
                                                Text(
                                                    text = "HyperOS 자동 시작",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = accent.textPrimary,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Section 2: GitHub Releases Auto-Update
                            LiquidGlassSurface(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 22.dp,
                                contentPadding = PaddingValues(14.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            modifier = Modifier.weight(1f),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.SystemUpdate,
                                                contentDescription = null,
                                                tint = accent.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "GitHub 자동 업데이트",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = accent.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "v${updateState.currentVersion} · ${AppUpdateManager.REPO_OWNER}/${AppUpdateManager.REPO_NAME}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = accent.textSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.width(8.dp))

                                        LiquidGlassButton(
                                            onClick = {
                                                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                                onToggleAutoUpdate(!updateState.autoCheckEnabled)
                                            },
                                            cornerRadius = 50.dp,
                                            accentColor = accent.primary,
                                            isActive = updateState.autoCheckEnabled,
                                            luminousFill = updateState.autoCheckEnabled,
                                            contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = if (updateState.autoCheckEnabled) "자동 ON" else "수동",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                color = if (updateState.autoCheckEnabled) accent.onPrimary else accent.textMuted,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }

                                    updateState.message?.let { msg ->
                                        Text(
                                            text = msg,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = when (updateState.phase) {
                                                UpdatePhase.ERROR -> LiquidColors.AlarmCoral
                                                UpdatePhase.UPDATE_AVAILABLE,
                                                UpdatePhase.READY_TO_INSTALL -> accent.primary
                                                else -> accent.textSecondary
                                            }
                                        )
                                    }

                                    val release = updateState.availableRelease
                                    if (release != null && release.releaseNotes.isNotBlank()) {
                                        Text(
                                            text = release.releaseNotes,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = accent.textSecondary,
                                            maxLines = 4,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    if (updateState.phase == UpdatePhase.DOWNLOADING) {
                                        LinearProgressIndicator(
                                            progress = { updateState.downloadProgress },
                                            color = accent.primary,
                                            trackColor = accent.cardRimTint.copy(alpha = 0.4f),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(6.dp)
                                                .clip(RoundedCornerShape(3.dp))
                                        )
                                        val downloadedMb = updateState.downloadedBytes / (1024.0 * 1024.0)
                                        val totalMb = updateState.totalBytes / (1024.0 * 1024.0)
                                        val pct = (updateState.downloadProgress * 100).toInt()
                                        Text(
                                            text = if (totalMb > 0.0) {
                                                String.format(Locale.US, "%d%% (%.1f / %.1f MB)", pct, downloadedMb, totalMb)
                                            } else {
                                                String.format(Locale.US, "%.1f MB 다운로드 중...", downloadedMb)
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            color = accent.textSecondary
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        when (updateState.phase) {
                                            UpdatePhase.UPDATE_AVAILABLE -> {
                                                LiquidGlassButton(
                                                    onClick = {
                                                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                                        onDownloadAndInstall()
                                                    },
                                                    enabled = release?.apkDownloadUrl != null,
                                                    modifier = Modifier
                                                        .weight(1.3f)
                                                        .height(44.dp),
                                                    cornerRadius = 22.dp,
                                                    accentColor = accent.primary,
                                                    isActive = true,
                                                    luminousFill = true,
                                                    contentPadding = PaddingValues(horizontal = 12.dp)
                                                ) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.CloudDownload,
                                                            contentDescription = null,
                                                            tint = accent.onPrimary,
                                                            modifier = Modifier.size(17.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Text(
                                                            text = "${release?.tagName ?: ""} 업데이트",
                                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                            color = accent.onPrimary
                                                        )
                                                    }
                                                }
                                            }

                                            UpdatePhase.READY_TO_INSTALL -> {
                                                LiquidGlassButton(
                                                    onClick = onInstallDownloaded,
                                                    modifier = Modifier
                                                        .weight(1.3f)
                                                        .height(44.dp),
                                                    cornerRadius = 22.dp,
                                                    accentColor = accent.primary,
                                                    isActive = true,
                                                    luminousFill = true,
                                                    contentPadding = PaddingValues(horizontal = 12.dp)
                                                ) {
                                                    Text(
                                                        text = "설치하기",
                                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                        color = accent.onPrimary
                                                    )
                                                }
                                            }

                                            else -> {
                                                LiquidGlassButton(
                                                    onClick = {
                                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                        onCheckUpdateNow()
                                                    },
                                                    enabled = updateState.phase != UpdatePhase.CHECKING &&
                                                        updateState.phase != UpdatePhase.DOWNLOADING,
                                                    modifier = Modifier
                                                        .weight(1.3f)
                                                        .height(44.dp),
                                                    cornerRadius = 22.dp,
                                                    accentColor = accent.primary,
                                                    isActive = true,
                                                    contentPadding = PaddingValues(horizontal = 12.dp)
                                                ) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Refresh,
                                                            contentDescription = null,
                                                            tint = accent.textPrimary,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Text(
                                                            text = if (updateState.phase == UpdatePhase.CHECKING) "확인 중..." else "업데이트 확인",
                                                            style = MaterialTheme.typography.labelLarge,
                                                            color = accent.textPrimary
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        LiquidGlassButton(
                                            onClick = {
                                                val url = updateState.availableRelease?.htmlUrl
                                                    ?: AppUpdateManager.RELEASES_PAGE_URL
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    )
                                                }
                                            },
                                            modifier = Modifier.height(44.dp),
                                            cornerRadius = 22.dp,
                                            contentPadding = PaddingValues(horizontal = 12.dp)
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                                    contentDescription = "GitHub 릴리즈",
                                                    tint = accent.textSecondary,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = "릴리즈",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = accent.textSecondary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionRowItem(
    title: String,
    subtitle: String,
    granted: Boolean,
    onOpenSettings: () -> Unit
) {
    val accent = LocalLiquidAccent.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = if (granted) accent.primary else LiquidColors.AlarmAmber,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = accent.textPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                    color = accent.textSecondary
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        LiquidGlassButton(
            onClick = onOpenSettings,
            cornerRadius = 50.dp,
            accentColor = if (granted) accent.primary else LiquidColors.AlarmAmber,
            isActive = !granted,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Text(
                text = if (granted) "허용됨" else "설정",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = if (granted) accent.primary else LiquidColors.AlarmAmber
            )
        }
    }
}
