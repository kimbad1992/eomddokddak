package com.liquidglass.timer.ui.components

import android.content.Intent
import android.net.Uri
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidglass.timer.alarm.AlarmPermissionHelper
import com.liquidglass.timer.alarm.AlarmPermissionStatus
import com.liquidglass.timer.alarm.SavedNfcTag
import com.liquidglass.timer.model.TimerUiState
import com.liquidglass.timer.update.AppUpdateManager
import com.liquidglass.timer.update.GitHubReleaseInfo
import com.liquidglass.timer.update.SemVerComparator
import com.liquidglass.timer.update.UpdatePhase
import com.liquidglass.timer.update.UpdateUiState
import com.liquidglass.timer.viewmodel.WearableTestUiState
import dev.glassomui.GlassomBadge
import dev.glassomui.GlassomBadgeTone
import dev.glassomui.GlassomButton
import dev.glassomui.GlassomButtonVariant
import dev.glassomui.GlassomCard
import dev.glassomui.GlassomChoicePill
import dev.glassomui.GlassomMeter
import dev.glassomui.GlassomRow
import dev.glassomui.GlassomSheet
import dev.glassomui.GlassomSwitch
import com.liquidglass.timer.alarm.NextAlarmSurfaces
import dev.glassomui.GlassomTokens
import dev.glassomui.LocalGlassomPalette
import dev.glassomui.glassomPane
import java.util.Locale

