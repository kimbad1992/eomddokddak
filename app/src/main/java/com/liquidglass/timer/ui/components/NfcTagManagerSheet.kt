package com.liquidglass.timer.ui.components

import android.content.Intent
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.liquidglass.timer.alarm.SavedNfcTag
import com.liquidglass.timer.alarm.SavedNfcTagLibrary
import com.liquidglass.timer.alarm.mission.NfcMissionHelper
import dev.glassomui.GlassomButton
import dev.glassomui.GlassomButtonVariant
import dev.glassomui.GlassomCard
import dev.glassomui.GlassomIconButton
import dev.glassomui.GlassomInputPill
import dev.glassomui.GlassomSheet
import dev.glassomui.GlassomTokens
import dev.glassomui.LocalGlassomPalette
import dev.glassomui.glassomPane

/**
 * App-level NFC tag pre-registration manager reachable from Settings before configuring
 * any alarm mission. Scans tags with reader mode, names/saves several tags locally,
 * prevents duplicate UIDs, and supports rename/delete with cancellation.
 */
@Composable
fun NfcTagManagerSheet(
    visible: Boolean,
    tags: List<SavedNfcTag>,
    onSaveTag: (uid: String, name: String) -> Unit,
    onRenameTag: (uid: String, name: String) -> Unit,
    onDeleteTag: (uid: String) -> Unit,
    onDismiss: () -> Unit,
    scrimAlphaScale: Float = 1f
) {
    val palette = LocalGlassomPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    val activity = remember(context) { context.findActivity() }
    val nfcSupported = remember(context) { NfcMissionHelper.isNfcSupported(context) }
    var nfcEnabled by remember(context) { mutableStateOf(NfcMissionHelper.isNfcEnabled(context)) }
    val latestTags by rememberUpdatedState(tags)

    LaunchedEffect(visible) {
        if (visible) nfcEnabled = NfcMissionHelper.isNfcEnabled(context)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (visible) nfcEnabled = NfcMissionHelper.isNfcEnabled(context)
    }

    var pendingUid by remember(visible) { mutableStateOf<String?>(null) }
    var nameDraft by remember(visible) { mutableStateOf("") }
    var editingUid by remember(visible) { mutableStateOf<String?>(null) }
    var editingName by remember(visible) { mutableStateOf("") }
    var confirmDeleteUid by remember(visible) { mutableStateOf<String?>(null) }

    DisposableEffect(activity, visible, nfcSupported, nfcEnabled) {
        val activeActivity = activity
        // Re-arm reader mode whenever NFC is enabled, including after returning
        // from system NFC settings while this sheet stayed open.
        if (visible && activeActivity != null && nfcSupported && nfcEnabled) {
            NfcMissionHelper.enableReaderMode(activeActivity) { scannedUid ->
                val normalized = SavedNfcTagLibrary.normalizeUid(scannedUid)
                if (normalized.isNotEmpty()) {
                    view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    val existing = SavedNfcTagLibrary.find(latestTags, normalized)
                    if (SavedNfcTagLibrary.normalizeUid(pendingUid) != normalized) {
                        nameDraft = existing?.name.orEmpty()
                    }
                    pendingUid = normalized
                    editingUid = null
                    confirmDeleteUid = null
                }
            }
        }
        onDispose {
            if (activeActivity != null) NfcMissionHelper.disableReaderMode(activeActivity)
        }
    }

    val duplicateExisting = pendingUid?.let { SavedNfcTagLibrary.find(tags, it) }

    GlassomSheet(
        visible = visible,
        title = "NFC 태그 관리",
        maxHeightFraction = 0.76f,
        scrimAlphaScale = scrimAlphaScale,
        onDismiss = onDismiss,
        closeIcon = {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = "닫기",
                modifier = Modifier.size(22.dp)
            )
        }
    ) {
        // Scan and name a new tag (or update an already registered UID's name)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(GlassomTokens.RadiusDp.CONTROL.dp))
                .glassomPane(radiusDp = GlassomTokens.RadiusDp.CONTROL.dp)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Nfc,
                    contentDescription = null,
                    tint = if (pendingUid != null) palette.accent else palette.progress,
                    modifier = Modifier.size(26.dp)
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = when {
                            pendingUid != null -> "NFC 태그를 읽었습니다"
                            !nfcSupported -> "NFC를 지원하지 않는 기기입니다"
                            !nfcEnabled -> "NFC가 꺼져 있습니다"
                            else -> "NFC 태그를 대주세요"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.ink
                    )
                    Text(
                        text = when {
                            pendingUid != null -> "이름을 붙여 저장하면 알람 미션에서 골라 쓸 수 있습니다."
                            !nfcSupported -> "등록된 태그 목록은 계속 이름 변경·삭제할 수 있습니다."
                            !nfcEnabled -> "시스템 설정에서 NFC를 켠 뒤 태그를 대주세요."
                            else -> "휴대폰 뒷면에 태그를 대면 UID를 읽어 여러 개 저장할 수 있습니다."
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.muted
                    )
                }
            }

            if (!nfcSupported) {
                Text(
                    text = "NFC 하드웨어가 없는 기기에서는 새 태그를 읽을 수 없습니다.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.muted
                )
            } else if (!nfcEnabled) {
                GlassomButton(
                    text = "NFC 설정 열기",
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS))
                        }
                    },
                    variant = GlassomButtonVariant.Default,
                    modifier = Modifier.clip(CircleShape)
                )
            }

            val scanned = pendingUid
            if (scanned != null) {
                Text(
                    text = "인식된 UID: $scanned",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.accent
                )
                if (duplicateExisting != null) {
                    Text(
                        text = "이미 '${duplicateExisting.displayName}'(으)로 등록된 태그입니다. 저장하면 이름이 바뀝니다.",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.warning
                    )
                }
                GlassomInputPill(
                    value = nameDraft,
                    onValueChange = { if (it.length <= 20) nameDraft = it },
                    placeholder = "태그 이름 (예: 현관문, 침대 옆)"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlassomButton(
                        text = "취소",
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            pendingUid = null
                            nameDraft = ""
                        },
                        variant = GlassomButtonVariant.Default,
                        modifier = Modifier.weight(1f).clip(CircleShape)
                    )
                    GlassomButton(
                        text = if (duplicateExisting != null) "이름 변경 저장" else "태그 저장",
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                            onSaveTag(scanned, nameDraft.trim())
                            pendingUid = null
                            nameDraft = ""
                        },
                        variant = GlassomButtonVariant.Primary,
                        modifier = Modifier.weight(1.2f).clip(CircleShape)
                    )
                }
            }
        }

        Text(
            text = "등록된 NFC 태그 (${tags.size}개)",
            style = MaterialTheme.typography.titleMedium,
            color = palette.muted
        )
        if (tags.isEmpty()) {
            GlassomCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 16.dp)) {
                Text(
                    text = "아직 등록된 NFC 태그가 없습니다. 태그를 읽어 이름을 붙이면 알람 편집의 NFC 미션에서 바로 고를 수 있습니다.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.muted
                )
            }
        } else {
            tags.forEach { tag ->
                val isEditing = editingUid == tag.uid
                if (isEditing) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(GlassomTokens.RadiusDp.CONTROL.dp))
                            .glassomPane(radiusDp = GlassomTokens.RadiusDp.CONTROL.dp)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassomInputPill(
                            value = editingName,
                            onValueChange = { if (it.length <= 20) editingName = it },
                            placeholder = "새 태그 이름"
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GlassomButton(
                                text = "취소",
                                onClick = {
                                    editingUid = null
                                    editingName = ""
                                },
                                variant = GlassomButtonVariant.Default,
                                modifier = Modifier.weight(1f).clip(CircleShape)
                            )
                            GlassomButton(
                                text = "이름 저장",
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                    onRenameTag(tag.uid, editingName)
                                    editingUid = null
                                    editingName = ""
                                },
                                variant = GlassomButtonVariant.Primary,
                                modifier = Modifier.weight(1f).clip(CircleShape)
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(GlassomTokens.RadiusDp.CONTROL.dp))
                            .glassomPane(radiusDp = GlassomTokens.RadiusDp.CONTROL.dp)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = tag.displayName,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = palette.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = tag.uid,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            GlassomIconButton(
                                contentDescription = "${tag.displayName} 이름 변경",
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    editingUid = tag.uid
                                    editingName = tag.displayName
                                    confirmDeleteUid = null
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = "이름 변경",
                                    tint = palette.ink,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            GlassomIconButton(
                                contentDescription = "${tag.displayName} 삭제",
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    confirmDeleteUid = if (confirmDeleteUid == tag.uid) null else tag.uid
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "삭제",
                                    tint = if (confirmDeleteUid == tag.uid) palette.danger else palette.ink,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        if (confirmDeleteUid == tag.uid) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "이 태그를 삭제할까요? 기존 알람의 UID는 유지됩니다.",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.muted,
                                    modifier = Modifier.weight(1f)
                                )
                                GlassomButton(
                                    text = "삭제",
                                    onClick = {
                                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                        onDeleteTag(tag.uid)
                                        confirmDeleteUid = null
                                    },
                                    variant = GlassomButtonVariant.Default,
                                    modifier = Modifier.clip(CircleShape)
                                )
                                GlassomButton(
                                    text = "취소",
                                    onClick = { confirmDeleteUid = null },
                                    variant = GlassomButtonVariant.Default,
                                    modifier = Modifier.clip(CircleShape)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