/**
 * Unified GlassomUI 4.0.0 Settings Sheet (`GlassomSheet`, Layer 2 frosted glass):
 * 1. Alarm, Background Wake & Front-Camera Verification Permission Diagnostics
 * 2. GitHub Releases (`kimbad1992/eomddokddak`) Auto-Update Check, Download & Install
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppSettingsAndUpdateSheet(
    visible: Boolean,
    permissionStatus: AlarmPermissionStatus,
    updateState: UpdateUiState,
    themeSummary: String,
    onOpenTheme: () -> Unit,
    openPermissionsInitially: Boolean = false,
    wearableBridgeEnabled: Boolean = true,
    onToggleWearableBridge: (Boolean) -> Unit = {},
    wearableRepeatIntervalSeconds: Int = TimerUiState.DEFAULT_WEARABLE_REPEAT_SECONDS,
    onSelectWearableRepeatInterval: (Int) -> Unit = {},
    wearableTestState: WearableTestUiState = WearableTestUiState(),
    onSendSingleWearableTest: () -> Unit = {},
    onToggleContinuousWearableTest: (Int) -> Unit = {},
    onStopWearableTest: () -> Unit = {},
    onRequestCameraPermission: () -> Unit,
    savedNfcTags: List<SavedNfcTag> = emptyList(),
    onOpenNfcManager: () -> Unit = {},
    onToggleAutoUpdate: (Boolean) -> Unit,
    onCheckUpdateNow: () -> Unit,
    onLoadReleaseHistory: (Boolean) -> Unit = {},
    onDownloadAndInstall: () -> Unit,
    onDownloadRelease: (GitHubReleaseInfo) -> Unit = { onDownloadAndInstall() },
    onInstallDownloaded: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalGlassomPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    var permissions by remember(visible) { mutableStateOf(openPermissionsInitially) }
    var wearableSettings by remember(visible) { mutableStateOf(false) }
    var releaseHistorySheet by remember(visible) { mutableStateOf(false) }
    var lastContinuousInterval by remember {
        mutableIntStateOf(
            if (wearableRepeatIntervalSeconds > 0) wearableRepeatIntervalSeconds
            else TimerUiState.DEFAULT_WEARABLE_REPEAT_SECONDS
        )
    }
    LaunchedEffect(wearableRepeatIntervalSeconds) {
        if (wearableRepeatIntervalSeconds > 0) {
            lastContinuousInterval = wearableRepeatIntervalSeconds
        }
    }
    LaunchedEffect(wearableBridgeEnabled) {
        if (!wearableBridgeEnabled && wearableSettings) {
            wearableSettings = false
        }
    }
    val wearableSubSheetVisible = visible && wearableSettings && wearableBridgeEnabled
    DisposableEffect(wearableSubSheetVisible) {
        onDispose {
            if (wearableSubSheetVisible) {
                onStopWearableTest()
            }
        }
    }

    val missing = permissionStatus.missingAlarmPermissions
    BackHandler(enabled = visible && (permissions || wearableSubSheetVisible || releaseHistorySheet)) {
        when {
            releaseHistorySheet -> releaseHistorySheet = false
            wearableSubSheetVisible -> {
                onStopWearableTest()
                wearableSettings = false
            }
            permissions -> permissions = false
        }
    }

    GlassomSheet(
        visible = visible,
        title = "설정",
        maxHeightFraction = 0.88f,
        onDismiss = {
            onStopWearableTest()
            onDismiss()
        },
        closeIcon = {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = "닫기",
                modifier = Modifier.size(22.dp)
            )
        }
    ) {
        Text("알람과 기기", style = MaterialTheme.typography.titleMedium, color = palette.muted)
        GlassomCard(contentPadding = PaddingValues(horizontal = 14.dp)) {
            Column {
                SummaryRow(
                    "권한 점검", Icons.Outlined.Security,
                    if (missing.isEmpty()) "허용됨" else missing.joinToString(" · ") + " 필요"
                ) { permissions = true }
                SummaryRow(
                    "NFC 태그 관리", Icons.Outlined.Nfc,
                    if (savedNfcTags.isEmpty()) "사전등록" else "${savedNfcTags.size}개 등록됨",
                    showDivider = true
                ) {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onOpenNfcManager()
                }
                var showNext by remember { mutableStateOf(NextAlarmSurfaces.enabled(context)) }
                GlassomRow(label = "알림창에 다음 알람 표시", labelMaxLines = 2, showDivider = true) {
                    GlassomSwitch(checked = showNext, onCheckedChange = {
                        showNext = it
                        NextAlarmSurfaces.setEnabled(context, it)
                    })
                }
                GlassomRow(label = "웨어러블 알람 연동", labelMaxLines = 2, showDivider = true) {
                    GlassomSwitch(checked = wearableBridgeEnabled, onCheckedChange = {
                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        onToggleWearableBridge(it)
                    })
                }
                AnimatedVisibility(visible = wearableBridgeEnabled) {
                    val wearableSummary = if (wearableRepeatIntervalSeconds > 0) {
                        "연속 진동 · ${wearableRepeatIntervalSeconds}초"
                    } else {
                        "1회 알림"
                    }
                    SummaryRow(
                        label = "웨어러블 세부 설정",
                        icon = Icons.Outlined.Watch,
                        value = wearableSummary,
                        showDivider = true
                    ) {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        wearableSettings = true
                    }
                }
            }
        }

        Text("앱 업데이트", style = MaterialTheme.typography.titleMedium, color = palette.muted)
        GlassomCard(contentPadding = PaddingValues(horizontal = 14.dp)) {
            Column {
                GlassomRow(label = "GitHub 자동 업데이트", labelMaxLines = 2) {
                    GlassomSwitch(checked = updateState.autoCheckEnabled, onCheckedChange = {
                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        onToggleAutoUpdate(it)
                    })
                }
                SummaryRow(
                    "업데이트 확인", Icons.Outlined.Refresh, "v${updateState.currentVersion}",
                    showDivider = true,
                    enabled = updateState.phase != UpdatePhase.CHECKING && updateState.phase != UpdatePhase.DOWNLOADING
                ) {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onCheckUpdateNow()
                }
                SummaryRow(
                    "업데이트 내역",
                    Icons.Outlined.NewReleases,
                    "버전별 보기",
                    showDivider = true
                ) {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    releaseHistorySheet = true
                    onLoadReleaseHistory(false)
                }
            }
        }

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
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val sizeMb = if (rel.apkSizeBytes > 0L) {
                            String.format(Locale.US, " · %.1f MB", rel.apkSizeBytes / (1024.0 * 1024.0))
                        } else {
                            ""
                        }
                        val datePart = AppUpdateManager.formatReleaseDate(rel.publishedAt)
                            .takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
                        GlassomBadge(
                            text = "새 버전 ${rel.tagName} 출시됨$datePart$sizeMb",
                            tone = GlassomBadgeTone.Accent
                        )
                        if (rel.releaseNotes.isNotBlank()) {
                            val notesScroll = rememberScrollState()
                            val notesRadius = GlassomTokens.RadiusDp.CONTROL.dp
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 220.dp)
                                    .glassomPane(radiusDp = notesRadius)
                                    .clip(RoundedCornerShape(notesRadius))
                                    .verticalScroll(notesScroll)
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                            ) {
                                MarkdownReleaseNotes(
                                    markdown = rel.releaseNotes,
                                    compact = true
                                )
                            }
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
        Text("화면", style = MaterialTheme.typography.titleMedium, color = palette.muted)
        GlassomCard(contentPadding = PaddingValues(horizontal = 14.dp)) {
            SummaryRow("테마", Icons.Outlined.Palette, themeSummary, onClick = onOpenTheme)
        }
    }

    GlassomSheet(
        visible = visible && permissions,
        title = "권한 점검",
        maxHeightFraction = 0.88f,
        scrimAlphaScale = 0.42f,
        onDismiss = { permissions = false }
    ) {
        Text("알람 동작", style = MaterialTheme.typography.titleMedium, color = palette.muted)
        PermissionRowItem(
            title = "정확한 알람 예약",
            subtitle = "정각 울림 보장을 위해 알람 권한 필요",
            granted = permissionStatus.exactAlarmGranted,
            onAction = { AlarmPermissionHelper.openExactAlarmSettings(context) }
        )
        PermissionRowItem(
            title = "알림 표시 허용",
            subtitle = "알람·스누즈·놓친 알람 표시에 필수",
            granted = permissionStatus.notificationsEnabled,
            onAction = { AlarmPermissionHelper.openAppDetails(context) }
        )

        PermissionRowItem(
            title = "잠금화면 알람",
            subtitle = "잠금·꺼짐 상태에서 알람 화면 표시",
            granted = permissionStatus.fullScreenIntentGranted,
            onAction = { AlarmPermissionHelper.openFullScreenIntentSettings(context) }
        )

        PermissionRowItem(
            title = "다른 앱 위에 표시",
            subtitle = "앱 사용 중에도 알람 화면 최상단 표시",
            granted = permissionStatus.overlayGranted,
            onAction = { AlarmPermissionHelper.openOverlaySettings(context) }
        )

        PermissionRowItem(
            title = "배터리 최적화 제외",
            subtitle = "절전 상태에서도 정시 알람·진동 보장",
            granted = permissionStatus.batteryOptimizationIgnored,
            onAction = { AlarmPermissionHelper.openBatteryOptimizationSettings(context) }
        )
        Text("추가 기능", style = MaterialTheme.typography.titleMedium, color = palette.muted)

        PermissionRowItem(
            title = "전면 카메라 촬영",
            subtitle = "해제 시 기상 인증 사진 자동 저장",
            granted = permissionStatus.cameraGranted,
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
    }

    GlassomSheet(
        visible = wearableSubSheetVisible,
        title = "웨어러블 설정",
        maxHeightFraction = 0.88f,
        scrimAlphaScale = 0.42f,
        onDismiss = {
            onStopWearableTest()
            wearableSettings = false
        },
        closeIcon = {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = "닫기",
                modifier = Modifier.size(22.dp)
            )
        }
    ) {
        val continuousEnabled = wearableRepeatIntervalSeconds > 0
        val effectiveTestInterval = if (continuousEnabled) wearableRepeatIntervalSeconds else lastContinuousInterval

        Text("진동 방식", style = MaterialTheme.typography.titleMedium, color = palette.muted)
        GlassomCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassomRow(
                    label = "연속 진동",
                    subtitle = if (continuousEnabled) {
                        "알람·타이머가 꺼질 때까지 ${wearableRepeatIntervalSeconds}초마다 재진동"
                    } else {
                        "알람 시작 시 1회만 진동 (웨어러블 알림함 깔끔 유지)"
                    },
                    subtitleMaxLines = 2
                ) {
                    GlassomSwitch(
                        checked = continuousEnabled,
                        onCheckedChange = { enabled ->
                            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                            onSelectWearableRepeatInterval(if (enabled) lastContinuousInterval else 0)
                        }
                    )
                }

                AnimatedVisibility(visible = continuousEnabled) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "재전송 간격",
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.muted
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TimerUiState.WEARABLE_CONTINUOUS_INTERVAL_OPTIONS.forEach { sec ->
                                GlassomChoicePill(
                                    text = "${sec}초",
                                    selected = wearableRepeatIntervalSeconds == sec,
                                    compact = true,
                                    onClick = {
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        lastContinuousInterval = sec
                                        onSelectWearableRepeatInterval(sec)
                                    },
                                    modifier = Modifier.clip(CircleShape)
                                )
                            }
                        }
                        Text(
                            text = "동일 알림 ID로 덮어쓰며 재전송하지만, 기기나 연동 앱에 따라 알림함에 기록이 쌓일 수 있어요.",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.muted
                        )
                    }
                }
            }
        }

        Text("알림 테스트", style = MaterialTheme.typography.titleMedium, color = palette.muted)
        GlassomCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!permissionStatus.notificationsEnabled) {
                    GlassomBadge(
                        text = "알림 표시 권한이 꺼져 있어 웨어러블로 전달되지 않습니다",
                        tone = GlassomBadgeTone.Warning
                    )
                    GlassomButton(
                        text = "알림 권한 허용하기",
                        onClick = { AlarmPermissionHelper.openAppDetails(context) },
                        variant = GlassomButtonVariant.Primary,
                        fullWidth = true
                    )
                }

                GlassomButton(
                    text = "1회 알림 테스트",
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onSendSingleWearableTest()
                    },
                    enabled = permissionStatus.notificationsEnabled,
                    variant = GlassomButtonVariant.Default,
                    fullWidth = true,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.NotificationsActive,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )

                GlassomButton(
                    text = if (wearableTestState.isContinuousRunning) {
                        "연속 진동 테스트 중지 (${wearableTestState.sentCount}회)"
                    } else {
                        "연속 진동 테스트 (${effectiveTestInterval}초 간격)"
                    },
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        onToggleContinuousWearableTest(effectiveTestInterval)
                    },
                    enabled = permissionStatus.notificationsEnabled,
                    variant = GlassomButtonVariant.Primary,
                    fullWidth = true,
                    leadingIcon = {
                        Icon(
                            imageVector = if (wearableTestState.isContinuousRunning) {
                                Icons.Outlined.Stop
                            } else {
                                Icons.Outlined.Vibration
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )

                wearableTestState.statusMessage?.let { status ->
                    GlassomBadge(
                        text = status,
                        tone = if (wearableTestState.wristAcknowledged) {
                            GlassomBadgeTone.Success
                        } else {
                            GlassomBadgeTone.Accent
                        }
                    )
                }

                Text(
                    text = "폰 화면이 켜진 상태에서 웨어러블이 울리지 않으면 웨어러블 연동 앱에서 '휴대폰 사용 중에도 알림 표시' 옵션을 켜 주세요.",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.muted
                )
            }
        }
    }

    ReleaseHistorySubSheet(
        visible = visible && releaseHistorySheet,
        updateState = updateState,
        onRefresh = { onLoadReleaseHistory(true) },
        onDownloadRelease = { rel ->
            releaseHistorySheet = false
            onDownloadRelease(rel)
        },
        onOpenGitHub = {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(AppUpdateManager.RELEASES_PAGE_URL))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        },
        onDismiss = { releaseHistorySheet = false }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReleaseHistorySubSheet(
    visible: Boolean,
    updateState: UpdateUiState,
    onRefresh: () -> Unit,
    onDownloadRelease: (GitHubReleaseInfo) -> Unit,
    onOpenGitHub: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalGlassomPalette.current
    val view = LocalView.current
    val currentParsed = remember(updateState.currentVersion) {
        SemVerComparator.parse(updateState.currentVersion)
    }
    var expandedTags by remember(visible, updateState.releaseHistory.size) {
        val initial = buildSet {
            updateState.releaseHistory.firstOrNull()?.let { add(it.tagName) }
            updateState.releaseHistory.firstOrNull {
                SemVerComparator.parse(it.tagName) == currentParsed
            }?.let { add(it.tagName) }
        }
        mutableStateOf(initial)
    }

    GlassomSheet(
        visible = visible,
        title = "업데이트 내역",
        maxHeightFraction = 0.88f,
        scrimAlphaScale = 0.42f,
        onDismiss = onDismiss,
        closeIcon = {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = "닫기",
                modifier = Modifier.size(22.dp)
            )
        }
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassomBadge(
                text = "현재 v${updateState.currentVersion}",
                tone = GlassomBadgeTone.Success
            )
            GlassomButton(
                text = if (updateState.isLoadingHistory) "불러오는 중..." else "새로고침",
                onClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onRefresh()
                },
                enabled = !updateState.isLoadingHistory,
                variant = GlassomButtonVariant.Default,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            )
            GlassomButton(
                text = "GitHub",
                onClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onOpenGitHub()
                },
                variant = GlassomButtonVariant.Default,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            )
        }

        if (updateState.isLoadingHistory && updateState.releaseHistory.isEmpty()) {
            Text(
                text = "버전별 업데이트 내역을 불러오고 있습니다...",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.muted
            )
            GlassomMeter(progress = 0.5f)
        } else if (updateState.historyError != null && updateState.releaseHistory.isEmpty()) {
            GlassomBadge(
                text = updateState.historyError,
                tone = GlassomBadgeTone.Danger
            )
            GlassomButton(
                text = "다시 불러오기",
                onClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onRefresh()
                },
                variant = GlassomButtonVariant.Primary,
                fullWidth = true
            )
        } else if (updateState.releaseHistory.isEmpty()) {
            Text(
                text = "표시할 릴리즈 내역이 아직 없습니다.",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.muted
            )
        } else {
            if (updateState.historyError != null) {
                GlassomBadge(text = updateState.historyError, tone = GlassomBadgeTone.Warning)
            }
            updateState.releaseHistory.forEach { release ->
                val isCurrent = SemVerComparator.parse(release.tagName) == currentParsed
                val isNewer = SemVerComparator.isNewerVersion(release.tagName, updateState.currentVersion)
                val expanded = release.tagName in expandedTags
                val dateLabel = AppUpdateManager.formatReleaseDate(release.publishedAt)

                GlassomCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(GlassomTokens.RadiusDp.CONTROL.dp))
                                .clickable(role = Role.Button) {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    expandedTags = if (expanded) {
                                        expandedTags - release.tagName
                                    } else {
                                        expandedTags + release.tagName
                                    }
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = release.tagName,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = palette.ink
                                    )
                                    if (isCurrent) {
                                        GlassomBadge(text = "현재", tone = GlassomBadgeTone.Success)
                                    } else if (isNewer) {
                                        GlassomBadge(text = "새 버전", tone = GlassomBadgeTone.Accent)
                                    }
                                }
                                val meta = buildList {
                                    if (dateLabel.isNotBlank()) add(dateLabel)
                                    if (release.apkSizeBytes > 0L) {
                                        add(String.format(Locale.US, "%.1f MB", release.apkSizeBytes / (1024.0 * 1024.0)))
                                    }
                                }.joinToString(" · ")
                                if (meta.isNotBlank()) {
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = palette.muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            ExpandArrow(expanded = expanded)
                        }

                        InlineOptions(expanded = expanded, top = 4.dp, bottom = 2.dp) {
                            if (release.releaseNotes.isNotBlank()) {
                                MarkdownReleaseNotes(
                                    markdown = release.releaseNotes,
                                    compact = true
                                )
                            } else {
                                Text(
                                    text = "상세 변경 내역이 등록되지 않았습니다.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.muted
                                )
                            }

                            if (isNewer && !release.apkDownloadUrl.isNullOrBlank()) {
                                GlassomButton(
                                    text = "${release.tagName} 다운로드 및 설치",
                                    onClick = {
                                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                        onDownloadRelease(release)
                                    },
                                    variant = GlassomButtonVariant.Primary,
                                    fullWidth = true,
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.CloudDownload,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private val settingsRow = Modifier
    .glassomPane(radiusDp = GlassomTokens.RadiusDp.CONTROL.dp)
    .padding(horizontal = 12.dp)

@Composable
private fun PermissionRowItem(
    title: String,
    subtitle: String,
    granted: Boolean,
    onAction: () -> Unit
) {
    GlassomRow(
        modifier = settingsRow,
        label = title,
        labelMaxLines = 2,
        subtitleMaxLines = 3,
        subtitle = subtitle,
        trailing = {
            GlassomButton(
                text = if (granted) "허용됨" else "설정",
                onClick = onAction,
                variant = if (granted) GlassomButtonVariant.Default else GlassomButtonVariant.Primary
            )
        }
    )
}
